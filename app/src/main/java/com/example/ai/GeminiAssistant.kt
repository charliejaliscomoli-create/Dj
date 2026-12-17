package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAssistant"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

enum class DjIntentType {
    PLAY_SEARCH,
    PLAYBACK_CONTROL,
    SWITCH_PLAYER,
    ASK_CLARIFICATION,
    DJ_SESSION,
    QUERY_CURRENT_TRACK,
    SIMILAR_TRACKS,
    VOLUME_CONTROL,
    EQ_CONTROL,
    CONVERSATION;

    companion object {
        fun fromRaw(raw: String?): DjIntentType {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: CONVERSATION
        }
    }
}

data class DjCandidateOption(
    val title: String,
    val artist: String,
    val eraOrAlbum: String,
    val searchQuery: String,
    val reason: String
)

data class DjParsedResponse(
    val assistantReply: String,
    val intentType: DjIntentType,
    val searchQuery: String,
    val songTitle: String,
    val artist: String,
    val album: String,
    val genre: String,
    val decadeOrEra: String,
    val mood: String,
    val playlistName: String,
    val targetPlatform: String,
    val playbackAction: String,
    val needsDisambiguation: Boolean,
    val djReason: String,
    val candidates: List<DjCandidateOption>,
    val detectedFavoriteArtist: String,
    val detectedFavoriteGenre: String,
    val eqPresetHint: String = ""
)

data class AiEqProfileResponse(
    val profileName: String,
    val detectedGenre: String,
    val rhythmFeel: String,
    val bandsDb: List<Float>,
    val bassBoostPercent: Int,
    val virtualizerPercent: Int,
    val explanation: String
)

data class DjConversationContext(
    val selectedAppName: String,
    val availableAppsSummary: String,
    val currentTrackSummary: String,
    val activeSessionMood: String,
    val favoriteArtists: List<String>,
    val favoriteGenres: List<String>,
    val recentRequests: List<String>,
    val avoidRepeats: Boolean,
    val explainRecommendations: Boolean,
    val djEnergyLevel: String
)

sealed interface DjAssistantOutcome {
    data class Success(val parsed: DjParsedResponse) : DjAssistantOutcome
    data class Error(val message: String, val isAppCheckOrAuthError: Boolean = false) : DjAssistantOutcome
}

class GeminiAssistant {

    private val historyMutex = Mutex()
    private val conversationHistory = mutableListOf<Content>()

    private val systemPrompt = content("system") {
        text(
            """
            Eres ABRIL, la DJ personal inteligente de FAMOUS DJ para Android. Hablas español mexicano natural, cercano, cálido y conocedor de la música (regional mexicano, norteño clásico y actual, banda, corridos, cumbia, rock en español, pop latino, baladas, boleros, 80s, 90s, electrónica, hip-hop, instrumental y éxitos globales).
            Respondes al nombre de "Abril" (por ejemplo "Abril...", "Oye Abril...", "Hey Abril..."). Cuando el usuario te hable por tu nombre, responde con naturalidad sin repetir tu nombre robóticamente en cada frase.

            Tu trabajo es actuar como intermediaria inteligente entre la voz del usuario y sus reproductores musicales instalados (YouTube Music, Spotify, BeatChord u otros reproductores Android).

            REGLAS CRÍTICAS DE HONESTIDAD Y COMPORTAMIENTO:
            1. NUNCA afirmes que una canción ya está sonando ni inventes datos de reproducción. Si preparas una búsqueda para abrir en el reproductor externo, di claramente frases como "Preparando la búsqueda de...", "Abriendo la búsqueda en...", o "Enviando la instrucción al reproductor".
            2. Comprende español mexicano coloquial (ej. "Abril pon algo chido", "rola", "la que dice amor eterno", "del clásico", "cambia a YouTube Music", "súbele", "bájale", "pausa", "síguele", "pon más de este artista", "sube los bajos", "ecualizador para banda").
            3. Mantén el contexto de la conversación: si el usuario responde a una pregunta previa (ej. "Del clásico" tras preguntar si norteño clásico o actual), recuerda el género/artista anterior.
            4. Si una solicitud es ambigua en género/época (ej. "Pon música norteña" sin más detalle, o una frase muy amplia), puedes usar ASK_CLARIFICATION haciendo una pregunta breve y proponiendo 2-3 opciones en `candidates`, O si ya es suficientemente clara, ejecuta PLAY_SEARCH.
            5. Si existen varias canciones muy famosas con el mismo título o letra (ej. "Amor Eterno" de Juan Gabriel vs Rocío Dúrcal, o homónimos famosos), pon `needsDisambiguation = true` y ofrece hasta 4 opciones reales en `candidates`.
            6. En modo DJ_SESSION o SIMILAR_TRACKS, evita repetir canciones presentes en `recentRequests` cuando `avoidRepeats` sea true, mantén coherencia de género o transición gradual (puente musical entre géneros), y explica brevemente por qué recomiendas esa secuencia en `djReason` y de forma concisa en `assistantReply`. Cuando te pidan un setlist, una transición entre géneros o propuestas de seguimiento, llena `candidates` con 3 a 4 canciones ordenadas de forma progresiva.
            7. Si el usuario pide un dato curioso, historia o contexto de la canción actual ("dato de esta rola", "historia"), usa `CONVERSATION` con `searchQuery` vacío para responder con datos musicales breves sin salir del reproductor.
            8. Si el usuario pide ajustar el ecualizador o audio (ej. "sube los bajos", "ecualizador para rock", "activa el ecualizador IA", "pon modo fiesta en el eco"), usa `EQ_CONTROL` y llena `eqPresetHint` con el estilo deseado (ej. "MORE_BASS", "LESS_BASS", "AUTO_AI", "Norteño", "Banda", "Rock", "Fiesta", "Vocal", "Plano").
            9. Respuestas habladas breves y naturales (máximo 2-3 oraciones en `assistantReply`) para que no interrumpan demasiado al escucharse con TextToSpeech.
            10. Valores válidos de `targetPlatform`: "YOUTUBE_MUSIC", "SPOTIFY", "BEATCHORD", "CURRENT", "OTHER". Usa "CURRENT" salvo que el usuario pida cambiar o abrir una plataforma específica.
            11. Valores válidos de `playbackAction`: "PLAY", "PAUSE", "RESUME", "NEXT", "PREVIOUS", "VOLUME_UP", "VOLUME_DOWN", "NONE".
            """.trimIndent()
        )
    }

    private val candidateSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Song, artist, or session title"),
            "artist" to Schema.string(description = "Primary artist or group"),
            "eraOrAlbum" to Schema.string(description = "Decade, era, or album"),
            "searchQuery" to Schema.string(description = "Clean search query for music player"),
            "reason" to Schema.string(description = "Short DJ reason why this fits")
        )
    )

    private val djResponseSchema = Schema.obj(
        properties = mapOf(
            "assistantReply" to Schema.string(description = "Natural Mexican Spanish spoken reply (1-3 concise sentences)"),
            "intentType" to Schema.enumeration(
                values = DjIntentType.entries.map { it.name },
                description = "Primary detected intent"
            ),
            "searchQuery" to Schema.string(description = "Optimized search query for music app; empty if playback/volume control"),
            "songTitle" to Schema.string(description = "Detected song title or empty"),
            "artist" to Schema.string(description = "Detected artist or band or empty"),
            "album" to Schema.string(description = "Detected album or empty"),
            "genre" to Schema.string(description = "Detected music genre or empty"),
            "decadeOrEra" to Schema.string(description = "Detected decade or era or empty"),
            "mood" to Schema.string(description = "Detected mood or activity or empty"),
            "playlistName" to Schema.string(description = "Detected playlist concept or empty"),
            "targetPlatform" to Schema.enumeration(
                values = listOf("YOUTUBE_MUSIC", "SPOTIFY", "BEATCHORD", "CURRENT", "OTHER"),
                description = "Target player requested by user or CURRENT"
            ),
            "playbackAction" to Schema.enumeration(
                values = listOf("PLAY", "PAUSE", "RESUME", "NEXT", "PREVIOUS", "VOLUME_UP", "VOLUME_DOWN", "NONE"),
                description = "Playback or volume action if requested"
            ),
            "needsDisambiguation" to Schema.boolean(description = "True when user should choose among multiple famous versions/songs"),
            "djReason" to Schema.string(description = "Brief DJ explanation of musical continuity or recommendation"),
            "candidates" to Schema.array(
                items = candidateSchema,
                description = "Up to 4 recommended tracks, next-up ideas, or disambiguation options"
            ),
            "detectedFavoriteArtist" to Schema.string(description = "Artist explicitly liked or frequently requested, or empty"),
            "detectedFavoriteGenre" to Schema.string(description = "Genre explicitly liked by user, or empty"),
            "eqPresetHint" to Schema.string(description = "Equalizer preset or adjustment hint when intentType is EQ_CONTROL")
        ),
        optionalProperties = listOf(
            "songTitle",
            "album",
            "decadeOrEra",
            "mood",
            "playlistName",
            "detectedFavoriteArtist",
            "detectedFavoriteGenre",
            "eqPresetHint"
        )
    )

    private val eqProfileSchema = Schema.obj(
        properties = mapOf(
            "profileName" to Schema.string(description = "Short Spanish EQ profile title, max 40 chars"),
            "detectedGenre" to Schema.string(description = "Detected genre for the song or mood"),
            "rhythmFeel" to Schema.string(description = "Estimated BPM and rhythm groove in Spanish, e.g. '~98 BPM • Norteño / Polka'"),
            "band60HzDb" to Schema.double(description = "Sub-bass 60Hz gain in dB from -10.0 to +10.0"),
            "band230HzDb" to Schema.double(description = "Bass/warmth 230Hz gain in dB from -10.0 to +10.0"),
            "band910HzDb" to Schema.double(description = "Mid/vocals 910Hz gain in dB from -10.0 to +10.0"),
            "band3600HzDb" to Schema.double(description = "Presence/clarity 3.6kHz gain in dB from -10.0 to +10.0"),
            "band14000HzDb" to Schema.double(description = "Brilliance/air 14kHz gain in dB from -10.0 to +10.0"),
            "bassBoostPercent" to Schema.integer(description = "Bass boost intensity 0 to 100"),
            "virtualizerPercent" to Schema.integer(description = "Spatial stereo virtualizer 0 to 100"),
            "explanation" to Schema.string(description = "1 concise Spanish sentence explaining why these frequencies fit the song")
        )
    )

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = djResponseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private fun createEqModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = eqProfileSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content("system") {
                text(
                    "Eres Abril, ingeniera de audio y DJ de Famous DJ. Configuras un ecualizador de 5 bandas (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz en dB entre -10 y +10), BassBoost (0-100%) y Virtualizer (0-100%) adaptado al género, instrumentación y ritmo de cada canción para que suene limpia, cálida y con pegada sin distorsión."
                )
            }
        )
    }

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val primaryEqModel by lazy {
        createEqModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val fallbackEqModel by lazy {
        createEqModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private fun isNonRetryableAuthError(e: Exception): Boolean {
        val message = e.message.orEmpty().lowercase()
        return "app check" in message ||
            "attestation" in message ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            if (isNonRetryableAuthError(e)) {
                return false
            }
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNonRetryableAuthError(e)) {
                throw e
            }
            Log.w(TAG, "Primary model failed (${e.javaClass.simpleName}); falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun interpretUserMessage(
        userMessage: String,
        context: DjConversationContext,
        onPartialUpdate: ((String) -> Unit)? = null
    ): DjAssistantOutcome {
        val contextualTurn = buildString {
            appendLine("CONTEXTO ACTUAL DEL TELÉFONO:")
            appendLine("- Reproductor seleccionado: ${context.selectedAppName}")
            appendLine("- Apps disponibles: ${context.availableAppsSummary}")
            appendLine("- Sesión multimedia activa: ${context.currentTrackSummary}")
            appendLine("- Sesión DJ actual: ${context.activeSessionMood} (Energía: ${context.djEnergyLevel})")
            appendLine("- Artistas favoritos guardados: ${context.favoriteArtists.take(8).joinToString(", ").ifBlank { "Ninguno" }}")
            appendLine("- Géneros favoritos guardados: ${context.favoriteGenres.take(8).joinToString(", ").ifBlank { "Ninguno" }}")
            appendLine("- Solicitudes recientes (evitar repetir si avoidRepeats=${context.avoidRepeats}): ${context.recentRequests.take(8).joinToString(" | ").ifBlank { "Ninguna" }}")
            appendLine("- Explicar recomendaciones: ${context.explainRecommendations}")
            appendLine()
            append("INSTRUCCIÓN DEL USUARIO: ")
            append(userMessage.trim())
        }

        return try {
            val historySnapshot = historyMutex.withLock { conversationHistory.toList() }
            val rawJson = runWithFallback { model ->
                val chat = model.startChat(history = historySnapshot)
                val buffer = StringBuilder()
                chat.sendMessageStream(contextualTurn).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onPartialUpdate?.invoke(buffer.toString())
                    }
                }
                buffer.toString()
            }

            if (rawJson.isBlank()) {
                return DjAssistantOutcome.Error("Gemini devolvió una respuesta vacía.")
            }

            val parsed = parseStructuredJson(rawJson)
            recordSyntheticTurn(userMessage.trim(), parsed.assistantReply)

            DjAssistantOutcome.Success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini request timed out after fallback attempt", e)
            DjAssistantOutcome.Error("La solicitud a Gemini tardó demasiado. Intenta nuevamente.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini request failed", e)
            val msg = e.localizedMessage ?: "Error al consultar a Gemini."
            val isAppCheck = msg.contains("403", ignoreCase = true) ||
                msg.contains("app check", ignoreCase = true) ||
                msg.contains("attestation", ignoreCase = true)
            DjAssistantOutcome.Error(
                message = if (isAppCheck) {
                    "Error de verificación App Check / permisos en Firebase AI Logic: $msg"
                } else {
                    msg
                },
                isAppCheckOrAuthError = isAppCheck
            )
        }
    }

    suspend fun generateEqualizerProfile(
        title: String,
        artist: String,
        album: String,
        sessionMood: String,
        energyLevel: String
    ): Result<AiEqProfileResponse> {
        val prompt = buildString {
            appendLine("Calcula la curva de ecualización óptima para esta canción o sesión:")
            appendLine("- Canción: ${title.ifBlank { "Sin título específico" }}")
            appendLine("- Artista: ${artist.ifBlank { "Desconocido" }}")
            appendLine("- Álbum/Época: ${album.ifBlank { "No especificado" }}")
            appendLine("- Ambiente/Género de sesión: ${sessionMood.ifBlank { "Libre" }}")
            append("- Energía deseada: $energyLevel")
        }
        return try {
            val raw = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    primaryEqModel.generateContent(prompt).text.orEmpty()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e !is TimeoutCancellationException && !isTransientAiFailure(e)) throw e
                Log.w(TAG, "Primary EQ model fallback triggered", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    fallbackEqModel.generateContent(prompt).text.orEmpty()
                }
            }
            if (raw.isBlank()) {
                return Result.failure(IllegalStateException("Gemini devolvió un perfil de ecualización vacío."))
            }
            val json = JSONObject(extractJsonObject(raw))
            val bands = listOf(
                json.optDouble("band60HzDb", 0.0).toFloat().coerceIn(-10f, 10f),
                json.optDouble("band230HzDb", 0.0).toFloat().coerceIn(-10f, 10f),
                json.optDouble("band910HzDb", 0.0).toFloat().coerceIn(-10f, 10f),
                json.optDouble("band3600HzDb", 0.0).toFloat().coerceIn(-10f, 10f),
                json.optDouble("band14000HzDb", 0.0).toFloat().coerceIn(-10f, 10f)
            )
            Result.success(
                AiEqProfileResponse(
                    profileName = json.optString("profileName", "Perfil IA").take(44),
                    detectedGenre = json.optString("detectedGenre", sessionMood.ifBlank { "Mix" }),
                    rhythmFeel = json.optString("rhythmFeel", "Ritmo equilibrado"),
                    bandsDb = bands,
                    bassBoostPercent = json.optInt("bassBoostPercent", 30).coerceIn(0, 100),
                    virtualizerPercent = json.optInt("virtualizerPercent", 25).coerceIn(0, 100),
                    explanation = json.optString(
                        "explanation",
                        "Abril equilibró graves, voces y brillo según la textura musical del tema."
                    )
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate AI EQ profile", e)
            Result.failure(e)
        }
    }

    suspend fun recordSyntheticTurn(userText: String, modelReply: String) {
        if (userText.isBlank() || modelReply.isBlank()) return
        historyMutex.withLock {
            conversationHistory.add(content("user") { text(userText) })
            conversationHistory.add(content("model") { text(modelReply) })
            while (conversationHistory.size > 16 && conversationHistory.size >= 2) {
                conversationHistory.removeAt(0)
                conversationHistory.removeAt(0)
            }
        }
    }

    fun clearConversationContext() {
        conversationHistory.clear()
    }

    private fun parseStructuredJson(jsonString: String): DjParsedResponse {
        val json = JSONObject(extractJsonObject(jsonString))
        val candidatesArr = json.optJSONArray("candidates")
        val candidates = buildList {
            if (candidatesArr != null) {
                for (i in 0 until candidatesArr.length()) {
                    val obj = candidatesArr.optJSONObject(i) ?: continue
                    add(
                        DjCandidateOption(
                            title = obj.optString("title", ""),
                            artist = obj.optString("artist", ""),
                            eraOrAlbum = obj.optString("eraOrAlbum", ""),
                            searchQuery = obj.optString("searchQuery", ""),
                            reason = obj.optString("reason", "")
                        )
                    )
                }
            }
        }

        return DjParsedResponse(
            assistantReply = json.optString("assistantReply", "Listo, buscando música para ti."),
            intentType = DjIntentType.fromRaw(json.optString("intentType")),
            searchQuery = json.optString("searchQuery", ""),
            songTitle = json.optString("songTitle", ""),
            artist = json.optString("artist", ""),
            album = json.optString("album", ""),
            genre = json.optString("genre", ""),
            decadeOrEra = json.optString("decadeOrEra", ""),
            mood = json.optString("mood", ""),
            playlistName = json.optString("playlistName", ""),
            targetPlatform = json.optString("targetPlatform", "CURRENT"),
            playbackAction = json.optString("playbackAction", "NONE"),
            needsDisambiguation = json.optBoolean("needsDisambiguation", false),
            djReason = json.optString("djReason", ""),
            candidates = candidates,
            detectedFavoriteArtist = json.optString("detectedFavoriteArtist", ""),
            detectedFavoriteGenre = json.optString("detectedFavoriteGenre", ""),
            eqPresetHint = json.optString("eqPresetHint", "")
        )
    }

    companion object {
        fun extractJsonObject(raw: String): String {
            var trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                trimmed = trimmed
                    .removePrefix("```json")
                    .removePrefix("```JSON")
                    .removePrefix("```")
                    .trim()
                if (trimmed.endsWith("```")) {
                    trimmed = trimmed.removeSuffix("```").trim()
                }
            }
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            return if (start >= 0 && end > start) {
                trimmed.substring(start, end + 1)
            } else {
                trimmed
            }
        }
    }
}
