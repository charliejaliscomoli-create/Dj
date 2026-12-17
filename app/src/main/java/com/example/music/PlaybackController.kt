package com.example.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class PlaybackController(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mediaSessionManager =
        context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager

    private val listenerComponent =
        ComponentName(context, FamousNotificationListenerService::class.java)

    private val _playbackState = MutableStateFlow(CurrentPlaybackState())
    val playbackState: StateFlow<CurrentPlaybackState> = _playbackState.asStateFlow()

    private val _volumePercent = MutableStateFlow(readCurrentVolumePercent())
    val volumePercent: StateFlow<Int> = _volumePercent.asStateFlow()

    private var activeController: MediaController? = null
    private var sessionsListenerRegistered = false
    private var preferredPlayerPackage: String = ""

    fun setPreferredPlayerPackage(packageName: String) {
        preferredPlayerPackage = packageName
    }

    fun hasAnyActiveAudioOrSession(): Boolean {
        return activeController != null || audioManager.isMusicActive
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            refreshActiveSession()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            refreshActiveSession()
        }
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateFromControllers(controllers.orEmpty())
        }

    fun hasNotificationListenerPermission(): Boolean {
        return NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
    }

    fun openNotificationListenerSettings(): ActionReport {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ActionReport(
                status = ActionStatus.PENDING_AUTHORIZATION,
                message = "Se abrió Ajustes para autorizar el acceso a sesiones multimedia."
            )
        }.getOrElse {
            ActionReport(
                status = ActionStatus.NOT_SUPPORTED,
                message = "No se pudo abrir la pantalla de ajustes de notificaciones."
            )
        }
    }

    fun refreshActiveSession() {
        _volumePercent.value = readCurrentVolumePercent()
        val hasPermission = hasNotificationListenerPermission()
        val sessionMgr = mediaSessionManager
        if (!hasPermission || sessionMgr == null) {
            activeController?.unregisterCallback(controllerCallback)
            activeController = null
            _playbackState.value = CurrentPlaybackState(
                hasSessionAccess = false,
                statusNote = "Acceso a sesiones multimedia pendiente de autorización"
            )
            return
        }

        runCatching {
            if (!sessionsListenerRegistered) {
                sessionMgr.addOnActiveSessionsChangedListener(
                    activeSessionsListener,
                    listenerComponent
                )
                sessionsListenerRegistered = true
            }
            val controllers = sessionMgr.getActiveSessions(listenerComponent)
            updateFromControllers(controllers)
        }.onFailure { err ->
            _playbackState.value = CurrentPlaybackState(
                hasSessionAccess = false,
                statusNote = err.localizedMessage ?: "No se pudo leer la sesión multimedia activa"
            )
        }
    }

    private fun updateFromControllers(controllers: List<MediaController>) {
        val preferred = controllers.firstOrNull { controller ->
            controller.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull { controller ->
            controller.playbackState?.state == PlaybackState.STATE_BUFFERING
        } ?: controllers.firstOrNull { controller ->
            preferredPlayerPackage.isNotBlank() && controller.packageName == preferredPlayerPackage
        } ?: controllers.firstOrNull { controller ->
            controller.playbackState?.state == PlaybackState.STATE_PAUSED
        } ?: controllers.firstOrNull()

        if (activeController?.sessionToken != preferred?.sessionToken) {
            activeController?.unregisterCallback(controllerCallback)
            activeController = preferred
            preferred?.registerCallback(controllerCallback)
        }

        if (preferred == null) {
            _playbackState.value = CurrentPlaybackState(
                hasSessionAccess = true,
                statusNote = "Sin reproducción activa en otros reproductores"
            )
            return
        }

        val metadata = preferred.metadata
        val state = preferred.playbackState
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val position = state?.position ?: 0L
        val speed = state?.playbackSpeed ?: 1f
        val lastUpdate = state?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime()
        val artBitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val appName = resolveAppLabel(preferred.packageName)

        _playbackState.value = CurrentPlaybackState(
            title = title,
            artist = artist,
            album = album,
            packageName = preferred.packageName,
            appName = appName,
            isPlaying = isPlaying,
            positionMs = position.coerceAtLeast(0L),
            durationMs = duration.coerceAtLeast(0L),
            playbackSpeed = speed,
            lastPositionUpdateMs = lastUpdate,
            albumArt = artBitmap,
            hasSessionAccess = true,
            statusNote = if (title.isNotBlank()) {
                if (isPlaying) "Reproduciendo en $appName" else "En pausa en $appName"
            } else {
                "Sesión detectada en $appName (sin metadatos)"
            }
        )
    }

    fun togglePlayPause(): ActionReport {
        refreshActiveSession()
        val controller = activeController
        if (controller != null) {
            val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (isPlaying) {
                controller.transportControls.pause()
                return ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Pausa enviada a ${_playbackState.value.appName}.",
                    targetAppName = _playbackState.value.appName
                )
            } else {
                controller.transportControls.play()
                return ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Reproducción reanudada en ${_playbackState.value.appName}.",
                    targetAppName = _playbackState.value.appName
                )
            }
        }
        return sendMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Reproducir / Pausar")
    }

    fun play(): ActionReport {
        refreshActiveSession()
        val controller = activeController
        if (controller != null) {
            controller.transportControls.play()
            return ActionReport(
                status = ActionStatus.EXECUTED,
                message = "Comando Reproducir ejecutado en ${_playbackState.value.appName}.",
                targetAppName = _playbackState.value.appName
            )
        }
        return sendMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PLAY, "Continuar reproducción")
    }

    fun pause(): ActionReport {
        refreshActiveSession()
        val controller = activeController
        if (controller != null) {
            controller.transportControls.pause()
            return ActionReport(
                status = ActionStatus.EXECUTED,
                message = "Pausa ejecutada en ${_playbackState.value.appName}.",
                targetAppName = _playbackState.value.appName
            )
        }
        return sendMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PAUSE, "Pausa")
    }

    fun skipToNext(): ActionReport {
        refreshActiveSession()
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToNext()
            return ActionReport(
                status = ActionStatus.EXECUTED,
                message = "Siguiente canción solicitada en ${_playbackState.value.appName}.",
                targetAppName = _playbackState.value.appName
            )
        }
        return sendMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_NEXT, "Siguiente canción")
    }

    fun skipToPrevious(): ActionReport {
        refreshActiveSession()
        val controller = activeController
        if (controller != null) {
            controller.transportControls.skipToPrevious()
            return ActionReport(
                status = ActionStatus.EXECUTED,
                message = "Canción anterior solicitada en ${_playbackState.value.appName}.",
                targetAppName = _playbackState.value.appName
            )
        }
        return sendMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Canción anterior")
    }

    fun tryPlayFromSearchOnActiveSession(
        targetPackageName: String?,
        query: String,
        artistHint: String = "",
        titleHint: String = "",
        playlistHint: String = ""
    ): ActionReport? {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty() || !hasNotificationListenerPermission()) return null
        refreshActiveSession()
        val controller = activeController ?: return null
        if (!targetPackageName.isNullOrBlank() && controller.packageName != targetPackageName) {
            return null
        }

        val extras = Bundle().apply {
            if (artistHint.isNotBlank()) putString(MediaStore.EXTRA_MEDIA_ARTIST, artistHint)
            if (titleHint.isNotBlank()) putString(MediaStore.EXTRA_MEDIA_TITLE, titleHint)
            if (playlistHint.isNotBlank()) putString(MediaStore.EXTRA_MEDIA_PLAYLIST, playlistHint)
            val focus = when {
                titleHint.isNotBlank() -> MediaStore.Audio.Media.ENTRY_CONTENT_TYPE
                artistHint.isNotBlank() -> MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE
                playlistHint.isNotBlank() -> MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE
                else -> MediaStore.Audio.Media.ENTRY_CONTENT_TYPE
            }
            putString(MediaStore.EXTRA_MEDIA_FOCUS, focus)
        }
        return runCatching {
            controller.transportControls.playFromSearch(cleanQuery, extras)
            val appLabel = resolveAppLabel(controller.packageName)
            ActionReport(
                status = ActionStatus.SENT_TO_APP,
                message = "Búsqueda \"$cleanQuery\" enviada directo a la sesión activa de $appLabel.",
                targetAppName = appLabel,
                queryUsed = cleanQuery
            )
        }.getOrNull()
    }

    fun volumeUp(steps: Int = 2): ActionReport {
        repeat(steps.coerceIn(1, 5)) {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_SHOW_UI
            )
        }
        val pct = readCurrentVolumePercent()
        _volumePercent.value = pct
        return ActionReport(
            status = ActionStatus.EXECUTED,
            message = "Volumen multimedia subido al $pct%.",
            targetAppName = "Sistema Android"
        )
    }

    fun volumeDown(steps: Int = 2): ActionReport {
        repeat(steps.coerceIn(1, 5)) {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
        }
        val pct = readCurrentVolumePercent()
        _volumePercent.value = pct
        return ActionReport(
            status = ActionStatus.EXECUTED,
            message = "Volumen multimedia bajado al $pct%.",
            targetAppName = "Sistema Android"
        )
    }

    fun setVolumePercent(percent: Int): ActionReport {
        val clamped = percent.coerceIn(0, 100)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
        val actualPct = readCurrentVolumePercent()
        _volumePercent.value = actualPct
        return ActionReport(
            status = ActionStatus.EXECUTED,
            message = if (actualPct == 0) "Volumen silenciado (0%)." else "Volumen ajustado al $actualPct%.",
            targetAppName = "Sistema Android"
        )
    }

    fun readCurrentVolumePercent(): Int {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((current * 100f) / max).toInt().coerceIn(0, 100)
    }

    private fun sendMediaKeyFallback(keyCode: Int, label: String): ActionReport {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
        val suffix = if (!hasNotificationListenerPermission()) {
            " (autoriza acceso multimedia para leer metadatos en vivo)"
        } else {
            ""
        }
        return ActionReport(
            status = ActionStatus.SENT_TO_APP,
            message = "Comando \"$label\" enviado al reproductor activo$suffix.",
            targetAppName = "Sesión multimedia"
        )
    }

    private fun resolveAppLabel(packageName: String): String {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    fun release() {
        activeController?.unregisterCallback(controllerCallback)
        activeController = null
        if (sessionsListenerRegistered) {
            runCatching {
                mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
            }
            sessionsListenerRegistered = false
        }
    }
}
