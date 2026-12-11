package com.example

import com.example.ai.DjIntentType
import com.example.music.ActionStatus
import com.example.music.CurrentPlaybackState
import com.example.music.MusicPlatform
import com.example.music.PlaylistManager
import com.example.ui.DjAssistantStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `dj intent parsing maps known and unknown intents safely`() {
        assertEquals(DjIntentType.PLAY_SEARCH, DjIntentType.fromRaw("PLAY_SEARCH"))
        assertEquals(DjIntentType.SWITCH_PLAYER, DjIntentType.fromRaw("switch_player"))
        assertEquals(DjIntentType.DJ_SESSION, DjIntentType.fromRaw("DJ_SESSION"))
        assertEquals(DjIntentType.CONVERSATION, DjIntentType.fromRaw("unknown_value"))
    }

    @Test
    fun `playlist manager exposes all 10 requested dj session presets`() {
        val manager = PlaylistManager()
        val ids = manager.djSessionPresets.map { it.id }.toSet()
        assertEquals(10, manager.djSessionPresets.size)
        assertTrue("norteno_clasico" in ids)
        assertTrue("banda" in ids)
        assertTrue("romantica" in ids)
        assertTrue("reunion" in ids)
        assertTrue("trabajo" in ids)
        assertTrue("viaje" in ids)
        assertTrue("noventas" in ids)
        assertTrue("rock_espanol" in ids)
        assertTrue("fiesta" in ids)
        assertTrue("instrumental" in ids)
    }

    @Test
    fun `action status exposes all five honest execution states in spanish`() {
        assertEquals("Ejecutada", ActionStatus.EXECUTED.labelEs)
        assertEquals("Enviada a otra aplicación", ActionStatus.SENT_TO_APP.labelEs)
        assertEquals("Abierta como búsqueda", ActionStatus.OPENED_AS_SEARCH.labelEs)
        assertEquals("No compatible", ActionStatus.NOT_SUPPORTED.labelEs)
        assertEquals("Pendiente de autorización", ActionStatus.PENDING_AUTHORIZATION.labelEs)
    }

    @Test
    fun `current playback state summarizes authorization and active track accurately`() {
        val unauthorized = CurrentPlaybackState(hasSessionAccess = false)
        assertFalse(unauthorized.hasTrackInfo)
        assertTrue(unauthorized.summaryForAi().contains("autorización", ignoreCase = true))

        val active = CurrentPlaybackState(
            title = "Amor Eterno",
            artist = "Juan Gabriel",
            appName = "YouTube Music",
            isPlaying = true,
            hasSessionAccess = true
        )
        assertTrue(active.hasTrackInfo)
        assertTrue(active.summaryForAi().contains("Amor Eterno"))
        assertTrue(active.summaryForAi().contains("YouTube Music"))
    }

    @Test
    fun `platforms and assistant statuses have clear spanish labels`() {
        assertEquals("YouTube Music", MusicPlatform.YOUTUBE_MUSIC.displayName)
        assertEquals("BeatChord", MusicPlatform.BEATCHORD.displayName)
        assertEquals("Spotify", MusicPlatform.SPOTIFY.displayName)
        assertEquals("Listo para escuchar", DjAssistantStatus.READY.label)
    }
}
