package com.elfred434.loadtify.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    // --- Tracks ---
    @Query("SELECT * FROM tracks ORDER BY addedAt DESC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracks(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE liked = 1 ORDER BY addedAt DESC")
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackById(id: String): TrackEntity?

    @Query(
        "SELECT * FROM tracks WHERE LOWER(title) = LOWER(:title) AND LOWER(artist) = LOWER(:artist) LIMIT 1"
    )
    suspend fun findExistingTrack(title: String, artist: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Query("UPDATE tracks SET liked = :liked WHERE id = :id")
    suspend fun setLiked(id: String, liked: Boolean)

    @Query("UPDATE tracks SET syncedLyrics = :synced, plainLyrics = :plain WHERE id = :id")
    suspend fun updateLyrics(id: String, synced: String, plain: String)

    @Query("UPDATE tracks SET playCount = playCount + 1 WHERE id = :id")
    suspend fun incrementPlayCount(id: String)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteTrackById(id: String)

    // --- Playlists ---
    @Transaction
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylistsWithTracks(): Flow<List<PlaylistWithTracks>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query(
        "SELECT * FROM playlists WHERE (:sourceUrl != '' AND sourceUrl = :sourceUrl) OR LOWER(name) = LOWER(:name) ORDER BY playlistId ASC LIMIT 1"
    )
    suspend fun findExistingPlaylist(sourceUrl: String, name: String): PlaylistEntity?

    @Query(
        "UPDATE playlists SET name = :name, coverUrl = :coverUrl, sourceUrl = :sourceUrl WHERE playlistId = :playlistId"
    )
    suspend fun updatePlaylistMetadata(
        playlistId: Long,
        name: String,
        coverUrl: String,
        sourceUrl: String
    )

    @Query("UPDATE playlists SET name = :newName WHERE playlistId = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, newName: String)

    @Query("DELETE FROM playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistRefs(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)

    @Query("DELETE FROM playlist_tracks WHERE trackId = :trackId")
    suspend fun removeTrackFromAllPlaylists(trackId: String)

    // --- Download Queue ---
    @Query("SELECT * FROM download_tasks ORDER BY createdAt DESC")
    fun observeDownloadTasks(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE status = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun nextQueuedTask(): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getTask(taskId: String): DownloadTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: DownloadTaskEntity)

    @Query(
        "UPDATE download_tasks SET status = :status, progress = :progress, statusMessage = :message, updatedAt = :updatedAt WHERE taskId = :taskId"
    )
    suspend fun updateTaskProgress(
        taskId: String,
        status: String,
        progress: Float,
        message: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE download_tasks SET status = 'COMPLETED', progress = 100, statusMessage = :message, outputTrackId = :trackId, updatedAt = :updatedAt WHERE taskId = :taskId"
    )
    suspend fun markTaskCompleted(
        taskId: String,
        trackId: String,
        message: String = "Téléchargé",
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_tasks SET status = 'QUEUED', progress = 0, statusMessage = 'En attente…' WHERE status = 'DOWNLOADING'")
    suspend fun resetInterruptedDownloads()

    @Query("DELETE FROM download_tasks WHERE taskId = :taskId")
    suspend fun deleteTask(taskId: String)

    @Query("DELETE FROM download_tasks WHERE status IN ('COMPLETED', 'CANCELED')")
    suspend fun clearFinishedTasks()
}

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        DownloadTaskEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN releaseCategory TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN releaseCategory TEXT NOT NULL DEFAULT 'single'")
                db.execSQL("ALTER TABLE playlists ADD COLUMN coverUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN sourceUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "loadtify_library.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
