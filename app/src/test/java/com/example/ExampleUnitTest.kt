package com.example

import com.example.ai.AiEqProfileResponse
import com.example.ai.DjCandidateOption
import com.example.ai.DjIntentType
import com.example.ai.DjParsedResponse
import com.example.ai.GeminiAssistant
import com.example.ai.LocalCommandParser
import com.example.audio.AiEqualizerEngine
import com.example.audio.EqPresetsCatalog
import com.example.music.ActionStatus
import com.example.music.CurrentPlaybackState
import com.example.music.InstalledMusicApp
import com.example.music.MusicPlatform
import com.example.music.MusicSearchEngine
import com.example.music.PlaylistManager
import com.example.ui.DjAssistantStatus
import com.example.ui.components.formatDurationMs
import com.example.voice.AbrilWakeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

        val punctuatedWakeOnly = AbrilWakeParser.extractWakeCommand("¡Oye, Abril!")
        assertTrue(punctuatedWakeOnly.wakeDetected)
        assertTrue(punctuatedWakeOnly.wakeOnly)
        assertEquals("", punctuatedWakeOnly.commandText)

        val trailingWake = AbrilWakeParser.extractWakeCommand("Pon canciones de José José, Abril")
        assertTrue(trailingWake.wakeDetected)
        assertFalse(trailingWake.wakeOnly)
        assertEquals("Pon canciones de José José", trailingWake.commandText)

        val wakeOnly = AbrilWakeParser.extractWakeCommand("Hey April")
        assertTrue(wakeOnly.wakeDetected)
        assertTrue(wakeOnly.wakeOnly)
        assertEquals("", wakeOnly.commandText)

        val ambient = AbrilWakeParser.extractWakeCommand("estoy platicando con un amigo sobre fútbol")
        assertFalse(ambient.wakeDetected)

        val singerName = AbrilWakeParser.extractWakeCommand("pon canciones de Juan Gabriel")
        assertFalse(singerName.wakeDetected)
    }

    @Test
    fun `local command parser handles instant commands without confusing eq and volume`() {
        val pause = LocalCommandParser.parseFastPath("Pausa la música")
        assertNotNull(pause)
        assertEquals(DjIntentType.PLAYBACK_CONTROL, pause!!.parsed.intentType)
        assertEquals("PAUSE", pause.parsed.playbackAction)

        val next = LocalCommandParser.parseFastPath("Cambia de canción")
        assertNotNull(next)
        assertEquals("NEXT", next!!.parsed.playbackAction)

        val volUp = LocalCommandParser.parseFastPath("Súbele al volumen")
        assertNotNull(volUp)
        assertEquals(DjIntentType.VOLUME_CONTROL, volUp!!.parsed.intentType)
        assertEquals(2, volUp.volumeDeltaSteps)

        val volPct = LocalCommandParser.parseFastPath("Pon el volumen al 65%")
        assertNotNull(volPct)
        assertEquals(65, volPct!!.volumeTargetPercent)

        val eqBass = LocalCommandParser.parseFastPath("Sube los bajos")
        assertNotNull(eqBass)
        assertEquals(DjIntentType.EQ_CONTROL, eqBass!!.parsed.intentType)
        assertEquals("MORE_BASS", eqBass.parsed.eqPresetHint)

        val switchSpotify = LocalCommandParser.parseFastPath("Cambia a Spotify")
        assertNotNull(switchSpotify)
        assertEquals(DjIntentType.SWITCH_PLAYER, switchSpotify!!.parsed.intentType)
        assertEquals("SPOTIFY", switchSpotify.parsed.targetPlatform)

        val conversational = LocalCommandParser.parseFastPath("Pon música norteña para una reunión")
        assertNull(conversational)
    }

    @Test
    fun `local command parser fallback extracts clean search query and target platform`() {
        val apps = listOf(
            InstalledMusicApp("com.spotify.music", "Spotify", MusicPlatform.SPOTIFY, true, true, true, ""),
            InstalledMusicApp("com.deezer.app", "Deezer", MusicPlatform.OTHER, true, true, false, "")
        )
        val spotifySearch = LocalCommandParser.parseFallback("Pon Los Cadetes de Linares en Spotify", apps)
        assertNotNull(spotifySearch)
        assertEquals(DjIntentType.PLAY_SEARCH, spotifySearch!!.parsed.intentType)
        assertEquals("Los Cadetes de Linares", spotifySearch.parsed.searchQuery)
        assertEquals("SPOTIFY", spotifySearch.parsed.targetPlatform)

        val deezerSearch = LocalCommandParser.parseFallback("Reproduce rock en español en Deezer", apps)
        assertNotNull(deezerSearch)
        assertEquals("OTHER", deezerSearch!!.parsed.targetPlatform)
        assertEquals("Deezer", deezerSearch.matchedAppDisplayName)
        assertEquals("rock en español", deezerSearch.parsed.searchQuery)
    }

    @Test
    fun `gemini assistant extractJsonObject strips markdown fences cleanly`() {
        val wrapped = """
            ```json
            {"assistantReply": "Listo", "intentType": "PLAY_SEARCH"}
            ```
        """.trimIndent()
        val extracted = GeminiAssistant.extractJsonObject(wrapped)
        assertTrue(extracted.startsWith("{"))
        assertTrue(extracted.endsWith("}"))
        assertTrue(extracted.contains("\"PLAY_SEARCH\""))
    }

    @Test
    fun `search engine prefers first candidate query over long conversational prompt`() {
        val parsed = DjParsedResponse(
            assistantReply = "Aquí tienes un setlist.",
            intentType = DjIntentType.DJ_SESSION,
            searchQuery = "",
            songTitle = "",
            artist = "",
            album = "",
            genre = "",
            decadeOrEra = "",
            mood = "",
            playlistName = "",
            targetPlatform = "CURRENT",
            playbackAction = "NONE",
            needsDisambiguation = false,
            djReason = "Progresión sugerida",
            candidates = listOf(
                DjCandidateOption(
                    title = "El Columpio",
                    artist = "Los Rieleros del Norte",
                    eraOrAlbum = "80s",
                    searchQuery = "Los Rieleros del Norte El Columpio",
                    reason = "Clásico"
                )
            ),
            detectedFavoriteArtist = "",
            detectedFavoriteGenre = ""
        )
        val req = MusicSearchEngine.resolveSearchRequest(
            parsed = parsed,
            fallbackRawInput = "Arma un setlist progresivo de 4 canciones para mi sesión"
        )
        assertEquals("Los Rieleros del Norte El Columpio", req.query)
        assertEquals("El Columpio", req.titleHint)
        assertEquals("Los Rieleros del Norte", req.artistHint)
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
