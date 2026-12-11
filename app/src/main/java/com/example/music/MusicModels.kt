package com.example.music

enum class MusicPlatform(val displayName: String) {
    YOUTUBE_MUSIC("YouTube Music"),
    SPOTIFY("Spotify"),
    BEATCHORD("BeatChord"),
    OTHER("Otro reproductor")
}

data class InstalledMusicApp(
    val packageName: String,
    val displayName: String,
    val platform: MusicPlatform,
    val isInstalled: Boolean,
    val supportsMediaSearch: Boolean,
    val supportsDeepLink: Boolean,
    val notes: String
)

enum class ActionStatus(val labelEs: String) {
    EXECUTED("Ejecutada"),
    SENT_TO_APP("Enviada a otra aplicación"),
    OPENED_AS_SEARCH("Abierta como búsqueda"),
    NOT_SUPPORTED("No compatible"),
    PENDING_AUTHORIZATION("Pendiente de autorización")
}

data class ActionReport(
    val status: ActionStatus,
    val message: String,
    val targetAppName: String = "",
    val queryUsed: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class CurrentPlaybackState(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val packageName: String = "",
    val appName: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasSessionAccess: Boolean = false,
    val statusNote: String = "Sin sesión activa detectada"
) {
    val hasTrackInfo: Boolean
        get() = title.isNotBlank() || artist.isNotBlank()

    fun summaryForAi(): String {
        if (!hasSessionAccess) {
            return "Acceso a notificaciones multimedia pendiente de autorización por el usuario."
        }
        if (!hasTrackInfo) {
            return "Sin pista activa reportada en este momento."
        }
        val state = if (isPlaying) "Reproduciendo" else "En pausa"
        return "$state: \"$title\" de ${artist.ifBlank { "artista desconocido" }} en ${appName.ifBlank { "reproductor" }}"
    }
}

data class DjSessionPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val genreOrEra: String,
    val promptToDj: String,
    val fallbackSearchQuery: String
)
