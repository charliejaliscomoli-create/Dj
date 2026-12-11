package com.example.music

import com.example.ai.DjParsedResponse

data class MusicSearchRequest(
    val query: String,
    val artistHint: String = "",
    val titleHint: String = "",
    val albumHint: String = "",
    val genreHint: String = "",
    val eraHint: String = ""
)

class MusicSearchEngine(private val musicAppManager: MusicAppManager) {

    fun buildSearchRequest(parsed: DjParsedResponse, fallbackRawInput: String = ""): MusicSearchRequest {
        val cleanQuery = parsed.searchQuery.trim().ifBlank {
            listOf(
                parsed.songTitle,
                parsed.artist,
                parsed.playlistName,
                parsed.genre,
                parsed.decadeOrEra,
                parsed.mood
            ).filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { fallbackRawInput.trim() }
        }
        return MusicSearchRequest(
            query = cleanQuery,
            artistHint = parsed.artist.trim(),
            titleHint = parsed.songTitle.trim(),
            albumHint = parsed.album.trim(),
            genreHint = parsed.genre.trim(),
            eraHint = parsed.decadeOrEra.trim()
        )
    }

    fun executeSearch(
        request: MusicSearchRequest,
        targetApp: InstalledMusicApp
    ): ActionReport {
        return musicAppManager.openMusicSearch(
            query = request.query,
            targetApp = targetApp,
            artistHint = request.artistHint,
            titleHint = request.titleHint
        )
    }
}
