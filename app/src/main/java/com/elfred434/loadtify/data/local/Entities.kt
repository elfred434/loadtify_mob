package com.elfred434.loadtify.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["artist"]),
        Index(value = ["album"]),
        Index(value = ["liked"])
    ]
)
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val durationSec: Int,
    val trackNumber: Int,
    val releaseYear: String,
    val format: String,
    val filePath: String,
    val publicUri: String = "",
    val coverPath: String = "",
    val coverUrl: String = "",
    val explicit: Boolean = false,
    val liked: Boolean = false,
    val syncedLyrics: String = "",
    val plainLyrics: String = "",
    val sourceUrl: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val playCount: Int = 0,
    val releaseCategory: String = ""
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val playlistId: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val coverUrl: String = "",
    val sourceUrl: String = "",
    val expectedCount: Int = 0
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    indices = [Index(value = ["trackId"])]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: String,
    val addedAt: Long = System.currentTimeMillis()
)

data class PlaylistWithTracks(
    @Embedded val playlist: PlaylistEntity,
    @Relation(
        parentColumn = "playlistId",
        entityColumn = "id",
        associateBy = Junction(
            value = PlaylistTrackCrossRef::class,
            parentColumn = "playlistId",
            entityColumn = "trackId"
        )
    )
    val tracks: List<TrackEntity>
)

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELED = "CANCELED"
}

@Entity(
    tableName = "download_tasks",
    indices = [Index(value = ["status"])]
)
data class DownloadTaskEntity(
    @PrimaryKey val taskId: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val coverUrl: String,
    val durationSec: Int,
    val trackNumber: Int,
    val releaseYear: String,
    val explicit: Boolean,
    val source: String,
    val sourceUrl: String,
    val directMediaUrl: String,
    val format: String,
    val status: String = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val statusMessage: String = "En attente…",
    val outputTrackId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val releaseCategory: String = "single",
    val targetPlaylistId: Long = 0L
)

@Entity(
    tableName = "watch_entries",
    indices = [Index(value = ["sourceUrl"], unique = true)]
)
data class WatchEntryEntity(
    @PrimaryKey(autoGenerate = true) val watchId: Long = 0L,
    val kind: String, // "playlist" | "artist"
    val name: String,
    val sourceUrl: String,
    val coverUrl: String = "",
    val lastKnownCount: Int = 0,
    val lastCheckedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "podcast_subscriptions")
data class PodcastSubscriptionEntity(
    @PrimaryKey val feedUrl: String,
    val title: String,
    val author: String,
    val artworkUrl: String = "",
    val addedAt: Long = System.currentTimeMillis()
)
