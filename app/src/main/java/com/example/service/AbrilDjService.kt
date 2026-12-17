package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.UserSettingsState
import com.example.music.ActionReport
import com.example.music.ActionStatus
import com.example.voice.AbrilWakeParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "AbrilDjService"
private const val CHANNEL_ID = "abril_dj_controls"
private const val SEARCH_CHANNEL_ID = "abril_bg_search_prompts"
private const val NOTIFICATION_ID = 4102
private const val BG_SEARCH_NOTIFICATION_ID = 4103
private const val MAX_FATAL_STANDBY_ERRORS = 6

class AbrilDjService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var coordinator: AbrilEngineCoordinator
    private lateinit var notificationManager: NotificationManager

    private var wakeLock: PowerManager.WakeLock? = null
    private var standbyLoopActive = false
    private var restartStandbyJob: Job? = null
    private var cachedSettings: UserSettingsState = UserSettingsState()
    private var activeForegroundType: Int = -1
    private var consecutiveFatalStandbyErrors: Int = 0
    private var standbyPausedDueToErrors: Boolean = false

    override fun onCreate() {
        super.onCreate()
        coordinator = AbrilEngineCoordinator.getInstance(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
        coordinator.setServiceRunning(true)

        // Immediately promote foreground safely before async DataStore completes (Android 8+ 5s FGS requirement)
        promoteOrUpdateForeground(bgWakeRequested = false)

        serviceScope.launch {
            // Observe real DataStore flow directly so synthetic initialValue doesn't kill the service prematurely
            combine(
                coordinator.userPreferences.settingsFlow,
                coordinator.playbackController.playbackState,
                coordinator.equalizerEngine.state,
                coordinator.voiceEngine.isStandbyListening
            ) { settings, _, _, _ ->
                settings
            }.collect { settings ->
                cachedSettings = settings
                if (!settings.notificationPanelEnabled && !settings.backgroundWakeAbrilEnabled) {
                    stopSelfSafely()
                } else {
                    updateWakeLock(settings.backgroundWakeAbrilEnabled && hasRecordAudioPermission())
                    promoteOrUpdateForeground(
                        bgWakeRequested = settings.backgroundWakeAbrilEnabled,
                        forceForegroundCall = false
                    )
                    syncStandbyLoop(settings.backgroundWakeAbrilEnabled)
                }
            }
        }

        // Coordinate foreground voice sessions cleanly with background wake standby
        serviceScope.launch {
            var wasForeground = false
            coordinator.voiceEngine.isForegroundSession
                .collect { isForeground ->
                    if (isForeground) {
                        wasForeground = true
                        restartStandbyJob?.cancel()
                    } else if (wasForeground) {
                        wasForeground = false
                        if (standbyLoopActive &&
                            cachedSettings.backgroundWakeAbrilEnabled &&
                            !standbyPausedDueToErrors
                        ) {
                            scheduleStandbyCycle(450L)
                        }
                    }
                }
        }

        // Post an actionable 1-tap notification when a background voice search cannot open a third-party UI directly
        serviceScope.launch {
            coordinator.backgroundSearchPrompts.collect { pending ->
                postBackgroundSearchNotification(pending)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Ensure foreground promotion synchronously on start command
        promoteOrUpdateForeground(cachedSettings.backgroundWakeAbrilEnabled)

        when (intent?.action) {
            ACTION_START_OR_UPDATE, null -> {
                serviceScope.launch {
                    val realSettings = runCatching {
                        coordinator.userPreferences.settingsFlow.first()
                    }.getOrNull() ?: return@launch
                    cachedSettings = realSettings
                    consecutiveFatalStandbyErrors = 0
                    standbyPausedDueToErrors = false
                    if (!realSettings.notificationPanelEnabled && !realSettings.backgroundWakeAbrilEnabled) {
                        stopSelfSafely()
                    } else {
                        updateWakeLock(realSettings.backgroundWakeAbrilEnabled && hasRecordAudioPermission())
                        promoteOrUpdateForeground(realSettings.backgroundWakeAbrilEnabled)
                        syncStandbyLoop(realSettings.backgroundWakeAbrilEnabled)
                    }
                }
            }

            ACTION_PLAY_PAUSE -> {
                coordinator.lastActionReport.value = coordinator.playbackController.togglePlayPause()
                refreshPlaybackAndNotificationAfterTransport()
            }

            ACTION_NEXT -> {
                coordinator.lastActionReport.value = coordinator.playbackController.skipToNext()
                refreshPlaybackAndNotificationAfterTransport()
            }

            ACTION_PREVIOUS -> {
                coordinator.lastActionReport.value = coordinator.playbackController.skipToPrevious()
                refreshPlaybackAndNotificationAfterTransport()
            }

            ACTION_TOGGLE_AI_EQ -> {
                serviceScope.launch {
                    val current = runCatching {
                        coordinator.userPreferences.settingsFlow.first()
                    }.getOrDefault(cachedSettings)
                    val nextAuto = !current.eqAiAutoEnabled
                    coordinator.userPreferences.setEqAiAutoEnabled(nextAuto)
                    coordinator.equalizerEngine.setAiAutoMode(nextAuto)
                    if (nextAuto) {
                        coordinator.tuneEqualizerForCurrentOrMood(announce = false)
                    }
                    updateNotificationNow()
                }
            }

            ACTION_LISTEN_ABRIL -> {
                handleDirectListenFromNotification()
            }

            ACTION_STOP_SERVICE -> {
                serviceScope.launch {
                    coordinator.userPreferences.setNotificationPanelEnabled(false)
                    coordinator.userPreferences.setBackgroundWakeAbrilEnabled(false)
                    stopSelfSafely()
                }
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun refreshPlaybackAndNotificationAfterTransport() {
        updateNotificationNow()
        serviceScope.launch {
            delay(280L)
            coordinator.playbackController.refreshActiveSession()
            updateNotificationNow()
        }
    }

    private fun handleDirectListenFromNotification() {
        if (!hasRecordAudioPermission() || !coordinator.voiceEngine.isSpeechRecognitionAvailable) {
            launchActivityVoiceFallback()
            return
        }

        val micFgPromoted = promoteOrUpdateForeground(bgWakeRequested = true, forceForegroundCall = true)
        if (!micFgPromoted && !coordinator.isAppInForeground.value) {
            // Android 14+ blocks promoting a background FGS to microphone type if it wasn't active from foreground;
            // open MainActivity straight into voice listening so the user's command still works reliably.
            launchActivityVoiceFallback()
            return
        }

        consecutiveFatalStandbyErrors = 0
        standbyPausedDueToErrors = false
        restartStandbyJob?.cancel()
        coordinator.voiceEngine.cancelListening()
        coordinator.voiceEngine.startListening(
            languageTag = cachedSettings.voiceLanguageTag,
            onError = {
                if (cachedSettings.backgroundWakeAbrilEnabled) {
                    scheduleStandbyCycle(750L)
                }
            }
        ) { transcript ->
            val parsedWake = AbrilWakeParser.extractWakeCommand(transcript)
            val command = if (parsedWake.wakeDetected && parsedWake.commandText.isNotBlank()) {
                parsedWake.commandText
            } else {
                transcript
            }
            serviceScope.launch {
                coordinator.processPrompt(
                    userText = command,
                    fromVoice = true,
                    allowContinuousLoop = false
                ) {
                    if (cachedSettings.backgroundWakeAbrilEnabled) {
                        scheduleStandbyCycle(600L)
                    }
                }
                updateNotificationNow()
            }
        }
    }

    private fun launchActivityVoiceFallback() {
        val openVoiceIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_VOICE, true)
        }
        runCatching { startActivity(openVoiceIntent) }
    }

    private fun syncStandbyLoop(enabled: Boolean) {
        val shouldRun = enabled && hasRecordAudioPermission() && !standbyPausedDueToErrors
        if (shouldRun && !standbyLoopActive) {
            standbyLoopActive = true
            scheduleStandbyCycle(300L)
        } else if (!shouldRun && standbyLoopActive) {
            standbyLoopActive = false
            restartStandbyJob?.cancel()
            if (!coordinator.voiceEngine.isForegroundSession.value) {
                coordinator.voiceEngine.cancelListening()
            }
        }
    }

    private fun scheduleStandbyCycle(delayMs: Long) {
        restartStandbyJob?.cancel()
        if (!standbyLoopActive || !hasRecordAudioPermission() || standbyPausedDueToErrors) return
        if (coordinator.voiceEngine.isForegroundSession.value) return

        restartStandbyJob = serviceScope.launch {
            delay(delayMs)
            if (!standbyLoopActive ||
                !cachedSettings.backgroundWakeAbrilEnabled ||
                standbyPausedDueToErrors ||
                coordinator.voiceEngine.isForegroundSession.value
            ) {
                return@launch
            }
            updateWakeLock(true)
            coordinator.voiceEngine.startWakeStandby(
                languageTag = cachedSettings.voiceLanguageTag,
                onTranscript = { transcript ->
                    consecutiveFatalStandbyErrors = 0
                    val wake = AbrilWakeParser.extractWakeCommand(transcript)
                    if (!wake.wakeDetected) {
                        scheduleStandbyCycle(350L)
                    } else if (wake.wakeOnly) {
                        coordinator.voiceEngine.speak(
                            text = "¡Dime, te escucho!",
                            enabled = cachedSettings.voiceTtsEnabled
                        ) {
                            serviceScope.launch {
                                delay(220L)
                                coordinator.voiceEngine.startListening(
                                    languageTag = cachedSettings.voiceLanguageTag,
                                    onError = {
                                        scheduleStandbyCycle(750L)
                                    }
                                ) { followUpCommand ->
                                    serviceScope.launch {
                                        coordinator.processPrompt(
                                            userText = followUpCommand,
                                            fromVoice = true,
                                            allowContinuousLoop = false
                                        ) {
                                            scheduleStandbyCycle(650L)
                                        }
                                        updateNotificationNow()
                                    }
                                }
                            }
                        }
                    } else {
                        serviceScope.launch {
                            coordinator.processPrompt(
                                userText = wake.commandText,
                                fromVoice = true,
                                allowContinuousLoop = false
                            ) {
                                scheduleStandbyCycle(650L)
                            }
                            updateNotificationNow()
                        }
                    }
                },
                onCycleEndNoSpeech = {
                    consecutiveFatalStandbyErrors = 0
                    scheduleStandbyCycle(700L)
                },
                onStandbyError = { errorCode ->
                    if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        standbyPausedDueToErrors = true
                        standbyLoopActive = false
                        updateNotificationNow()
                        return@startWakeStandby
                    }
                    consecutiveFatalStandbyErrors += 1
                    if (consecutiveFatalStandbyErrors >= MAX_FATAL_STANDBY_ERRORS) {
                        standbyPausedDueToErrors = true
                        standbyLoopActive = false
                        coordinator.lastActionReport.value = ActionReport(
                            status = ActionStatus.NOT_SUPPORTED,
                            message = "La escucha en segundo plano se pausó porque el servicio de voz del sistema devolvió errores repetidos. Usa el botón de micrófono o \"Abril\"."
                        )
                        updateNotificationNow()
                    } else {
                        val backoffMs = (1_500L * consecutiveFatalStandbyErrors).coerceAtMost(8_000L)
                        scheduleStandbyCycle(backoffMs)
                    }
                }
            )
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun updateWakeLock(shouldHold: Boolean) {
        if (shouldHold) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "FamousDJ:AbrilWakeLock"
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) {
                runCatching {
                    wakeLock?.acquire(2 * 60 * 60 * 1000L) // Renewable 2h partial wakelock
                }
            }
        } else {
            if (wakeLock?.isHeld == true) {
                runCatching { wakeLock?.release() }
            }
            wakeLock = null
        }
    }

    private fun promoteOrUpdateForeground(
        bgWakeRequested: Boolean,
        forceForegroundCall: Boolean = false
    ): Boolean {
        val notification = buildControlNotification()
        var fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        val wantsMicType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && bgWakeRequested && hasRecordAudioPermission()
        if (wantsMicType) {
            fgType = fgType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }

        if (!forceForegroundCall && activeForegroundType == fgType) {
            updateNotificationNow(notification)
            return !wantsMicType || (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) ||
                (activeForegroundType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0
        }

        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            activeForegroundType = fgType
            true
        } catch (err: SecurityException) {
            Log.w(TAG, "Mic FGS denied; falling back to mediaPlayback foreground service", err)
            fallbackMediaPlaybackForeground(notification)
            false
        } catch (err: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                err is ForegroundServiceStartNotAllowedException
            ) {
                Log.w(TAG, "FGS start not allowed from background", err)
                coordinator.lastActionReport.value = ActionReport(
                    status = ActionStatus.PENDING_AUTHORIZATION,
                    message = "Android requiere abrir Famous DJ en pantalla para iniciar el micrófono de Abril."
                )
            } else {
                Log.e(TAG, "Failed startForeground", err)
            }
            false
        }
    }

    private fun fallbackMediaPlaybackForeground(notification: Notification) {
        val mediaType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, mediaType)
            activeForegroundType = mediaType
        }
    }

    private fun postBackgroundSearchNotification(pending: PendingBackgroundSearch) {
        val launchPendingIntent = PendingIntent.getActivity(
            this,
            BG_SEARCH_NOTIFICATION_ID,
            pending.intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, SEARCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_abril_small)
            .setContentTitle("Abrir búsqueda: ${pending.query}")
            .setContentText("Toca para buscar en ${pending.targetApp.displayName}")
            .setContentIntent(launchPendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        runCatching {
            notificationManager.notify(BG_SEARCH_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotificationNow(prebuilt: Notification? = null) {
        runCatching {
            notificationManager.notify(NOTIFICATION_ID, prebuilt ?: buildControlNotification())
        }
    }

    private fun buildControlNotification(): Notification {
        val pb = coordinator.playbackController.playbackState.value
        val eq = coordinator.equalizerEngine.state.value
        val settings = cachedSettings

        val title = when {
            pb.hasTrackInfo -> pb.title
            standbyPausedDueToErrors -> "Abril en espera • Toca \"Abril\" para hablar"
            settings.backgroundWakeAbrilEnabled -> "Abril lista • Di \"Abril...\""
            else -> "Abril DJ • Panel rápido"
        }

        val subtitle = buildString {
            if (pb.hasTrackInfo && pb.artist.isNotBlank()) {
                append(pb.artist)
                append(" • ")
            }
            append(
                when {
                    standbyPausedDueToErrors -> "Escucha pausada"
                    settings.backgroundWakeAbrilEnabled && hasRecordAudioPermission() -> "Escucha activa"
                    else -> settings.djActiveSessionMood
                }
            )
        }

        val eqLine = "EQ IA: ${eq.activeProfileName} (${if (eq.aiAutoMode) "Auto" else "Manual"})"
        val playPauseDrawable = if (pb.isPlaying) {
            R.drawable.ic_notif_pause
        } else {
            R.drawable.ic_notif_play
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevIntent = servicePendingIntent(101, ACTION_PREVIOUS)
        val playPauseIntent = servicePendingIntent(102, ACTION_PLAY_PAUSE)
        val nextIntent = servicePendingIntent(103, ACTION_NEXT)
        val listenAbrilIntent = servicePendingIntent(104, ACTION_LISTEN_ABRIL)
        val closeIntent = servicePendingIntent(105, ACTION_STOP_SERVICE)
        val toggleEqIntent = servicePendingIntent(106, ACTION_TOGGLE_AI_EQ)

        val customViews = runCatching {
            val compactView = RemoteViews(packageName, R.layout.notification_abril_panel).apply {
                setTextViewText(R.id.notif_track_title, title)
                setTextViewText(R.id.notif_track_subtitle, "$subtitle • ${eq.activeProfileName}")
                setImageViewResource(R.id.notif_btn_play_pause, playPauseDrawable)
                setOnClickPendingIntent(R.id.notif_btn_prev, prevIntent)
                setOnClickPendingIntent(R.id.notif_btn_play_pause, playPauseIntent)
                setOnClickPendingIntent(R.id.notif_btn_next, nextIntent)
                setOnClickPendingIntent(R.id.notif_btn_abril, listenAbrilIntent)
            }

            val expandedView = RemoteViews(packageName, R.layout.notification_abril_panel_expanded).apply {
                setTextViewText(R.id.notif_exp_title, title)
                setTextViewText(R.id.notif_exp_subtitle, subtitle)
                setTextViewText(R.id.notif_exp_eq_badge, eqLine)
                setImageViewResource(R.id.notif_exp_btn_play_pause, playPauseDrawable)
                setTextViewText(R.id.notif_exp_btn_eq_auto, if (eq.aiAutoMode) "EQ Auto" else "EQ Manual")
                setOnClickPendingIntent(R.id.notif_exp_btn_prev, prevIntent)
                setOnClickPendingIntent(R.id.notif_exp_btn_play_pause, playPauseIntent)
                setOnClickPendingIntent(R.id.notif_exp_btn_next, nextIntent)
                setOnClickPendingIntent(R.id.notif_exp_btn_eq_auto, toggleEqIntent)
                setOnClickPendingIntent(R.id.notif_exp_btn_abril, listenAbrilIntent)
                setOnClickPendingIntent(R.id.notif_btn_close, closeIntent)
            }
            compactView to expandedView
        }.getOrNull()

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_abril_small)
            .setContentTitle(title)
            .setContentText("$subtitle • ${eq.activeProfileName}")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (customViews != null) {
            builder
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(customViews.first)
                .setCustomBigContentView(customViews.second)
        } else {
            val playPauseLabel = if (pb.isPlaying) "Pausa" else "Play"
            val playPauseIcon = if (pb.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            builder
                .setStyle(NotificationCompat.BigTextStyle().bigText("$subtitle\n$eqLine"))
                .addAction(playPauseIcon, playPauseLabel, playPauseIntent)
                .addAction(android.R.drawable.ic_media_next, "Siguiente", nextIntent)
                .addAction(android.R.drawable.ic_btn_speak_now, "Abril", listenAbrilIntent)
        }

        return builder.build()
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, AbrilDjService::class.java).apply {
            this.action = action
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Panel de control Abril DJ",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controles multimedia rápidos, ecualizador IA y escucha por voz de Abril."
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)

            val searchChannel = NotificationChannel(
                SEARCH_CHANNEL_ID,
                "Búsquedas rápidas en segundo plano",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Acceso de un toque para abrir búsquedas musicales cuando Abril se activa sobre otras apps."
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(searchChannel)
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun stopSelfSafely() {
        standbyLoopActive = false
        restartStandbyJob?.cancel()
        coordinator.voiceEngine.cancelListening()
        updateWakeLock(false)
        coordinator.setServiceRunning(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        standbyLoopActive = false
        restartStandbyJob?.cancel()
        updateWakeLock(false)
        coordinator.setServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_OR_UPDATE = "com.example.action.START_OR_UPDATE"
        const val ACTION_PLAY_PAUSE = "com.example.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.action.NEXT"
        const val ACTION_PREVIOUS = "com.example.action.PREVIOUS"
        const val ACTION_LISTEN_ABRIL = "com.example.action.LISTEN_ABRIL"
        const val ACTION_TOGGLE_AI_EQ = "com.example.action.TOGGLE_AI_EQ"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"

        fun syncWithPreferences(
            context: Context,
            notificationPanelEnabled: Boolean,
            backgroundWakeAbrilEnabled: Boolean
        ) {
            val appCtx = context.applicationContext
            if (!notificationPanelEnabled && !backgroundWakeAbrilEnabled) {
                appCtx.stopService(Intent(appCtx, AbrilDjService::class.java))
                return
            }
            val intent = Intent(appCtx, AbrilDjService::class.java).apply {
                action = ACTION_START_OR_UPDATE
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start AbrilDjService: ${err.localizedMessage}")
            }
        }
    }
}
