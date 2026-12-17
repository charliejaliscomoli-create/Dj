package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.FirestoreMusicRepository
import com.example.ui.FamousDjViewModel
import com.example.ui.screens.AboutPermissionsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ConnectedAppsScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryHubScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.PreferencesScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceDjScreen
import com.example.ui.theme.DeckSurface
import com.example.ui.theme.FamousDjTheme
import com.example.ui.theme.NeonCyanGlow
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioMidnight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object FamousRoutes {
    const val HOME = "home"
    const val VOICE_DJ = "voice_dj"
    const val SEARCH = "search"
    const val NOW_PLAYING = "now_playing"
    const val LIBRARY = "library"
    const val PLAYLISTS = "playlists"
    const val FAVORITES = "favorites"
    const val HISTORY = "history"
    const val APPS = "connected_apps"
    const val PREFERENCES = "preferences"
    const val SETTINGS = "settings"
    const val ABOUT = "about_permissions"
    const val EQUALIZER = "equalizer"
}

private data class TopTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TOP_TABS = listOf(
    TopTab(FamousRoutes.HOME, "Inicio", Icons.Rounded.Home, Icons.Outlined.Home, "tab_home"),
    TopTab(FamousRoutes.VOICE_DJ, "DJ Voz", Icons.Rounded.Mic, Icons.Outlined.Mic, "tab_voice_dj"),
    TopTab(FamousRoutes.SEARCH, "Buscar", Icons.Rounded.Search, Icons.Outlined.Search, "tab_search"),
    TopTab(FamousRoutes.NOW_PLAYING, "Sesión", Icons.Rounded.Album, Icons.Outlined.Album, "tab_now_playing"),
    TopTab(FamousRoutes.LIBRARY, "Cabina", Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic, "tab_library")
)

class MainActivity : ComponentActivity() {
    private val pendingVoiceLaunchNonce = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)
        if (intent?.getBooleanExtra(EXTRA_START_VOICE, false) == true) {
            pendingVoiceLaunchNonce.intValue += 1
            intent?.removeExtra(EXTRA_START_VOICE)
        }

        enableEdgeToEdge()
        setContent {
            FamousDjTheme {
                AppContent(voiceLaunchNonce = pendingVoiceLaunchNonce.intValue)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_VOICE, false)) {
            pendingVoiceLaunchNonce.intValue += 1
            intent.removeExtra(EXTRA_START_VOICE)
        }
    }

    companion object {
        const val EXTRA_START_VOICE = "com.example.extra.START_VOICE"
    }
}

@Composable
fun AppContent(voiceLaunchNonce: Int = 0) {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            FamousDjApp(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                userDisplayName = user.displayName.orEmpty(),
                voiceLaunchNonce = voiceLaunchNonce
            )
        }
    }
}

@Composable
fun FamousDjApp(
    currentUserId: String,
    userEmail: String,
    userDisplayName: String,
    voiceLaunchNonce: Int = 0
) {
    val viewModel: FamousDjViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                FamousDjViewModel(
                    appContext = app.applicationContext,
                    firestoreRepository = FirestoreMusicRepository(db),
                    currentUserId = currentUserId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName
                )
            }
        }
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    var showMicRationale by remember { mutableStateOf(false) }
    var pendingActionAfterMic by remember { mutableStateOf("LISTEN") }
    var pendingPostNotifAction by remember { mutableStateOf("PANEL") }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingPostNotifAction == "BG_WAKE") {
                viewModel.setBackgroundWakeAbrilEnabled(true)
            } else {
                viewModel.setNotificationPanelEnabled(true)
            }
        } else {
            viewModel.onNotificationPermissionDenied()
        }
    }

    val hasPostNotificationPermission: () -> Boolean = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onMicPermissionResult(granted)
        if (granted) {
            if (pendingActionAfterMic == "BG_WAKE") {
                if (hasPostNotificationPermission()) {
                    viewModel.setBackgroundWakeAbrilEnabled(true)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pendingPostNotifAction = "BG_WAKE"
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                viewModel.startVoiceCommand()
            }
        }
    }

    val speechDialogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val transcript = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
            if (!transcript.isNullOrEmpty()) {
                viewModel.processVoiceTranscript(transcript)
            }
        }
    }

    DisposableEffect(viewModel) {
        viewModel.setSystemSpeechFallbackHandler { languageTag ->
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con Abril...")
            }
            val resolved = speechIntent.resolveActivity(context.packageManager)
            if (resolved != null) {
                runCatching { speechDialogLauncher.launch(speechIntent) }
                    .onFailure { viewModel.reportVoiceUnavailable() }
            } else {
                viewModel.reportVoiceUnavailable()
            }
        }
        onDispose {
            viewModel.setSystemSpeechFallbackHandler(null)
        }
    }

    val requestMicAndListen: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startVoiceCommand()
        } else {
            pendingActionAfterMic = "LISTEN"
            showMicRationale = true
        }
    }

    LaunchedEffect(voiceLaunchNonce) {
        if (voiceLaunchNonce > 0) {
            requestMicAndListen()
        }
    }

    val handleToggleNotificationPanel: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setNotificationPanelEnabled(false)
        } else if (hasPostNotificationPermission()) {
            viewModel.setNotificationPanelEnabled(true)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingPostNotifAction = "PANEL"
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val handleToggleBackgroundWakeAbril: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setBackgroundWakeAbrilEnabled(false)
        } else {
            val micGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!micGranted) {
                pendingActionAfterMic = "BG_WAKE"
                showMicRationale = true
            } else if (hasPostNotificationPermission()) {
                viewModel.setBackgroundWakeAbrilEnabled(true)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pendingPostNotifAction = "BG_WAKE"
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        viewModel.setAppInForeground(true)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.setAppInForeground(false)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemState()
    }

    val showTopChrome = currentDestination?.route in TOP_TABS.map { it.route }

    val navigateToTopTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showTopChrome && !useNavigationRail) {
                    NavigationBar(
                        containerColor = StudioMidnight,
                        contentColor = TextPrimary
                    ) {
                        TOP_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = NeonCyanGlow,
                                    selectedTextColor = NeonCyanGlow,
                                    indicatorColor = NeonViolet.copy(alpha = 0.25f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopChrome && useNavigationRail) {
                    NavigationRail(
                        containerColor = StudioMidnight,
                        contentColor = TextPrimary
                    ) {
                        TOP_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTopTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = NeonCyanGlow,
                                    selectedTextColor = NeonCyanGlow,
                                    indicatorColor = NeonViolet.copy(alpha = 0.25f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = FamousRoutes.HOME,
                        modifier = Modifier.widthIn(max = 860.dp)
                    ) {
                        composable(FamousRoutes.HOME) {
                            HomeScreen(
                                uiState = uiState,
                                onRequestMicAndListen = requestMicAndListen,
                                onCancelListening = viewModel::cancelVoiceListening,
                                onStopSpeaking = viewModel::stopDjSpeaking,
                                onSelectPlayer = viewModel::selectDefaultPlayer,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::skipNext,
                                onPrevious = viewModel::skipPrevious,
                                onVolumeDown = viewModel::volumeDown,
                                onVolumeUp = viewModel::volumeUp,
                                onLaunchPreset = viewModel::launchDjSessionPreset,
                                onSelectCandidate = viewModel::executeCandidateSearch,
                                onSaveCandidate = viewModel::saveCandidateAsFavorite,
                                onSaveSetlist = viewModel::saveActiveCandidatesAsPlaylist,
                                onProposeNextTrack = viewModel::requestNextDjProposal,
                                onQueryCurrentTrack = viewModel::queryCurrentTrackQuick,
                                onCuratedSetlist = viewModel::requestCuratedSetlist,
                                onGenreBridge = viewModel::requestGenreBridge,
                                onTrackStory = viewModel::requestCurrentTrackStory,
                                onDismissError = viewModel::dismissErrorBanner,
                                onOpenNotificationSettings = viewModel::openNotificationListenerSettings,
                                onNavigateToVoiceDj = { navigateToTopTab(FamousRoutes.VOICE_DJ) },
                                onNavigateToHistory = { navController.navigate(FamousRoutes.HISTORY) },
                                onNavigateToApps = { navController.navigate(FamousRoutes.APPS) },
                                onNavigateToNowPlaying = { navigateToTopTab(FamousRoutes.NOW_PLAYING) },
                                onNavigateToEqualizer = { navController.navigate(FamousRoutes.EQUALIZER) },
                                onToggleNotificationPanel = handleToggleNotificationPanel,
                                onToggleBackgroundWakeAbril = handleToggleBackgroundWakeAbril
                            )
                        }

                        composable(FamousRoutes.VOICE_DJ) {
                            VoiceDjScreen(
                                uiState = uiState,
                                onRequestMicAndListen = requestMicAndListen,
                                onCancelListening = viewModel::cancelVoiceListening,
                                onStopSpeaking = viewModel::stopDjSpeaking,
                                onSendTextPrompt = viewModel::sendTextPrompt,
                                onSelectCandidate = viewModel::executeCandidateSearch,
                                onSaveCandidate = viewModel::saveCandidateAsFavorite,
                                onToggleContinuousMode = viewModel::setContinuousConversation,
                                onClearConversation = viewModel::clearChatConversation,
                                onQueryCurrentTrack = viewModel::queryCurrentTrackQuick,
                                onCuratedSetlist = viewModel::requestCuratedSetlist,
                                onGenreBridge = viewModel::requestGenreBridge,
                                onTrackStory = viewModel::requestCurrentTrackStory,
                                onDismissError = viewModel::dismissErrorBanner,
                                onToggleBackgroundWakeAbril = handleToggleBackgroundWakeAbril
                            )
                        }

                        composable(FamousRoutes.SEARCH) {
                            SearchScreen(
                                uiState = uiState,
                                onInterpretWithAi = viewModel::sendTextPrompt,
                                onDirectPlayerSearch = { q -> viewModel.executeDirectSearch(q) },
                                onSelectPlayer = viewModel::selectDefaultPlayer,
                                onSelectCandidate = viewModel::executeCandidateSearch,
                                onSaveCandidate = viewModel::saveCandidateAsFavorite
                            )
                        }

                        composable(FamousRoutes.NOW_PLAYING) {
                            NowPlayingScreen(
                                uiState = uiState,
                                onRefreshSession = viewModel::refreshSystemState,
                                onOpenNotificationSettings = viewModel::openNotificationListenerSettings,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::skipNext,
                                onPrevious = viewModel::skipPrevious,
                                onVolumeDown = viewModel::volumeDown,
                                onVolumeUp = viewModel::volumeUp,
                                onSaveFavorite = viewModel::saveCurrentTrackAsFavorite,
                                onFindSimilar = viewModel::requestSimilarToCurrent,
                                onProposeNext = viewModel::requestNextDjProposal,
                                onTrackStory = viewModel::requestCurrentTrackStory,
                                onStartSleepTimer = viewModel::startSleepTimer,
                                onCancelSleepTimer = viewModel::cancelSleepTimer,
                                onSelectCandidate = viewModel::executeCandidateSearch,
                                onSaveCandidate = viewModel::saveCandidateAsFavorite,
                                onOpenEqualizer = { navController.navigate(FamousRoutes.EQUALIZER) },
                                onTuneEqWithAi = viewModel::tuneEqWithAiNow
                            )
                        }

                        composable(FamousRoutes.LIBRARY) {
                            LibraryHubScreen(
                                uiState = uiState,
                                onOpenPlaylists = { navController.navigate(FamousRoutes.PLAYLISTS) },
                                onOpenFavorites = { navController.navigate(FamousRoutes.FAVORITES) },
                                onOpenHistory = { navController.navigate(FamousRoutes.HISTORY) },
                                onOpenApps = { navController.navigate(FamousRoutes.APPS) },
                                onOpenPreferences = { navController.navigate(FamousRoutes.PREFERENCES) },
                                onOpenSettings = { navController.navigate(FamousRoutes.SETTINGS) },
                                onOpenAbout = { navController.navigate(FamousRoutes.ABOUT) },
                                onOpenEqualizer = { navController.navigate(FamousRoutes.EQUALIZER) }
                            )
                        }

                        composable(FamousRoutes.PLAYLISTS) {
                            PlaylistsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onLaunchPreset = viewModel::launchDjSessionPreset,
                                onSearchPlaylist = { q -> viewModel.executeDirectSearch(q) },
                                onAddPlaylist = viewModel::addPreferredPlaylist,
                                onUpdatePlaylist = viewModel::updatePreferredPlaylist,
                                onDeletePlaylist = viewModel::deletePreferredPlaylist,
                                onLoadMorePlaylists = viewModel::loadMorePlaylists
                            )
                        }

                        composable(FamousRoutes.FAVORITES) {
                            FavoritesScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onSearchQuery = { q -> viewModel.executeDirectSearch(q) },
                                onAddArtist = viewModel::addFavoriteArtist,
                                onUpdateArtist = viewModel::updateFavoriteArtist,
                                onDeleteArtist = viewModel::deleteFavoriteArtist,
                                onAddGenre = viewModel::addFavoriteGenre,
                                onUpdateGenre = viewModel::updateFavoriteGenre,
                                onDeleteGenre = viewModel::deleteFavoriteGenre,
                                onAddTrack = viewModel::addFavoriteTrack,
                                onUpdateTrack = viewModel::updateFavoriteTrack,
                                onDeleteTrack = viewModel::deleteFavoriteTrack,
                                onLoadMoreArtists = viewModel::loadMoreArtists,
                                onLoadMoreGenres = viewModel::loadMoreGenres,
                                onLoadMoreTracks = viewModel::loadMoreTracks
                            )
                        }

                        composable(FamousRoutes.HISTORY) {
                            HistoryScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onReplayQuery = { q -> viewModel.executeDirectSearch(q) },
                                onDeleteItem = viewModel::deleteHistoryItem,
                                onClearAll = viewModel::clearHistory,
                                onLoadMoreHistory = viewModel::loadMoreHistory,
                                onSelectAppFilter = viewModel::setHistoryAppFilter
                            )
                        }

                        composable(FamousRoutes.APPS) {
                            ConnectedAppsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onRefreshApps = viewModel::refreshSystemState,
                                onSelectDefaultApp = viewModel::selectDefaultPlayer,
                                onOpenApp = viewModel::openExternalApp
                            )
                        }

                        composable(FamousRoutes.PREFERENCES) {
                            PreferencesScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onToggleMemory = viewModel::setMemoryEnabled,
                                onToggleExplain = viewModel::setDjExplainRecommendations,
                                onToggleAvoidRepeats = viewModel::setDjAvoidRepeats,
                                onSelectEnergy = viewModel::setDjEnergyLevel,
                                onClearAllMemory = viewModel::clearAllMemory
                            )
                        }

                        composable(FamousRoutes.SETTINGS) {
                            SettingsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onToggleTts = viewModel::setVoiceTtsEnabled,
                                onSpeechRateChange = viewModel::setVoiceSpeechRate,
                                onToggleContinuous = viewModel::setContinuousConversation,
                                onRequestMicPermission = requestMicAndListen,
                                onOpenNotificationAccess = viewModel::openNotificationListenerSettings,
                                onResetPreferences = viewModel::resetPreferences,
                                onSignOut = {
                                    signOut(credentialManager = credentialManager, scope = scope)
                                },
                                onToggleNotificationPanel = handleToggleNotificationPanel,
                                onToggleBackgroundWakeAbril = handleToggleBackgroundWakeAbril,
                                onOpenEqualizer = { navController.navigate(FamousRoutes.EQUALIZER) }
                            )
                        }

                        composable(FamousRoutes.EQUALIZER) {
                            EqualizerScreen(
                                uiState = uiState,
                                eqState = uiState.eqState,
                                onBack = { navController.popBackStack() },
                                onToggleEqEnabled = viewModel::setEqEnabled,
                                onToggleAiAuto = viewModel::setEqAiAutoEnabled,
                                onTuneWithAiNow = viewModel::tuneEqWithAiNow,
                                onApplyPreset = viewModel::applyEqPreset,
                                onBandChange = viewModel::setEqBandDb,
                                onBassBoostChange = viewModel::setEqBassBoost,
                                onVirtualizerChange = viewModel::setEqVirtualizer
                            )
                        }

                        composable(FamousRoutes.ABOUT) {
                            AboutPermissionsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onOpenNotificationAccess = viewModel::openNotificationListenerSettings
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            containerColor = DeckSurface,
            title = { Text("Permiso de micrófono para Abril") },
            text = {
                Text(
                    "Abril necesita acceso al micrófono para escuchar tus comandos cuando tocas el botón o cuando activas explícitamente el modo en segundo plano con el panel de notificaciones visible."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMicRationale = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                ) {
                    Text("Permitir micrófono")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) {
                    Text("Ahora no")
                }
            }
        )
    }
}
