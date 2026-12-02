package com.elfred434.loadtify.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

    @Query("UPDATE tracks SET syncedLyrics = :synced, plainLyrics = :plain, lrcPath = CASE WHEN :lrcPath != '' THEN :lrcPath ELSE lrcPath END WHERE id = :id")
    suspend fun updateLyrics(id: String, synced: String, plain: String, lrcPath: String = "")

    @Query("UPDATE tracks SET coverPath = :coverPath, remoteCoverUrl = CASE WHEN :remoteUrl != '' THEN :remoteUrl ELSE remoteCoverUrl END WHERE id = :id")
    suspend fun updateTrackCover(id: String, coverPath: String, remoteUrl: String = "")

    @Query(
        """
        UPDATE tracks
        SET loudnessLufs = :lufs, replayGainDb = :gainDb, replayPeak = :peak, hasReplayGain = 1
        WHERE id = :id
        """
    )
    suspend fun updateTrackReplayGain(id: String, lufs: Double, gainDb: Double, peak: Double)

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

    @Query("UPDATE playlists SET coverUrl = :coverUrl, updatedAt = :now WHERE playlistId = :playlistId")
    suspend fun updatePlaylistCover(playlistId: Long, coverUrl: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET isHidden = :hidden, updatedAt = :now WHERE playlistId = :playlistId")
    suspend fun setPlaylistHidden(playlistId: Long, hidden: Boolean, now: Long = System.currentTimeMillis())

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

    // --- Download Queue & Still Missing ---
    @Query("SELECT * FROM queue_tasks ORDER BY createdAt DESC")
    fun observeQueueTasks(): Flow<List<QueueTaskEntity>>

    @Query("SELECT * FROM queue_tasks WHERE status IN ('QUEUED', 'DOWNLOADING') ORDER BY createdAt ASC")
    suspend fun getActiveQueueTasks(): List<QueueTaskEntity>

    @Query("SELECT * FROM queue_tasks WHERE status = 'QUEUED' AND nextRetryAfterMs <= :now ORDER BY createdAt ASC LIMIT 1")
    suspend fun nextQueuedTask(now: Long = System.currentTimeMillis()): QueueTaskEntity?

    @Query("SELECT * FROM queue_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getQueueTaskById(taskId: String): QueueTaskEntity?

    @Query("SELECT * FROM queue_tasks WHERE stillMissing = 1 AND status = 'FAILED'")
    suspend fun getStillMissingTasks(): List<QueueTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueTask(task: QueueTaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueTasks(tasks: List<QueueTaskEntity>)

    @Query(
        """
        UPDATE queue_tasks
        SET status = :status, progress = :progress, statusDetail = :detail,
            errorMessage = :error, resultTrackId = :resultTrackId,
            sourceAttemptsJson = CASE WHEN :sourceAttemptsJson != '' THEN :sourceAttemptsJson ELSE sourceAttemptsJson END,
            stillMissing = :stillMissing,
            failureCount = :failureCount,
            nextRetryAfterMs = :nextRetryAfterMs,
            updatedAt = :now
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
        sourceAttemptsJson: String = "",
        stillMissing: Boolean = false,
        failureCount: Int = 0,
        nextRetryAfterMs: Long = 0L,
        now: Long = System.currentTimeMillis()
    )

    @Query("UPDATE queue_tasks SET status = 'QUEUED', progress = 0, statusDetail = 'En attente' WHERE status = 'DOWNLOADING'")
    suspend fun resetInterruptedDownloads()

    @Query(
        """
        UPDATE queue_tasks
        SET status = 'QUEUED', progress = 0, statusDetail = 'Nouvel essai…',
            errorMessage = '', stillMissing = 0, nextRetryAfterMs = 0,
            audioOverride = :audioOverride, updatedAt = :now
        WHERE taskId = :taskId
        """
    )
    suspend fun retryQueueTask(taskId: String, audioOverride: String = "", now: Long = System.currentTimeMillis())

    @Query(
        """
        UPDATE queue_tasks
        SET status = 'QUEUED', progress = 0, statusDetail = 'Nouvel essai…',
            errorMessage = '', stillMissing = 0, nextRetryAfterMs = 0
        WHERE status = 'FAILED'
        """
    )
    suspend fun retryAllFailedTasks()

    @Query("UPDATE queue_tasks SET nextRetryAfterMs = 0 WHERE status IN ('FAILED', 'QUEUED')")
    suspend fun clearAllRetryBackoffs()

    @Query("UPDATE queue_tasks SET stillMissing = 0 WHERE taskId = :taskId")
    suspend fun dismissStillMissing(taskId: String)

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

    // --- Podcast Subscriptions & Episode Progress ---
    @Query("SELECT * FROM podcast_subs ORDER BY addedAt DESC")
    fun observePodcastSubs(): Flow<List<PodcastSubEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPodcastSub(sub: PodcastSubEntity)

    @Query("DELETE FROM podcast_subs WHERE feedUrl = :feedUrl")
    suspend fun deletePodcastSub(feedUrl: String)

    @Query("SELECT * FROM podcast_progress")
    fun observePodcastProgress(): Flow<List<PodcastProgressEntity>>

    @Query("SELECT * FROM podcast_progress WHERE episodeGuid = :guid LIMIT 1")
    suspend fun getPodcastProgress(guid: String): PodcastProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPodcastProgress(progress: PodcastProgressEntity)

    // --- Saved Links (PR #732 `saved_links.py`) ---
    @Query("SELECT * FROM saved_links ORDER BY createdAt DESC")
    fun observeSavedLinks(): Flow<List<SavedLinkEntity>>

    @Query("SELECT COUNT(*) FROM saved_links")
    suspend fun countSavedLinks(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedLink(link: SavedLinkEntity)

    @Query("DELETE FROM saved_links WHERE url = :url")
    suspend fun deleteSavedLink(url: String)

    @Query("DELETE FROM saved_links WHERE url IN (SELECT url FROM saved_links ORDER BY createdAt ASC LIMIT :excess)")
    suspend fun trimOldestSavedLinks(excess: Int)

    // --- Play History & Stats (PR #772 `play_history.py`) ---
    @Query("SELECT * FROM play_history ORDER BY playedAt DESC")
    fun observePlayHistory(): Flow<List<PlayHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlayHistory(entry: PlayHistoryEntity): Long
}

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        QueueTaskEntity::class,
        WatchItemEntity::class,
        PodcastSubEntity::class,
        SavedLinkEntity::class,
        PlayHistoryEntity::class,
        PodcastProgressEntity::class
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
                db.execSQL("ALTER TABLE tracks ADD COLUMN loudnessLufs REAL NOT NULL DEFAULT -18.0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainDb REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayPeak REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN hasReplayGain INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tracks ADD COLUMN isLossless INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE playlists ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE queue_tasks ADD COLUMN sourceAttemptsJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE queue_tasks ADD COLUMN stillMissing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE queue_tasks ADD COLUMN failureCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE queue_tasks ADD COLUMN nextRetryAfterMs INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE watch_items ADD COLUMN consecutiveReadFailures INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE watch_items ADD COLUMN lastReadError TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE watch_items ADD COLUMN seenReleaseIdsCsv TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_links` (
                        `url` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `coverUrl` TEXT NOT NULL,
                        `mosaicUrlsCsv` TEXT NOT NULL,
                        `trackCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`url`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `play_history` (
                        `playId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `trackId` TEXT NOT NULL,
                        `songKey` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL,
                        `coverUrl` TEXT NOT NULL,
                        `durationPlayedMs` INTEGER NOT NULL,
                        `playedAt` INTEGER NOT NULL,
                        `isStream` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_history_playedAt` ON `play_history` (`playedAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `podcast_progress` (
                        `episodeGuid` TEXT NOT NULL,
                        `feedUrl` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`episodeGuid`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "loadtify_v3.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
