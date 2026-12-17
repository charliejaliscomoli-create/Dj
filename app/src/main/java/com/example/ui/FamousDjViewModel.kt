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
import com.example.data.CloudFavoriteArtist
import com.example.data.CloudFavoriteGenre
import com.example.data.CloudFavoriteTrack
import com.example.data.CloudPreferredPlaylist
import com.example.data.CloudRequestHistoryItem
import com.example.data.CloudUserProfile
import com.example.data.FamousDatabase
import com.example.data.FavoriteArtistEntity
import com.example.data.FavoriteGenreEntity
import com.example.data.FavoriteTrackEntity
import com.example.data.FirestoreMusicRepository
import com.example.data.FirestorePage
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
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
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

data class CloudPaginationState(
    val hasMoreArtists: Boolean = false,
    val hasMoreGenres: Boolean = false,
    val hasMoreTracks: Boolean = false,
    val hasMorePlaylists: Boolean = false,
    val hasMoreHistory: Boolean = false,
    val isLoadingMoreArtists: Boolean = false,
    val isLoadingMoreGenres: Boolean = false,
    val isLoadingMoreTracks: Boolean = false,
    val isLoadingMorePlaylists: Boolean = false,
    val isLoadingMoreHistory: Boolean = false,
    val historyAppFilter: String? = null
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
    val cloudPagination: CloudPaginationState = CloudPaginationState(),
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

    private var hasRemoteProfile: Boolean? = null
    private var remoteProfileState: CloudUserProfile? = null

    private val _historyAppFilter = MutableStateFlow<String?>(null)
    private val _olderArtists = MutableStateFlow<List<CloudFavoriteArtist>>(emptyList())
    private val _olderGenres = MutableStateFlow<List<CloudFavoriteGenre>>(emptyList())
    private val _olderTracks = MutableStateFlow<List<CloudFavoriteTrack>>(emptyList())
    private val _olderPlaylists = MutableStateFlow<List<CloudPreferredPlaylist>>(emptyList())
    private val _olderHistory = MutableStateFlow<List<CloudRequestHistoryItem>>(emptyList())

    private val _paginationMeta = MutableStateFlow(CloudPaginationState())
    private var artistsNextCursor: DocumentSnapshot? = null
    private var artistsHasMoreOverride: Boolean? = null
    private var genresNextCursor: DocumentSnapshot? = null
    private var genresHasMoreOverride: Boolean? = null
    private var tracksNextCursor: DocumentSnapshot? = null
    private var tracksHasMoreOverride: Boolean? = null
    private var playlistsNextCursor: DocumentSnapshot? = null
    private var playlistsHasMoreOverride: Boolean? = null
    private var historyNextCursor: DocumentSnapshot? = null
    private var historyHasMoreOverride: Boolean? = null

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

    private val liveArtistsPageFlow = firestoreRepository.observeFavoriteArtistsPage(currentUserId)
        .onEach { page ->
            if (_olderArtists.value.isEmpty()) {
                artistsNextCursor = page.lastCursor
                artistsHasMoreOverride = null
            }
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreArtists = artistsHasMoreOverride ?: page.hasMore
            )
        }
        .safeCloudStream(FirestorePage())

    private val liveGenresPageFlow = firestoreRepository.observeFavoriteGenresPage(currentUserId)
        .onEach { page ->
            if (_olderGenres.value.isEmpty()) {
                genresNextCursor = page.lastCursor
                genresHasMoreOverride = null
            }
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreGenres = genresHasMoreOverride ?: page.hasMore
            )
        }
        .safeCloudStream(FirestorePage())

    private val liveTracksPageFlow = firestoreRepository.observeFavoriteTracksPage(currentUserId)
        .onEach { page ->
            if (_olderTracks.value.isEmpty()) {
                tracksNextCursor = page.lastCursor
                tracksHasMoreOverride = null
            }
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreTracks = tracksHasMoreOverride ?: page.hasMore
            )
        }
        .safeCloudStream(FirestorePage())

    private val livePlaylistsPageFlow = firestoreRepository.observePreferredPlaylistsPage(currentUserId)
        .onEach { page ->
            if (_olderPlaylists.value.isEmpty()) {
                playlistsNextCursor = page.lastCursor
                playlistsHasMoreOverride = null
            }
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMorePlaylists = playlistsHasMoreOverride ?: page.hasMore
            )
        }
        .safeCloudStream(FirestorePage())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val liveHistoryPageFlow = _historyAppFilter
        .flatMapLatest { appFilter ->
            firestoreRepository.observeRequestHistoryPage(
                userId = currentUserId,
                targetAppNameFilter = appFilter
            )
        }
        .onEach { page ->
            if (_olderHistory.value.isEmpty()) {
                historyNextCursor = page.lastCursor
                historyHasMoreOverride = null
            }
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreHistory = historyHasMoreOverride ?: page.hasMore,
                historyAppFilter = _historyAppFilter.value
            )
        }
        .safeCloudStream(FirestorePage())

    private val livePagesFlow = combine(
        liveArtistsPageFlow,
        liveGenresPageFlow,
        liveTracksPageFlow,
        livePlaylistsPageFlow,
        liveHistoryPageFlow
    ) { artists, genres, tracks, playlists, history ->
        listOf(artists, genres, tracks, playlists, history)
    }

    private val olderPagesFlow = combine(
        _olderArtists,
        _olderGenres,
        _olderTracks,
        _olderPlaylists,
        _olderHistory
    ) { artists, genres, tracks, playlists, history ->
        listOf(artists, genres, tracks, playlists, history)
    }

    @Suppress("UNCHECKED_CAST")
    private val cloudMemoryFlow: StateFlow<MusicMemorySnapshot> = combine(
        livePagesFlow,
        olderPagesFlow
    ) { live, older ->
        val artistsPage = live[0] as FirestorePage<CloudFavoriteArtist>
        val genresPage = live[1] as FirestorePage<CloudFavoriteGenre>
        val tracksPage = live[2] as FirestorePage<CloudFavoriteTrack>
        val playlistsPage = live[3] as FirestorePage<CloudPreferredPlaylist>
        val historyPage = live[4] as FirestorePage<CloudRequestHistoryItem>

        val artists = (artistsPage.items + (older[0] as List<CloudFavoriteArtist>)).distinctBy { it.id }
        val genres = (genresPage.items + (older[1] as List<CloudFavoriteGenre>)).distinctBy { it.id }
        val tracks = (tracksPage.items + (older[2] as List<CloudFavoriteTrack>)).distinctBy { it.id }
        val playlists = (playlistsPage.items + (older[3] as List<CloudPreferredPlaylist>)).distinctBy { it.id }
        val history = (historyPage.items + (older[4] as List<CloudRequestHistoryItem>)).distinctBy { it.id }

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
        _cloudSyncError,
        _paginationMeta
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
        val pagination = p3[7] as CloudPaginationState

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
            cloudPagination = pagination,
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
                val newArtist = evt.detectedFavoriteArtist.takeIf { artistName ->
                    artistName.isNotBlank() &&
                        snapshot.artists.none { it.name.equals(artistName, ignoreCase = true) }
                }
                val newGenre = evt.detectedFavoriteGenre.takeIf { genreName ->
                    genreName.isNotBlank() &&
                        snapshot.genres.none { it.name.equals(genreName, ignoreCase = true) }
                }
                handleMutationResult(
                    firestoreRepository.recordDjTurnBatch(
                        userPrompt = evt.userPrompt,
                        djReply = evt.djReply,
                        resolvedQuery = evt.resolvedQuery,
                        targetAppName = evt.targetAppName,
                        actionStatusLabel = evt.actionStatusLabel,
                        genreTag = evt.genreTag,
                        newFavoriteArtistName = newArtist,
                        newFavoriteGenreName = newGenre,
                        decadeOrEra = evt.decadeOrEra
                    )
                )
            }
        }
        viewModelScope.launch {
            coordinator.profileCloudSyncRequested.collect { settings ->
                syncProfileToCloud(settings)
            }
        }
        viewModelScope.launch {
            firestoreRepository.observeProfile(currentUserId)
                .safeCloudStream(null)
                .collect { cloudProfile ->
                    hasRemoteProfile = cloudProfile != null
                    remoteProfileState = cloudProfile
                    if (cloudProfile != null) {
                        val current = settingsStateFlow.value
                        if (current.defaultPlayerPackage != cloudProfile.defaultPlayerPackage) {
                            userPreferences.setDefaultPlayerPackage(cloudProfile.defaultPlayerPackage)
                        }
                        if (current.djEnergyLevel != cloudProfile.djEnergyLevel) {
                            userPreferences.setDjEnergyLevel(cloudProfile.djEnergyLevel)
                        }
                        if (current.djActiveSessionMood != cloudProfile.djActiveSessionMood) {
                            userPreferences.setDjActiveSessionMood(cloudProfile.djActiveSessionMood)
                        }
                        if (current.memoryEnabled != cloudProfile.memoryEnabled) {
                            userPreferences.setMemoryEnabled(cloudProfile.memoryEnabled)
                        }
                        if (current.djExplainRecommendations != cloudProfile.djExplainRecommendations) {
                            userPreferences.setDjExplainRecommendations(cloudProfile.djExplainRecommendations)
                        }
                        if (current.djAvoidRepeats != cloudProfile.djAvoidRepeats) {
                            userPreferences.setDjAvoidRepeats(cloudProfile.djAvoidRepeats)
                        }
                    } else {
                        firestoreRepository.syncUserProfile(
                            settings = settingsStateFlow.value,
                            knownProfileExists = false
                        )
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

    fun setAppInForeground(inForeground: Boolean) {
        coordinator.setAppInForeground(inForeground)
    }

    fun setSystemSpeechFallbackHandler(handler: ((String) -> Unit)?) {
        voiceEngine.setOnSystemDialogFallbackListener(handler)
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
            processVoiceTranscript(transcript, allowContinuousLoop)
        }
    }

    fun processVoiceTranscript(transcript: String, allowContinuousLoop: Boolean = true) {
        val cleanTranscript = transcript.trim()
        if (cleanTranscript.isEmpty()) return
        val parsedWake = AbrilWakeParser.extractWakeCommand(cleanTranscript)
        if (parsedWake.wakeDetected && parsedWake.wakeOnly) {
            val reply = "¡Dime! ¿Qué música o ambiente te pongo?"
            coordinator.appendMessage(DjChatMessage(isUser = false, text = reply))
            speakIfEnabled(reply, continueLoop = allowContinuousLoop)
        } else {
            val effectivePrompt = if (parsedWake.wakeDetected && parsedWake.commandText.isNotBlank()) {
                parsedWake.commandText
            } else {
                cleanTranscript
            }
            processUserPrompt(effectivePrompt, fromVoice = true, allowContinuousLoop = allowContinuousLoop)
        }
    }

    fun reportVoiceUnavailable() {
        coordinator.aiErrorMessage.value =
            "No hay un servicio de reconocimiento de voz activo en este dispositivo. Puedes escribir tus comandos en el chat."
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
                    viewModelScope.launch {
                        delay(220L)
                        startVoiceCommand(allowContinuousLoop = true)
                    }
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
                    delay(220L)
                    startVoiceCommand(allowContinuousLoop = true)
                }
            } else {
                voiceEngine.finishForegroundTurn()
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
            _olderArtists.value = _olderArtists.value.map {
                if (it.id == docId) it.copy(name = entity.name, genreHint = entity.genreHint) else it
            }
            handleMutationResult(firestoreRepository.updateFavoriteArtist(docId, entity.name, entity.genreHint))
        }
    }

    fun deleteFavoriteArtist(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.artists.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            _olderArtists.value = _olderArtists.value.filterNot { it.id == docId }
            handleMutationResult(firestoreRepository.deleteFavoriteArtist(docId))
        }
    }

    fun addFavoriteGenre(name: String, eraHint: String) = viewModelScope.launch {
        handleMutationResult(firestoreRepository.addFavoriteGenre(name, eraHint))
    }

    fun updateFavoriteGenre(entity: FavoriteGenreEntity) = viewModelScope.launch {
        val docId = entity.cloudId
        if (docId.isNotBlank()) {
            _olderGenres.value = _olderGenres.value.map {
                if (it.id == docId) it.copy(name = entity.name, eraHint = entity.eraHint) else it
            }
            handleMutationResult(firestoreRepository.updateFavoriteGenre(docId, entity.name, entity.eraHint))
        }
    }

    fun deleteFavoriteGenre(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.genres.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            _olderGenres.value = _olderGenres.value.filterNot { it.id == docId }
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
            _olderTracks.value = _olderTracks.value.map {
                if (it.id == docId) {
                    it.copy(
                        title = entity.title,
                        artist = entity.artist,
                        albumOrEra = entity.albumOrEra,
                        searchQuery = entity.searchQuery
                    )
                } else it
            }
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
            _olderTracks.value = _olderTracks.value.filterNot { it.id == docId }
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
            _olderPlaylists.value = _olderPlaylists.value.map {
                if (it.id == docId) {
                    it.copy(
                        name = entity.name,
                        moodOrGenre = entity.moodOrGenre,
                        searchQuery = entity.searchQuery,
                        preferredPlatform = entity.preferredPlatform
                    )
                } else it
            }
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
            _olderPlaylists.value = _olderPlaylists.value.filterNot { it.id == docId }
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

    fun setHistoryAppFilter(appName: String?) {
        val clean = appName?.takeIf { it.isNotBlank() }
        if (_historyAppFilter.value == clean) return
        _olderHistory.value = emptyList()
        historyNextCursor = null
        historyHasMoreOverride = null
        _paginationMeta.value = _paginationMeta.value.copy(
            historyAppFilter = clean,
            hasMoreHistory = false,
            isLoadingMoreHistory = false
        )
        _historyAppFilter.value = clean
    }

    fun loadMoreArtists() = viewModelScope.launch {
        val cursor = artistsNextCursor ?: return@launch
        if (_paginationMeta.value.isLoadingMoreArtists || !_paginationMeta.value.hasMoreArtists) return@launch
        _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreArtists = true)
        val res = firestoreRepository.loadMoreFavoriteArtists(currentUserId, cursor)
        res.onSuccess { page ->
            _olderArtists.value = (_olderArtists.value + page.items).distinctBy { it.id }
            artistsNextCursor = page.lastCursor
            artistsHasMoreOverride = page.hasMore
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreArtists = page.hasMore,
                isLoadingMoreArtists = false
            )
            _cloudSyncError.value = null
        }.onFailure { err ->
            _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreArtists = false)
            _cloudSyncError.value = err.localizedMessage ?: "Error al cargar más artistas."
        }
    }

    fun loadMoreGenres() = viewModelScope.launch {
        val cursor = genresNextCursor ?: return@launch
        if (_paginationMeta.value.isLoadingMoreGenres || !_paginationMeta.value.hasMoreGenres) return@launch
        _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreGenres = true)
        val res = firestoreRepository.loadMoreFavoriteGenres(currentUserId, cursor)
        res.onSuccess { page ->
            _olderGenres.value = (_olderGenres.value + page.items).distinctBy { it.id }
            genresNextCursor = page.lastCursor
            genresHasMoreOverride = page.hasMore
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreGenres = page.hasMore,
                isLoadingMoreGenres = false
            )
            _cloudSyncError.value = null
        }.onFailure { err ->
            _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreGenres = false)
            _cloudSyncError.value = err.localizedMessage ?: "Error al cargar más géneros."
        }
    }

    fun loadMoreTracks() = viewModelScope.launch {
        val cursor = tracksNextCursor ?: return@launch
        if (_paginationMeta.value.isLoadingMoreTracks || !_paginationMeta.value.hasMoreTracks) return@launch
        _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreTracks = true)
        val res = firestoreRepository.loadMoreFavoriteTracks(currentUserId, cursor)
        res.onSuccess { page ->
            _olderTracks.value = (_olderTracks.value + page.items).distinctBy { it.id }
            tracksNextCursor = page.lastCursor
            tracksHasMoreOverride = page.hasMore
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreTracks = page.hasMore,
                isLoadingMoreTracks = false
            )
            _cloudSyncError.value = null
        }.onFailure { err ->
            _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreTracks = false)
            _cloudSyncError.value = err.localizedMessage ?: "Error al cargar más canciones."
        }
    }

    fun loadMorePlaylists() = viewModelScope.launch {
        val cursor = playlistsNextCursor ?: return@launch
        if (_paginationMeta.value.isLoadingMorePlaylists || !_paginationMeta.value.hasMorePlaylists) return@launch
        _paginationMeta.value = _paginationMeta.value.copy(isLoadingMorePlaylists = true)
        val res = firestoreRepository.loadMorePreferredPlaylists(currentUserId, cursor)
        res.onSuccess { page ->
            _olderPlaylists.value = (_olderPlaylists.value + page.items).distinctBy { it.id }
            playlistsNextCursor = page.lastCursor
            playlistsHasMoreOverride = page.hasMore
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMorePlaylists = page.hasMore,
                isLoadingMorePlaylists = false
            )
            _cloudSyncError.value = null
        }.onFailure { err ->
            _paginationMeta.value = _paginationMeta.value.copy(isLoadingMorePlaylists = false)
            _cloudSyncError.value = err.localizedMessage ?: "Error al cargar más playlists."
        }
    }

    fun loadMoreHistory() = viewModelScope.launch {
        val cursor = historyNextCursor ?: return@launch
        if (_paginationMeta.value.isLoadingMoreHistory || !_paginationMeta.value.hasMoreHistory) return@launch
        _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreHistory = true)
        val res = firestoreRepository.loadMoreRequestHistory(
            userId = currentUserId,
            cursor = cursor,
            targetAppNameFilter = _historyAppFilter.value
        )
        res.onSuccess { page ->
            _olderHistory.value = (_olderHistory.value + page.items).distinctBy { it.id }
            historyNextCursor = page.lastCursor
            historyHasMoreOverride = page.hasMore
            _paginationMeta.value = _paginationMeta.value.copy(
                hasMoreHistory = page.hasMore,
                isLoadingMoreHistory = false
            )
            _cloudSyncError.value = null
        }.onFailure { err ->
            _paginationMeta.value = _paginationMeta.value.copy(isLoadingMoreHistory = false)
            _cloudSyncError.value = err.localizedMessage ?: "Error al cargar más historial."
        }
    }

    fun deleteHistoryItem(id: Long) = viewModelScope.launch {
        val docId = cloudMemoryFlow.value.history.firstOrNull { it.id == id }?.cloudId.orEmpty()
        if (docId.isNotBlank()) {
            _olderHistory.value = _olderHistory.value.filterNot { it.id == docId }
            handleMutationResult(firestoreRepository.deleteHistoryItem(docId))
        }
    }

    fun clearHistory() = viewModelScope.launch {
        _olderHistory.value = emptyList()
        historyNextCursor = null
        historyHasMoreOverride = null
        handleMutationResult(firestoreRepository.clearCollection("request_history"))
        localMemory.clearHistory()
    }

    fun clearAllMemory() = viewModelScope.launch {
        _olderArtists.value = emptyList()
        _olderGenres.value = emptyList()
        _olderTracks.value = emptyList()
        _olderPlaylists.value = emptyList()
        _olderHistory.value = emptyList()
        artistsNextCursor = null
        genresNextCursor = null
        tracksNextCursor = null
        playlistsNextCursor = null
        historyNextCursor = null
        artistsHasMoreOverride = null
        genresHasMoreOverride = null
        tracksHasMoreOverride = null
        playlistsHasMoreOverride = null
        historyHasMoreOverride = null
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

    private suspend fun syncProfileToCloud(settingsOverride: UserSettingsState? = null) {
        val latestSettings = settingsOverride ?: runCatching { userPreferences.settingsFlow.first() }
            .getOrDefault(settingsStateFlow.value)
        val remote = remoteProfileState
        if (remote != null &&
            remote.defaultPlayerPackage == latestSettings.defaultPlayerPackage.trim().take(150) &&
            remote.djEnergyLevel == latestSettings.djEnergyLevel.trim().ifBlank { "Equilibrado" }.take(30) &&
            remote.djActiveSessionMood == latestSettings.djActiveSessionMood.trim().ifBlank { "Sesión libre" }.take(80) &&
            remote.memoryEnabled == latestSettings.memoryEnabled &&
            remote.djExplainRecommendations == latestSettings.djExplainRecommendations &&
            remote.djAvoidRepeats == latestSettings.djAvoidRepeats
        ) {
            return
        }
        handleMutationResult(
            firestoreRepository.syncUserProfile(
                settings = latestSettings,
                knownProfileExists = hasRemoteProfile
            )
        )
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
