package com.elfred434.loadtify.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    // --- Library Tracks & Trash ---
    @Query("SELECT * FROM tracks WHERE inTrash = 0 ORDER BY addedAt DESC")
    fun observeActiveTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE inTrash = 1 ORDER BY trashedAt DESC")
    fun observeTrashTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE inTrash = 0 AND liked = 1 ORDER BY addedAt DESC")
    fun observeLikedTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE inTrash = 0")
    suspend fun getAllActiveTracks(): List<TrackEntity>

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracksIncludingTrash(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackById(id: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Query("UPDATE tracks SET liked = :liked WHERE id = :id")
    suspend fun setTrackLiked(id: String, liked: Boolean)

    @Query("UPDATE tracks SET playCount = playCount + 1 WHERE id = :id")
    suspend fun incrementPlayCount(id: String)

    @Query("UPDATE tracks SET syncedLyrics = :synced, plainLyrics = :plain WHERE id = :id")
    suspend fun updateLyrics(id: String, synced: String, plain: String)

    @Query(
        """
        UPDATE tracks
        SET title = :title, artist = :artist, album = :album, albumArtist = :albumArtist,
            trackNumber = :trackNumber, releaseYear = :releaseYear, songKey = :songKey
        WHERE id = :id
        """
    )
    suspend fun updateTrackMetadata(
        id: String,
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        trackNumber: Int,
        releaseYear: String,
        songKey: String
    )

    @Query("UPDATE tracks SET inTrash = 1, trashedAt = :now WHERE id = :id")
    suspend fun moveTrackToTrash(id: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE tracks SET inTrash = 0, trashedAt = 0 WHERE id = :id")
    suspend fun restoreTrackFromTrash(id: String)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteTrackPermanently(id: String)

    @Query("SELECT * FROM tracks WHERE inTrash = 1")
    suspend fun getTrashTracksSnapshot(): List<TrackEntity>

    // --- Playlists & Ordered CrossRefs ---
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE playlistId = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE sourceUrl = :sourceUrl AND sourceUrl != '' LIMIT 1")
    suspend fun getPlaylistBySourceUrl(sourceUrl: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getPlaylistByName(name: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :now WHERE playlistId = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET m3uPath = :m3uPath, updatedAt = :now WHERE playlistId = :playlistId")
    suspend fun updatePlaylistM3uPath(playlistId: Long, m3uPath: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET expectedCount = :expectedCount, updatedAt = :now WHERE playlistId = :playlistId")
    suspend fun updatePlaylistExpectedCount(playlistId: Long, expectedCount: Int, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId ASC, position ASC, addedAt ASC")
    fun observeAllPlaylistCrossRefs(): Flow<List<PlaylistTrackCrossRef>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON pt.trackId = t.id
        WHERE pt.playlistId = :playlistId AND t.inTrash = 0
        ORDER BY pt.position ASC, pt.addedAt ASC
        """
    )
    suspend fun getOrderedTracksForPlaylist(playlistId: Long): List<TrackEntity>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getMaxPositionInPlaylist(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistTrack(ref: PlaylistTrackCrossRef)

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId)")
    suspend fun isTrackInPlaylist(playlistId: Long, trackId: String): Boolean

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String)

    // --- Download Queue ---
    @Query("SELECT * FROM queue_tasks ORDER BY createdAt DESC")
    fun observeQueueTasks(): Flow<List<QueueTaskEntity>>

    @Query("SELECT * FROM queue_tasks WHERE status IN ('QUEUED', 'DOWNLOADING') ORDER BY createdAt ASC")
    suspend fun getActiveQueueTasks(): List<QueueTaskEntity>

    @Query("SELECT * FROM queue_tasks WHERE status = 'QUEUED' ORDER BY createdAt ASC LIMIT 1")
    suspend fun nextQueuedTask(): QueueTaskEntity?

    @Query("SELECT * FROM queue_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getQueueTaskById(taskId: String): QueueTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueTask(task: QueueTaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueTasks(tasks: List<QueueTaskEntity>)

    @Query(
        """
        UPDATE queue_tasks
        SET status = :status, progress = :progress, statusDetail = :detail,
            errorMessage = :error, resultTrackId = :resultTrackId, updatedAt = :now
        WHERE taskId = :taskId
        """
    )
    suspend fun updateQueueTaskProgress(
        taskId: String,
        status: String,
        progress: Float,
        detail: String,
        error: String = "",
        resultTrackId: String = "",
        now: Long = System.currentTimeMillis()
    )

    @Query("UPDATE queue_tasks SET status = 'QUEUED', progress = 0, statusDetail = 'En attente' WHERE status = 'DOWNLOADING'")
    suspend fun resetInterruptedDownloads()

    @Query(
        """
        UPDATE queue_tasks
        SET status = 'QUEUED', progress = 0, statusDetail = 'Nouvel essai…',
            errorMessage = '', audioOverride = :audioOverride, updatedAt = :now
        WHERE taskId = :taskId
        """
    )
    suspend fun retryQueueTask(taskId: String, audioOverride: String = "", now: Long = System.currentTimeMillis())

    @Query("UPDATE queue_tasks SET status = 'QUEUED', progress = 0, statusDetail = 'Nouvel essai…', errorMessage = '' WHERE status = 'FAILED'")
    suspend fun retryAllFailedTasks()

    @Query("DELETE FROM queue_tasks WHERE taskId = :taskId")
    suspend fun deleteQueueTask(taskId: String)

    @Query("DELETE FROM queue_tasks WHERE status IN ('COMPLETED', 'CANCELED')")
    suspend fun clearFinishedQueueTasks()

    // --- Watch / Monitor ---
    @Query("SELECT * FROM watch_items ORDER BY createdAt DESC")
    fun observeWatchItems(): Flow<List<WatchItemEntity>>

    @Query("SELECT * FROM watch_items ORDER BY createdAt DESC")
    suspend fun getAllWatchItems(): List<WatchItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchItem(item: WatchItemEntity): Long

    @Query("DELETE FROM watch_items WHERE watchId = :watchId")
    suspend fun deleteWatchItem(watchId: Long)

    // --- Podcast Subscriptions ---
    @Query("SELECT * FROM podcast_subs ORDER BY addedAt DESC")
    fun observePodcastSubs(): Flow<List<PodcastSubEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPodcastSub(sub: PodcastSubEntity)

    @Query("DELETE FROM podcast_subs WHERE feedUrl = :feedUrl")
    suspend fun deletePodcastSub(feedUrl: String)
}

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        QueueTaskEntity::class,
        WatchItemEntity::class,
        PodcastSubEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "loadtify_v3.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
