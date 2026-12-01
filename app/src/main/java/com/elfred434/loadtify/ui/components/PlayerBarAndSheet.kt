package com.elfred434.loadtify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.elfred434.loadtify.player.PlayerController
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyBg
import com.elfred434.loadtify.ui.theme.DowntifySurfaceHigh
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary

@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit
) {
    val item = state.currentItem ?: return
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        color = DowntifySurfaceHigh,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clickable(onClick = onExpand)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtwork(model = item.artworkUri, size = 42.dp, cornerRadius = 8.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.isStream) {
                            Text(
                                "STREAM · ",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = DowntifyAccent
                            )
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = item.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowntifyTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (state.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = DowntifyAccent
                    )
                } else {
                    IconButton(onClick = onTogglePlay) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Lecture / Pause"
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Suivant")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                color = DowntifyAccent,
                trackColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth().height(2.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    state: PlayerUiState,
    controller: PlayerController,
    onDismiss: () -> Unit
) {
    val item = state.currentItem ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableIntStateOf(0) } // 0=Artwork, 1=Lyrics, 2=Queue

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DowntifyBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 14.dp)
            ) {
                FilterChip(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    label = { Text("Lecture") }
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    leadingIcon = { Icon(Icons.Rounded.Lyrics, null, Modifier.size(16.dp)) },
                    label = { Text("Paroles") }
                )
                FilterChip(
                    selected = mode == 2,
                    onClick = { mode = 2 },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, null, Modifier.size(16.dp)) },
                    label = { Text("File (${state.queue.size})") }
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                when (mode) {
                    0 -> CoverArtwork(model = item.artworkUri, size = 290.dp, cornerRadius = 20.dp)
                    1 -> SyncedLyricsView(
                        state = state,
                        onSeekTo = { controller.seekTo(it) }
                    )
                    2 -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(state.queue) { idx, q ->
                            val active = idx == state.currentIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) DowntifyAccent.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { controller.jumpToQueueIndex(idx) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CoverArtwork(model = q.artworkUri, size = 40.dp, cornerRadius = 6.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        q.title,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) DowntifyAccent else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        q.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DowntifyTextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOf(item.artist, item.album).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge,
                    color = DowntifyTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))

            val dur = state.durationMs.coerceAtLeast(1L)
            Slider(
                value = state.positionMs.coerceIn(0L, dur).toFloat(),
                onValueChange = { controller.seekTo(it.toLong()) },
                valueRange = 0f..dur.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = DowntifyAccent,
                    activeTrackColor = DowntifyAccent
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatMillis(state.positionMs), style = MaterialTheme.typography.labelMedium, color = DowntifyTextSecondary)
                Text(formatMillis(state.durationMs), style = MaterialTheme.typography.labelMedium, color = DowntifyTextSecondary)
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 26.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { controller.toggleShuffle() }) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Aléatoire",
                        tint = if (state.shuffleEnabled) DowntifyAccent else DowntifyTextSecondary
                    )
                }
                IconButton(onClick = { controller.skipPrevious() }) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Précédent", modifier = Modifier.size(34.dp))
                }
                Surface(
                    shape = CircleShape,
                    color = DowntifyAccent,
                    modifier = Modifier.size(64.dp).clickable { controller.togglePlayPause() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.Black,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = { controller.skipNext() }) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Suivant", modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { controller.cycleRepeatMode() }) {
                    Icon(
                        imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Répéter",
                        tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) DowntifyAccent else DowntifyTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedLyricsView(
    state: PlayerUiState,
    onSeekTo: (Long) -> Unit
) {
    val item = state.currentItem ?: return
    val lrcLines = remember(item.syncedLrc) { item.parsedLrcLines }
    val activeIndex = state.activeLrcIndex
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && activeIndex < lrcLines.size) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }

    when {
        lrcLines.isNotEmpty() -> {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().padding(vertical = 8.dp)
            ) {
                itemsIndexed(lrcLines) { idx, line ->
                    val isActive = idx == activeIndex
                    Text(
                        text = line.text.ifBlank { "♪" },
                        fontSize = if (isActive) 21.sp else 16.sp,
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (isActive) DowntifyAccent else DowntifyTextSecondary.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSeekTo(line.timeMs) }
                            .padding(vertical = 4.dp, horizontal = 8.dp)
                    )
                }
            }
        }
        item.plainLyrics.isNotBlank() -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    text = item.plainLyrics,
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 24.sp
                )
            }
        }
        else -> {
            Text(
                text = "Aucune parole disponible pour ce titre.",
                color = DowntifyTextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}
