package com.example.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.ai.DjAssistantOutcome
import com.example.ai.DjCandidateOption
import com.example.ai.DjConversationContext
import com.example.ai.DjIntentType
import com.example.ai.DjParsedResponse
import com.example.ai.GeminiAssistant
import com.example.ai.LocalCommandMatch
import com.example.ai.LocalCommandParser
import com.example.audio.AiEqualizerEngine
import com.example.data.MusicMemorySnapshot
import com.example.data.UserPreferences
import com.example.data.UserSettingsState
import com.example.music.ActionReport
import com.example.music.ActionStatus
import com.example.music.InstalledMusicApp
import com.example.music.MusicAppManager
import com.example.music.MusicPlatform
import com.example.music.MusicSearchEngine
import com.example.music.PlaybackController
import com.example.music.PlaylistManager
import com.example.ui.DjChatMessage
import com.example.voice.VoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "AbrilCoordinator"

data class CoordinatorMemoryEvent(
    val userPrompt: String,
    val djReply: String,
    val resolvedQuery: String,
    val targetAppName: String,
    val actionStatusLabel: String,
    val genreTag: String,
    val detectedFavoriteArtist: String,
    val detectedFavoriteGenre: String,
    val decadeOrEra: String
)

data class PendingBackgroundSearch(
    val query: String,
    val targetApp: InstalledMusicApp,
    val intent: Intent
)

class AbrilEngineCoordinator private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val promptMutex = Mutex()

    val userPreferences = UserPreferences(appContext)
    val musicAppManager = MusicAppManager(appContext)
    val musicSearchEngine = MusicSearchEngine(musicAppManager)
    val playbackController = PlaybackController(appContext)
    val playlistManager = PlaylistManager()
    val equalizerEngine = AiEqualizerEngine()
    val geminiAssistant = GeminiAssistant()
    val voiceEngine = VoiceEngine(appContext)

    val settingsFlow: StateFlow<UserSettingsState> = userPreferences.settingsFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettingsState()
    )

    val installedApps = MutableStateFlow<List<InstalledMusicApp>>(emptyList())
    val lastActionReport = MutableStateFlow<ActionReport?>(null)
    val chatMessages = MutableStateFlow(
        listOf(
            DjChatMessage(
                isUser = false,
                text = "Hola, soy Abril. Pídeme un artista, una rola por su letra, una época o ajusta el ecualizador inteligente."
            )
        )
    )
    val activeCandidates = MutableStateFlow<List<DjCandidateOption>>(emptyList())
    val lastDjReason = MutableStateFlow("")
    val isAiBusy = MutableStateFlow(false)
    val aiErrorMessage = MutableStateFlow<String?>(null)

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val _abrilServiceRunning = MutableStateFlow(false)
    val abrilServiceRunning: StateFlow<Boolean> = _abrilServiceRunning.asStateFlow()

    private val _memoryEvents = MutableSharedFlow<CoordinatorMemoryEvent>(extraBufferCapacity = 16)
    val memoryEvents: SharedFlow<CoordinatorMemoryEvent> = _memoryEvents.asSharedFlow()

    private val _profileCloudSyncRequested = MutableSharedFlow<UserSettingsState>(extraBufferCapacity = 8)
    val profileCloudSyncRequested: SharedFlow<UserSettingsState> = _profileCloudSyncRequested.asSharedFlow()

    private val _backgroundSearchPrompts = MutableSharedFlow<PendingBackgroundSearch>(extraBufferCapacity = 4)
    val backgroundSearchPrompts: SharedFlow<PendingBackgroundSearch> = _backgroundSearchPrompts.asSharedFlow()

    private var cachedMemorySnapshot = MusicMemorySnapshot()
    private var autoEqJob: Job? = null

    init {
        refreshAppsAndSession()
        observeSettings()
        observeTrackChangesForAiEq()
    }

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
    }

    fun updateMemorySnapshot(snapshot: MusicMemorySnapshot) {
        cachedMemorySnapshot = snapshot
    }

    fun setServiceRunning(running: Boolean) {
        _abrilServiceRunning.value = running
    }

    fun refreshAppsAndSession() {
        installedApps.value = musicAppManager.detectCompatibleApps()
        playbackController.refreshActiveSession()
    }

    private fun observeSettings() {
        scope.launch {
            userPreferences.settingsFlow.collect { settings ->
                voiceEngine.setSpeechRate(settings.voiceSpeechRate)
                equalizerEngine.setEnabled(settings.eqEnabled)
                equalizerEngine.setAiAutoMode(settings.eqAiAutoEnabled)
                playbackController.setPreferredPlayerPackage(settings.defaultPlayerPackage)
            }
        }
    }

    private fun observeTrackChangesForAiEq() {
        scope.launch {
            playbackController.playbackState.collect { pb ->
                val settings = settingsFlow.value
                if (!settings.eqEnabled || !settings.eqAiAutoEnabled) return@collect
                if (!pb.hasTrackInfo) return@collect

                val trackKey = "${pb.title.trim().lowercase()}|${pb.artist.trim().lowercase()}"
                if (trackKey.isBlank() || trackKey == equalizerEngine.state.value.lastTunedTrackKey) {
                    return@collect
                }

                autoEqJob?.cancel()
                autoEqJob = scope.launch {
                    delay(650L)
                    tuneEqualizerWithAi(
                        title = pb.title,
                        artist = pb.artist,
                        album = pb.album,
                        sessionMood = settings.djActiveSessionMood,
                        energyLevel = settings.djEnergyLevel,
                        trackKey = trackKey
                    )
                }
            }
        }
    }

    suspend fun tuneEqualizerForCurrentOrMood(
        explicitHint: String = "",
        announce: Boolean = false
    ): ActionReport {
        val pb = playbackController.playbackState.value
        val settings = settingsFlow.value
        val title = pb.title.ifBlank { explicitHint }
        val artist = pb.artist
        val album = pb.album
        val mood = explicitHint.ifBlank { settings.djActiveSessionMood }
        val key = if (pb.hasTrackInfo) {
            "${pb.title.trim().lowercase()}|${pb.artist.trim().lowercase()}"
        } else {
            "manual|${mood.lowercase()}"
        }

        val result = tuneEqualizerWithAi(
            title = title,
            artist = artist,
            album = album,
            sessionMood = mood,
            energyLevel = settings.djEnergyLevel,
            trackKey = key
        )
        return result.fold(
            onSuccess = { msg ->
                val report = ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = msg,
                    targetAppName = "Ecualizador IA"
                )
                lastActionReport.value = report
                if (announce && settings.voiceTtsEnabled) {
                    voiceEngine.speak(msg, enabled = true)
                }
                report
            },
            onFailure = {
                val preset = equalizerEngine.applyPresetHint(explicitHint.ifBlank { settings.djActiveSessionMood })
                val report = ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Perfil de ecualizador \"${preset.name}\" aplicado.",
                    targetAppName = "Ecualizador"
                )
                lastActionReport.value = report
                report
            }
        )
    }

    private suspend fun tuneEqualizerWithAi(
        title: String,
        artist: String,
        album: String,
        sessionMood: String,
        energyLevel: String,
        trackKey: String
    ): Result<String> {
        equalizerEngine.setAnalyzing(true)
        val result = geminiAssistant.generateEqualizerProfile(
            title = title,
            artist = artist,
            album = album,
            sessionMood = sessionMood,
            energyLevel = energyLevel
        )
        equalizerEngine.setAnalyzing(false)
        return result.map { aiProfile ->
            equalizerEngine.applyAiProfile(aiProfile, trackKey)
            "Ecualizador IA calibrado: ${aiProfile.profileName} (${aiProfile.detectedGenre})."
        }.onFailure { err ->
            Log.w(TAG, "AI EQ calibration skipped/failed: ${err.localizedMessage}")
        }
    }

    fun appendMessage(message: DjChatMessage) {
        chatMessages.value = (chatMessages.value + message).takeLast(40)
    }

    suspend fun processPrompt(
        userText: String,
        fromVoice: Boolean,
        allowContinuousLoop: Boolean,
        memorySnapshot: MusicMemorySnapshot = cachedMemorySnapshot,
        onSpeakFinished: ((shouldContinueConversation: Boolean) -> Unit)? = null
    ) {
        val cleanInput = userText.trim()
        if (cleanInput.isEmpty()) {
            voiceEngine.finishForegroundTurn()
            onSpeakFinished?.invoke(false)
            return
        }

        promptMutex.withLock {
            isAiBusy.value = true
            aiErrorMessage.value = null
            voiceEngine.setProcessing()

            appendMessage(DjChatMessage(isUser = true, text = cleanInput))

            val settings = runCatching { userPreferences.settingsFlow.first() }.getOrDefault(settingsFlow.value)
            val apps = installedApps.value.ifEmpty {
                musicAppManager.detectCompatibleApps().also { installedApps.value = it }
            }
            val selectedApp = apps.firstOrNull { it.packageName == settings.defaultPlayerPackage }
                ?: apps.firstOrNull { it.isInstalled }
                ?: apps.firstOrNull()

            // 1. Instant local fast-path for deterministic transport/volume/switch/EQ/now-playing commands
            val fastPath = LocalCommandParser.parseFastPath(cleanInput, apps)
            if (fastPath != null) {
                executeParsedCommand(
                    parsed = fastPath.parsed,
                    localMatch = fastPath,
                    userText = cleanInput,
                    fromVoice = fromVoice,
                    allowContinuousLoop = allowContinuousLoop,
                    settings = settings,
                    apps = apps,
                    selectedApp = selectedApp,
                    recordSyntheticHistory = true,
                    onSpeakFinished = onSpeakFinished
                )
                return@withLock
            }

            // 2. Conversational Gemini AI interpretation
            val context = DjConversationContext(
                selectedAppName = selectedApp?.displayName ?: "YouTube Music",
                availableAppsSummary = apps.joinToString("; ") {
                    "${it.displayName} (${if (it.isInstalled) "instalada" else "no instalada"})"
                },
                currentTrackSummary = playbackController.playbackState.value.summaryForAi(),
                activeSessionMood = settings.djActiveSessionMood,
                favoriteArtists = memorySnapshot.artists.map { it.name },
                favoriteGenres = memorySnapshot.genres.map { it.name },
                recentRequests = memorySnapshot.history.take(10).map { it.resolvedQuery.ifBlank { it.userPrompt } },
                avoidRepeats = settings.djAvoidRepeats,
                explainRecommendations = settings.djExplainRecommendations,
                djEnergyLevel = settings.djEnergyLevel
            )

            when (val outcome = geminiAssistant.interpretUserMessage(cleanInput, context)) {
                is DjAssistantOutcome.Error -> {
                    // Fallback to local parser if Gemini fails due to network/timeout/quota so commands still execute
                    val fallback = LocalCommandParser.parseFallback(cleanInput, apps)
                    if (fallback != null) {
                        Log.w(TAG, "Gemini failed (${outcome.message}); executing via LocalCommandParser fallback")
                        executeParsedCommand(
                            parsed = fallback.parsed,
                            localMatch = fallback,
                            userText = cleanInput,
                            fromVoice = fromVoice,
                            allowContinuousLoop = allowContinuousLoop,
                            settings = settings,
                            apps = apps,
                            selectedApp = selectedApp,
                            recordSyntheticHistory = true,
                            onSpeakFinished = onSpeakFinished
                        )
                    } else {
                        isAiBusy.value = false
                        aiErrorMessage.value = outcome.message
                        voiceEngine.finishForegroundTurn()
                        appendMessage(
                            DjChatMessage(
                                isUser = false,
                                text = outcome.message,
                                isError = true
                            )
                        )
                        onSpeakFinished?.invoke(false)
                    }
                }

                is DjAssistantOutcome.Success -> {
                    executeParsedCommand(
                        parsed = outcome.parsed,
                        localMatch = null,
                        userText = cleanInput,
                        fromVoice = fromVoice,
                        allowContinuousLoop = allowContinuousLoop,
                        settings = settings,
                        apps = apps,
                        selectedApp = selectedApp,
                        recordSyntheticHistory = false,
                        onSpeakFinished = onSpeakFinished
                    )
                }
            }
        }
    }

    private suspend fun executeParsedCommand(
        parsed: DjParsedResponse,
        localMatch: LocalCommandMatch?,
        userText: String,
        fromVoice: Boolean,
        allowContinuousLoop: Boolean,
        settings: UserSettingsState,
        apps: List<InstalledMusicApp>,
        selectedApp: InstalledMusicApp?,
        recordSyntheticHistory: Boolean,
        onSpeakFinished: ((shouldContinueConversation: Boolean) -> Unit)?
    ) {
        isAiBusy.value = false
        lastDjReason.value = parsed.djReason

        var targetApp = selectedApp
        val matchedPlatformApp = resolveTargetPlatformApp(parsed, localMatch, userText, apps)
        if (matchedPlatformApp != null) {
            targetApp = matchedPlatformApp
            if (matchedPlatformApp.isInstalled || matchedPlatformApp.platform == MusicPlatform.YOUTUBE_MUSIC) {
                userPreferences.setDefaultPlayerPackage(matchedPlatformApp.packageName)
                playbackController.setPreferredPlayerPackage(matchedPlatformApp.packageName)
                _profileCloudSyncRequested.tryEmit(
                    userPreferences.settingsFlow.first()
                )
            }
        }

        var actionReport: ActionReport? = null
        var resolvedQuery = parsed.searchQuery
        var overrideSpokenReply: String? = null

        when (parsed.intentType) {
            DjIntentType.SWITCH_PLAYER -> {
                actionReport = if (targetApp != null) {
                    if (parsed.searchQuery.isNotBlank()) {
                        executeSearchAwareOfForeground(
                            musicSearchEngine.buildSearchRequest(parsed, userText),
                            targetApp
                        ).also { (report, bgReply) ->
                            if (bgReply != null) overrideSpokenReply = bgReply
                        }.first
                    } else if (targetApp.isInstalled) {
                        if (_isAppInForeground.value || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                            musicAppManager.openApp(targetApp)
                        } else {
                            ActionReport(
                                status = ActionStatus.EXECUTED,
                                message = "${targetApp.displayName} quedó seleccionado como reproductor activo.",
                                targetAppName = targetApp.displayName
                            )
                        }
                    } else {
                        ActionReport(
                            status = ActionStatus.NOT_SUPPORTED,
                            message = "${targetApp.displayName} no está instalado en este teléfono; se mantiene ${selectedApp?.displayName ?: "tu reproductor actual"}.",
                            targetAppName = targetApp.displayName
                        ).also {
                            overrideSpokenReply = it.message
                        }
                    }
                } else {
                    ActionReport(
                        status = ActionStatus.NOT_SUPPORTED,
                        message = "No se encontró el reproductor solicitado."
                    )
                }
            }

            DjIntentType.PLAYBACK_CONTROL, DjIntentType.VOLUME_CONTROL -> {
                actionReport = executePlaybackAction(
                    action = parsed.playbackAction,
                    targetPercent = localMatch?.volumeTargetPercent,
                    volumeDeltaSteps = localMatch?.volumeDeltaSteps,
                    selectedApp = targetApp
                )
            }

            DjIntentType.EQ_CONTROL -> {
                actionReport = handleVoiceEqIntent(parsed, userText)
            }

            DjIntentType.QUERY_CURRENT_TRACK -> {
                playbackController.refreshActiveSession()
                val pb = playbackController.playbackState.value
                actionReport = if (!pb.hasSessionAccess) {
                    ActionReport(
                        status = ActionStatus.PENDING_AUTHORIZATION,
                        message = "Necesito autorización de acceso a notificaciones multimedia para leer qué canción suena."
                    )
                } else if (pb.hasTrackInfo) {
                    ActionReport(
                        status = ActionStatus.EXECUTED,
                        message = "Suena \"${pb.title}\" de ${pb.artist.ifBlank { "artista desconocido" }} en ${pb.appName}.",
                        targetAppName = pb.appName
                    )
                } else {
                    ActionReport(
                        status = ActionStatus.NOT_SUPPORTED,
                        message = "No detecté ninguna canción activa en tus reproductores en este momento."
                    )
                }
            }

            DjIntentType.ASK_CLARIFICATION, DjIntentType.CONVERSATION -> {
                actionReport = null
            }

            DjIntentType.PLAY_SEARCH, DjIntentType.DJ_SESSION, DjIntentType.SIMILAR_TRACKS -> {
                if (parsed.needsDisambiguation && parsed.candidates.size > 1) {
                    actionReport = null
                } else if (targetApp != null) {
                    val req = musicSearchEngine.buildSearchRequest(parsed, userText)
                    resolvedQuery = req.query
                    if (req.query.isNotBlank()) {
                        val (report, bgReply) = executeSearchAwareOfForeground(req, targetApp)
                        actionReport = report
                        if (bgReply != null) {
                            overrideSpokenReply = bgReply
                        }
                        if (report.status != ActionStatus.NOT_SUPPORTED) {
                            userPreferences.setLastUsedPlayerPackage(targetApp.packageName)
                        }
                    }
                }
            }
        }

        if (parsed.mood.isNotBlank() && parsed.intentType == DjIntentType.DJ_SESSION) {
            userPreferences.setDjActiveSessionMood(parsed.mood)
            _profileCloudSyncRequested.tryEmit(userPreferences.settingsFlow.first())
        }

        if (settings.memoryEnabled) {
            _memoryEvents.tryEmit(
                CoordinatorMemoryEvent(
                    userPrompt = userText,
                    djReply = overrideSpokenReply ?: parsed.assistantReply,
                    resolvedQuery = resolvedQuery,
                    targetAppName = targetApp?.displayName ?: "Abril DJ",
                    actionStatusLabel = actionReport?.status?.labelEs ?: "Conversación",
                    genreTag = parsed.genre.ifBlank { parsed.mood },
                    detectedFavoriteArtist = parsed.detectedFavoriteArtist.trim(),
                    detectedFavoriteGenre = parsed.detectedFavoriteGenre.trim(),
                    decadeOrEra = parsed.decadeOrEra
                )
            )
        }

        activeCandidates.value = parsed.candidates
        if (actionReport != null) {
            lastActionReport.value = actionReport
        }

        val spokenText = overrideSpokenReply ?: when {
            parsed.intentType == DjIntentType.QUERY_CURRENT_TRACK && actionReport != null -> actionReport.message
            parsed.intentType == DjIntentType.VOLUME_CONTROL && actionReport != null -> actionReport.message
            else -> parsed.assistantReply
        }

        if (recordSyntheticHistory) {
            geminiAssistant.recordSyntheticTurn(userText, spokenText)
        }

        appendMessage(
            DjChatMessage(
                isUser = false,
                text = spokenText,
                djReason = parsed.djReason,
                candidates = parsed.candidates,
                actionReport = actionReport
            )
        )

        val wantsFollowUp = parsed.intentType == DjIntentType.ASK_CLARIFICATION ||
            parsed.needsDisambiguation

        val shouldContinue = fromVoice &&
            allowContinuousLoop &&
            (wantsFollowUp ||
                (settings.continuousConversationEnabled &&
                    (parsed.intentType == DjIntentType.CONVERSATION ||
                        parsed.intentType == DjIntentType.QUERY_CURRENT_TRACK ||
                        parsed.intentType == DjIntentType.VOLUME_CONTROL ||
                        parsed.intentType == DjIntentType.PLAYBACK_CONTROL ||
                        parsed.intentType == DjIntentType.EQ_CONTROL)))

        voiceEngine.speak(text = spokenText, enabled = settings.voiceTtsEnabled) {
            if (!shouldContinue) {
                voiceEngine.finishForegroundTurn()
            }
            onSpeakFinished?.invoke(shouldContinue)
        }
    }

    private fun resolveTargetPlatformApp(
        parsed: DjParsedResponse,
        localMatch: LocalCommandMatch?,
        userText: String,
        apps: List<InstalledMusicApp>
    ): InstalledMusicApp? {
        val explicitPlatform = when (parsed.targetPlatform) {
            "YOUTUBE_MUSIC" -> MusicPlatform.YOUTUBE_MUSIC
            "SPOTIFY" -> MusicPlatform.SPOTIFY
            "BEATCHORD" -> MusicPlatform.BEATCHORD
            else -> null
        }
        if (explicitPlatform != null) {
            return apps.firstOrNull { it.platform == explicitPlatform }
        }
        val hintName = localMatch?.matchedAppDisplayName.orEmpty()
        if (hintName.isNotBlank()) {
            return apps.firstOrNull { it.displayName.equals(hintName, ignoreCase = true) }
        }
        if (parsed.targetPlatform == "OTHER") {
            val normText = LocalCommandParser.normalize(userText)
            return apps.firstOrNull { app ->
                app.platform == MusicPlatform.OTHER &&
                    LocalCommandParser.normalize(app.displayName) in normText
            }
        }
        return null
    }

    private fun executeSearchAwareOfForeground(
        req: com.example.music.MusicSearchRequest,
        targetApp: InstalledMusicApp
    ): Pair<ActionReport, String?> {
        if (_isAppInForeground.value || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return musicSearchEngine.executeSearch(req, targetApp) to null
        }

        // Background execution (another app open or screen off):
        // 1. Try active MediaSession transportControls.playFromSearch (works without launching an Activity)
        playbackController.tryPlayFromSearchOnActiveSession(
            targetPackageName = if (targetApp.isInstalled) targetApp.packageName else null,
            query = req.query,
            artistHint = req.artistHint,
            titleHint = req.titleHint,
            playlistHint = req.playlistHint
        )?.let { sessionReport ->
            return sessionReport to null
        }

        // 2. OS Background Activity Launch restricts silent startActivity from a service on Android 10+.
        // Build the direct search intent and post a 1-tap heads-up notification action in AbrilDjService.
        val searchIntent = musicAppManager.buildBestSearchIntent(
            query = req.query,
            targetApp = targetApp,
            artistHint = req.artistHint,
            titleHint = req.titleHint,
            playlistHint = req.playlistHint
        )
        if (searchIntent != null) {
            _backgroundSearchPrompts.tryEmit(
                PendingBackgroundSearch(
                    query = req.query,
                    targetApp = targetApp,
                    intent = searchIntent
                )
            )
            val report = ActionReport(
                status = ActionStatus.PENDING_AUTHORIZATION,
                message = "Android bloquea abrir ${targetApp.displayName} desde segundo plano: toca la notificación \"Abrir búsqueda: ${req.query}\".",
                targetAppName = targetApp.displayName,
                queryUsed = req.query
            )
            val spoken = "Dejé lista la búsqueda de ${req.query} en tu notificación para abrir ${targetApp.displayName} con un toque."
            return report to spoken
        }

        return musicSearchEngine.executeSearch(req, targetApp) to null
    }

    private suspend fun handleVoiceEqIntent(
        parsed: DjParsedResponse,
        userText: String
    ): ActionReport {
        val hint = parsed.eqPresetHint.ifBlank { parsed.genre.ifBlank { userText } }
        val hintUpper = hint.trim().uppercase()
        val lower = userText.lowercase()
        return when {
            hintUpper == "OFF" || "apaga" in lower || "desactiva" in lower -> {
                userPreferences.setEqEnabled(false)
                equalizerEngine.setEnabled(false)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Ecualizador desactivado.",
                    targetAppName = "Ecualizador IA"
                )
            }
            hintUpper == "MORE_BASS" || ("sube" in lower && ("bajo" in lower || "grave" in lower)) ||
                ("más" in lower && ("bajo" in lower || "grave" in lower)) ||
                ("refuerza" in lower && ("bajo" in lower || "grave" in lower)) -> {
                userPreferences.setEqEnabled(true)
                equalizerEngine.adjustBass(increase = true)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Graves reforzados en el ecualizador (${equalizerEngine.state.value.bassBoostPercent}%).",
                    targetAppName = "Ecualizador IA"
                )
            }
            hintUpper == "LESS_BASS" || ("baja" in lower && ("bajo" in lower || "grave" in lower)) ||
                ("menos" in lower && ("bajo" in lower || "grave" in lower)) -> {
                userPreferences.setEqEnabled(true)
                equalizerEngine.adjustBass(increase = false)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Graves suavizados en el ecualizador.",
                    targetAppName = "Ecualizador IA"
                )
            }
            hintUpper == "MORE_TREBLE" || ("sube" in lower && ("agudo" in lower || "brillo" in lower)) -> {
                userPreferences.setEqEnabled(true)
                equalizerEngine.adjustTreble(increase = true)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Agudos y claridad vocal reforzados.",
                    targetAppName = "Ecualizador IA"
                )
            }
            hintUpper == "LESS_TREBLE" || ("baja" in lower && ("agudo" in lower || "brillo" in lower)) -> {
                userPreferences.setEqEnabled(true)
                equalizerEngine.adjustTreble(increase = false)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Agudos suavizados en el ecualizador.",
                    targetAppName = "Ecualizador IA"
                )
            }
            hintUpper == "ON" || (("enciende" in lower || "activa" in lower) && "auto" !in lower && "ia" !in lower) -> {
                userPreferences.setEqEnabled(true)
                equalizerEngine.setEnabled(true)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Ecualizador activado con perfil ${equalizerEngine.state.value.activeProfileName}.",
                    targetAppName = "Ecualizador IA"
                )
            }
            hintUpper == "AUTO_AI" || hintUpper == "AUTO" ||
                "automático" in lower || "automatico" in lower || "canción" in lower || "ia" in lower -> {
                userPreferences.setEqEnabled(true)
                userPreferences.setEqAiAutoEnabled(true)
                tuneEqualizerForCurrentOrMood(hint, announce = false)
            }
            else -> {
                val preset = equalizerEngine.applyPresetHint(hint)
                userPreferences.setEqEnabled(true)
                ActionReport(
                    status = ActionStatus.EXECUTED,
                    message = "Ecualizador ajustado al perfil \"${preset.name}\".",
                    targetAppName = "Ecualizador IA"
                )
            }
        }
    }

    fun executePlaybackAction(
        action: String,
        targetPercent: Int? = null,
        volumeDeltaSteps: Int? = null,
        selectedApp: InstalledMusicApp? = null
    ): ActionReport {
        if (targetPercent != null) {
            return playbackController.setVolumePercent(targetPercent)
        }
        return when (action.uppercase()) {
            "PLAY", "RESUME" -> {
                val report = playbackController.play()
                if (!playbackController.hasAnyActiveAudioOrSession() &&
                    selectedApp?.isInstalled == true &&
                    _isAppInForeground.value
                ) {
                    musicAppManager.openApp(selectedApp)
                    ActionReport(
                        status = ActionStatus.SENT_TO_APP,
                        message = "No había sesión activa; abriendo ${selectedApp.displayName} para reanudar música.",
                        targetAppName = selectedApp.displayName
                    )
                } else {
                    report
                }
            }
            "PAUSE" -> playbackController.pause()
            "NEXT" -> playbackController.skipToNext()
            "PREVIOUS" -> playbackController.skipToPrevious()
            "VOLUME_UP" -> playbackController.volumeUp(steps = volumeDeltaSteps ?: 2)
            "VOLUME_DOWN" -> playbackController.volumeDown(steps = kotlin.math.abs(volumeDeltaSteps ?: 2))
            "SET_VOLUME" -> playbackController.setVolumePercent(targetPercent ?: playbackController.readCurrentVolumePercent())
            "MUTE" -> playbackController.setVolumePercent(0)
            else -> playbackController.togglePlayPause()
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: AbrilEngineCoordinator? = null

        fun getInstance(context: Context): AbrilEngineCoordinator {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AbrilEngineCoordinator(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }
}
