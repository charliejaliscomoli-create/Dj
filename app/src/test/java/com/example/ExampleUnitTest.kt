package com.example

import com.example.ai.AiEqProfileResponse
import com.example.ai.DjIntentType
import com.example.audio.AiEqualizerEngine
import com.example.audio.EqPresetsCatalog
import com.example.music.ActionStatus
import com.example.music.CurrentPlaybackState
import com.example.music.MusicPlatform
import com.example.music.PlaylistManager
import com.example.ui.DjAssistantStatus
import com.example.ui.components.formatDurationMs
import com.example.voice.AbrilWakeParser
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
        assertEquals(DjIntentType.EQ_CONTROL, DjIntentType.fromRaw("EQ_CONTROL"))
        assertEquals(DjIntentType.CONVERSATION, DjIntentType.fromRaw("unknown_value"))
    }

    @Test
    fun `abril wake parser recognizes wake phrases and ignores unrelated ambient speech`() {
        val direct = AbrilWakeParser.extractWakeCommand("Abril pon música norteña clásica")
        assertTrue(direct.wakeDetected)
        assertFalse(direct.wakeOnly)
        assertEquals("pon música norteña clásica", direct.commandText)

        val polite = AbrilWakeParser.extractWakeCommand("Oye Abril, sube el volumen")
        assertTrue(polite.wakeDetected)
        assertFalse(polite.wakeOnly)
        assertEquals("sube el volumen", polite.commandText)

        val wakeOnly = AbrilWakeParser.extractWakeCommand("Hey April")
        assertTrue(wakeOnly.wakeDetected)
        assertTrue(wakeOnly.wakeOnly)
        assertEquals("", wakeOnly.commandText)

        val ambient = AbrilWakeParser.extractWakeCommand("estoy platicando con un amigo sobre fútbol")
        assertFalse(ambient.wakeDetected)
    }

    @Test
    fun `ai equalizer engine matches presets and clamps AI band curves cleanly`() {
        val bandaPreset = EqPresetsCatalog.matchHint("tuba y banda sinaloense")
        assertEquals("banda", bandaPreset?.id)

        val engine = AiEqualizerEngine()
        engine.applyAiProfile(
            AiEqProfileResponse(
                profileName = "Rock Potente IA",
                detectedGenre = "Rock en Español",
                rhythmFeel = "122 BPM enérgico",
                bandsDb = listOf(14f, 2f, -15f, 3f, 5f),
                bassBoostPercent = 120,
                virtualizerPercent = -10,
                explanation = "Curva con graves firmes y guitarras presentes."
            ),
            trackKey = "de musica ligera|soda stereo"
        )

        val eq = engine.state.value
        assertEquals("Rock Potente IA", eq.activeProfileName)
        assertEquals(10f, eq.bandLevelsDb[0], 0.01f)
        assertEquals(-10f, eq.bandLevelsDb[2], 0.01f)
        assertEquals(100, eq.bassBoostPercent)
        assertEquals(0, eq.virtualizerPercent)
        assertEquals("de musica ligera|soda stereo", eq.lastTunedTrackKey)

        engine.adjustBass(increase = false)
        assertEquals(7.5f, engine.state.value.bandLevelsDb[0], 0.01f)
        assertEquals(80, engine.state.value.bassBoostPercent)

        engine.adjustTreble(increase = true)
        assertEquals(7.5f, engine.state.value.bandLevelsDb[4], 0.01f)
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
    fun `livePositionAt estimates elapsed playback clamped to duration`() {
        val playing = CurrentPlaybackState(
            isPlaying = true,
            positionMs = 60_000L,
            durationMs = 120_000L,
            playbackSpeed = 1f,
            lastPositionUpdateMs = 1_000L
        )
        assertEquals(75_000L, playing.livePositionAt(16_000L))
        assertEquals(120_000L, playing.livePositionAt(100_000L))

        val paused = playing.copy(isPlaying = false)
        assertEquals(60_000L, paused.livePositionAt(50_000L))
    }

    @Test
    fun `formatDurationMs formats minutes and hours cleanly`() {
        assertEquals("00:00", formatDurationMs(0L))
        assertEquals("03:45", formatDurationMs(225_000L))
        assertEquals("1:05:09", formatDurationMs(3_909_000L))
    }

    @Test
    fun `platforms and assistant statuses have clear spanish labels`() {
        assertEquals("YouTube Music", MusicPlatform.YOUTUBE_MUSIC.displayName)
        assertEquals("BeatChord", MusicPlatform.BEATCHORD.displayName)
        assertEquals("Spotify", MusicPlatform.SPOTIFY.displayName)
        assertEquals("Abril lista", DjAssistantStatus.READY.label)
    }
}
