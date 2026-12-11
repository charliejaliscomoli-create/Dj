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
    val detectedFavoriteGenre: String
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

    private val conversationHistory = mutableListOf<Content>()

    private val systemPrompt = content("system") {
        text(
            """
            Eres FAMOUS DJ, un DJ personal inteligente para Android que habla español mexicano natural, cercano y conocedor de la música (regional mexicano, norteño clásico y actual, banda, corridos, cumbia, rock en español, pop latino, baladas, boleros, 80s, 90s, electrónica, hip-hop, instrumental y éxitos globales).

            Tu trabajo es actuar como intermediario inteligente entre la voz del usuario y sus reproductores musicales instalados (YouTube Music, Spotify, BeatChord u otros reproductores Android).

            REGLAS CRÍTICAS DE HONESTIDAD Y COMPORTAMIENTO:
            1. NUNCA afirmes que una canción ya está sonando ni inventes datos de reproducción. Si preparas una búsqueda para abrir en el reproductor externo, di claramente frases como "Preparando la búsqueda de...", "Abriendo la búsqueda en...", o "Enviando la instrucción al reproductor".
            2. Comprende español mexicano coloquial (ej. "pon algo chido", "rola", "la que dice amor eterno", "del clásico", "cambia a YouTube Music", "súbele", "bájale", "pausa", "síguele", "pon más de este artista").
            3. Mantén el contexto de la conversación: si el usuario responde a una pregunta previa (ej. "Del clásico" tras preguntar si norteño clásico o actual), recuerda el género/artista anterior.
            4. Si una solicitud es ambigua en género/época (ej. "Pon música norteña" sin más detalle, o una frase muy amplia), puedes usar ASK_CLARIFICATION haciendo una pregunta breve y proponiendo 2-3 opciones en `candidates`, O si ya es suficientemente clara, ejecuta PLAY_SEARCH.
            5. Si existen varias canciones muy famosas con el mismo título o letra (ej. "Amor Eterno" de Juan Gabriel vs Rocío Dúrcal, o homónimos famosos), pon `needsDisambiguation = true` y ofrece hasta 4 opciones reales en `candidates`.
            6. En modo DJ_SESSION o SIMILAR_TRACKS, evita repetir canciones presentes en `recentRequests` cuando `avoidRepeats` sea true, mantén coherencia de género o transición gradual, y explica brevemente por qué recomiendas esa secuencia en `djReason` y de forma concisa en `assistantReply`.
            7. Respuestas habladas breves y naturales (máximo 2-3 oraciones en `assistantReply`) para que no interrumpan demasiado al escucharse con TextToSpeech.
            8. Valores válidos de `targetPlatform`: "YOUTUBE_MUSIC", "SPOTIFY", "BEATCHORD", "CURRENT", "OTHER". Usa "CURRENT" salvo que el usuario pida cambiar o abrir una plataforma específica.
            9. Valores válidos de `playbackAction`: "PLAY", "PAUSE", "RESUME", "NEXT", "PREVIOUS", "VOLUME_UP", "VOLUME_DOWN", "NONE".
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
            "detectedFavoriteGenre" to Schema.string(description = "Genre explicitly liked by user, or empty")
        ),
        optionalProperties = listOf(
            "songTitle",
            "album",
            "decadeOrEra",
            "mood",
            "playlistName",
            "detectedFavoriteArtist",
            "detectedFavoriteGenre"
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

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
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
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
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
            val rawJson = runWithFallback { model ->
                val chat = model.startChat(history = conversationHistory.toList())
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

            conversationHistory.add(content("user") { text(userMessage.trim()) })
            conversationHistory.add(content("model") { text(parsed.assistantReply) })
            while (conversationHistory.size > 16) {
                conversationHistory.removeAt(0)
            }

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

    fun clearConversationContext() {
        conversationHistory.clear()
    }

    private fun parseStructuredJson(jsonString: String): DjParsedResponse {
        val json = JSONObject(jsonString)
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
            detectedFavoriteGenre = json.optString("detectedFavoriteGenre", "")
        )
    }
}
