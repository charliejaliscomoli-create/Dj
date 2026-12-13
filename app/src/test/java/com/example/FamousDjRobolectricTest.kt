package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.DjIntentType
import com.example.ai.DjParsedResponse
import com.example.data.FamousDatabase
import com.example.data.MusicMemory
import com.example.music.ActionStatus
import com.example.music.InstalledMusicApp
import com.example.music.MusicAppManager
import com.example.music.MusicPlatform
import com.example.music.MusicSearchEngine
import com.example.music.PlaybackController
import com.example.music.PlaylistManager
import com.example.ui.FamousDjUiState
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.FamousDjTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FamousDjRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `manifest declares required permissions without broad storage or query all`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(Manifest.permission.INTERNET in permissions)
        assertTrue(Manifest.permission.RECORD_AUDIO in permissions)
        assertFalse(Manifest.permission.QUERY_ALL_PACKAGES in permissions)
        assertFalse(Manifest.permission.READ_EXTERNAL_STORAGE in permissions)
    }

    @Test
    fun `music app manager detects youtube music beatChord and spotify slots`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = MusicAppManager(context)
        val apps = manager.detectCompatibleApps()

        assertTrue(apps.any { it.platform == MusicPlatform.YOUTUBE_MUSIC })
        assertTrue(apps.any { it.platform == MusicPlatform.BEATCHORD })
        assertTrue(apps.any { it.platform == MusicPlatform.SPOTIFY })
    }

    @Test
    fun `search engine builds normalized query and opens youtube music web fallback cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPkg = shadowOf(context.packageManager)
        val ytWebIntent = Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("https://music.youtube.com/search?q=Los+Cadetes+de+Linares")
        )
        shadowPkg.addResolveInfoForIntent(
            ytWebIntent,
            android.content.pm.ResolveInfo().apply {
                activityInfo = android.content.pm.ActivityInfo().apply {
                    packageName = "com.android.chrome"
                    name = "ChromeActivity"
                }
            }
        )

        val manager = MusicAppManager(context)
        val engine = MusicSearchEngine(manager)

        val parsed = DjParsedResponse(
            assistantReply = "Buscando Los Cadetes de Linares.",
            intentType = DjIntentType.PLAY_SEARCH,
            searchQuery = "Los Cadetes de Linares",
            songTitle = "",
            artist = "Los Cadetes de Linares",
            album = "",
            genre = "Norteño clásico",
            decadeOrEra = "",
            mood = "",
            playlistName = "",
            targetPlatform = "YOUTUBE_MUSIC",
            playbackAction = "NONE",
            needsDisambiguation = false,
            djReason = "Clásico del norteño",
            candidates = emptyList(),
            detectedFavoriteArtist = "",
            detectedFavoriteGenre = ""
        )

        val req = engine.buildSearchRequest(parsed)
        assertEquals("Los Cadetes de Linares", req.query)
        assertEquals("Los Cadetes de Linares", req.artistHint)

        val ytApp = InstalledMusicApp(
            packageName = MusicAppManager.PKG_YOUTUBE_MUSIC,
            displayName = "YouTube Music",
            platform = MusicPlatform.YOUTUBE_MUSIC,
            isInstalled = false,
            supportsMediaSearch = false,
            supportsDeepLink = false,
            notes = ""
        )
        val report = engine.executeSearch(req, ytApp)
        assertEquals(ActionStatus.OPENED_AS_SEARCH, report.status)
    }

    @Test
    fun `playback controller reports pending authorization and executes volume actions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = PlaybackController(context)
        assertFalse(controller.hasNotificationListenerPermission())
        controller.refreshActiveSession()
        assertFalse(controller.playbackState.value.hasSessionAccess)

        val volUpReport = controller.volumeUp()
        assertEquals(ActionStatus.EXECUTED, volUpReport.status)

        val nextReport = controller.skipToNext()
        assertEquals(ActionStatus.SENT_TO_APP, nextReport.status)
    }

    @Test
    fun `music memory persists and clears artists genres tracks playlists and history`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FamousDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val memory = MusicMemory(db)

        memory.addFavoriteArtist("Vicente Fernández", "Ranchera")
        memory.addFavoriteGenre("Norteño clásico", "80s")
        memory.addFavoriteTrack("Amor Eterno", "Juan Gabriel", "1984")
        memory.addPreferredPlaylist("Noche Romántica", "Baladas", "Los Bukis baladas", "YouTube Music")
        memory.recordRequest(
            userPrompt = "Pon algo de Los Bukis",
            djReply = "Abriendo búsqueda de Los Bukis",
            resolvedQuery = "Los Bukis éxitos",
            targetAppName = "YouTube Music",
            actionStatusLabel = ActionStatus.OPENED_AS_SEARCH.labelEs
        )

        val snapshot = memory.memorySnapshotFlow.first()
        assertEquals(1, snapshot.artists.size)
        assertEquals(1, snapshot.genres.size)
        assertEquals(1, snapshot.tracks.size)
        assertEquals(1, snapshot.playlists.size)
        assertEquals(1, snapshot.history.size)

        memory.clearAllMemory()
        val cleared = memory.memorySnapshotFlow.first()
        assertTrue(cleared.artists.isEmpty())
        assertTrue(cleared.history.isEmpty())
        db.close()
    }

    @Test
    fun `home screen renders voice orb, visualizer, status pill, and transport controls`() {
        val presets = PlaylistManager().djSessionPresets
        val sampleState = FamousDjUiState(sessionPresets = presets)

        composeRule.setContent {
            FamousDjTheme {
                HomeScreen(
                    uiState = sampleState,
                    onRequestMicAndListen = {},
                    onCancelListening = {},
                    onStopSpeaking = {},
                    onSelectPlayer = {},
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onVolumeDown = {},
                    onVolumeUp = {},
                    onLaunchPreset = {},
                    onSelectCandidate = {},
                    onSaveCandidate = {},
                    onSaveSetlist = {},
                    onProposeNextTrack = {},
                    onQueryCurrentTrack = {},
                    onCuratedSetlist = {},
                    onGenreBridge = {},
                    onTrackStory = {},
                    onDismissError = {},
                    onOpenNotificationSettings = {},
                    onNavigateToVoiceDj = {},
                    onNavigateToHistory = {},
                    onNavigateToApps = {},
                    onNavigateToNowPlaying = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dj_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("sound_wave_visualizer").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_orb_button").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_play_pause").assertIsDisplayed()
    }
}
