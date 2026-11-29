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
import com.elfred434.loadtify.model.ResolvedTrack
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

data class PlayerUiState(
    val currentTrack: TrackEntity? = null,
    val previewTrack: ResolvedTrack? = null,
    val queue: List<TrackEntity> = emptyList(),
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
) {
    val hasActiveMedia: Boolean get() = currentTrack != null || previewTrack != null
}

class PlayerController(
    private val appContext: Context,
    private val onTrackStarted: (String) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var trackLookup: Map<String, TrackEntity> = emptyMap()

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

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId.orEmpty()
                if (id.startsWith("preview:")) {
                    _state.update { it.copy(positionMs = 0L) }
                } else {
                    val track = trackLookup[id]
                    if (track != null) {
                        onTrackStarted(track.id)
                    }
                    _state.update {
                        it.copy(
                            currentTrack = track,
                            previewTrack = null,
                            positionMs = 0L,
                            durationMs = (track?.durationSec ?: 0) * 1000L
                        )
                    }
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
        val map = updatedTracks.associateBy { it.id }
        trackLookup = map
        val currentId = _state.value.currentTrack?.id ?: return
        val refreshed = map[currentId]
        if (refreshed != null) {
            _state.update { it.copy(currentTrack = refreshed) }
        }
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
        val mc = controller ?: return
        val playable = tracks.filter { File(it.filePath).exists() }
        if (playable.isEmpty()) return

        trackLookup = playable.associateBy { it.id }
        val safeIndex = startIndex.coerceIn(0, playable.lastIndex)

        val mediaItems = playable.map { track ->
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

            MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.fromFile(File(track.filePath)))
                .setMediaMetadata(metadata)
                .build()
        }

        val initial = playable[safeIndex]
        _state.update {
            it.copy(
                currentTrack = initial,
                previewTrack = null,
                queue = playable,
                positionMs = 0L,
                durationMs = initial.durationSec * 1000L
            )
        }
        onTrackStarted(initial.id)

        mc.setMediaItems(mediaItems, safeIndex, 0L)
        mc.prepare()
        mc.play()
    }

    fun togglePreview(track: ResolvedTrack) {
        val mc = controller ?: return
        if (track.previewUrl.isBlank()) return
        val currentPreview = _state.value.previewTrack
        if (currentPreview?.id == track.id && mc.isPlaying) {
            mc.pause()
            return
        }

        val metadata = MediaMetadata.Builder()
            .setTitle("${track.title} (Aperçu 30s)")
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.coverUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
            .build()

        val item = MediaItem.Builder()
            .setMediaId("preview:${track.id}")
            .setUri(Uri.parse(track.previewUrl))
            .setMediaMetadata(metadata)
            .build()

        _state.update {
            it.copy(
                currentTrack = null,
                previewTrack = track,
                queue = emptyList(),
                positionMs = 0L,
                durationMs = 30_000L
            )
        }
        mc.setMediaItem(item)
        mc.prepare()
        mc.play()
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) mc.pause() else mc.play()
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        mc.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        val mc = controller ?: return
        if (mc.currentPosition > 3500L) {
            mc.seekTo(0L)
        } else {
            mc.seekToPrevious()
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
        val mc = controller
        mc?.stop()
        mc?.clearMediaItems()
        _state.update {
            it.copy(
                currentTrack = null,
                previewTrack = null,
                queue = emptyList(),
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L
            )
        }
    }
}
