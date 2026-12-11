package com.example.ui

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.DjAssistantOutcome
import com.example.ai.DjCandidateOption
import com.example.ai.DjConversationContext
import com.example.ai.DjIntentType
import com.example.ai.GeminiAssistant
import com.example.data.FamousDatabase
import com.example.data.FavoriteArtistEntity
import com.example.data.FavoriteGenreEntity
import com.example.data.FavoriteTrackEntity
import com.example.data.FirestoreMusicRepository
import com.example.data.MusicMemory
import com.example.data.MusicMemorySnapshot
import com.example.data.PreferredPlaylistEntity
import com.example.data.RequestHistoryEntity
import com.example.data.UserPreferences
import com.example.data.UserSettingsState
import com.example.music.ActionReport
import com.example.music.ActionStatus
import com.example.music.CurrentPlaybackState
import com.example.music.DjSessionPreset
import com.example.music.InstalledMusicApp
import com.example.music.MusicAppManager
import com.example.music.MusicPlatform
import com.example.music.MusicSearchEngine
import com.example.music.MusicSearchRequest
import com.example.music.PlaybackController
import com.example.music.PlaylistManager
import com.example.voice.VoiceEngine
import com.example.voice.VoiceListeningState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

private const val TAG = "FamousDjVM"

enum class DjAssistantStatus(val label: String) {
    READY("Listo para escuchar"),
    LISTENING("Escuchando tu voz..."),
    THINKING("Pensando con Gemini..."),
    SPEAKING("Hablando..."),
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
    val greeting: String = "Hola, soy Famous DJ",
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
    val memory: MusicMemorySnapshot = MusicMemorySnapshot(),
    val sessionPresets: List<DjSessionPreset> = emptyList(),
    val hasMicPermission: Boolean = false,
    val hasNotificationAccess: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val isAiBusy: Boolean = false,
    val aiErrorMessage: String? = null,
    val cloudSyncError: String? = null
)

class FamousDjViewModel(
    private val appContext: Context,
    private val firestoreRepository: FirestoreMusicRepository,
    private val currentUserId: String,
    private val userEmail: String = "",
    private val userDisplayName: String = ""
) : ViewModel() {

    private val userPreferences = UserPreferences(appContext)
    private val database = FamousDatabase.getInstance(appContext)
    private val localMemory = MusicMemory(database)
    private val musicAppManager = MusicAppManager(appContext)
    private val musicSearchEngine = MusicSearchEngine(musicAppManager)
    private val playbackController = PlaybackController(appContext)
    private val playlistManager = PlaylistManager()
    private val geminiAssistant = GeminiAssistant()
    private val voiceEngine = VoiceEngine(appContext)

    private val _installedApps = MutableStateFlow<List<InstalledMusicApp>>(emptyList())
    private val _lastActionReport = MutableStateFlow<ActionReport?>(null)
    private val _chatMessages = MutableStateFlow<List<DjChatMessage>>(emptyList())
    private val _activeCandidates = MutableStateFlow<List<DjCandidateOption>>(emptyList())
    private val _lastDjReason = MutableStateFlow("")
    private val _hasMicPermission = MutableStateFlow(checkMicPermission())
    private val _hasNotificationAccess = MutableStateFlow(playbackController.hasNotificationListenerPermission())
    private val _isAiBusy = MutableStateFlow(false)
    private val _aiErrorMessage = MutableStateFlow<String?>(null)
    private val _cloudSyncError = MutableStateFlow<String?>(null)

    private val settingsStateFlow = userPreferences.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettingsState()
    )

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
        _installedApps,
        playbackController.playbackState
    ) { vState, partial, level, apps, playback ->
        listOf(vState, partial, level, apps, playback)
    }

    private val corePart2 = combine(
        playbackController.volumePercent,
        _lastActionReport,
        _chatMessages,
        _activeCandidates,
        _lastDjReason
    ) { vol, action, msgs, cands, reason ->
        listOf(vol, action, msgs, cands, reason)
    }

    private val corePart3 = combine(
        settingsStateFlow,
        cloudMemoryFlow,
        _hasMicPermission,
        _hasNotificationAccess,
        _isAiBusy,
        _aiErrorMessage,
        _cloudSyncError
    ) { array ->
        array
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<FamousDjUiState> = combine(
        corePart1,
        corePart2,
        corePart3,
        voiceEngine.voiceError
    ) { p1, p2, p3, voiceErr ->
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
            memory = memory,
            sessionPresets = playlistManager.djSessionPresets,
            hasMicPermission = micGranted,
            hasNotificationAccess = notifGranted,
            isSpeechAvailable = voiceEngine.isSpeechRecognitionAvailable,
            isAiBusy = aiBusy,
            aiErrorMessage = aiError ?: voiceErr,
            cloudSyncError = cloudError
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
            userPreferences.settingsFlow.collect { settings ->
                voiceEngine.setSpeechRate(settings.voiceSpeechRate)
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
        _chatMessages.value = listOf(
            DjChatMessage(
                isUser = false,
                text = "¿Qué vamos a escuchar hoy? Pídeme un artista, una rola por su letra, una época o inicia una sesión DJ."
            )
        )
    }

    fun refreshSystemState() {
        _installedApps.value = musicAppManager.detectCompatibleApps()
        _hasMicPermission.value = checkMicPermission()
        _hasNotificationAccess.value = playbackController.hasNotificationListenerPermission()
        playbackController.refreshActiveSession()
    }

    fun onMicPermissionResult(granted: Boolean) {
        _hasMicPermission.value = granted
        if (!granted) {
            _aiErrorMessage.value = "Permiso de micrófono denegado. Puedes otorgarlo en Ajustes o escribir tus comandos."
        } else {
            _aiErrorMessage.value = null
            voiceEngine.clearError()
        }
    }

    fun startVoiceCommand(allowContinuousLoop: Boolean = true) {
        if (!checkMicPermission()) {
            _hasMicPermission.value = false
            _aiErrorMessage.value = "Se requiere permiso de micrófono para usar el control por voz."
            return
        }
        _aiErrorMessage.value = null
        voiceEngine.clearError()
        voiceEngine.startListening(languageTag = settingsStateFlow.value.voiceLanguageTag) { transcript ->
            processUserPrompt(transcript, fromVoice = true, allowContinuousLoop = allowContinuousLoop)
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
        processUserPrompt(clean, fromVoice = false, allowContinuousLoop = false)
    }

    fun launchDjSessionPreset(preset: DjSessionPreset) {
        viewModelScope.launch {
            userPreferences.setDjActiveSessionMood(preset.title)
            syncProfileToCloud()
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
            _lastActionReport.value = report
            speakIfEnabled(report.message, continueLoop = false)
            return
        }
        processUserPrompt(
            "Pon canciones parecidas a \"${current.title}\" de ${current.artist} y explica brevemente la conexión musical.",
            fromVoice = false,
            allowContinuousLoop = false
        )
    }

    private fun processUserPrompt(
        userText: String,
        fromVoice: Boolean,
        allowContinuousLoop: Boolean
    ) {
        viewModelScope.launch {
            _isAiBusy.value = true
            _aiErrorMessage.value = null
            voiceEngine.setProcessing()

            appendMessage(DjChatMessage(isUser = true, text = userText))

            val settings = settingsStateFlow.value
            val memory = cloudMemoryFlow.value
            val apps = _installedApps.value.ifEmpty {
                musicAppManager.detectCompatibleApps().also { _installedApps.value = it }
            }
            val selectedApp = apps.firstOrNull { it.packageName == settings.defaultPlayerPackage }
                ?: apps.firstOrNull { it.isInstalled }
                ?: apps.firstOrNull()

            val context = DjConversationContext(
                selectedAppName = selectedApp?.displayName ?: "YouTube Music",
                availableAppsSummary = apps.joinToString("; ") {
                    "${it.displayName} (${if (it.isInstalled) "instalada" else "no instalada"})"
                },
                currentTrackSummary = playbackController.playbackState.value.summaryForAi(),
                activeSessionMood = settings.djActiveSessionMood,
                favoriteArtists = memory.artists.map { it.name },
                favoriteGenres = memory.genres.map { it.name },
                recentRequests = memory.history.take(10).map { it.resolvedQuery.ifBlank { it.userPrompt } },
                avoidRepeats = settings.djAvoidRepeats,
                explainRecommendations = settings.djExplainRecommendations,
                djEnergyLevel = settings.djEnergyLevel
            )

            when (val outcome = geminiAssistant.interpretUserMessage(userText, context)) {
                is DjAssistantOutcome.Error -> {
                    _isAiBusy.value = false
                    _aiErrorMessage.value = outcome.message
                    voiceEngine.setIdle()
                    appendMessage(
                        DjChatMessage(
                            isUser = false,
                            text = outcome.message,
                            isError = true
                        )
                    )
                }

                is DjAssistantOutcome.Success -> {
                    val parsed = outcome.parsed
                    _isAiBusy.value = false
                    _lastDjReason.value = parsed.djReason

                    var targetApp = selectedApp
                    val requestedPlatform = when (parsed.targetPlatform) {
                        "YOUTUBE_MUSIC" -> MusicPlatform.YOUTUBE_MUSIC
                        "SPOTIFY" -> MusicPlatform.SPOTIFY
                        "BEATCHORD" -> MusicPlatform.BEATCHORD
                        else -> null
                    }
                    if (requestedPlatform != null) {
                        val matched = apps.firstOrNull { it.platform == requestedPlatform }
                        if (matched != null) {
                            targetApp = matched
                            userPreferences.setDefaultPlayerPackage(matched.packageName)
                            syncProfileToCloud()
                        }
                    }

                    var actionReport: ActionReport? = null
                    var resolvedQuery = parsed.searchQuery

                    when (parsed.intentType) {
                        DjIntentType.SWITCH_PLAYER -> {
                            actionReport = if (targetApp != null) {
                                if (parsed.searchQuery.isNotBlank()) {
                                    musicSearchEngine.executeSearch(
                                        musicSearchEngine.buildSearchRequest(parsed, userText),
                                        targetApp
                                    )
                                } else if (targetApp.isInstalled) {
                                    musicAppManager.openApp(targetApp)
                                } else {
                                    ActionReport(
                                        status = ActionStatus.NOT_SUPPORTED,
                                        message = "${targetApp.displayName} seleccionado como destino, pero no está instalado en este teléfono.",
                                        targetAppName = targetApp.displayName
                                    )
                                }
                            } else {
                                ActionReport(
                                    status = ActionStatus.NOT_SUPPORTED,
                                    message = "No se encontró el reproductor solicitado."
                                )
                            }
                        }

                        DjIntentType.PLAYBACK_CONTROL, DjIntentType.VOLUME_CONTROL -> {
                            actionReport = executePlaybackAction(parsed.playbackAction)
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
                                    actionReport = musicSearchEngine.executeSearch(req, targetApp)
                                    userPreferences.setLastUsedPlayerPackage(targetApp.packageName)
                                }
                            }
                        }
                    }

                    if (parsed.mood.isNotBlank() && parsed.intentType == DjIntentType.DJ_SESSION) {
                        userPreferences.setDjActiveSessionMood(parsed.mood)
                        syncProfileToCloud()
                    }

                    if (settings.memoryEnabled) {
                        if (parsed.detectedFavoriteArtist.isNotBlank()) {
                            handleMutationResult(
                                firestoreRepository.addFavoriteArtist(parsed.detectedFavoriteArtist, parsed.genre)
                            )
                        }
                        if (parsed.detectedFavoriteGenre.isNotBlank()) {
                            handleMutationResult(
                                firestoreRepository.addFavoriteGenre(parsed.detectedFavoriteGenre, parsed.decadeOrEra)
                            )
                        }
                        handleMutationResult(
                            firestoreRepository.recordRequest(
                                userPrompt = userText,
                                djReply = parsed.assistantReply,
                                resolvedQuery = resolvedQuery,
                                targetAppName = targetApp?.displayName ?: "Famous DJ",
                                actionStatusLabel = actionReport?.status?.labelEs ?: "Conversación",
                                genreTag = parsed.genre.ifBlank { parsed.mood }
                            )
                        )
                    }

                    _activeCandidates.value = parsed.candidates
                    if (actionReport != null) {
                        _lastActionReport.value = actionReport
                    }

                    val spokenText = if (parsed.intentType == DjIntentType.QUERY_CURRENT_TRACK && actionReport != null) {
                        actionReport.message
                    } else {
                        parsed.assistantReply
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

                    val shouldContinue = fromVoice &&
                        allowContinuousLoop &&
                        settings.continuousConversationEnabled &&
                        (parsed.intentType == DjIntentType.ASK_CLARIFICATION ||
                            parsed.needsDisambiguation ||
                            parsed.intentType == DjIntentType.CONVERSATION)

                    speakIfEnabled(spokenText, continueLoop = shouldContinue)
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
        _lastActionReport.value = report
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
        appendMessage(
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
        _lastActionReport.value = report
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
            _lastActionReport.value = ActionReport(
                status = ActionStatus.EXECUTED,
                message = "${app.displayName} seleccionado como reproductor predeterminado.",
                targetAppName = app.displayName
            )
        }
    }

    fun openExternalApp(app: InstalledMusicApp) {
        val report = musicAppManager.openApp(app)
        _lastActionReport.value = report
    }

    fun togglePlayPause() {
        _lastActionReport.value = playbackController.togglePlayPause()
    }

    fun skipNext() {
        _lastActionReport.value = playbackController.skipToNext()
    }

    fun skipPrevious() {
        _lastActionReport.value = playbackController.skipToPrevious()
    }

    fun volumeUp() {
        _lastActionReport.value = playbackController.volumeUp()
    }

    fun volumeDown() {
        _lastActionReport.value = playbackController.volumeDown()
    }

    fun openNotificationListenerSettings() {
        _lastActionReport.value = playbackController.openNotificationListenerSettings()
    }

    private fun executePlaybackAction(action: String): ActionReport {
        return when (action.uppercase()) {
            "PLAY", "RESUME" -> playbackController.play()
            "PAUSE" -> playbackController.pause()
            "NEXT" -> playbackController.skipToNext()
            "PREVIOUS" -> playbackController.skipToPrevious()
            "VOLUME_UP" -> playbackController.volumeUp()
            "VOLUME_DOWN" -> playbackController.volumeDown()
            else -> playbackController.togglePlayPause()
        }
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

    private fun appendMessage(message: DjChatMessage) {
        _chatMessages.value = (_chatMessages.value + message).takeLast(40)
    }

    fun clearChatConversation() {
        geminiAssistant.clearConversationContext()
        _activeCandidates.value = emptyList()
        _chatMessages.value = listOf(
            DjChatMessage(
                isUser = false,
                text = "Conversación reiniciada. ¿Qué música ponemos ahora?"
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
        addFavoriteTrack(pb.title, pb.artist, pb.album)
        _lastActionReport.value = ActionReport(
            status = ActionStatus.EXECUTED,
            message = "\"${pb.title}\" guardada en Favoritos en la nube."
        )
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
            _lastActionReport.value = ActionReport(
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
        syncProfileToCloud()
    }

    private suspend fun syncProfileToCloud() {
        handleMutationResult(firestoreRepository.syncUserProfile(settingsStateFlow.value))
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
        return if (namePrefix != null) "$base, $namePrefix" else "$base, cabina lista"
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
        playbackController.release()
    }
}
