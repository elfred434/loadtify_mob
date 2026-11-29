package com.elfred434.loadtify.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.LrcLibClient
import com.elfred434.loadtify.data.remote.StreamResolver
import com.elfred434.loadtify.model.LyricTrackMatch
import com.elfred434.loadtify.model.ResolvedTrack
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PlayerUiState(
    val currentTrack: TrackEntity? = null,
    val previewTrack: ResolvedTrack? = null,
    val queue: List<TrackEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isStreamResolving: Boolean = false,
    val isFullTrackStream: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val streamError: String? = null
) {
    val hasActiveMedia: Boolean get() = currentTrack != null || previewTrack != null
    val isStreamingCurrent: Boolean get() = currentTrack?.id?.startsWith(STREAM_ID_PREFIX) == true

    companion object {
        const val STREAM_ID_PREFIX = "stream:"
    }
}

class PlayerController(
    private val appContext: Context,
    private val ensureYtDlpReady: suspend () -> Unit = {},
    private val onTrackStarted: (String) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var lyricsJob: Job? = null
    @Volatile
    private var pendingSeekMs: Long = 0L

    private val trackLookup = ConcurrentHashMap<String, TrackEntity>()
    private val localByContentKey = ConcurrentHashMap<String, TrackEntity>()
    private val streamBacking = ConcurrentHashMap<String, ResolvedTrack>()
    private val resolvedStreamUrls = ConcurrentHashMap<String, String>()
    private val ytDlpCacheDir = File(appContext.cacheDir, "ytdlp_cache").apply { mkdirs() }

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    init {
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener(
            {
                runCatching {
                    val mc = future.get()
                    controller = mc
                    attachListener(mc)
                }
            },
            MoreExecutors.directExecutor()
        )

        scope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = mc.currentPosition.coerceAtLeast(0L),
                            durationMs = mc.duration.takeIf { d -> d > 0L } ?: it.durationMs
                        )
                    }
                }
                delay(250L)
            }
        }
    }

    private fun attachListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update {
                    it.copy(
                        isPlaying = isPlaying,
                        positionMs = mc.currentPosition.coerceAtLeast(0L),
                        durationMs = mc.duration.takeIf { d -> d > 0L } ?: it.durationMs
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _state.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = mc.duration.takeIf { d -> d > 0L } ?: it.durationMs
                    )
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId.orEmpty()
                if (id.isBlank()) return
                val track = trackLookup[id]
                val backing = if (id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) streamBacking[id] else null
                if (track != null && !id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) {
                    onTrackStarted(track.id)
                }
                _state.update {
                    it.copy(
                        currentTrack = track ?: it.currentTrack,
                        previewTrack = backing,
                        currentIndex = mc.currentMediaItemIndex,
                        positionMs = 0L,
                        durationMs = (track?.durationSec ?: 0) * 1000L,
                        streamError = null
                    )
                }
                if (id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) {
                    fetchLiveStreamLyricsIfNeeded(id)
                    if (!resolvedStreamUrls.containsKey(id)) {
                        resolveAndSwapCurrentStreamItem(mc.currentMediaItemIndex, id, autoPlay = true)
                    }
                }
                prefetchUpcomingStreams(mc.currentMediaItemIndex)
            }

            override fun onPlayerError(error: PlaybackException) {
                val idx = mc.currentMediaItemIndex
                val id = mc.currentMediaItem?.mediaId.orEmpty()
                if (id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && !resolvedStreamUrls.containsKey(id)) {
                    resolveAndSwapCurrentStreamItem(idx, id, autoPlay = true)
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                _state.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _state.update { it.copy(repeatMode = repeatMode) }
            }
        })
    }

    fun syncTrackMetadata(updatedTracks: List<TrackEntity>) {
        localByContentKey.clear()
        for (t in updatedTracks) {
            trackLookup[t.id] = t
            val key = "${t.artist.trim().lowercase()}|${t.title.trim().lowercase()}"
            localByContentKey[key] = t
        }
        val currentId = _state.value.currentTrack?.id ?: return
        val refreshed = trackLookup[currentId]
        if (refreshed != null) {
            _state.update { prev ->
                prev.copy(
                    currentTrack = refreshed,
                    queue = prev.queue.map { q -> trackLookup[q.id] ?: q }
                )
            }
        }
    }

    fun syntheticTrackForResolved(resolved: ResolvedTrack): TrackEntity {
        val streamId = "${PlayerUiState.STREAM_ID_PREFIX}${resolved.contentKey}"
        streamBacking[streamId] = resolved
        trackLookup[streamId]?.let { existing -> return existing }
        val entity = TrackEntity(
            id = streamId,
            title = resolved.title,
            artist = resolved.artist,
            album = resolved.album,
            albumArtist = resolved.albumArtist.ifBlank { resolved.artist },
            durationSec = resolved.durationSec,
            trackNumber = resolved.trackNumber,
            releaseYear = resolved.releaseYear,
            format = if (resolved.source == "podcast") "PODCAST" else "STREAM",
            filePath = "",
            coverPath = "",
            coverUrl = resolved.coverUrl,
            explicit = resolved.explicit,
            sourceUrl = resolved.sourceUrl.ifBlank { resolved.directMediaUrl }
        )
        trackLookup[streamId] = entity
        return entity
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        val mc = controller ?: return
        val playable = tracks.filter {
            it.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) || File(it.filePath).exists()
        }
        if (playable.isEmpty()) return

        playable.forEach { trackLookup[it.id] = it }
        val safeIndex = if (shuffle) playable.indices.random() else startIndex.coerceIn(0, playable.lastIndex)
        val mediaItems = playable.map(::buildMediaItemForQueue)

        val initial = playable[safeIndex]
        val backing = if (initial.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) streamBacking[initial.id] else null

        _state.update {
            it.copy(
                currentTrack = initial,
                previewTrack = backing,
                queue = playable,
                currentIndex = safeIndex,
                positionMs = 0L,
                durationMs = initial.durationSec * 1000L,
                shuffleEnabled = shuffle,
                streamError = null
            )
        }

        val initialStartPos = pendingSeekMs.also { pendingSeekMs = 0L }.coerceAtLeast(0L)
        mc.shuffleModeEnabled = shuffle
        mc.setMediaItems(mediaItems, safeIndex, initialStartPos)
        if (!initial.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) || resolvedStreamUrls.containsKey(initial.id)) {
            if (!initial.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) onTrackStarted(initial.id)
            mc.prepare()
            if (initialStartPos > 0L) mc.seekTo(safeIndex, initialStartPos)
            mc.play()
            if (initial.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) {
                fetchLiveStreamLyricsIfNeeded(initial.id)
            }
            prefetchUpcomingStreams(safeIndex)
        } else {
            pendingSeekMs = initialStartPos
            mc.pause()
            resolveAndSwapCurrentStreamItem(safeIndex, initial.id, autoPlay = true)
            prefetchUpcomingStreams(safeIndex)
        }
    }

    /**
     * 1:1 Downtify `songPlay.js` behavior:
     * Plays ANY catalog `ResolvedTrack` in FULL (never limited to a 30s snippet):
     * - If already downloaded locally, plays the local file immediately.
     * - If already the active track, toggles play/pause.
     * - Otherwise resolves the full-length stream via `StreamResolver` + live LRCLIB lyrics.
     */
    fun togglePreview(track: ResolvedTrack) {
        val mc = controller ?: return
        val curPreview = _state.value.previewTrack
        val curTrack = _state.value.currentTrack
        val isSameActive = (curPreview?.contentKey == track.contentKey) ||
            (curTrack != null && "${curTrack.artist.trim().lowercase()}|${curTrack.title.trim().lowercase()}" == track.contentKey)
        if (isSameActive) {
            togglePlayPause()
            return
        }

        val local = localByContentKey[track.contentKey]
        if (local != null && File(local.filePath).exists()) {
            playTracks(listOf(local), startIndex = 0)
            return
        }

        playMixedQueue(tracks = listOf(track), startIndex = 0, shuffle = false)
    }

    /**
     * Plays an entire list of catalog `ResolvedTrack`s as a mixed queue (`LinkScreen`, `Charts`, `Similar`, `Discover`):
     * local tracks play from disk while undownloaded tracks stream in full with 2-track-ahead prefetching.
     */
    /**
     * Plays a song found via "Recherche par paroles", pre-attaching its lyrics and
     * optionally jumping right to the timestamp where the searched line is sung!
     */
    fun playLyricMatch(match: LyricTrackMatch, jumpToMatchedLine: Boolean = true) {
        val seekTarget = if (jumpToMatchedLine && match.matchedTimestampMs != null) {
            (match.matchedTimestampMs - 1_200L).coerceAtLeast(0L)
        } else 0L

        val local = localByContentKey[match.track.contentKey]
        if (local != null && File(local.filePath).exists()) {
            val enrichedLocal = if (local.syncedLyrics.isBlank() && match.syncedLyrics.isNotBlank()) {
                local.copy(syncedLyrics = match.syncedLyrics, plainLyrics = match.plainLyrics)
            } else local
            trackLookup[enrichedLocal.id] = enrichedLocal
            pendingSeekMs = seekTarget
            playTracks(listOf(enrichedLocal), startIndex = 0)
            return
        }

        val synth = syntheticTrackForResolved(match.track).let { base ->
            if (match.syncedLyrics.isNotBlank() || match.plainLyrics.isNotBlank()) {
                base.copy(
                    syncedLyrics = match.syncedLyrics.ifBlank { base.syncedLyrics },
                    plainLyrics = match.plainLyrics.ifBlank { base.plainLyrics }
                )
            } else base
        }
        trackLookup[synth.id] = synth
        pendingSeekMs = seekTarget
        playTracks(listOf(synth), startIndex = 0)
    }

    /**
     * Immediately updates lyrics on ANY track (`stream:...` OR local `TrackEntity`) so
     * `NowPlayingSheet` reflects newly searched, picked, or shifted lyrics in real time.
     */
    fun applyLyricsToTrack(trackId: String, synced: String, plain: String) {
        val existing = trackLookup[trackId] ?: _state.value.currentTrack?.takeIf { it.id == trackId } ?: return
        val updated = existing.copy(syncedLyrics = synced, plainLyrics = plain)
        trackLookup[trackId] = updated
        _state.update { prev ->
            prev.copy(
                currentTrack = if (prev.currentTrack?.id == trackId) updated else prev.currentTrack,
                queue = prev.queue.map { q -> if (q.id == trackId) updated else q }
            )
        }
    }

    fun playMixedQueue(
        tracks: List<ResolvedTrack>,
        startIndex: Int = 0,
        shuffle: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val entities = tracks.map { r ->
            val local = localByContentKey[r.contentKey]
            if (local != null && File(local.filePath).exists()) {
                trackLookup[local.id] = local
                local
            } else {
                syntheticTrackForResolved(r)
            }
        }
        playTracks(entities, startIndex = startIndex, shuffle = shuffle)
    }

    fun playNextTrack(track: TrackEntity) {
        val mc = controller ?: return
        if (!track.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && !File(track.filePath).exists()) return
        trackLookup[track.id] = track
        if (mc.mediaItemCount == 0) {
            playTracks(listOf(track), 0)
            return
        }
        val insertIdx = (mc.currentMediaItemIndex + 1).coerceIn(0, mc.mediaItemCount)
        mc.addMediaItem(insertIdx, buildMediaItemForQueue(track))
        val newQueue = _state.value.queue.toMutableList().apply { add(insertIdx.coerceAtMost(size), track) }
        _state.update { it.copy(queue = newQueue) }
        if (track.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) {
            prefetchSingleStream(insertIdx, track.id)
        }
    }

    fun addToQueue(track: TrackEntity) {
        val mc = controller ?: return
        if (!track.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && !File(track.filePath).exists()) return
        trackLookup[track.id] = track
        if (mc.mediaItemCount == 0) {
            playTracks(listOf(track), 0)
            return
        }
        mc.addMediaItem(buildMediaItemForQueue(track))
        val newIdx = mc.mediaItemCount - 1
        _state.update { it.copy(queue = it.queue + track) }
        if (track.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && newIdx <= mc.currentMediaItemIndex + 2) {
            prefetchSingleStream(newIdx, track.id)
        }
    }

    fun playNextResolved(track: ResolvedTrack) {
        val local = localByContentKey[track.contentKey]
        val entity = if (local != null && File(local.filePath).exists()) local else syntheticTrackForResolved(track)
        playNextTrack(entity)
    }

    fun addToQueueResolved(track: ResolvedTrack) {
        val local = localByContentKey[track.contentKey]
        val entity = if (local != null && File(local.filePath).exists()) local else syntheticTrackForResolved(track)
        addToQueue(entity)
    }

    fun skipToQueueIndex(index: Int) {
        val mc = controller ?: return
        val q = _state.value.queue
        if (index !in q.indices) return
        val target = q[index]
        val isStream = target.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)
        _state.update {
            it.copy(
                currentTrack = target,
                previewTrack = if (isStream) streamBacking[target.id] else null,
                currentIndex = index,
                positionMs = 0L,
                durationMs = target.durationSec * 1000L,
                streamError = null
            )
        }
        if (!isStream || resolvedStreamUrls.containsKey(target.id)) {
            mc.seekToDefaultPosition(index)
            mc.prepare()
            mc.play()
            if (isStream) fetchLiveStreamLyricsIfNeeded(target.id)
            prefetchUpcomingStreams(index)
        } else {
            mc.pause()
            mc.seekToDefaultPosition(index)
            resolveAndSwapCurrentStreamItem(index, target.id, autoPlay = true)
            prefetchUpcomingStreams(index)
        }
    }

    fun removeFromQueue(index: Int) {
        val mc = controller ?: return
        val q = _state.value.queue
        if (index !in q.indices || index == mc.currentMediaItemIndex) return
        mc.removeMediaItem(index)
        val updated = q.toMutableList().apply { removeAt(index) }
        _state.update { it.copy(queue = updated, currentIndex = mc.currentMediaItemIndex) }
    }

    private fun resolveAndSwapCurrentStreamItem(queueIndex: Int, streamId: String, autoPlay: Boolean) {
        val resolvedTrack = streamBacking[streamId] ?: return
        resolveJob?.cancel()
        resolveJob = scope.launch {
            _state.update { it.copy(isStreamResolving = true, streamError = null) }
            fetchLiveStreamLyricsIfNeeded(streamId)

            val stream = StreamResolver.resolvePlayableStream(
                track = resolvedTrack,
                cacheDir = ytDlpCacheDir,
                ensureYtDlpReady = ensureYtDlpReady
            )
            if (stream == null || stream.url.isBlank()) {
                _state.update {
                    it.copy(
                        isStreamResolving = false,
                        streamError = "Flux audio indisponible pour « ${resolvedTrack.title} »"
                    )
                }
                return@launch
            }

            resolvedStreamUrls[streamId] = stream.url
            val entity = trackLookup[streamId] ?: return@launch
            val mc = controller ?: return@launch
            if (queueIndex in 0 until mc.mediaItemCount) {
                mc.replaceMediaItem(queueIndex, buildMediaItemWithUri(entity, Uri.parse(stream.url)))
                if (_state.value.currentTrack?.id == streamId) {
                    _state.update {
                        it.copy(
                            isStreamResolving = false,
                            isFullTrackStream = stream.isFullTrack
                        )
                    }
                    val targetPos = pendingSeekMs.also { pendingSeekMs = 0L }.coerceAtLeast(0L)
                    mc.seekTo(queueIndex, targetPos)
                    mc.prepare()
                    if (autoPlay) mc.play()
                }
            } else {
                _state.update { it.copy(isStreamResolving = false) }
            }
        }
    }

    private fun prefetchUpcomingStreams(currentIdx: Int) {
        prefetchJob?.cancel()
        val q = _state.value.queue
        if (q.isEmpty()) return
        prefetchJob = scope.launch {
            for (offset in 1..2) {
                val idx = currentIdx + offset
                val item = q.getOrNull(idx) ?: continue
                if (item.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && !resolvedStreamUrls.containsKey(item.id)) {
                    val backing = streamBacking[item.id] ?: continue
                    val res = StreamResolver.resolvePlayableStream(
                        track = backing,
                        cacheDir = ytDlpCacheDir,
                        ensureYtDlpReady = ensureYtDlpReady
                    ) ?: continue
                    resolvedStreamUrls[item.id] = res.url
                    val mc = controller ?: continue
                    if (idx in 0 until mc.mediaItemCount && mc.getMediaItemAt(idx).mediaId == item.id) {
                        mc.replaceMediaItem(idx, buildMediaItemWithUri(item, Uri.parse(res.url)))
                    }
                }
            }
        }
    }

    private fun prefetchSingleStream(idx: Int, streamId: String) {
        val backing = streamBacking[streamId] ?: return
        scope.launch {
            val res = StreamResolver.resolvePlayableStream(
                track = backing,
                cacheDir = ytDlpCacheDir,
                ensureYtDlpReady = ensureYtDlpReady
            ) ?: return@launch
            resolvedStreamUrls[streamId] = res.url
            val entity = trackLookup[streamId] ?: return@launch
            val mc = controller ?: return@launch
            if (idx in 0 until mc.mediaItemCount && mc.getMediaItemAt(idx).mediaId == streamId) {
                mc.replaceMediaItem(idx, buildMediaItemWithUri(entity, Uri.parse(res.url)))
            }
        }
    }

    private fun fetchLiveStreamLyricsIfNeeded(streamId: String) {
        val entity = trackLookup[streamId] ?: return
        if (entity.syncedLyrics.isNotBlank() || entity.plainLyrics.isNotBlank() || entity.format == "PODCAST") return
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            val payload = withContext(Dispatchers.IO) {
                runCatching {
                    LrcLibClient.fetchLyrics(
                        title = entity.title,
                        artist = entity.artist,
                        album = entity.album,
                        durationSec = entity.durationSec
                    )
                }.getOrNull()
            } ?: return@launch

            if (payload.hasAny) {
                val updated = entity.copy(
                    syncedLyrics = payload.synced,
                    plainLyrics = payload.plain
                )
                trackLookup[streamId] = updated
                if (_state.value.currentTrack?.id == streamId) {
                    _state.update { prev ->
                        prev.copy(
                            currentTrack = updated,
                            queue = prev.queue.map { q -> if (q.id == streamId) updated else q }
                        )
                    }
                }
            }
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (_state.value.isStreamResolving) return
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.playbackState == Player.STATE_ENDED) {
                mc.seekTo(0L)
            }
            mc.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        mc.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun next() {
        val mc = controller ?: return
        val q = _state.value.queue
        val curIdx = _state.value.currentIndex
        if (curIdx + 1 in q.indices) {
            val nextItem = q[curIdx + 1]
            if (nextItem.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && !resolvedStreamUrls.containsKey(nextItem.id)) {
                skipToQueueIndex(curIdx + 1)
                return
            }
        }
        if (mc.hasNextMediaItem()) {
            mc.seekToNext()
            mc.play()
        } else if (mc.mediaItemCount > 0 && mc.repeatMode == Player.REPEAT_MODE_ALL) {
            skipToQueueIndex(0)
        }
    }

    fun previous() {
        val mc = controller ?: return
        if (mc.currentPosition > 3500L) {
            mc.seekTo(0L)
        } else {
            val curIdx = _state.value.currentIndex
            val q = _state.value.queue
            if (curIdx - 1 in q.indices) {
                val prevItem = q[curIdx - 1]
                if (prevItem.id.startsWith(PlayerUiState.STREAM_ID_PREFIX) && !resolvedStreamUrls.containsKey(prevItem.id)) {
                    skipToQueueIndex(curIdx - 1)
                    return
                }
            }
            if (mc.hasPreviousMediaItem()) {
                mc.seekToPrevious()
                mc.play()
            } else {
                mc.seekTo(0L)
            }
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

    fun dismissPlayer() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        val mc = controller
        mc?.stop()
        mc?.clearMediaItems()
        _state.update {
            it.copy(
                currentTrack = null,
                previewTrack = null,
                queue = emptyList(),
                currentIndex = -1,
                isPlaying = false,
                isBuffering = false,
                isStreamResolving = false,
                positionMs = 0L,
                durationMs = 0L,
                streamError = null
            )
        }
    }

    private fun buildMediaItemForQueue(track: TrackEntity): MediaItem {
        val isStream = track.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)
        val uri = when {
            !isStream -> Uri.fromFile(File(track.filePath))
            resolvedStreamUrls.containsKey(track.id) -> Uri.parse(resolvedStreamUrls[track.id]!!)
            track.format == "PODCAST" && track.sourceUrl.startsWith("http") -> {
                resolvedStreamUrls[track.id] = track.sourceUrl
                Uri.parse(track.sourceUrl)
            }
            else -> Uri.parse("loadtify://pending/${track.id.hashCode()}")
        }
        return buildMediaItemWithUri(track, uri)
    }

    private fun buildMediaItemWithUri(track: TrackEntity, uri: Uri): MediaItem {
        val artworkUri = when {
            track.coverPath.isNotBlank() && File(track.coverPath).exists() ->
                Uri.fromFile(File(track.coverPath))
            track.coverUrl.isNotBlank() -> Uri.parse(track.coverUrl)
            else -> null
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(artworkUri)
            .build()

        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }
}
