package com.example.ai

import com.example.music.InstalledMusicApp
import com.example.music.MusicPlatform
import java.text.Normalizer

data class LocalCommandMatch(
    val parsed: DjParsedResponse,
    val volumeTargetPercent: Int? = null,
    val volumeDeltaSteps: Int? = null,
    val matchedAppDisplayName: String = ""
)

object LocalCommandParser {

    private val PERCENT_REGEX = Regex("""\b(\d{1,3})\s*(?:%|por\s*ciento\b)""")
    private val PLATFORM_SUFFIX_REGEX = Regex(
        """\b(?:en|por|con|desde)\s+(youtube\s+music|yt\s+music|spotify|beatchord|beat\s*chord)\b""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_PLAY_VERBS_REGEX = Regex(
        """^(?:por\s+favor\s+|quiero\s+(?:escuchar|oír|oir|poner)\s+|ponme\s+|pon\s+|reproduce\s+|busca(?:me)?\s+|escuchar\s+|toca(?:me)?\s+|abre\s+)+""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_FILLER_REGEX = Regex(
        """(?:\s+(?:por\s+favor|abril))+$""",
        RegexOption.IGNORE_CASE
    )

    fun parseFastPath(
        rawText: String,
        installedApps: List<InstalledMusicApp> = emptyList()
    ): LocalCommandMatch? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null

        val norm = normalize(trimmed)

        // 1. Volume percentage ("pon el volumen al 60%")
        if (("volumen" in norm || "sonido" in norm) && PERCENT_REGEX.containsMatchIn(norm)) {
            val pct = PERCENT_REGEX.find(norm)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (pct != null) {
                val clamped = pct.coerceIn(0, 100)
                return LocalCommandMatch(
                    parsed = emptyParsed(
                        reply = "Ajustando el volumen al $clamped por ciento.",
                        intent = DjIntentType.VOLUME_CONTROL,
                        playbackAction = if (clamped == 0) "MUTE" else "SET_VOLUME"
                    ),
                    volumeTargetPercent = clamped
                )
            }
        }

        // 2. Mute / Volume up / Volume down (strictly excluding EQ bass/treble commands)
        val mentionsEqBands = "bajo" in norm || "grave" in norm || "agudo" in norm ||
            "brillo" in norm || "ecualizador" in norm || "ecualiza" in norm || "eq" in norm.split(" ")
        if (!mentionsEqBands) {
            when {
                norm in setOf("silencia", "silenciar", "mute", "quita el sonido", "sin sonido", "silencia la musica") -> {
                    return LocalCommandMatch(
                        parsed = emptyParsed("Silenciando el volumen multimedia.", DjIntentType.VOLUME_CONTROL, "MUTE"),
                        volumeTargetPercent = 0
                    )
                }
                norm in setOf("sube el volumen", "subele", "subele mas", "mas volumen", "sube volumen", "subir volumen", "subir el volumen") ||
                    Regex("""^(?:sube(?:le)?(?:\s+un\s+poco)?\s+(?:al\s+|el\s+)?volumen|subele\s+a\s+la\s+musica)$""").matches(norm) -> {
                    return LocalCommandMatch(
                        parsed = emptyParsed("Subiendo el volumen.", DjIntentType.VOLUME_CONTROL, "VOLUME_UP"),
                        volumeDeltaSteps = 2
                    )
                }
                norm in setOf("baja el volumen", "bajale", "menos volumen", "baja volumen", "bajar volumen", "bajar el volumen") ||
                    Regex("""^(?:baja(?:le)?(?:\s+un\s+poco)?\s+(?:al\s+|el\s+)?volumen|bajale\s+a\s+la\s+musica)$""").matches(norm) -> {
                    return LocalCommandMatch(
                        parsed = emptyParsed("Bajando el volumen.", DjIntentType.VOLUME_CONTROL, "VOLUME_DOWN"),
                        volumeDeltaSteps = -2
                    )
                }
            }
        }

        // 3. Playback transport controls
        when {
            Regex("""^(?:pausa|pausar|pon\s+pausa|pausa\s+la\s+musica|deten\s+la\s+musica|detener\s+musica|para\s+la\s+musica|frena\s+la\s+musica)$""").matches(norm) -> {
                return LocalCommandMatch(emptyParsed("Pausando la reproducción.", DjIntentType.PLAYBACK_CONTROL, "PAUSE"))
            }
            Regex("""^(?:continua|continuar|continua\s+reproduciendo|continua\s+la\s+musica|reanuda|reanudar|siguele|sigue\s+reproduciendo|play|reproduce\s+de\s+nuevo)$""").matches(norm) -> {
                return LocalCommandMatch(emptyParsed("Reanudando la música.", DjIntentType.PLAYBACK_CONTROL, "RESUME"))
            }
            Regex("""^(?:siguiente|siguiente\s+cancion|siguiente\s+rola|cambia\s+de\s+cancion|cambia\s+cancion|cambia\s+esta\s+cancion|cambia\s+la\s+rola|salta\s+esta|pasa\s+esta|otra\s+cancion|adelanta)$""").matches(norm) -> {
                return LocalCommandMatch(emptyParsed("Cambiando a la siguiente canción.", DjIntentType.PLAYBACK_CONTROL, "NEXT"))
            }
            Regex("""^(?:anterior|cancion\s+anterior|rola\s+anterior|regresa|regresa\s+a\s+la\s+anterior|regresa\s+la\s+cancion|atras)$""").matches(norm) -> {
                return LocalCommandMatch(emptyParsed("Regresando a la canción anterior.", DjIntentType.PLAYBACK_CONTROL, "PREVIOUS"))
            }
        }

        // 4. Current track query
        if (Regex("""^(?:que\s+cancion\s+esta\s+sonando|que\s+esta\s+sonando|que\s+suena(?:\s+ahora)?|como\s+se\s+llama\s+esta\s+(?:cancion|rola)|que\s+rola\s+es(?:\s+esta)?)$""").matches(norm)) {
            return LocalCommandMatch(emptyParsed("Consultando la canción actual.", DjIntentType.QUERY_CURRENT_TRACK, "NONE"))
        }

        // 5. Direct EQ commands
        if ("ecualizador" in norm || "ecualiza" in norm || "bajos" in norm || "graves" in norm || "agudos" in norm) {
            when {
                Regex("""^(?:apaga|desactiva)\s+(?:el\s+)?ecualizador$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Desactivando el ecualizador.", DjIntentType.EQ_CONTROL, eqPresetHint = "OFF"))
                }
                Regex("""^(?:enciende|activa)\s+(?:el\s+)?ecualizador$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Activando el ecualizador.", DjIntentType.EQ_CONTROL, eqPresetHint = "ON"))
                }
                Regex("""^(?:activa|pon)\s+(?:el\s+)?ecualizador\s+(?:ia|automatico|auto)$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Calibrando el ecualizador inteligente.", DjIntentType.EQ_CONTROL, eqPresetHint = "AUTO_AI"))
                }
                Regex("""^(?:sube|mas|refuerza)\s+(?:los\s+)?(?:bajos|graves)$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Reforzando los graves.", DjIntentType.EQ_CONTROL, eqPresetHint = "MORE_BASS"))
                }
                Regex("""^(?:baja|menos|suaviza)\s+(?:los\s+)?(?:bajos|graves)$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Suavizando los graves.", DjIntentType.EQ_CONTROL, eqPresetHint = "LESS_BASS"))
                }
                Regex("""^(?:sube|mas)\s+(?:los\s+)?(?:agudos|brillo)$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Reforzando los agudos.", DjIntentType.EQ_CONTROL, eqPresetHint = "MORE_TREBLE"))
                }
                Regex("""^(?:baja|menos)\s+(?:los\s+)?(?:agudos|brillo)$""").matches(norm) -> {
                    return LocalCommandMatch(emptyParsed("Suavizando los agudos.", DjIntentType.EQ_CONTROL, eqPresetHint = "LESS_TREBLE"))
                }
            }
        }

        // 6. Pure platform switch ("cambia a YouTube Music", "usa Spotify", "abre BeatChord")
        val pureSwitchMatch = Regex(
            """^(?:cambia(?:te)?\s+a|usa|selecciona|pon\s+como\s+predeterminado|abre)\s+(.+)$"""
        ).find(norm)
        if (pureSwitchMatch != null) {
            val requestedName = pureSwitchMatch.groupValues[1].trim()
            if (" y " !in requestedName && " para " !in requestedName) {
                val (platformCode, appDisplay) = detectPlatformTarget(requestedName, installedApps)
                if (platformCode != null) {
                    val label = appDisplay.ifBlank { platformLabel(platformCode) }
                    return LocalCommandMatch(
                        parsed = emptyParsed(
                            reply = "Cambiando el reproductor a $label.",
                            intent = DjIntentType.SWITCH_PLAYER,
                            targetPlatform = platformCode
                        ),
                        matchedAppDisplayName = appDisplay
                    )
                }
            }
        }

        return null
    }

    fun parseFallback(
        rawText: String,
        installedApps: List<InstalledMusicApp> = emptyList()
    ): LocalCommandMatch? {
        parseFastPath(rawText, installedApps)?.let { return it }

        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null

        val norm = normalize(trimmed)

        // EQ fallback with genre/preset hint
        if ("ecualizador" in norm || "ecualiza" in norm || "bajos" in norm || "graves" in norm || "agudos" in norm) {
            return LocalCommandMatch(
                emptyParsed(
                    reply = "Ajustando el ecualizador según tu instrucción.",
                    intent = DjIntentType.EQ_CONTROL,
                    eqPresetHint = trimmed
                )
            )
        }

        // Extract optional target platform ("en Spotify", "en YouTube Music", etc.)
        var targetPlatform = "CURRENT"
        var matchedDisplay = ""
        var workingQuery = trimmed
        val suffixMatch = PLATFORM_SUFFIX_REGEX.find(workingQuery)
        if (suffixMatch != null) {
            val (code, disp) = detectPlatformTarget(normalize(suffixMatch.groupValues[1]), installedApps)
            if (code != null) {
                targetPlatform = code
                matchedDisplay = disp
                workingQuery = workingQuery.removeRange(suffixMatch.range).trim()
            }
        } else {
            val installedOther = installedApps.firstOrNull { app ->
                app.isInstalled &&
                    app.platform == MusicPlatform.OTHER &&
                    Regex("""\ben\s+${Regex.escape(normalize(app.displayName))}\b""").containsMatchIn(norm)
            }
            if (installedOther != null) {
                targetPlatform = "OTHER"
                matchedDisplay = installedOther.displayName
                workingQuery = workingQuery.replace(
                    Regex("""\ben\s+${Regex.escape(installedOther.displayName)}""", RegexOption.IGNORE_CASE),
                    ""
                ).trim()
            }
        }

        workingQuery = workingQuery
            .replace(LEADING_PLAY_VERBS_REGEX, "")
            .replace(TRAILING_FILLER_REGEX, "")
            .trim(' ', ',', '.', ':', ';', '!', '¡', '?', '¿')

        if (workingQuery.isBlank()) {
            workingQuery = trimmed
        }

        return LocalCommandMatch(
            parsed = DjParsedResponse(
                assistantReply = "Preparando la búsqueda de \"$workingQuery\" en tu reproductor.",
                intentType = DjIntentType.PLAY_SEARCH,
                searchQuery = workingQuery,
                songTitle = "",
                artist = "",
                album = "",
                genre = "",
                decadeOrEra = "",
                mood = "",
                playlistName = "",
                targetPlatform = targetPlatform,
                playbackAction = "NONE",
                needsDisambiguation = false,
                djReason = "Modo de ejecución directa local",
                candidates = emptyList(),
                detectedFavoriteArtist = "",
                detectedFavoriteGenre = ""
            ),
            matchedAppDisplayName = matchedDisplay
        )
    }

    fun detectPlatformTarget(
        normalizedCandidate: String,
        installedApps: List<InstalledMusicApp>
    ): Pair<String?, String> {
        return when {
            "youtube music" in normalizedCandidate || "yt music" in normalizedCandidate || normalizedCandidate == "youtube" ->
                "YOUTUBE_MUSIC" to "YouTube Music"
            "spotify" in normalizedCandidate ->
                "SPOTIFY" to "Spotify"
            "beatchord" in normalizedCandidate || "beat chord" in normalizedCandidate ->
                "BEATCHORD" to "BeatChord"
            else -> {
                val matchedOther = installedApps.firstOrNull { app ->
                    app.isInstalled &&
                        app.platform == MusicPlatform.OTHER &&
                        normalize(app.displayName) in normalizedCandidate
                }
                if (matchedOther != null) {
                    "OTHER" to matchedOther.displayName
                } else {
                    null to ""
                }
            }
        }
    }

    fun normalize(input: String): String {
        val decomposed = Normalizer.normalize(input.trim().lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[¿?¡!.,:;\"'()-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun platformLabel(code: String): String = when (code) {
        "YOUTUBE_MUSIC" -> "YouTube Music"
        "SPOTIFY" -> "Spotify"
        "BEATCHORD" -> "BeatChord"
        else -> "tu reproductor"
    }

    private fun emptyParsed(
        reply: String,
        intent: DjIntentType,
        playbackAction: String = "NONE",
        targetPlatform: String = "CURRENT",
        eqPresetHint: String = ""
    ) = DjParsedResponse(
        assistantReply = reply,
        intentType = intent,
        searchQuery = "",
        songTitle = "",
        artist = "",
        album = "",
        genre = "",
        decadeOrEra = "",
        mood = "",
        playlistName = "",
        targetPlatform = targetPlatform,
        playbackAction = playbackAction,
        needsDisambiguation = false,
        djReason = "",
        candidates = emptyList(),
        detectedFavoriteArtist = "",
        detectedFavoriteGenre = "",
        eqPresetHint = eqPresetHint
    )
}
