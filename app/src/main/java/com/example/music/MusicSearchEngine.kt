package com.example.music

import com.example.ai.DjParsedResponse

data class MusicSearchRequest(
    val query: String,
    val artistHint: String = "",
    val titleHint: String = "",
    val albumHint: String = "",
    val genreHint: String = "",
    val eraHint: String = "",
    val playlistHint: String = ""
)

class MusicSearchEngine(private val musicAppManager: MusicAppManager) {

    fun buildSearchRequest(parsed: DjParsedResponse, fallbackRawInput: String = ""): MusicSearchRequest {
        return resolveSearchRequest(parsed, fallbackRawInput)
    }

    fun executeSearch(
        request: MusicSearchRequest,
        targetApp: InstalledMusicApp
    ): ActionReport {
        return musicAppManager.openMusicSearch(
            query = request.query,
            targetApp = targetApp,
            artistHint = request.artistHint,
            titleHint = request.titleHint,
            playlistHint = request.playlistHint
        )
    }

    companion object {
        fun resolveSearchRequest(parsed: DjParsedResponse, fallbackRawInput: String = ""): MusicSearchRequest {
            val candidateQuery = parsed.candidates.firstOrNull()?.let { cand ->
                cand.searchQuery.trim().ifBlank {
                    listOf(cand.title, cand.artist)
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .trim()
                }
            }.orEmpty()

            val structuredFallback = listOf(
                parsed.songTitle,
                parsed.artist,
                parsed.playlistName,
                parsed.genre,
                parsed.decadeOrEra,
                parsed.mood
            ).filter { it.isNotBlank() }
                .joinToString(" ")
                .trim()

            val cleanQuery = parsed.searchQuery.trim()
                .ifBlank { structuredFallback }
                .ifBlank { candidateQuery }
                .ifBlank { fallbackRawInput.trim() }

            return MusicSearchRequest(
                query = cleanQuery,
                artistHint = parsed.artist.trim().ifBlank {
                    parsed.candidates.firstOrNull()?.artist?.trim().orEmpty()
                },
                titleHint = parsed.songTitle.trim().ifBlank {
                    parsed.candidates.firstOrNull()?.title?.trim().orEmpty()
                },
                albumHint = parsed.album.trim(),
                genreHint = parsed.genre.trim(),
                eraHint = parsed.decadeOrEra.trim(),
                playlistHint = parsed.playlistName.trim()
            )
        }
    }
}
