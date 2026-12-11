package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class MusicMemorySnapshot(
    val artists: List<FavoriteArtistEntity> = emptyList(),
    val genres: List<FavoriteGenreEntity> = emptyList(),
    val tracks: List<FavoriteTrackEntity> = emptyList(),
    val playlists: List<PreferredPlaylistEntity> = emptyList(),
    val history: List<RequestHistoryEntity> = emptyList()
)

class MusicMemory(private val db: FamousDatabase) {
    private val artistDao = db.favoriteArtistDao()
    private val genreDao = db.favoriteGenreDao()
    private val trackDao = db.favoriteTrackDao()
    private val playlistDao = db.preferredPlaylistDao()
    private val historyDao = db.requestHistoryDao()

    val memorySnapshotFlow: Flow<MusicMemorySnapshot> = combine(
        artistDao.observeAll(),
        genreDao.observeAll(),
        trackDao.observeAll(),
        playlistDao.observeAll(),
        historyDao.observeAll()
    ) { artists, genres, tracks, playlists, history ->
        MusicMemorySnapshot(
            artists = artists,
            genres = genres,
            tracks = tracks,
            playlists = playlists,
            history = history
        )
    }

    suspend fun addFavoriteArtist(name: String, genreHint: String = "") {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            artistDao.insert(FavoriteArtistEntity(name = clean, genreHint = genreHint.trim()))
        }
    }

    suspend fun updateFavoriteArtist(entity: FavoriteArtistEntity) = artistDao.update(entity)
    suspend fun deleteFavoriteArtist(id: Long) = artistDao.deleteById(id)

    suspend fun addFavoriteGenre(name: String, eraHint: String = "") {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            genreDao.insert(FavoriteGenreEntity(name = clean, eraHint = eraHint.trim()))
        }
    }

    suspend fun updateFavoriteGenre(entity: FavoriteGenreEntity) = genreDao.update(entity)
    suspend fun deleteFavoriteGenre(id: Long) = genreDao.deleteById(id)

    suspend fun addFavoriteTrack(
        title: String,
        artist: String,
        albumOrEra: String = "",
        searchQuery: String = "$title $artist".trim()
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isNotEmpty()) {
            trackDao.insert(
                FavoriteTrackEntity(
                    title = cleanTitle,
                    artist = artist.trim(),
                    albumOrEra = albumOrEra.trim(),
                    searchQuery = searchQuery.trim()
                )
            )
        }
    }

    suspend fun updateFavoriteTrack(entity: FavoriteTrackEntity) = trackDao.update(entity)
    suspend fun deleteFavoriteTrack(id: Long) = trackDao.deleteById(id)

    suspend fun addPreferredPlaylist(
        name: String,
        moodOrGenre: String,
        searchQuery: String = "$name $moodOrGenre".trim(),
        preferredPlatform: String = ""
    ) {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            playlistDao.insert(
                PreferredPlaylistEntity(
                    name = clean,
                    moodOrGenre = moodOrGenre.trim(),
                    searchQuery = searchQuery.trim(),
                    preferredPlatform = preferredPlatform
                )
            )
        }
    }

    suspend fun updatePreferredPlaylist(entity: PreferredPlaylistEntity) = playlistDao.update(entity)
    suspend fun deletePreferredPlaylist(id: Long) = playlistDao.deleteById(id)

    suspend fun recordRequest(
        userPrompt: String,
        djReply: String,
        resolvedQuery: String,
        targetAppName: String,
        actionStatusLabel: String,
        genreTag: String = ""
    ) {
        historyDao.insert(
            RequestHistoryEntity(
                userPrompt = userPrompt.trim(),
                djReply = djReply.trim(),
                resolvedQuery = resolvedQuery.trim(),
                targetAppName = targetAppName,
                actionStatusLabel = actionStatusLabel,
                genreTag = genreTag.trim()
            )
        )
    }

    suspend fun deleteHistoryItem(id: Long) = historyDao.deleteById(id)
    suspend fun clearHistory() = historyDao.deleteAll()

    suspend fun clearAllMemory() {
        artistDao.deleteAll()
        genreDao.deleteAll()
        trackDao.deleteAll()
        playlistDao.deleteAll()
        historyDao.deleteAll()
    }
}
