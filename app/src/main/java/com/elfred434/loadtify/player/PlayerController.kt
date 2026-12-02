package com.elfred434.loadtify.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.elfred434.loadtify.data.local.PlayHistoryEntity
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.LyricsEngine
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LrcLine
import com.elfred434.loadtify.model.LyricsParser
import com.elfred434.loadtify.model.PodcastEpisode
import com.elfred434.loadtify.model.SongIdentity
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class PlayableQueueItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUri: String = "",
    val localTrackId: String? = null,
    val syncedLrc: String = "",
    val plainLyrics: String = "",
    val isStream: Boolean = false,
    val replayGainDb: Double = 0.0,
    val replayPeak: Double = 1.0,
    val hasReplayGain: Boolean = false,
    val podcastGuid: String? = null,
    val podcastFeedUrl: String = ""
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
    private val onLocalTrackStarted: (String) -> Unit,
    private val onPlayHistoryRecorded: (PlayHistoryEntity) -> Unit = {},
    private val onPodcastProgress: (guid: String, feedUrl: String, posMs: Long, durMs: Long) -> Unit = { _, _, _, _ -> }
) {
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var controller: MediaController? = null
    private val itemByMediaId = LinkedHashMap<String, PlayableQueueItem>()

    // Optional deferred catalog stream playlist (e.g. when streaming a Saved Link without downloading!)
    private var streamPlaylistSongs: List<CatalogSong> = emptyList()
    private var streamPlaylistIndex: Int = -1

    @Volatile
    private var loudnessNormalizationEnabled: Boolean = true

    // Active play-session accumulator for Stats (`PR #772` `play_history.py`)
    private var activeSessionItem: PlayableQueueItem? = null
    private var activeSessionAccumulatedMs: Long = 0L
    private var lastPodcastSaveTick: Int = 0

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    init {
        connectSession()
        startTicker()
    }

    fun setLoudnessNormalization(enabled: Boolean) {
        loudnessNormalizationEnabled = enabled
        mainScope.launch { applyReplayGainVolume(_state.value.currentItem) }
    }

    private fun applyReplayGainVolume(item: PlayableQueueItem?) {
        val mc = controller ?: return
        if (!loudnessNormalizationEnabled || item == null || !item.hasReplayGain) {
            mc.volume = 1.0f
            return
        }
        val gainLinear = 10.0.pow(item.replayGainDb / 20.0)
        val peakSafeCap = 1.0 / max(item.replayPeak, 1.0)
        val effective = min(gainLinear, peakSafeCap).coerceIn(0.25, 1.0)
        mc.volume = effective.toFloat()
    }

    private fun flushPlaySessionIfEligible() {
        val prev = activeSessionItem
        val playedMs = activeSessionAccumulatedMs
        activeSessionItem = null
        activeSessionAccumulatedMs = 0L
        if (prev != null && prev.podcastGuid == null && playedMs >= 8_000L) {
            onPlayHistoryRecorded(
                PlayHistoryEntity(
                    trackId = prev.localTrackId ?: prev.id,
                    songKey = SongIdentity.buildKey(prev.artist, prev.title),
                    title = prev.title,
                    artist = prev.artist,
                    album = prev.album,
                    coverUrl = prev.artworkUri,
                    durationPlayedMs = playedMs,
                    playedAt = System.currentTimeMillis(),
                    isStream = prev.isStream
                )
            )
        }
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
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            syncFromPlayer()
                            // Auto-advance multi-track catalog stream playlist (Saved Links streaming!)
                            if (playbackState == Player.STATE_ENDED &&
                                streamPlaylistSongs.isNotEmpty() &&
                                streamPlaylistIndex in 0 until streamPlaylistSongs.lastIndex
                            ) {
                                flushPlaySessionIfEligible()
                                streamPlaylistIndex++
                                playStreamPlaylistCurrentIndex()
                            } else if (playbackState == Player.STATE_ENDED) {
                                val cur = _state.value.currentItem
                                if (cur?.podcastGuid != null) {
                                    val dur = mc.duration.coerceAtLeast(1L)
                                    onPodcastProgress(cur.podcastGuid, cur.podcastFeedUrl, dur, dur)
                                }
                                flushPlaySessionIfEligible()
                            }
                        }
                        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = syncFromPlayer()
                        override fun onRepeatModeChanged(repeatMode: Int) = syncFromPlayer()
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            flushPlaySessionIfEligible()
                            syncFromPlayer()
                            val id = mediaItem?.mediaId ?: return
                            val qItem = itemByMediaId[id]
                            activeSessionItem = qItem
                            activeSessionAccumulatedMs = 0L
                            applyReplayGainVolume(qItem)
                            qItem?.localTrackId?.let(onLocalTrackStarted)
                            if (qItem != null && qItem.podcastGuid == null && qItem.syncedLrc.isBlank() && qItem.plainLyrics.isBlank()) {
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
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.coerceAtLeast(0L)
                    val cur = _state.value.currentItem
                    if (cur != null) {
                        if (activeSessionItem?.id != cur.id) {
                            flushPlaySessionIfEligible()
                            activeSessionItem = cur
                        }
                        activeSessionAccumulatedMs += 250L
                        if (cur.podcastGuid != null) {
                            lastPodcastSaveTick++
                            if (lastPodcastSaveTick >= 20) { // Every ~5s
                                lastPodcastSaveTick = 0
                                onPodcastProgress(cur.podcastGuid, cur.podcastFeedUrl, pos, dur)
                            }
                        }
                    }
                    _state.update {
                        it.copy(positionMs = pos, durationMs = dur)
                    }
                }
                delay(250L)
            }
        }
    }

    private fun syncFromPlayer() {
        val mc = controller ?: return
        val mediaId = mc.currentMediaItem?.mediaId
        val current = mediaId?.let { itemByMediaId[it] } ?: _state.value.currentItem
        val orderedQueue = if (streamPlaylistSongs.isNotEmpty()) {
            streamPlaylistSongs.map { s ->
                PlayableQueueItem(
                    id = "stream:${s.id}",
                    title = s.title,
                    artist = s.artistLine.ifBlank { s.primaryArtist },
                    album = s.albumName,
                    artworkUri = s.coverUrl,
                    isStream = true
                )
            }
        } else {
            (0 until mc.mediaItemCount).mapNotNull { idx ->
                itemByMediaId[mc.getMediaItemAt(idx).mediaId]
            }
        }
        val activeIdx = if (streamPlaylistSongs.isNotEmpty()) {
            streamPlaylistIndex.coerceAtLeast(0)
        } else {
            mc.currentMediaItemIndex.coerceAtLeast(0)
        }
        _state.update {
            it.copy(
                currentItem = current,
                queue = orderedQueue,
                currentIndex = activeIdx,
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING || it.isBuffering && !mc.isPlaying && mc.playbackState == Player.STATE_IDLE,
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
        flushPlaySessionIfEligible()
        streamPlaylistSongs = emptyList()
        streamPlaylistIndex = -1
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
                    isStream = false,
                    replayGainDb = t.replayGainDb,
                    replayPeak = t.replayPeak,
                    hasReplayGain = t.hasReplayGain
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
            applyReplayGainVolume(itemByMediaId[valid[safeIdx].id])
            mc.prepare()
            mc.play()
            syncFromPlayer()
        }
    }

    fun streamCatalogSong(song: CatalogSong, onError: (String) -> Unit = {}) {
        streamCatalogCollection(listOf(song), 0, onError)
    }

    /**
     * Streams an entire catalog playlist or album (e.g. a Saved Link `PR #732`!) without downloading to the library.
     */
    fun streamCatalogCollection(
        songs: List<CatalogSong>,
        startIndex: Int = 0,
        onError: (String) -> Unit = {}
    ) {
        if (songs.isEmpty()) return
        flushPlaySessionIfEligible()
        streamPlaylistSongs = songs
        streamPlaylistIndex = startIndex.coerceIn(0, songs.lastIndex)
        playStreamPlaylistCurrentIndex(onError)
    }

    private fun playStreamPlaylistCurrentIndex(onError: (String) -> Unit = {}) {
        val song = streamPlaylistSongs.getOrNull(streamPlaylistIndex) ?: return
        val tempId = "stream:${song.id}"
        val placeholder = PlayableQueueItem(
            id = tempId,
            title = song.title,
            artist = song.artistLine.ifBlank { song.primaryArtist },
            album = song.albumName,
            artworkUri = song.coverUrl,
            isStream = true
        )
        _state.update {
            it.copy(
                currentItem = placeholder,
                currentIndex = streamPlaylistIndex,
                isBuffering = true
            )
        }

        ioScope.launch {
            val resolvedUri = resolveStreamUri(song)
            if (resolvedUri.isNullOrBlank()) {
                mainScope.launch {
                    _state.update { it.copy(isBuffering = false) }
                    if (streamPlaylistSongs.size > 1 && streamPlaylistIndex < streamPlaylistSongs.lastIndex) {
                        streamPlaylistIndex++
                        playStreamPlaylistCurrentIndex(onError)
                    } else {
                        onError("Impossible de lire ce titre en streaming.")
                    }
                }
                return@launch
            }

            mainScope.launch {
                val mc = controller ?: return@launch
                itemByMediaId[tempId] = placeholder
                activeSessionItem = placeholder
                activeSessionAccumulatedMs = 0L
                mc.volume = 1.0f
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

    fun playPodcastEpisode(
        episode: PodcastEpisode,
        feedUrl: String = "",
        startPositionMs: Long = 0L
    ) {
        flushPlaySessionIfEligible()
        streamPlaylistSongs = emptyList()
        streamPlaylistIndex = -1
        val id = "pod:${episode.guid}"
        val qItem = PlayableQueueItem(
            id = id,
            title = episode.title,
            artist = episode.showTitle,
            album = "Podcast",
            artworkUri = episode.showArtworkUrl,
            plainLyrics = episode.description,
            isStream = true,
            podcastGuid = episode.guid,
            podcastFeedUrl = feedUrl
        )
        mainScope.launch {
            val mc = controller ?: return@launch
            itemByMediaId[id] = qItem
            mc.volume = 1.0f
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
            mc.setMediaItem(item, startPositionMs.coerceAtLeast(0L))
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
        if (mc.isPlaying) {
            val cur = _state.value.currentItem
            if (cur?.podcastGuid != null) {
                onPodcastProgress(cur.podcastGuid, cur.podcastFeedUrl, mc.currentPosition, mc.duration)
            }
            mc.pause()
        } else {
            mc.play()
        }
    }

    fun skipNext() {
        if (streamPlaylistSongs.isNotEmpty()) {
            flushPlaySessionIfEligible()
            if (streamPlaylistIndex < streamPlaylistSongs.lastIndex) {
                streamPlaylistIndex++
                playStreamPlaylistCurrentIndex()
            }
            return
        }
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) mc.seekToNextMediaItem() else mc.seekTo(0L)
    }

    fun skipPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3_500L) {
            mc.seekTo(0L)
            return
        }
        if (streamPlaylistSongs.isNotEmpty() && streamPlaylistIndex > 0) {
            flushPlaySessionIfEligible()
            streamPlaylistIndex--
            playStreamPlaylistCurrentIndex()
            return
        }
        if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
        } else {
            mc.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun jumpToQueueIndex(index: Int) {
        if (streamPlaylistSongs.isNotEmpty()) {
            if (index in streamPlaylistSongs.indices) {
                flushPlaySessionIfEligible()
                streamPlaylistIndex = index
                playStreamPlaylistCurrentIndex()
            }
            return
        }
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
