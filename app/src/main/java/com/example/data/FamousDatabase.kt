package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorite_artists")
data class FavoriteArtistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val genreHint: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val cloudId: String = ""
)

@Entity(tableName = "favorite_genres")
data class FavoriteGenreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val eraHint: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val cloudId: String = ""
)

@Entity(tableName = "favorite_tracks")
data class FavoriteTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artist: String,
    val albumOrEra: String = "",
    val searchQuery: String,
    val createdAt: Long = System.currentTimeMillis(),
    val cloudId: String = ""
)

@Entity(tableName = "preferred_playlists")
data class PreferredPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val moodOrGenre: String,
    val searchQuery: String,
    val preferredPlatform: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val cloudId: String = ""
)

@Entity(tableName = "request_history")
data class RequestHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userPrompt: String,
    val djReply: String,
    val resolvedQuery: String,
    val targetAppName: String,
    val actionStatusLabel: String,
    val genreTag: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val cloudId: String = ""
)

@Dao
interface FavoriteArtistDao {
    @Query("SELECT * FROM favorite_artists ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FavoriteArtistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FavoriteArtistEntity)

    @Update
    suspend fun update(entity: FavoriteArtistEntity)

    @Query("DELETE FROM favorite_artists WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM favorite_artists")
    suspend fun deleteAll()
}

@Dao
interface FavoriteGenreDao {
    @Query("SELECT * FROM favorite_genres ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FavoriteGenreEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FavoriteGenreEntity)

    @Update
    suspend fun update(entity: FavoriteGenreEntity)

    @Query("DELETE FROM favorite_genres WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM favorite_genres")
    suspend fun deleteAll()
}

@Dao
interface FavoriteTrackDao {
    @Query("SELECT * FROM favorite_tracks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<FavoriteTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: FavoriteTrackEntity)

    @Update
    suspend fun update(entity: FavoriteTrackEntity)

    @Query("DELETE FROM favorite_tracks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM favorite_tracks")
    suspend fun deleteAll()
}

@Dao
interface PreferredPlaylistDao {
    @Query("SELECT * FROM preferred_playlists ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PreferredPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PreferredPlaylistEntity)

    @Update
    suspend fun update(entity: PreferredPlaylistEntity)

    @Query("DELETE FROM preferred_playlists WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM preferred_playlists")
    suspend fun deleteAll()
}

@Dao
interface RequestHistoryDao {
    @Query("SELECT * FROM request_history ORDER BY timestamp DESC LIMIT 100")
    fun observeAll(): Flow<List<RequestHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RequestHistoryEntity)

    @Query("DELETE FROM request_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM request_history")
    suspend fun deleteAll()
}

@Database(
    entities = [
        FavoriteArtistEntity::class,
        FavoriteGenreEntity::class,
        FavoriteTrackEntity::class,
        PreferredPlaylistEntity::class,
        RequestHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class FamousDatabase : RoomDatabase() {
    abstract fun favoriteArtistDao(): FavoriteArtistDao
    abstract fun favoriteGenreDao(): FavoriteGenreDao
    abstract fun favoriteTrackDao(): FavoriteTrackDao
    abstract fun preferredPlaylistDao(): PreferredPlaylistDao
    abstract fun requestHistoryDao(): RequestHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: FamousDatabase? = null

        fun getInstance(context: Context): FamousDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FamousDatabase::class.java,
                    "famous_dj_memory.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
