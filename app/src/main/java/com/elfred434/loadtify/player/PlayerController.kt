package com.elfred434.loadtify.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.LyricsEngine
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LrcLine
import com.elfred434.loadtify.model.LyricsParser
import com.elfred434.loadtify.model.PodcastEpisode
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class PlayableQueueItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUri: String = "",
    val localTrackId: String? = null,
    val syncedLrc: String = "",
    val plainLyrics: String = "",
    val isStream: Boolean = false
) {
    val parsedLrcLines: List<LrcLine>
        get() = LyricsParser.parseLrc(syncedLrc)
}

data class PlayerUiState(
    val currentItem: PlayableQueueItem? = null,
    val queue: List<PlayableQueueItem> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
) {
    val activeLrcIndex: Int
        get() {
            val lines = currentItem?.parsedLrcLines.orEmpty()
            if (lines.isEmpty()) return -1
            return lines.indexOfLast { it.timeMs <= positionMs + 150L }
        }
}

class PlayerController(
    private val appContext: Context,
    private val resolveStreamUri: suspend (CatalogSong) -> String?,
    private val onLocalTrackStarted: (String) -> Unit
) {
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var controller: MediaController? = null
    private val itemByMediaId = LinkedHashMap<String, PlayableQueueItem>()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    init {
        connectSession()
        startTicker()
    }

    private fun connectSession() {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener(
            {
                runCatching {
                    val mc = future.get()
                    controller = mc
                    mc.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) = syncFromPlayer()
                        override fun onPlaybackStateChanged(playbackState: Int) = syncFromPlayer()
                        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = syncFromPlayer()
                        override fun onRepeatModeChanged(repeatMode: Int) = syncFromPlayer()
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            syncFromPlayer()
                            val id = mediaItem?.mediaId ?: return
                            val qItem = itemByMediaId[id]
                            qItem?.localTrackId?.let(onLocalTrackStarted)
                            if (qItem != null && qItem.syncedLrc.isBlank() && qItem.plainLyrics.isBlank()) {
                                fetchMissingLyricsInBackground(qItem)
                            }
                        }
                    })
                    syncFromPlayer()
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    private fun startTicker() {
        mainScope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = mc.currentPosition.coerceAtLeast(0L),
                            durationMs = mc.duration.coerceAtLeast(0L)
                        )
                    }
                }
                delay(200L)
            }
        }
    }

    private fun syncFromPlayer() {
        val mc = controller ?: return
        val mediaId = mc.currentMediaItem?.mediaId
        val current = mediaId?.let { itemByMediaId[it] }
        val orderedQueue = (0 until mc.mediaItemCount).mapNotNull { idx ->
            itemByMediaId[mc.getMediaItemAt(idx).mediaId]
        }
        _state.update {
            it.copy(
                currentItem = current,
                queue = orderedQueue,
                currentIndex = mc.currentMediaItemIndex.coerceAtLeast(0),
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING,
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                durationMs = mc.duration.coerceAtLeast(0L),
                shuffleEnabled = mc.shuffleModeEnabled,
                repeatMode = mc.repeatMode
            )
        }
    }

    fun playLocalTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
        val valid = tracks.filter { File(it.filePath).exists() }
        if (valid.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, valid.lastIndex)
        mainScope.launch {
            val mc = controller ?: return@launch
            itemByMediaId.clear()
            val mediaItems = valid.map { t ->
                val artUri = when {
                    t.coverPath.isNotBlank() && File(t.coverPath).exists() ->
                        Uri.fromFile(File(t.coverPath)).toString()
                    t.remoteCoverUrl.isNotBlank() -> t.remoteCoverUrl
                    else -> ""
                }
                val qItem = PlayableQueueItem(
                    id = t.id,
                    title = t.title,
                    artist = t.artist,
                    album = t.album,
                    artworkUri = artUri,
                    localTrackId = t.id,
                    syncedLrc = t.syncedLyrics,
                    plainLyrics = t.plainLyrics,
                    isStream = false
                )
                itemByMediaId[t.id] = qItem
                MediaItem.Builder()
                    .setMediaId(t.id)
                    .setUri(Uri.fromFile(File(t.filePath)))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(t.title)
                            .setArtist(t.artist)
                            .setAlbumTitle(t.album)
                            .apply { if (artUri.isNotBlank()) setArtworkUri(Uri.parse(artUri)) }
                            .build()
                    )
                    .build()
            }
            mc.setMediaItems(mediaItems, safeIdx, 0L)
            mc.prepare()
            mc.play()
            syncFromPlayer()
        }
    }

    fun streamCatalogSong(song: CatalogSong, onError: (String) -> Unit = {}) {
        val tempId = "stream:${song.id}"
        val placeholder = PlayableQueueItem(
            id = tempId,
            title = song.title,
            artist = song.artistLine.ifBlank { song.primaryArtist },
            album = song.albumName,
            artworkUri = song.coverUrl,
            isStream = true
        )
        _state.update { it.copy(currentItem = placeholder, isBuffering = true) }

        ioScope.launch {
            val resolvedUri = resolveStreamUri(song)
            if (resolvedUri.isNullOrBlank()) {
                mainScope.launch {
                    _state.update { it.copy(isBuffering = false) }
                    onError("Impossible de lire ce titre en streaming.")
                }
                return@launch
            }

            mainScope.launch {
                val mc = controller ?: return@launch
                itemByMediaId[tempId] = placeholder
                val mediaItem = MediaItem.Builder()
                    .setMediaId(tempId)
                    .setUri(Uri.parse(resolvedUri))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(placeholder.title)
                            .setArtist(placeholder.artist)
                            .setAlbumTitle(placeholder.album)
                            .apply { if (placeholder.artworkUri.isNotBlank()) setArtworkUri(Uri.parse(placeholder.artworkUri)) }
                            .build()
                    )
                    .build()
                mc.setMediaItem(mediaItem)
                mc.prepare()
                mc.play()
                syncFromPlayer()
                fetchMissingLyricsInBackground(placeholder)
            }
        }
    }

    fun playPodcastEpisode(episode: PodcastEpisode) {
        val id = "pod:${episode.guid}"
        val qItem = PlayableQueueItem(
            id = id,
            title = episode.title,
            artist = episode.showTitle,
            album = "Podcast",
            artworkUri = episode.showArtworkUrl,
            plainLyrics = episode.description,
            isStream = true
        )
        mainScope.launch {
            val mc = controller ?: return@launch
            itemByMediaId[id] = qItem
            val item = MediaItem.Builder()
                .setMediaId(id)
                .setUri(Uri.parse(episode.audioUrl))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(episode.title)
                        .setArtist(episode.showTitle)
                        .apply { if (episode.showArtworkUrl.isNotBlank()) setArtworkUri(Uri.parse(episode.showArtworkUrl)) }
                        .build()
                )
                .build()
            mc.setMediaItem(item)
            mc.prepare()
            mc.play()
            syncFromPlayer()
        }
    }

    fun refreshLyricsForTrack(trackId: String, synced: String, plain: String) {
        val existing = itemByMediaId[trackId] ?: return
        val updated = existing.copy(syncedLrc = synced, plainLyrics = plain)
        itemByMediaId[trackId] = updated
        if (_state.value.currentItem?.id == trackId) {
            _state.update { it.copy(currentItem = updated) }
        }
    }

    private fun fetchMissingLyricsInBackground(item: PlayableQueueItem) {
        ioScope.launch {
            val payload = LyricsEngine.fetchLyricsForSong(
                title = item.title,
                artist = item.artist.substringBefore(",").trim(),
                album = item.album
            )
            if (!payload.isEmpty) {
                mainScope.launch {
                    val updated = item.copy(syncedLrc = payload.syncedLrc, plainLyrics = payload.plainLyrics)
                    itemByMediaId[item.id] = updated
                    if (_state.value.currentItem?.id == item.id) {
                        _state.update { it.copy(currentItem = updated) }
                    }
                }
            }
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun skipNext() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) mc.seekToNextMediaItem() else mc.seekTo(0L)
    }

    fun skipPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3_500L || !mc.hasPreviousMediaItem()) {
            mc.seekTo(0L)
        } else {
            mc.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun jumpToQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index in 0 until mc.mediaItemCount) {
            mc.seekTo(index, 0L)
            mc.play()
        }
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        mc.repeatMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}
