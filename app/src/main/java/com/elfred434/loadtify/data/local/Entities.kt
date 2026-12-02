package com.elfred434.loadtify.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.SourceAttemptRecord
import com.elfred434.loadtify.model.SourceAttemptsCodec
import java.io.File

object TaskState {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELED = "CANCELED"
}

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["spotifyId"]),
        Index(value = ["isrc"]),
        Index(value = ["songKey"]),
        Index(value = ["inTrash"])
    ]
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val spotifyId: String = "",
    val youtubeId: String = "",
    val isrc: String = "",
    val songKey: String = "",
    val title: String,
    val artist: String,
    val artistsCsv: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val releaseKind: String = ReleaseKind.ALBUM.code,
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val durationMs: Long = 0L,
    val releaseYear: String = "",
    val explicit: Boolean = false,
    val filePath: String,
    val publicUri: String = "",
    val lrcPath: String = "",
    val coverPath: String = "",
    val remoteCoverUrl: String = "",
    val format: String = "MP3",
    val bitrateKbps: Int = 320,
    val fileSizeBytes: Long = 0L,
    val syncedLyrics: String = "",
    val plainLyrics: String = "",
    val sourceUrl: String = "",
    val liked: Boolean = false,
    val playCount: Int = 0,
    val inTrash: Boolean = false,
    val trashedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    // v3.1 Downtify parity: ReplayGain 2.0 / EBU R128 & Audio Quality metadata
    val loudnessLufs: Double = -18.0,
    val replayGainDb: Double = 0.0,
    val replayPeak: Double = 1.0,
    val hasReplayGain: Boolean = false,
    val isLossless: Boolean = false
) {
    val bestArtworkModel: Any?
        get() {
            if (coverPath.isNotBlank()) {
                val f = File(coverPath)
                if (f.exists() && f.length() > 256L) return f
            }
            return remoteCoverUrl.takeIf { it.isNotBlank() }
        }

    val durationSec: Int
        get() = (durationMs / 1000L).toInt()

    fun toCatalogSong(): CatalogSong = CatalogSong(
        id = spotifyId.ifBlank { id },
        title = title,
        artists = artistsCsv.split("|").map { it.trim() }.filter { it.isNotBlank() }
            .ifEmpty { listOf(artist) },
        albumName = album,
        albumArtist = albumArtist.ifBlank { artist },
        coverUrl = remoteCoverUrl,
        durationSec = durationSec,
        trackNumber = trackNumber,
        discNumber = discNumber,
        releaseYear = releaseYear,
        isrc = isrc,
        explicit = explicit,
        sourceUrl = sourceUrl,
        spotifyId = spotifyId,
        youtubeVideoId = youtubeId,
        releaseKind = ReleaseKind.fromCode(releaseKind, albumTitle = album, trackTitle = title)
    )
}

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["sourceUrl"])]
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val playlistId: Long = 0L,
    val name: String,
    val description: String = "",
    val sourceUrl: String = "",
    val spotifyId: String = "",
    val coverUrl: String = "",
    val localCoverPath: String = "",
    val m3uPath: String = "",
    val expectedCount: Int = 0,
    val isAlbumMode: Boolean = false,
    val isHidden: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["playlistId"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["trackId"])
    ]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: String,
    val position: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

data class PlaylistWithOrderedTracks(
    val playlist: PlaylistEntity,
    val tracks: List<TrackEntity>
) {
    val mosaicCovers: List<Any>
        get() {
            if (playlist.localCoverPath.isNotBlank() && File(playlist.localCoverPath).exists()) {
                return listOf(File(playlist.localCoverPath))
            }
            if (playlist.coverUrl.isNotBlank()) {
                return listOf(playlist.coverUrl)
            }
            return tracks.mapNotNull { it.bestArtworkModel }.distinct().take(4)
        }
}

@Entity(
    tableName = "queue_tasks",
    indices = [
        Index(value = ["status"]),
        Index(value = ["songKey"]),
        Index(value = ["spotifyId"])
    ]
)
data class QueueTaskEntity(
    @PrimaryKey val taskId: String,
    val spotifyId: String = "",
    val youtubeId: String = "",
    val isrc: String = "",
    val songKey: String = "",
    val title: String,
    val artist: String,
    val artistsCsv: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val releaseKind: String = ReleaseKind.ALBUM.code,
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val durationSec: Int = 0,
    val releaseYear: String = "",
    val explicit: Boolean = false,
    val coverUrl: String = "",
    val sourceUrl: String = "",
    val audioOverride: String = "",
    val format: String = "MP3",
    val targetPlaylistId: Long = 0L,
    val playlistPosition: Int = 0,
    val compileAsAlbumName: String = "",
    val replaceExistingTrackId: String = "",
    val status: String = TaskState.QUEUED,
    val progress: Float = 0f,
    val statusDetail: String = "En attente",
    val errorMessage: String = "",
    val resultTrackId: String = "",
    // v3.1 Downtify parity: per-source breakdown (PR #725), Still Missing (PR #742), Retry Backoff (PR #726)
    val sourceAttemptsJson: String = "",
    val stillMissing: Boolean = false,
    val failureCount: Int = 0,
    val nextRetryAfterMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val sourceAttempts: List<SourceAttemptRecord>
        get() = SourceAttemptsCodec.decode(sourceAttemptsJson)
}

@Entity(
    tableName = "watch_items",
    indices = [Index(value = ["sourceUrl"], unique = true)]
)
data class WatchItemEntity(
    @PrimaryKey(autoGenerate = true) val watchId: Long = 0L,
    val kind: String, // PLAYLIST or ARTIST
    val name: String,
    val sourceUrl: String,
    val coverUrl: String = "",
    val autoDownload: Boolean = true,
    val targetPlaylistId: Long = 0L,
    val lastKnownCount: Int = 0,
    val lastSyncedNewCount: Int = 0,
    val lastCheckedAt: Long = 0L,
    // v3.1 Downtify parity: unreadable watch detection (PR #737) + unseen artist releases (PR #712)
    val consecutiveReadFailures: Int = 0,
    val lastReadError: String = "",
    val seenReleaseIdsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "podcast_subs")
data class PodcastSubEntity(
    @PrimaryKey val feedUrl: String,
    val title: String,
    val author: String = "",
    val artworkUrl: String = "",
    val description: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

/**
 * Port of Downtify PR #732 (`downtify/saved_links.py` + `0008_saved_links`):
 * Bookmarked Spotify / Deezer / YouTube Music playlist & album links for instant live streaming
 * without downloading files or writing `.m3u` playlists.
 */
@Entity(tableName = "saved_links")
data class SavedLinkEntity(
    @PrimaryKey val url: String,
    val provider: String,
    val kind: String, // PLAYLIST or ALBUM
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val mosaicUrlsCsv: String = "",
    val trackCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val mosaicCovers: List<String>
        get() = mosaicUrlsCsv.split("|").map { it.trim() }.filter { it.isNotBlank() }.take(4)
}

/**
 * Port of Downtify PR #772 (`downtify/play_history.py` + `0009_play_history`):
 * Records listening sessions for the Stats page (`StatsScreen`).
 */
@Entity(
    tableName = "play_history",
    indices = [Index(value = ["playedAt"])]
)
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val playId: Long = 0L,
    val trackId: String,
    val songKey: String = "",
    val title: String,
    val artist: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationPlayedMs: Long,
    val playedAt: Long = System.currentTimeMillis(),
    val isStream: Boolean = false
)

/**
 * Port of Downtify PR #758 (Podcast per-episode playback progress & completion).
 */
@Entity(tableName = "podcast_progress")
data class PodcastProgressEntity(
    @PrimaryKey val episodeGuid: String,
    val feedUrl: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
