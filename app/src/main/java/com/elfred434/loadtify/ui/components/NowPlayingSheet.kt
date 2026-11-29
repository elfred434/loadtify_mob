package com.elfred434.loadtify.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneInvert
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneOnInvert
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class StageMode {
    COVER,
    LYRICS,
    KARAOKE,
    QUEUE
}

/**
 * Full-screen Downtify Now Playing view matching `phones.png` (center phone) & `now-playing.png`:
 * - Dynamic ambient gradient extracted from the current track's cover artwork
 * - "LECTURE DEPUIS L'ALBUM" top eyebrow + translucent collapse circle
 * - 1:1 shadowed cover art OR atmospheric synced Lyrics/Karaoke stage OR "À suivre" queue
 * - Inline timestamps flanking the scrubber bar
 * - Pure white circular Play/Pause button (`--c-invert`)
 * - Bottom circular translucent pill dock (Lyrics, Karaoke, Queue, Details, Share)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    playerState: PlayerUiState,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onShareTrack: (TrackEntity) -> Unit,
    onFetchLyrics: (TrackEntity) -> Unit
) {
    val track = playerState.currentTrack ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var stageMode by remember { mutableStateOf(StageMode.COVER) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }

    val ambientColor by produceState(initialValue = Color(0xFF1F3840), key1 = track.coverPath) {
        value = extractAmbientColorFromFile(track.coverPath)
    }

    val syncedLines = remember(track.syncedLyrics) { LrcParser.parse(track.syncedLyrics) }
    val activeIdx = remember(syncedLines, playerState.positionMs) {
        LrcParser.activeLineIndex(syncedLines, playerState.positionMs)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeIdx, stageMode) {
        if ((stageMode == StageMode.LYRICS || stageMode == StageMode.KARAOKE) && activeIdx >= 0) {
            runCatching {
                listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocturneBg,
        dragHandle = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ambientColor,
                            ambientColor.copy(alpha = 0.42f),
                            NocturneBg
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Header Bar (matches `phones.png` center screen)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Fermer",
                            tint = NocturneText,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = "LECTURE DEPUIS L'ALBUM",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.9.sp,
                            color = NocturneMuted
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = track.album,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable { overflowOpen = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "Options",
                                tint = NocturneText
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Ajouter à une playlist") },
                                leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onAddToPlaylist(track)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Actualiser les paroles (LRCLIB)") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onFetchLyrics(track)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Partager le fichier audio") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onShareTrack(track)
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Center Stage: Cover / Synced Lyrics / Karaoke / Up Next Queue
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    when (stageMode) {
                        StageMode.COVER -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.94f)
                                    .aspectRatio(1f)
                                    .shadow(24.dp, RoundedCornerShape(18.dp))
                                    .clip(RoundedCornerShape(18.dp))
                            ) {
                                CoverArtwork(
                                    coverPath = track.coverPath,
                                    coverUrl = track.coverUrl,
                                    size = 380.dp,
                                    cornerRadius = 18.dp
                                )
                            }
                        }

                        StageMode.LYRICS, StageMode.KARAOKE -> {
                            val isKaraoke = stageMode == StageMode.KARAOKE
                            when {
                                syncedLines.isNotEmpty() -> {
                                    LazyColumn(
                                        state = listState,
                                        contentPadding = PaddingValues(vertical = 36.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        itemsIndexed(syncedLines) { idx, line ->
                                            val isCurrent = idx == activeIdx
                                            Text(
                                                text = line.text.ifBlank { "♪" },
                                                fontSize = when {
                                                    isCurrent && isKaraoke -> 26.sp
                                                    isCurrent -> 22.sp
                                                    else -> 17.sp
                                                },
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                                color = when {
                                                    isCurrent && isKaraoke -> NocturneAccent
                                                    isCurrent -> Color.White
                                                    else -> NocturneText.copy(alpha = 0.36f)
                                                },
                                                textAlign = if (isKaraoke) TextAlign.Center else TextAlign.Start,
                                                lineHeight = if (isCurrent) 30.sp else 24.sp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onSeekTo(line.timeMs) }
                                            )
                                        }
                                    }
                                }

                                track.plainLyrics.isNotBlank() -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = track.plainLyrics,
                                            fontSize = 16.sp,
                                            color = NocturneText.copy(alpha = 0.9f),
                                            lineHeight = 26.sp
                                        )
                                    }
                                }

                                else -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "Aucune parole enregistrée pour ce titre.",
                                            color = NocturneMuted,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(Modifier.height(14.dp))
                                        Button(
                                            onClick = { onFetchLyrics(track) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = NocturneButtonGreen,
                                                contentColor = Color.White
                                            )
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Rechercher les paroles")
                                        }
                                    }
                                }
                            }
                        }

                        StageMode.QUEUE -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.Black.copy(alpha = 0.30f))
                                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = "À suivre",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NocturneText
                                )
                                Text(
                                    text = "${playerState.queue.size} titres dans la file",
                                    fontSize = 12.sp,
                                    color = NocturneMuted
                                )
                                Spacer(Modifier.height(10.dp))
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    itemsIndexed(playerState.queue, key = { idx, t -> "${t.id}_$idx" }) { idx, item ->
                                        val active = item.id == track.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (active) NocturneAccent.copy(alpha = 0.15f)
                                                    else Color.Transparent
                                                )
                                                .clickable { onPlayQueueIndex(idx) }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CoverArtwork(
                                                coverPath = item.coverPath,
                                                coverUrl = item.coverUrl,
                                                size = 38.dp,
                                                cornerRadius = 7.dp
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (active) NocturneAccent else NocturneText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.artist,
                                                    fontSize = 11.5.sp,
                                                    color = NocturneMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (active) {
                                                AnimatedEqualizerBars(isPlaying = playerState.isPlaying)
                                            } else {
                                                Text(
                                                    text = formatDurationSec(item.durationSec),
                                                    fontSize = 11.5.sp,
                                                    color = NocturneMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Song Title + Artist + Green Heart + More
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = track.title,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = NocturneText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (track.explicit) {
                                Spacer(Modifier.width(7.dp))
                                ExplicitBadge()
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = track.artist,
                            fontSize = 15.sp,
                            color = NocturneMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(onClick = { onToggleLike(track) }) {
                        Icon(
                            imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favori",
                            tint = if (track.liked) NocturneAccent else NocturneMuted,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = { onAddToPlaylist(track) }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "Plus",
                            tint = NocturneText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Inline Scrubber Row (`0:55  ====O--------  3:52`, matching `phones.png`)
                val totalMs = playerState.durationMs.coerceAtLeast(1L)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(playerState.positionMs),
                        fontSize = 12.sp,
                        color = NocturneMuted
                    )
                    Spacer(Modifier.width(10.dp))
                    Slider(
                        value = playerState.positionMs.coerceIn(0L, totalMs).toFloat(),
                        onValueChange = { onSeekTo(it.toLong()) },
                        valueRange = 0f..totalMs.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = NocturneInvert,
                            activeTrackColor = Color(0xFF7CC8D6),
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = formatDurationMs(playerState.durationMs),
                        fontSize = 12.sp,
                        color = NocturneMuted
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Main Transport Row (Pure white circle Play/Pause `--c-invert` + green offline checkmark)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Aléatoire",
                            tint = if (playerState.shuffleEnabled) NocturneAccent else NocturneMuted,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onPrevious) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Précédent",
                            tint = NocturneText,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .shadow(12.dp, CircleShape)
                            .clip(CircleShape)
                            .background(NocturneInvert)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Lecture / Pause",
                            tint = NocturneOnInvert,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(onClick = onNext) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Suivant",
                            tint = NocturneText,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            imageVector = if (playerState.repeatMode == Player.REPEAT_MODE_ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = "Répéter",
                            tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) {
                                NocturneAccent
                            } else {
                                NocturneMuted
                            },
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Disponible hors-ligne",
                        tint = NocturneAccent,
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Circular Translucent Pill Dock (`phones.png` bottom row)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StageDockCircle(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        active = stageMode == StageMode.LYRICS,
                        contentDescription = "Paroles",
                        onClick = {
                            stageMode = if (stageMode == StageMode.LYRICS) StageMode.COVER else StageMode.LYRICS
                        }
                    )
                    StageDockCircle(
                        icon = Icons.Outlined.MicNone,
                        active = stageMode == StageMode.KARAOKE,
                        contentDescription = "Karaoké",
                        onClick = {
                            stageMode = if (stageMode == StageMode.KARAOKE) StageMode.COVER else StageMode.KARAOKE
                        }
                    )
                    StageDockCircle(
                        icon = Icons.Outlined.QueueMusic,
                        active = stageMode == StageMode.QUEUE,
                        contentDescription = "À suivre",
                        onClick = {
                            stageMode = if (stageMode == StageMode.QUEUE) StageMode.COVER else StageMode.QUEUE
                        }
                    )
                    StageDockCircle(
                        icon = Icons.Outlined.Info,
                        active = showDetailsDialog,
                        contentDescription = "Détails",
                        onClick = { showDetailsDialog = true }
                    )
                    StageDockCircle(
                        icon = Icons.Rounded.Share,
                        active = false,
                        contentDescription = "Partager",
                        onClick = { onShareTrack(track) }
                    )
                }
            }
        }
    }

    if (showDetailsDialog) {
        val sizeBytes = remember(track.filePath) {
            runCatching { File(track.filePath).length() }.getOrDefault(0L)
        }
        AlertDialog(
            onDismissRequest = { showDetailsDialog = false },
            containerColor = NocturneSurface,
            title = { Text("Détails du fichier", color = NocturneText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Titre : ${track.title}", color = NocturneText, fontSize = 13.5.sp)
                    Text("Artiste : ${track.artist}", color = NocturneMuted, fontSize = 13.sp)
                    Text("Album : ${track.album}", color = NocturneMuted, fontSize = 13.sp)
                    if (track.releaseYear.isNotBlank()) {
                        Text("Année : ${track.releaseYear}", color = NocturneMuted, fontSize = 13.sp)
                    }
                    Text(
                        "Format : ${track.format.uppercase()} · ${formatDiskSize(sizeBytes)}",
                        color = NocturneAccent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text("Écoutes : ${track.playCount}", color = NocturneMuted, fontSize = 12.5.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetailsDialog = false }) {
                    Text("Fermer", color = NocturneAccent)
                }
            }
        )
    }
}

@Composable
private fun StageDockCircle(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                if (active) Color.White.copy(alpha = 0.20f)
                else Color.White.copy(alpha = 0.08f)
            )
            .border(
                width = 1.dp,
                color = if (active) NocturneAccent.copy(alpha = 0.6f) else NocturneLine3.copy(alpha = 0.5f),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) NocturneAccent else NocturneText,
            modifier = Modifier.size(19.dp)
        )
    }
}

private suspend fun extractAmbientColorFromFile(coverPath: String): Color =
    withContext(Dispatchers.IO) {
        runCatching {
            if (coverPath.isBlank()) return@withContext Color(0xFF1E353D)
            val file = File(coverPath)
            if (!file.exists()) return@withContext Color(0xFF1E353D)

            val opts = BitmapFactory.Options().apply { inSampleSize = 16 }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return@withContext Color(0xFF1E353D)

            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L
            val w = bmp.width
            val h = bmp.height
            for (y in 0 until h step 2) {
                for (x in 0 until w step 2) {
                    val px = bmp.getPixel(x, y)
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    // Weight mid-tone colorful pixels slightly higher
                    rSum += r
                    gSum += g
                    bSum += b
                    count++
                }
            }
            bmp.recycle()
            if (count == 0L) return@withContext Color(0xFF1E353D)

            // Darken to ~42% so foreground white text always stays crisp
            val rf = ((rSum / count) * 0.42f / 255f).coerceIn(0.06f, 0.42f)
            val gf = ((gSum / count) * 0.42f / 255f).coerceIn(0.06f, 0.42f)
            val bf = ((bSum / count) * 0.42f / 255f).coerceIn(0.08f, 0.46f)
            Color(rf, gf, bf, 1f)
        }.getOrDefault(Color(0xFF1E353D))
    }
