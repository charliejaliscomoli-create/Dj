package com.example.ui

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.DjCandidateOption
import com.example.audio.EqPreset
import com.example.audio.EqualizerUiState
import com.example.data.FamousDatabase
import com.example.data.FavoriteArtistEntity
import com.example.data.FavoriteGenreEntity
import com.example.data.FavoriteTrackEntity
import com.example.data.FirestoreMusicRepository
import com.example.data.MusicMemory
import com.example.data.MusicMemorySnapshot
import com.example.data.PreferredPlaylistEntity
import com.example.data.RequestHistoryEntity
import com.example.data.UserSettingsState
import com.example.music.ActionReport
import com.example.music.ActionStatus
import com.example.music.CurrentPlaybackState
import com.example.music.DjSessionPreset
import com.example.music.InstalledMusicApp
import com.example.music.MusicSearchRequest
import com.example.service.AbrilDjService
import com.example.service.AbrilEngineCoordinator
import com.example.voice.AbrilWakeParser
import com.example.voice.VoiceListeningState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

private const val TAG = "FamousDjVM"

enum class DjAssistantStatus(val label: String) {
    READY("Abril lista"),
    LISTENING("Abril escuchando..."),
    THINKING("Pensando con Gemini..."),
    SPEAKING("Abril hablando..."),
    ERROR("Atención requerida")
}

data class DjChatMessage(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val djReason: String = "",
    val candidates: List<DjCandidateOption> = emptyList(),
    val actionReport: ActionReport? = null,
    val isError: Boolean = false
)

data class FamousDjUiState(
    val greeting: String = "Hola, soy Abril",
    val userEmail: String = "",
    val userDisplayName: String = "",
    val djStatus: DjAssistantStatus = DjAssistantStatus.READY,
    val voiceState: VoiceListeningState = VoiceListeningState.IDLE,
    val partialTranscript: String = "",
    val audioLevel: Float = 0f,
    val installedApps: List<InstalledMusicApp> = emptyList(),
    val selectedApp: InstalledMusicApp? = null,
    val playbackState: CurrentPlaybackState = CurrentPlaybackState(),
    val volumePercent: Int = 50,
    val lastActionReport: ActionReport? = null,
    val chatMessages: List<DjChatMessage> = emptyList(),
    val activeCandidates: List<DjCandidateOption> = emptyList(),
    val lastDjReason: String = "",
    val settings: UserSettingsState = UserSettingsState(),
    val eqState: EqualizerUiState = EqualizerUiState(),
    val isNotificationPanelActive: Boolean = false,
    val isAbrilBackgroundListening: Boolean = false,
    val memory: MusicMemorySnapshot = MusicMemorySnapshot(),
    val sessionPresets: List<DjSessionPreset> = emptyList(),
    val hasMicPermission: Boolean = false,
    val hasNotificationAccess: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val isAiBusy: Boolean = false,
    val aiErrorMessage: String? = null,
    val cloudSyncError: String? = null,
    val sleepTimerRemainingSec: Int? = null
)

class FamousDjViewModel(
    private val appContext: Context,
    private val firestoreRepository: FirestoreMusicRepository,
    private val currentUserId: String,
    private val userEmail: String = "",
    private val userDisplayName: String = ""
) : ViewModel() {

    private val coordinator = AbrilEngineCoordinator.getInstance(appContext)
    private val userPreferences = coordinator.userPreferences
    private val database = FamousDatabase.getInstance(appContext)
    private val localMemory = MusicMemory(database)
    private val musicAppManager = coordinator.musicAppManager
    private val musicSearchEngine = coordinator.musicSearchEngine
    private val playbackController = coordinator.playbackController
    private val playlistManager = coordinator.playlistManager
    private val geminiAssistant = coordinator.geminiAssistant
    private val voiceEngine = coordinator.voiceEngine
    private val equalizerEngine = coordinator.equalizerEngine

    private val _hasMicPermission = MutableStateFlow(checkMicPermission())
    private val _hasNotificationAccess = MutableStateFlow(playbackController.hasNotificationListenerPermission())
    private val _cloudSyncError = MutableStateFlow<String?>(null)
    private val _sleepTimerRemainingSec = MutableStateFlow<Int?>(null)
    private var sleepTimerJob: Job? = null

    private val settingsStateFlow = coordinator.settingsFlow

    private fun <T> Flow<T>.safeCloudStream(fallback: T): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Cloud stream error", rootError)
        _cloudSyncError.value = rootError.localizedMessage ?: "Error al sincronizar con Firestore."
        emit(fallback)
    }

    private val cloudMemoryFlow: StateFlow<MusicMemorySnapshot> = combine(
        firestoreRepository.observeFavoriteArtists(currentUserId).safeCloudStream(emptyList()),
        firestoreRepository.observeFavoriteGenres(currentUserId).safeCloudStream(emptyList()),
        firestoreRepository.observeFavoriteTracks(currentUserId).safeCloudStream(emptyList()),
        firestoreRepository.observePreferredPlaylists(currentUserId).safeCloudStream(emptyList()),
        firestoreRepository.observeRequestHistory(currentUserId).safeCloudStream(emptyList())
    ) { artists, genres, tracks, playlists, history ->
        _cloudSyncError.value = null
        MusicMemorySnapshot(
            artists = artists.map {
                FavoriteArtistEntity(
                    id = it.id.hashCode().toLong(),
                    name = it.name,
                    genreHint = it.genreHint,
                    createdAt = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    cloudId = it.id
                )
            },
            genres = genres.map {
                FavoriteGenreEntity(
                    id = it.id.hashCode().toLong(),
                    name = it.name,
                    eraHint = it.eraHint,
                    createdAt = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    cloudId = it.id
                )
            },
            tracks = tracks.map {
                FavoriteTrackEntity(
                    id = it.id.hashCode().toLong(),
                    title = it.title,
                    artist = it.artist,
                    albumOrEra = it.albumOrEra,
                    searchQuery = it.searchQuery,
                    createdAt = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    cloudId = it.id
                )
            },
            playlists = playlists.map {
                PreferredPlaylistEntity(
                    id = it.id.hashCode().toLong(),
                    name = it.name,
                    moodOrGenre = it.moodOrGenre,
                    searchQuery = it.searchQuery,
                    preferredPlatform = it.preferredPlatform,
                    createdAt = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    cloudId = it.id
                )
            },
            history = history.map {
                RequestHistoryEntity(
                    id = it.id.hashCode().toLong(),
                    userPrompt = it.userPrompt,
                    djReply = it.djReply,
                    resolvedQuery = it.resolvedQuery,
                    targetAppName = it.targetAppName,
                    actionStatusLabel = it.actionStatusLabel,
                    genreTag = it.genreTag,
                    timestamp = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                    cloudId = it.id
                )
            }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = MusicMemorySnapshot()
    )

    private val corePart1 = combine(
        voiceEngine.state,
        voiceEngine.partialTranscript,
        voiceEngine.audioLevel,
        coordinator.installedApps,
        playbackController.playbackState
    ) { vState, partial, level, apps, playback ->
        listOf(vState, partial, level, apps, playback)
    }

    private val corePart2 = combine(
        playbackController.volumePercent,
        coordinator.lastActionReport,
        coordinator.chatMessages,
        coordinator.activeCandidates,
        coordinator.lastDjReason
    ) { vol, action, msgs, cands, reason ->
        listOf(vol, action, msgs, cands, reason)
    }

    private val corePart3 = combine(
        settingsStateFlow,
        cloudMemoryFlow,
        _hasMicPermission,
        _hasNotificationAccess,
        coordinator.isAiBusy,
        coordinator.aiErrorMessage,
        _cloudSyncError
    ) { array ->
        array
    }

    private val corePart4 = combine(
        voiceEngine.voiceError,
        _sleepTimerRemainingSec,
        equalizerEngine.state,
        coordinator.abrilServiceRunning,
        voiceEngine.isStandbyListening
    ) { voiceErr, timerSec, eq, serviceRunning, standby ->
        listOf(voiceErr, timerSec, eq, serviceRunning, standby)
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<FamousDjUiState> = combine(
        corePart1,
        corePart2,
        corePart3,
        corePart4
    ) { p1, p2, p3, p4 ->
        val vState = p1[0] as VoiceListeningState
        val partial = p1[1] as String
        val level = p1[2] as Float
        val apps = p1[3] as List<InstalledMusicApp>
        val playback = p1[4] as CurrentPlaybackState

        val vol = p2[0] as Int
        val action = p2[1] as ActionReport?
        val msgs = p2[2] as List<DjChatMessage>
        val cands = p2[3] as List<DjCandidateOption>
        val reason = p2[4] as String

        val settings = p3[0] as UserSettingsState
        val memory = p3[1] as MusicMemorySnapshot
        val micGranted = p3[2] as Boolean
        val notifGranted = p3[3] as Boolean
        val aiBusy = p3[4] as Boolean
        val aiError = p3[5] as String?
        val cloudError = p3[6] as String?

        val voiceErr = p4[0] as String?
        val timerSec = p4[1] as Int?
        val eq = p4[2] as EqualizerUiState
        val serviceRunning = p4[3] as Boolean
        val standby = p4[4] as Boolean

        val selectedApp = apps.firstOrNull { it.packageName == settings.defaultPlayerPackage }
            ?: apps.firstOrNull { it.isInstalled }
            ?: apps.firstOrNull()

        val status = when {
            aiBusy -> DjAssistantStatus.THINKING
            vState == VoiceListeningState.LISTENING -> DjAssistantStatus.LISTENING
            vState == VoiceListeningState.PROCESSING -> DjAssistantStatus.THINKING
            vState == VoiceListeningState.SPEAKING -> DjAssistantStatus.SPEAKING
            !aiError.isNullOrBlank() || !voiceErr.isNullOrBlank() -> DjAssistantStatus.ERROR
            else -> DjAssistantStatus.READY
        }

        FamousDjUiState(
            greeting = buildGreeting(),
            userEmail = userEmail,
            userDisplayName = userDisplayName,
            djStatus = status,
            voiceState = vState,
            partialTranscript = partial,
            audioLevel = level,
            installedApps = apps,
            selectedApp = selectedApp,
            playbackState = playback,
            volumePercent = vol,
            lastActionReport = action,
            chatMessages = msgs,
            activeCandidates = cands,
            lastDjReason = reason,
            settings = settings,
            eqState = eq,
            isNotificationPanelActive = serviceRunning && (settings.notificationPanelEnabled || settings.backgroundWakeAbrilEnabled),
            isAbrilBackgroundListening = serviceRunning && settings.backgroundWakeAbrilEnabled && micGranted && (standby || vState == VoiceListeningState.LISTENING),
            memory = memory,
            sessionPresets = playlistManager.djSessionPresets,
            hasMicPermission = micGranted,
            hasNotificationAccess = notifGranted,
            isSpeechAvailable = voiceEngine.isSpeechRecognitionAvailable,
            isAiBusy = aiBusy,
            aiErrorMessage = aiError ?: voiceErr,
            cloudSyncError = cloudError,
            sleepTimerRemainingSec = timerSec
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = FamousDjUiState(
            userEmail = userEmail,
            userDisplayName = userDisplayName,
            sessionPresets = playlistManager.djSessionPresets
        )
    )

    init {
        refreshSystemState()
        viewModelScope.launch {
            cloudMemoryFlow.collect { snapshot ->
                coordinator.updateMemorySnapshot(snapshot)
            }
        }
        viewModelScope.launch {
            coordinator.memoryEvents.collect { evt ->
                val snapshot = cloudMemoryFlow.value
                if (evt.detectedFavoriteArtist.isNotBlank() &&
                    snapshot.artists.none { it.name.equals(evt.detectedFavoriteArtist, ignoreCase = true) }
                ) {
                    handleMutationResult(
                        firestoreRepository.addFavoriteArtist(evt.detectedFavoriteArtist, evt.genreTag)
                    )
                }
                if (evt.detectedFavoriteGenre.isNotBlank() &&
                    snapshot.genres.none { it.name.equals(evt.detectedFavoriteGenre, ignoreCase = true) }
                ) {
                    handleMutationResult(
                        firestoreRepository.addFavoriteGenre(evt.detectedFavoriteGenre, evt.decadeOrEra)
                    )
                }
                handleMutationResult(
                    firestoreRepository.recordRequest(
                        userPrompt = evt.userPrompt,
                        djReply = evt.djReply,
                        resolvedQuery = evt.resolvedQuery,
                        targetAppName = evt.targetAppName,
                        actionStatusLabel = evt.actionStatusLabel,
                        genreTag = evt.genreTag
                    )
                )
            }
        }
        viewModelScope.launch {
            coordinator.profileCloudSyncRequested.collect { settings ->
                handleMutationResult(firestoreRepository.syncUserProfile(settings))
            }
        }
        viewModelScope.launch {
            firestoreRepository.observeProfile(currentUserId)
                .safeCloudStream(null)
                .collect { cloudProfile ->
                    if (cloudProfile != null) {
                        userPreferences.setDefaultPlayerPackage(cloudProfile.defaultPlayerPackage)
                        userPreferences.setDjEnergyLevel(cloudProfile.djEnergyLevel)
                        userPreferences.setDjActiveSessionMood(cloudProfile.djActiveSessionMood)
                        userPreferences.setMemoryEnabled(cloudProfile.memoryEnabled)
                        userPreferences.setDjExplainRecommendations(cloudProfile.djExplainRecommendations)
                        userPreferences.setDjAvoidRepeats(cloudProfile.djAvoidRepeats)
                    } else {
                        firestoreRepository.syncUserProfile(settingsStateFlow.value)
                    }
                }
        }
        viewModelScope.launch {
            val s = runCatching { userPreferences.settingsFlow.first() }.getOrDefault(UserSettingsState())
            if ((s.notificationPanelEnabled || s.backgroundWakeAbrilEnabled) && !coordinator.abrilServiceRunning.value) {
                AbrilDjService.syncWithPreferences(
                    appContext,
                    notificationPanelEnabled = s.notificationPanelEnabled,
                    backgroundWakeAbrilEnabled = s.backgroundWakeAbrilEnabled
                )
            }
        }
    }

    fun refreshSystemState() {
        coordinator.refreshAppsAndSession()
        _hasMicPermission.value = checkMicPermission()
        _hasNotificationAccess.value = playbackController.hasNotificationListenerPermission()
    }

    fun onMicPermissionResult(granted: Boolean) {
        _hasMicPermission.value = granted
        if (!granted) {
            coordinator.aiErrorMessage.value =
                "Permiso de micrófono denegado. Puedes otorgarlo en Ajustes o escribir tus comandos."
        } else {
            coordinator.aiErrorMessage.value = null
            voiceEngine.clearError()
        }
    }

    fun startVoiceCommand(allowContinuousLoop: Boolean = true) {
        if (!checkMicPermission()) {
            _hasMicPermission.value = false
            coordinator.aiErrorMessage.value = "Se requiere permiso de micrófono para hablar con Abril."
            return
        }
        coordinator.aiErrorMessage.value = null
        voiceEngine.clearError()
        voiceEngine.startListening(languageTag = settingsStateFlow.value.voiceLanguageTag) { transcript ->
            val parsedWake = AbrilWakeParser.extractWakeCommand(transcript)
            if (parsedWake.wakeDetected && parsedWake.wakeOnly) {
                val reply = "¡Dime! ¿Qué música o ambiente te pongo?"
                coordinator.appendMessage(DjChatMessage(isUser = false, text = reply))
                speakIfEnabled(reply, continueLoop = allowContinuousLoop)
            } else {
                val effectivePrompt = if (parsedWake.wakeDetected && parsedWake.commandText.isNotBlank()) {
                    parsedWake.commandText
                } else {
                    transcript
                }
                processUserPrompt(effectivePrompt, fromVoice = true, allowContinuousLoop = allowContinuousLoop)
            }
        }
    }

    fun cancelVoiceListening() {
        voiceEngine.cancelListening()
    }

    fun stopDjSpeaking() {
        voiceEngine.stopSpeaking()
    }

    fun sendTextPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val parsedWake = AbrilWakeParser.extractWakeCommand(clean)
        val effectivePrompt = if (parsedWake.wakeDetected && parsedWake.commandText.isNotBlank()) {
            parsedWake.commandText
        } else {
            clean
        }
        processUserPrompt(effectivePrompt, fromVoice = false, allowContinuousLoop = false)
    }

    fun launchDjSessionPreset(preset: DjSessionPreset) {
        viewModelScope.launch {
            userPreferences.setDjActiveSessionMood(preset.title)
            syncProfileToCloud()
            if (settingsStateFlow.value.eqEnabled && settingsStateFlow.value.eqAiAutoEnabled) {
                coordinator.tuneEqualizerForCurrentOrMood(explicitHint = preset.genreOrEra, announce = false)
            }
        }
        processUserPrompt(preset.promptToDj, fromVoice = false, allowContinuousLoop = false)
    }

    fun requestNextDjProposal() {
        val current = uiState.value.playbackState
        val trackContext = if (current.hasTrackInfo) {
            "Ahora mismo suena \"${current.title}\" de ${current.artist}. Propón la siguiente canción ideal para mantener la sesión sin repetir recientes y explica brevemente por qué."
        } else {
            "Propón una canción siguiente ideal para la sesión actual (${settingsStateFlow.value.djActiveSessionMood}), evitando repetir canciones recientes y explicando brevemente por qué."
        }
        processUserPrompt(trackContext, fromVoice = false, allowContinuousLoop = false)
    }

    fun requestSimilarToCurrent() {
        val current = uiState.value.playbackState
        if (!current.hasTrackInfo) {
            val report = ActionReport(
                status = if (_hasNotificationAccess.value) ActionStatus.NOT_SUPPORTED else ActionStatus.PENDING_AUTHORIZATION,
                message = if (_hasNotificationAccess.value) {
                    "No hay una canción detectada sonando ahora mismo para buscar similares."
                } else {
                    "Autoriza el acceso a sesiones multimedia para detectar qué canción está sonando."
                }
            )
            coordinator.lastActionReport.value = report
            speakIfEnabled(report.message, continueLoop = false)
            return
        }
        processUserPrompt(
            "Pon canciones parecidas a \"${current.title}\" de ${current.artist} y explica brevemente la conexión musical.",
            fromVoice = false,
            allowContinuousLoop = false
        )
    }

    fun requestGenreBridge(targetGenre: String) {
        val cleanTarget = targetGenre.trim()
        if (cleanTarget.isBlank()) return
        val current = uiState.value.playbackState
        val currentMood = settingsStateFlow.value.djActiveSessionMood
        val origin = if (current.hasTrackInfo) {
            "\"${current.title}\" de ${current.artist} ($currentMood)"
        } else {
            currentMood
        }
        viewModelScope.launch {
            userPreferences.setDjActiveSessionMood(cleanTarget)
            syncProfileToCloud()
            if (settingsStateFlow.value.eqEnabled && settingsStateFlow.value.eqAiAutoEnabled) {
                coordinator.tuneEqualizerForCurrentOrMood(explicitHint = cleanTarget, announce = false)
            }
        }
        processUserPrompt(
            "Haz un puente musical gradual desde $origin hacia $cleanTarget. Propón 3 o 4 canciones en transición progresiva y explica por qué conectan.",
            fromVoice = false,
            allowContinuousLoop = false
        )
    }

    fun requestCuratedSetlist() {
        val mood = settingsStateFlow.value.djActiveSessionMood
        val energy = settingsStateFlow.value.djEnergyLevel
        processUserPrompt(
            "Arma un setlist progresivo de 4 canciones para mi sesión \"$mood\" con energía $energy, evitando repetir canciones recientes y explicando brevemente el orden.",
            fromVoice = false,
            allowContinuousLoop = false
        )
    }

    fun requestCurrentTrackStory() {
        val current = uiState.value.playbackState
        val prompt = if (current.hasTrackInfo) {
            "Dame un dato curioso o historia breve en máximo 2 oraciones sobre \"${current.title}\" de ${current.artist}, sin abrir ningún reproductor."
        } else {
            val lastArtist = cloudMemoryFlow.value.artists.firstOrNull()?.name
            if (!lastArtist.isNullOrBlank()) {
                "Cuéntame un dato curioso musical breve en máximo 2 oraciones sobre $lastArtist, sin abrir ningún reproductor."
            } else {
                "Compárteme una recomendación o dato breve de cultura musical mexicana, sin abrir ningún reproductor."
            }
        }
        processUserPrompt(prompt, fromVoice = false, allowContinuousLoop = false)
    }

    fun queryCurrentTrackQuick() {
        playbackController.refreshActiveSession()
        val pb = playbackController.playbackState.value
        val report = if (!pb.hasSessionAccess) {
            ActionReport(
                status = ActionStatus.PENDING_AUTHORIZATION,
                message = "Autoriza acceso multimedia para detectar qué canción suena en tu reproductor."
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
                message = "No detecté reproducción activa en este momento."
            )
        }
        coordinator.lastActionReport.value = report
        speakIfEnabled(report.message, continueLoop = false)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _sleepTimerRemainingSec.value = null
            return
        }
        val totalSeconds = minutes * 60
        _sleepTimerRemainingSec.value = totalSeconds
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = "Temporizador de cabina programado por $minutes min."
        )
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining -= 1
                _sleepTimerRemainingSec.value = remaining
            }
            _sleepTimerRemainingSec.value = null
            val pauseReport = playbackController.pause()
            coordinator.lastActionReport.value = ActionReport(
                status = pauseReport.status,
                message = "Temporizador finalizado: se envió pausa al reproductor."
            )
            speakIfEnabled("Tiempo de sesión terminado. Pausando la música.", continueLoop = false)
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerRemainingSec.value = null
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = "Temporizador de cabina cancelado."
        )
    }

    fun dismissErrorBanner() {
        coordinator.aiErrorMessage.value = null
        _cloudSyncError.value = null
        voiceEngine.clearError()
    }

    private fun processUserPrompt(
        userText: String,
        fromVoice: Boolean,
        allowContinuousLoop: Boolean
    ) {
        viewModelScope.launch {
            coordinator.processPrompt(
                userText = userText,
                fromVoice = fromVoice,
                allowContinuousLoop = allowContinuousLoop,
                memorySnapshot = cloudMemoryFlow.value
            ) { shouldContinue ->
                if (shouldContinue && checkMicPermission()) {
                    startVoiceCommand(allowContinuousLoop = true)
                }
            }
        }
    }

    fun executeCandidateSearch(candidate: DjCandidateOption) {
        val targetApp = uiState.value.selectedApp ?: return
        val query = candidate.searchQuery.ifBlank {
            "${candidate.title} ${candidate.artist}".trim()
        }
        val report = musicSearchEngine.executeSearch(
            MusicSearchRequest(
                query = query,
                artistHint = candidate.artist,
                titleHint = candidate.title
            ),
            targetApp
        )
        coordinator.lastActionReport.value = report
        viewModelScope.launch {
            if (settingsStateFlow.value.memoryEnabled) {
                userPreferences.setLastUsedPlayerPackage(targetApp.packageName)
                handleMutationResult(
                    firestoreRepository.recordRequest(
                        userPrompt = "Selección: ${candidate.title}",
                        djReply = "Abriendo búsqueda en ${targetApp.displayName}",
                        resolvedQuery = query,
                        targetAppName = targetApp.displayName,
                        actionStatusLabel = report.status.labelEs,
                        genreTag = ""
                    )
                )
            }
        }
        coordinator.appendMessage(
            DjChatMessage(
                isUser = false,
                text = report.message,
                djReason = candidate.reason,
                actionReport = report
            )
        )
    }

    fun executeDirectSearch(query: String, appOverride: InstalledMusicApp? = null) {
        val targetApp = appOverride ?: uiState.value.selectedApp ?: return
        val report = musicSearchEngine.executeSearch(
            MusicSearchRequest(query = query),
            targetApp
        )
        coordinator.lastActionReport.value = report
        viewModelScope.launch {
            if (settingsStateFlow.value.memoryEnabled) {
                userPreferences.setLastUsedPlayerPackage(targetApp.packageName)
                handleMutationResult(
                    firestoreRepository.recordRequest(
                        userPrompt = query,
                        djReply = report.message,
                        resolvedQuery = query,
                        targetAppName = targetApp.displayName,
                        actionStatusLabel = report.status.labelEs,
                        genreTag = ""
                    )
                )
            }
        }
    }

    fun selectDefaultPlayer(app: InstalledMusicApp) {
        viewModelScope.launch {
            userPreferences.setDefaultPlayerPackage(app.packageName)
            syncProfileToCloud()
            coordinator.lastActionReport.value = ActionReport(
                status = ActionStatus.EXECUTED,
                message = "${app.displayName} seleccionado como reproductor predeterminado.",
                targetAppName = app.displayName
            )
        }
    }

    fun openExternalApp(app: InstalledMusicApp) {
        coordinator.lastActionReport.value = musicAppManager.openApp(app)
    }

    fun togglePlayPause() {
        coordinator.lastActionReport.value = playbackController.togglePlayPause()
    }

    fun skipNext() {
        coordinator.lastActionReport.value = playbackController.skipToNext()
    }

    fun skipPrevious() {
        coordinator.lastActionReport.value = playbackController.skipToPrevious()
    }

    fun volumeUp() {
        coordinator.lastActionReport.value = playbackController.volumeUp()
    }

    fun volumeDown() {
        coordinator.lastActionReport.value = playbackController.volumeDown()
    }

    fun openNotificationListenerSettings() {
        coordinator.lastActionReport.value = playbackController.openNotificationListenerSettings()
    }

    fun onNotificationPermissionDenied() = viewModelScope.launch {
        userPreferences.setNotificationPanelEnabled(false)
        userPreferences.setBackgroundWakeAbrilEnabled(false)
        AbrilDjService.syncWithPreferences(
            context = appContext,
            notificationPanelEnabled = false,
            backgroundWakeAbrilEnabled = false
        )
        coordinator.aiErrorMessage.value =
            "Permiso de notificaciones requerido para mostrar el panel de control de Abril."
    }

    // Notification control panel & background Abril wake-word service controls
    fun setNotificationPanelEnabled(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setNotificationPanelEnabled(enabled)
        val bgWake = if (!enabled) false else settingsStateFlow.value.backgroundWakeAbrilEnabled
        if (!enabled) {
            userPreferences.setBackgroundWakeAbrilEnabled(false)
        }
        AbrilDjService.syncWithPreferences(
            context = appContext,
            notificationPanelEnabled = enabled,
            backgroundWakeAbrilEnabled = bgWake
        )
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = if (enabled) {
                "Panel de control de Abril activado en las notificaciones."
            } else {
                "Panel de notificaciones de Abril desactivado."
            },
            targetAppName = "Notificaciones"
        )
    }

    fun setBackgroundWakeAbrilEnabled(enabled: Boolean) = viewModelScope.launch {
        if (enabled && !checkMicPermission()) {
            coordinator.aiErrorMessage.value =
                "Otorga el permiso de micrófono para que Abril pueda escucharte en segundo plano o con pantalla apagada."
            return@launch
        }
        val currentPanel = settingsStateFlow.value.notificationPanelEnabled
        val nextPanel = if (enabled) true else currentPanel
        if (enabled && !currentPanel) {
            userPreferences.setNotificationPanelEnabled(true)
        }
        userPreferences.setBackgroundWakeAbrilEnabled(enabled)
        AbrilDjService.syncWithPreferences(
            context = appContext,
            notificationPanelEnabled = nextPanel,
            backgroundWakeAbrilEnabled = enabled
        )
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = if (enabled) {
                "Modo Abril activo: di \"Abril...\" aunque uses otras apps o con la pantalla apagada."
            } else {
                "Escucha continua de \"Abril\" desactivada."
            },
            targetAppName = "Abril Segundo Plano"
        )
        if (enabled) {
            speakIfEnabled("Modo segundo plano listo. Solo di Abril cuando necesites música.", continueLoop = false)
        }
    }

    // AI Equalizer controls
    fun setEqEnabled(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setEqEnabled(enabled)
        equalizerEngine.setEnabled(enabled)
    }

    fun setEqAiAutoEnabled(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setEqAiAutoEnabled(enabled)
        equalizerEngine.setAiAutoMode(enabled)
        if (enabled) {
            coordinator.tuneEqualizerForCurrentOrMood(announce = false)
        }
    }

    fun setEqBandDb(bandIndex: Int, levelDb: Float) {
        equalizerEngine.setBandLevelDb(bandIndex, levelDb)
    }

    fun setEqBassBoost(percent: Int) {
        equalizerEngine.setBassBoost(percent)
    }

    fun setEqVirtualizer(percent: Int) {
        equalizerEngine.setVirtualizer(percent)
    }

    fun applyEqPreset(preset: EqPreset) = viewModelScope.launch {
        userPreferences.setEqEnabled(true)
        equalizerEngine.applyPreset(preset)
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = "Ecualizador ajustado: ${preset.name}.",
            targetAppName = "Ecualizador IA"
        )
    }

    fun tuneEqWithAiNow() = viewModelScope.launch {
        userPreferences.setEqEnabled(true)
        coordinator.tuneEqualizerForCurrentOrMood(announce = false)
    }

    private fun speakIfEnabled(text: String, continueLoop: Boolean) {
        val settings = settingsStateFlow.value
        voiceEngine.speak(text = text, enabled = settings.voiceTtsEnabled) {
            if (continueLoop && checkMicPermission()) {
                viewModelScope.launch {
                    startVoiceCommand(allowContinuousLoop = true)
                }
            }
        }
    }

    fun clearChatConversation() {
        geminiAssistant.clearConversationContext()
        coordinator.activeCandidates.value = emptyList()
        coordinator.chatMessages.value = listOf(
            DjChatMessage(
                isUser = false,
                text = "Conversación reiniciada. Soy Abril, ¿qué música ponemos ahora?"
            )
        )
    }

    // Cloud + Local Memory CRUD
    fun addFavoriteArtist(name: String, genreHint: String) = viewModelScope.launch {
        handleMutationResult(firestoreRepository.addFavoriteArtist(name, genreHint))
    }

    fun updateFavoriteArtist(entity: FavoriteArtistEntity) = viewModelScope.launch {
        val docId = entity.cloudId
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.updateFavoriteArtist(docId, entity.name, entity.genreHint))
        }
    }

    fun deleteFavoriteArtist(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.artists.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.deleteFavoriteArtist(docId))
        }
    }

    fun addFavoriteGenre(name: String, eraHint: String) = viewModelScope.launch {
        handleMutationResult(firestoreRepository.addFavoriteGenre(name, eraHint))
    }

    fun updateFavoriteGenre(entity: FavoriteGenreEntity) = viewModelScope.launch {
        val docId = entity.cloudId
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.updateFavoriteGenre(docId, entity.name, entity.eraHint))
        }
    }

    fun deleteFavoriteGenre(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.genres.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.deleteFavoriteGenre(docId))
        }
    }

    fun addFavoriteTrack(title: String, artist: String, era: String) = viewModelScope.launch {
        handleMutationResult(
            firestoreRepository.addFavoriteTrack(
                title = title,
                artist = artist,
                albumOrEra = era,
                searchQuery = "$title $artist".trim()
            )
        )
    }

    fun updateFavoriteTrack(entity: FavoriteTrackEntity) = viewModelScope.launch {
        val docId = entity.cloudId
        if (docId.isNotBlank()) {
            handleMutationResult(
                firestoreRepository.updateFavoriteTrack(
                    docId = docId,
                    title = entity.title,
                    artist = entity.artist,
                    albumOrEra = entity.albumOrEra,
                    searchQuery = entity.searchQuery
                )
            )
        }
    }

    fun deleteFavoriteTrack(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.tracks.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.deleteFavoriteTrack(docId))
        }
    }

    fun addPreferredPlaylist(name: String, moodOrGenre: String) = viewModelScope.launch {
        handleMutationResult(
            firestoreRepository.addPreferredPlaylist(
                name = name,
                moodOrGenre = moodOrGenre,
                searchQuery = "$name $moodOrGenre".trim(),
                preferredPlatform = uiState.value.selectedApp?.displayName.orEmpty()
            )
        )
    }

    fun updatePreferredPlaylist(entity: PreferredPlaylistEntity) = viewModelScope.launch {
        val docId = entity.cloudId
        if (docId.isNotBlank()) {
            handleMutationResult(
                firestoreRepository.updatePreferredPlaylist(
                    docId = docId,
                    name = entity.name,
                    moodOrGenre = entity.moodOrGenre,
                    searchQuery = entity.searchQuery,
                    preferredPlatform = entity.preferredPlatform
                )
            )
        }
    }

    fun deletePreferredPlaylist(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.playlists.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.deletePreferredPlaylist(docId))
        }
    }

    fun saveCurrentTrackAsFavorite() {
        val pb = uiState.value.playbackState
        if (!pb.hasTrackInfo) return
        val duplicate = cloudMemoryFlow.value.tracks.any {
            it.title.equals(pb.title.trim(), ignoreCase = true) &&
                it.artist.equals(pb.artist.trim(), ignoreCase = true)
        }
        if (duplicate) {
            coordinator.lastActionReport.value = ActionReport(
                status = ActionStatus.EXECUTED,
                message = "\"${pb.title}\" ya está en tus Favoritos."
            )
            return
        }
        addFavoriteTrack(pb.title, pb.artist, pb.album)
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = "\"${pb.title}\" guardada en Favoritos en la nube."
        )
    }

    fun saveCandidateAsFavorite(candidate: DjCandidateOption) {
        val cleanTitle = candidate.title.trim()
        if (cleanTitle.isEmpty()) return
        val duplicate = cloudMemoryFlow.value.tracks.any {
            it.title.equals(cleanTitle, ignoreCase = true) &&
                it.artist.equals(candidate.artist.trim(), ignoreCase = true)
        }
        if (duplicate) {
            coordinator.lastActionReport.value = ActionReport(
                status = ActionStatus.EXECUTED,
                message = "\"$cleanTitle\" ya está en tus Favoritos."
            )
            return
        }
        addFavoriteTrack(cleanTitle, candidate.artist, candidate.eraOrAlbum)
        coordinator.lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = "\"$cleanTitle\" añadida a tus canciones favoritas."
        )
    }

    fun saveActiveCandidatesAsPlaylist() {
        val candidates = coordinator.activeCandidates.value
        if (candidates.isEmpty()) return
        val mood = settingsStateFlow.value.djActiveSessionMood.ifBlank { "Setlist Abril" }
        val firstCandidate = candidates.first()
        val playlistName = "Mix $mood"
        val query = candidates.take(3).joinToString(" ") {
            it.searchQuery.ifBlank { "${it.title} ${it.artist}".trim() }
        }.take(240)
        viewModelScope.launch {
            handleMutationResult(
                firestoreRepository.addPreferredPlaylist(
                    name = playlistName,
                    moodOrGenre = firstCandidate.artist.ifBlank { mood },
                    searchQuery = query,
                    preferredPlatform = uiState.value.selectedApp?.displayName.orEmpty()
                )
            )
            coordinator.lastActionReport.value = ActionReport(
                status = ActionStatus.EXECUTED,
                message = "Playlist \"$playlistName\" guardada en tu cuenta."
            )
        }
    }

    fun deleteHistoryItem(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.history.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            handleMutationResult(firestoreRepository.deleteHistoryItem(docId))
        }
    }

    fun clearHistory() = viewModelScope.launch {
        handleMutationResult(firestoreRepository.clearCollection("request_history"))
        localMemory.clearHistory()
    }

    fun clearAllMemory() = viewModelScope.launch {
        val res = firestoreRepository.clearAllCloudMemory()
        localMemory.clearAllMemory()
        handleMutationResult(res)
        if (res.isSuccess) {
            coordinator.lastActionReport.value = ActionReport(
                status = ActionStatus.EXECUTED,
                message = "Memoria musical local y en la nube eliminada."
            )
        }
    }

    // Preferences toggles
    fun setVoiceTtsEnabled(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setVoiceTtsEnabled(enabled)
    }

    fun setVoiceSpeechRate(rate: Float) = viewModelScope.launch {
        userPreferences.setVoiceSpeechRate(rate)
    }

    fun setContinuousConversation(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setContinuousConversation(enabled)
    }

    fun setMemoryEnabled(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setMemoryEnabled(enabled)
        syncProfileToCloud()
    }

    fun setDjExplainRecommendations(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setDjExplainRecommendations(enabled)
        syncProfileToCloud()
    }

    fun setDjAvoidRepeats(enabled: Boolean) = viewModelScope.launch {
        userPreferences.setDjAvoidRepeats(enabled)
        syncProfileToCloud()
    }

    fun setDjEnergyLevel(level: String) = viewModelScope.launch {
        userPreferences.setDjEnergyLevel(level)
        syncProfileToCloud()
    }

    fun resetPreferences() = viewModelScope.launch {
        userPreferences.resetAllPreferences()
        AbrilDjService.syncWithPreferences(
            context = appContext,
            notificationPanelEnabled = false,
            backgroundWakeAbrilEnabled = false
        )
        syncProfileToCloud()
    }

    private suspend fun syncProfileToCloud() {
        val latestSettings = runCatching { userPreferences.settingsFlow.first() }
            .getOrDefault(settingsStateFlow.value)
        handleMutationResult(firestoreRepository.syncUserProfile(latestSettings))
    }

    private fun handleMutationResult(result: Result<Unit>) {
        result.onFailure { err ->
            _cloudSyncError.value = err.localizedMessage ?: "Error al guardar en Firestore."
        }.onSuccess {
            _cloudSyncError.value = null
        }
    }

    private fun checkMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun buildGreeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val namePrefix = userDisplayName.substringBefore(" ").takeIf { it.isNotBlank() }
        val base = when (hour) {
            in 5..11 -> "Buenos días"
            in 12..18 -> "Buenas tardes"
            else -> "Buenas noches"
        }
        return if (namePrefix != null) "$base, $namePrefix • Abril lista" else "$base • Soy Abril"
    }

    override fun onCleared() {
        super.onCleared()
        sleepTimerJob?.cancel()
    }
}
