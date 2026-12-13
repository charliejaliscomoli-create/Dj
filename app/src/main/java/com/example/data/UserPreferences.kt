package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.famousDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "famous_dj_preferences"
)

data class UserSettingsState(
    val defaultPlayerPackage: String = "com.google.android.apps.youtube.music",
    val lastUsedPlayerPackage: String = "",
    val voiceTtsEnabled: Boolean = true,
    val voiceSpeechRate: Float = 1.04f,
    val continuousConversationEnabled: Boolean = false,
    val wakePromptVisible: Boolean = true,
    val memoryEnabled: Boolean = true,
    val djExplainRecommendations: Boolean = true,
    val djAvoidRepeats: Boolean = true,
    val djEnergyLevel: String = "Equilibrado",
    val djActiveSessionMood: String = "Sesión libre",
    val voiceLanguageTag: String = "es-MX",
    val notificationPanelEnabled: Boolean = false,
    val backgroundWakeAbrilEnabled: Boolean = false,
    val eqEnabled: Boolean = true,
    val eqAiAutoEnabled: Boolean = true
)

class UserPreferences(private val context: Context) {

    private object Keys {
        val DEFAULT_PLAYER_PKG = stringPreferencesKey("default_player_pkg")
        val LAST_USED_PLAYER_PKG = stringPreferencesKey("last_used_player_pkg")
        val VOICE_TTS_ENABLED = booleanPreferencesKey("voice_tts_enabled")
        val VOICE_SPEECH_RATE = floatPreferencesKey("voice_speech_rate")
        val CONTINUOUS_CONVERSATION = booleanPreferencesKey("continuous_conversation")
        val WAKE_PROMPT_VISIBLE = booleanPreferencesKey("wake_prompt_visible")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val DJ_EXPLAIN = booleanPreferencesKey("dj_explain_recommendations")
        val DJ_AVOID_REPEATS = booleanPreferencesKey("dj_avoid_repeats")
        val DJ_ENERGY = stringPreferencesKey("dj_energy_level")
        val DJ_SESSION_MOOD = stringPreferencesKey("dj_session_mood")
        val VOICE_LANGUAGE = stringPreferencesKey("voice_language_tag")
        val NOTIFICATION_PANEL = booleanPreferencesKey("notification_panel_enabled")
        val BG_WAKE_ABRIL = booleanPreferencesKey("bg_wake_abril_enabled")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_AI_AUTO = booleanPreferencesKey("eq_ai_auto_enabled")
    }

    val settingsFlow: Flow<UserSettingsState> = context.famousDataStore.data.map { prefs ->
        UserSettingsState(
            defaultPlayerPackage = prefs[Keys.DEFAULT_PLAYER_PKG]
                ?: "com.google.android.apps.youtube.music",
            lastUsedPlayerPackage = prefs[Keys.LAST_USED_PLAYER_PKG] ?: "",
            voiceTtsEnabled = prefs[Keys.VOICE_TTS_ENABLED] ?: true,
            voiceSpeechRate = prefs[Keys.VOICE_SPEECH_RATE] ?: 1.04f,
            continuousConversationEnabled = prefs[Keys.CONTINUOUS_CONVERSATION] ?: false,
            wakePromptVisible = prefs[Keys.WAKE_PROMPT_VISIBLE] ?: true,
            memoryEnabled = prefs[Keys.MEMORY_ENABLED] ?: true,
            djExplainRecommendations = prefs[Keys.DJ_EXPLAIN] ?: true,
            djAvoidRepeats = prefs[Keys.DJ_AVOID_REPEATS] ?: true,
            djEnergyLevel = prefs[Keys.DJ_ENERGY] ?: "Equilibrado",
            djActiveSessionMood = prefs[Keys.DJ_SESSION_MOOD] ?: "Sesión libre",
            voiceLanguageTag = prefs[Keys.VOICE_LANGUAGE] ?: "es-MX",
            notificationPanelEnabled = prefs[Keys.NOTIFICATION_PANEL] ?: false,
            backgroundWakeAbrilEnabled = prefs[Keys.BG_WAKE_ABRIL] ?: false,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            eqAiAutoEnabled = prefs[Keys.EQ_AI_AUTO] ?: true
        )
    }

    suspend fun setDefaultPlayerPackage(packageName: String) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_PLAYER_PKG] = packageName
        }
    }

    suspend fun setLastUsedPlayerPackage(packageName: String) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.LAST_USED_PLAYER_PKG] = packageName
        }
    }

    suspend fun setVoiceTtsEnabled(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.VOICE_TTS_ENABLED] = enabled
        }
    }

    suspend fun setVoiceSpeechRate(rate: Float) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.VOICE_SPEECH_RATE] = rate.coerceIn(0.75f, 1.5f)
        }
    }

    suspend fun setContinuousConversation(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.CONTINUOUS_CONVERSATION] = enabled
        }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.MEMORY_ENABLED] = enabled
        }
    }

    suspend fun setDjExplainRecommendations(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.DJ_EXPLAIN] = enabled
        }
    }

    suspend fun setDjAvoidRepeats(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.DJ_AVOID_REPEATS] = enabled
        }
    }

    suspend fun setDjEnergyLevel(level: String) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.DJ_ENERGY] = level
        }
    }

    suspend fun setDjActiveSessionMood(mood: String) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.DJ_SESSION_MOOD] = mood
        }
    }

    suspend fun setNotificationPanelEnabled(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_PANEL] = enabled
        }
    }

    suspend fun setBackgroundWakeAbrilEnabled(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.BG_WAKE_ABRIL] = enabled
        }
    }

    suspend fun setEqEnabled(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = enabled
        }
    }

    suspend fun setEqAiAutoEnabled(enabled: Boolean) {
        context.famousDataStore.edit { prefs ->
            prefs[Keys.EQ_AI_AUTO] = enabled
        }
    }

    suspend fun resetAllPreferences() {
        context.famousDataStore.edit { it.clear() }
    }
}
