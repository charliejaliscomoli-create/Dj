package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreMusicRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("El usuario debe iniciar sesión con Google para acceder a Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> Flow<T>.handleSnapshotErrors(path: String): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser != null) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
        throw (firestoreError ?: error)
    }

    fun observeProfile(userId: String): Flow<CloudUserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            userDoc(userId).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            CloudUserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .handleSnapshotErrors(path)
        )
    }

    fun observeFavoriteArtists(userId: String): Flow<List<CloudFavoriteArtist>> = flow {
        val path = "users/$userId/favorite_artists"
        emitAll(
            userDoc(userId).collection("favorite_artists")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudFavoriteArtist::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(path)
        )
    }

    fun observeFavoriteGenres(userId: String): Flow<List<CloudFavoriteGenre>> = flow {
        val path = "users/$userId/favorite_genres"
        emitAll(
            userDoc(userId).collection("favorite_genres")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudFavoriteGenre::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(path)
        )
    }

    fun observeFavoriteTracks(userId: String): Flow<List<CloudFavoriteTrack>> = flow {
        val path = "users/$userId/favorite_tracks"
        emitAll(
            userDoc(userId).collection("favorite_tracks")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudFavoriteTrack::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(path)
        )
    }

    fun observePreferredPlaylists(userId: String): Flow<List<CloudPreferredPlaylist>> = flow {
        val path = "users/$userId/preferred_playlists"
        emitAll(
            userDoc(userId).collection("preferred_playlists")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudPreferredPlaylist::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(path)
        )
    }

    fun observeRequestHistory(userId: String): Flow<List<CloudRequestHistoryItem>> = flow {
        val path = "users/$userId/request_history"
        emitAll(
            userDoc(userId).collection("request_history")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CloudRequestHistoryItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .handleSnapshotErrors(path)
        )
    }

    suspend fun syncUserProfile(settings: UserSettingsState): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
            docPath = ref.path
            val existing = ref.get().await()
            val pkg = settings.defaultPlayerPackage.trim().take(150)
            val energy = settings.djEnergyLevel.trim().ifBlank { "Equilibrado" }.take(30)
            val mood = settings.djActiveSessionMood.trim().ifBlank { "Sesión libre" }.take(80)

            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "defaultPlayerPackage" to pkg,
                        "djEnergyLevel" to energy,
                        "djActiveSessionMood" to mood,
                        "memoryEnabled" to settings.memoryEnabled,
                        "djExplainRecommendations" to settings.djExplainRecommendations,
                        "djAvoidRepeats" to settings.djAvoidRepeats,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "defaultPlayerPackage" to pkg,
                        "djEnergyLevel" to energy,
                        "djActiveSessionMood" to mood,
                        "memoryEnabled" to settings.memoryEnabled,
                        "djExplainRecommendations" to settings.djExplainRecommendations,
                        "djAvoidRepeats" to settings.djAvoidRepeats,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addFavoriteArtist(name: String, genreHint: String): Result<Unit> {
        var docPath = "users/unauthenticated/favorite_artists"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotEmpty()) { "El nombre del artista es obligatorio." }
            val ref = userDoc(uid).collection("favorite_artists").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "genreHint" to genreHint.trim().take(80),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFavoriteArtist(docId: String, name: String, genreHint: String): Result<Unit> {
        var docPath = "users/unauthenticated/favorite_artists/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "ID de artista inválido." }
            val cleanName = name.trim().take(120)
            require(cleanName.isNotEmpty()) { "El nombre del artista es obligatorio." }
            val ref = userDoc(uid).collection("favorite_artists").document(docId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "genreHint" to genreHint.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFavoriteArtist(docId: String): Result<Unit> =
        deleteSubDoc("favorite_artists", docId)

    suspend fun addFavoriteGenre(name: String, eraHint: String): Result<Unit> {
        var docPath = "users/unauthenticated/favorite_genres"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(120)
            require(cleanName.isNotEmpty()) { "El género es obligatorio." }
            val ref = userDoc(uid).collection("favorite_genres").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "eraHint" to eraHint.trim().take(80),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFavoriteGenre(docId: String, name: String, eraHint: String): Result<Unit> {
        var docPath = "users/unauthenticated/favorite_genres/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "ID de género inválido." }
            val cleanName = name.trim().take(120)
            require(cleanName.isNotEmpty()) { "El género es obligatorio." }
            val ref = userDoc(uid).collection("favorite_genres").document(docId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "eraHint" to eraHint.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFavoriteGenre(docId: String): Result<Unit> =
        deleteSubDoc("favorite_genres", docId)

    suspend fun addFavoriteTrack(
        title: String,
        artist: String,
        albumOrEra: String,
        searchQuery: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/favorite_tracks"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "El título de la canción es obligatorio." }
            val query = searchQuery.trim().ifBlank { "$cleanTitle $artist".trim() }.take(240)
            val ref = userDoc(uid).collection("favorite_tracks").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "artist" to artist.trim().take(120),
                    "albumOrEra" to albumOrEra.trim().take(120),
                    "searchQuery" to query,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFavoriteTrack(
        docId: String,
        title: String,
        artist: String,
        albumOrEra: String,
        searchQuery: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/favorite_tracks/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "ID de canción inválido." }
            val cleanTitle = title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { "El título de la canción es obligatorio." }
            val query = searchQuery.trim().ifBlank { "$cleanTitle $artist".trim() }.take(240)
            val ref = userDoc(uid).collection("favorite_tracks").document(docId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "title" to cleanTitle,
                    "artist" to artist.trim().take(120),
                    "albumOrEra" to albumOrEra.trim().take(120),
                    "searchQuery" to query,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFavoriteTrack(docId: String): Result<Unit> =
        deleteSubDoc("favorite_tracks", docId)

    suspend fun addPreferredPlaylist(
        name: String,
        moodOrGenre: String,
        searchQuery: String,
        preferredPlatform: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/preferred_playlists"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(140)
            require(cleanName.isNotEmpty()) { "El nombre de la playlist es obligatorio." }
            val query = searchQuery.trim().ifBlank { "$cleanName $moodOrGenre".trim() }.take(240)
            val ref = userDoc(uid).collection("preferred_playlists").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "moodOrGenre" to moodOrGenre.trim().take(100),
                    "searchQuery" to query,
                    "preferredPlatform" to preferredPlatform.trim().take(80),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredPlaylist(
        docId: String,
        name: String,
        moodOrGenre: String,
        searchQuery: String,
        preferredPlatform: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/preferred_playlists/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "ID de playlist inválido." }
            val cleanName = name.trim().take(140)
            require(cleanName.isNotEmpty()) { "El nombre de la playlist es obligatorio." }
            val query = searchQuery.trim().ifBlank { "$cleanName $moodOrGenre".trim() }.take(240)
            val ref = userDoc(uid).collection("preferred_playlists").document(docId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "name" to cleanName,
                    "moodOrGenre" to moodOrGenre.trim().take(100),
                    "searchQuery" to query,
                    "preferredPlatform" to preferredPlatform.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePreferredPlaylist(docId: String): Result<Unit> =
        deleteSubDoc("preferred_playlists", docId)

    suspend fun recordRequest(
        userPrompt: String,
        djReply: String,
        resolvedQuery: String,
        targetAppName: String,
        actionStatusLabel: String,
        genreTag: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/request_history"
        return try {
            val uid = requireUserId()
            val cleanPrompt = userPrompt.trim().take(500)
            require(cleanPrompt.isNotEmpty()) { "La solicitud no puede estar vacía." }
            val ref = userDoc(uid).collection("request_history").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "userPrompt" to cleanPrompt,
                    "djReply" to djReply.trim().take(800),
                    "resolvedQuery" to resolvedQuery.trim().take(240),
                    "targetAppName" to targetAppName.trim().take(100),
                    "actionStatusLabel" to actionStatusLabel.trim().take(60),
                    "genreTag" to genreTag.trim().take(80),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteHistoryItem(docId: String): Result<Unit> =
        deleteSubDoc("request_history", docId)

    suspend fun clearCollection(subcollection: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Usuario no autenticado"))
        val path = "users/$uid/$subcollection"
        return try {
            val docs = userDoc(uid).collection(subcollection).get().await()
            if (!docs.isEmpty) {
                val batch = db.batch()
                docs.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllCloudMemory(): Result<Unit> {
        val collections = listOf(
            "favorite_artists",
            "favorite_genres",
            "favorite_tracks",
            "preferred_playlists",
            "request_history"
        )
        for (col in collections) {
            val res = clearCollection(col)
            if (res.isFailure) return res
        }
        return Result.success(Unit)
    }

    private suspend fun deleteSubDoc(subcollection: String, docId: String): Result<Unit> {
        var docPath = "users/unauthenticated/$subcollection/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID inválido." }
            val ref = userDoc(uid).collection(subcollection).document(docId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
