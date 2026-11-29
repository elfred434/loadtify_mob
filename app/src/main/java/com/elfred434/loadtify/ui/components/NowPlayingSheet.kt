package com.elfred434.loadtify.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalUriHandler
import com.elfred434.loadtify.model.BuyLinksBuilder
import com.elfred434.loadtify.model.ResolvedTrack
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ImageSearch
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.GeniusClient
import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.theme.BrandGenius
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneOnInvert
import com.elfred434.loadtify.ui.theme.NocturneText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private enum class MobilePanel {
    NONE,
    LYRICS,
    KARAOKE,
    QUEUE,
    DETAILS
}

private data class CoverPalette(
    val background: Color,
    val primary: Color,
    val secondary: Color,
    val soft: Color
)

/**
 * 1:1 port of Downtify's `NowPlaying.vue` + `NowPlayingBackdrop.vue` + `WaveSeekBar.vue`:
 * - Full-bleed blurred artwork backdrop (`scale(1.3f)` + `blur(68.dp)`) with dynamic cover palette
 * - Cover scale animation (`1.0f` playing / `0.94f` paused)
 * - Animated 3-layer liquid `WaveSeekBar` (`wave.js`)
 * - `Similaires` wand left of shuffle + pure white circle Play/Pause + green offline check
 * - Phone bottom row: Sleep Timer (`⏱`) on left + pill tabs (`bg-white text-[#0b0c0e]` when active)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    onRemoveFromQueue: ((Int) -> Unit)? = null,
    onDownloadStreamTrack: ((ResolvedTrack) -> Unit)? = null,
    onToggleLike: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onShareTrack: (TrackEntity) -> Unit,
    onFetchLyrics: (TrackEntity) -> Unit,
    onOpenLyricsPicker: ((TrackEntity) -> Unit)? = null,
    onShiftLyrics: ((TrackEntity, Long) -> Unit)? = null,
    isFetchingLyrics: Boolean = false,
    onRepairCover: (TrackEntity) -> Unit,
    onFindSimilar: (TrackEntity) -> Unit
) {
    val track = playerState.currentTrack ?: return
    val isStream = playerState.isStreamingCurrent
    val uriHandler = LocalUriHandler.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var panel by remember { mutableStateOf(MobilePanel.NONE) }
    var overflowOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var sleepRemainingSec by remember { mutableIntStateOf(0) }
    var adjustingLyricsTiming by remember(track.id) { mutableStateOf(false) }
    var lyricsOffsetHalfSteps by remember(track.id) { mutableIntStateOf(0) } // each step = 500ms
    val previewOffsetMs = lyricsOffsetHalfSteps * 500L

    LaunchedEffect(sleepRemainingSec) {
        if (sleepRemainingSec > 0) {
            delay(1000L)
            sleepRemainingSec -= 1
            if (sleepRemainingSec == 0 && playerState.isPlaying) {
                onTogglePlayPause()
            }
        }
    }

    val palette by produceState(
        initialValue = CoverPalette(
            background = Color(0xFF1A2C34),
            primary = Color(0xFF8BE2EE),
            secondary = Color(0xFF5FA8B8),
            soft = Color(0xFFDDF7FB)
        ),
        key1 = track.coverPath
    ) {
        value = extractPaletteFromFile(track.coverPath)
    }

    val syncedLines = remember(track.syncedLyrics) { LrcParser.parse(track.syncedLyrics) }
    val activeIdx = remember(syncedLines, playerState.positionMs, previewOffsetMs) {
        LrcParser.activeLineIndex(syncedLines, (playerState.positionMs - previewOffsetMs).coerceAtLeast(0L))
    }
    val listState = rememberLazyListState()

    LaunchedEffect(activeIdx, panel) {
        if ((panel == MobilePanel.LYRICS || panel == MobilePanel.KARAOKE) && activeIdx >= 0) {
            runCatching {
                listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
            }
        }
    }

    val coverScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1f else 0.94f,
        animationSpec = tween(durationMillis = 420),
        label = "coverScale"
    )

    val coverModel: Any? = remember(track.coverPath, track.coverUrl) {
        when {
            track.coverPath.isNotBlank() && File(track.coverPath).exists() -> File(track.coverPath)
            track.coverUrl.isNotBlank() -> track.coverUrl
            else -> null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF07080B),
        dragHandle = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF07080B))
        ) {
            // 1:1 `NowPlayingBackdrop.vue`: palette tint + scaled blurred artwork + dark gradient veil
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background)
            )
            if (coverModel != null) {
                AsyncImage(
                    model = coverModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(1.30f)
                        .blur(68.dp)
                        .alpha(0.55f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.48f),
                                Color.Black.copy(alpha = 0.84f)
                            )
                        )
                    )
            )

            val isKaraoke = panel == MobilePanel.KARAOKE

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                // Header (`NowPlaying.vue` lines 31-190)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Fermer la lecture en cours",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    if (isKaraoke) {
                        Spacer(Modifier.width(12.dp))
                        CoverArtwork(
                            coverPath = track.coverPath,
                            coverUrl = track.coverUrl,
                            fallbackName = track.album.ifBlank { track.title },
                            size = 42.dp,
                            cornerRadius = 9.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onToggleLike(track) }) {
                            Icon(
                                imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favori",
                                tint = if (track.liked) NocturneAccent else Color.White.copy(alpha = 0.75f)
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = when {
                                    isStream -> "LECTURE EN STREAMING"
                                    track.album.isBlank() -> "LECTURE DU TITRE SIMPLE"
                                    else -> "LECTURE DE L’ALBUM"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.9.sp,
                                color = if (isStream) NocturneAccent else Color.White.copy(alpha = 0.55f)
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = track.album.ifBlank { track.artist },
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { overflowOpen = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "Plus",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Trouver des titres similaires") },
                                leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onDismiss()
                                    onFindSimilar(track)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Réparer la pochette & l'album") },
                                leadingIcon = { Icon(Icons.Rounded.ImageSearch, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onRepairCover(track)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Actualiser les paroles auto") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onFetchLyrics(track)
                                }
                            )
                            if (onOpenLyricsPicker != null) {
                                DropdownMenuItem(
                                    text = { Text("Rechercher / choisir les paroles…") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        onOpenLyricsPicker(track)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Ajouter à une playlist") },
                                leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    onAddToPlaylist(track)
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

                // Body Stage (`NowPlaying.vue` lines 193-286)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (panel) {
                        MobilePanel.NONE -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .fillMaxWidth(0.94f)
                                        .aspectRatio(1f)
                                        .scale(coverScale)
                                        .shadow(28.dp, RoundedCornerShape(20.dp))
                                        .clip(RoundedCornerShape(20.dp))
                                ) {
                                    CoverArtwork(
                                        coverPath = track.coverPath,
                                        coverUrl = track.coverUrl,
                                        fallbackName = track.album.ifBlank { track.title },
                                        size = 400.dp,
                                        cornerRadius = 20.dp
                                    )
                                }

                                Spacer(Modifier.height(22.dp))

                                // Track Info + Heart directly below cover (`NowPlaying.vue` lines 210-241)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = track.title,
                                                fontSize = 23.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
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
                                            fontSize = 15.5.sp,
                                            color = Color.White.copy(alpha = 0.70f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    IconButton(onClick = { onToggleLike(track) }) {
                                        Icon(
                                            imageVector = if (track.liked) {
                                                Icons.Rounded.Favorite
                                            } else {
                                                Icons.Rounded.FavoriteBorder
                                            },
                                            contentDescription = "Favori",
                                            tint = if (track.liked) NocturneAccent else Color.White.copy(alpha = 0.75f),
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        }

                        MobilePanel.LYRICS, MobilePanel.KARAOKE -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                when {
                                    syncedLines.isNotEmpty() -> {
                                        LazyColumn(
                                            state = listState,
                                            contentPadding = PaddingValues(top = 46.dp, bottom = if (adjustingLyricsTiming) 96.dp else 36.dp),
                                            verticalArrangement = Arrangement.spacedBy(18.dp),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            itemsIndexed(syncedLines) { idx, line ->
                                                val isCurrent = idx == activeIdx
                                                Text(
                                                    text = line.text.ifBlank { "♪" },
                                                    fontSize = when {
                                                        isCurrent && isKaraoke -> 27.sp
                                                        isCurrent -> 23.sp
                                                        else -> 17.5.sp
                                                    },
                                                    fontWeight = FontWeight.Bold,
                                                    color = when {
                                                        isCurrent && isKaraoke -> palette.soft
                                                        isCurrent -> Color.White
                                                        else -> Color.White.copy(alpha = 0.34f)
                                                    },
                                                    textAlign = if (isKaraoke) TextAlign.Center else TextAlign.Start,
                                                    lineHeight = if (isCurrent) 32.sp else 25.sp,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            onSeekTo((line.timeMs + previewOffsetMs).coerceAtLeast(0L))
                                                        }
                                                )
                                            }
                                        }
                                    }

                                    track.plainLyrics.isNotBlank() -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(top = 46.dp, bottom = 16.dp)
                                        ) {
                                            Text(
                                                text = track.plainLyrics,
                                                fontSize = 16.5.sp,
                                                color = Color.White.copy(alpha = 0.90f),
                                                lineHeight = 27.sp
                                            )
                                            Spacer(Modifier.height(14.dp))
                                            Text(
                                                text = "Ces paroles ne sont pas synchronisées.",
                                                fontSize = 12.sp,
                                                color = Color.White.copy(alpha = 0.48f)
                                            )
                                        }
                                    }

                                    isFetchingLyrics -> {
                                        Column(
                                            modifier = Modifier.align(Alignment.Center),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                strokeWidth = 2.5.dp,
                                                modifier = Modifier.size(30.dp)
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            Text(
                                                text = "Recherche des paroles (LRCLIB · Genius · Kugou · NetEase)…",
                                                fontSize = 13.5.sp,
                                                color = Color.White.copy(alpha = 0.78f),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }

                                    else -> {
                                        Column(
                                            modifier = Modifier.align(Alignment.Center),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = "Pas de paroles pour ce titre.",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White.copy(alpha = 0.80f),
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "Lancez la recherche automatique ou choisissez une version manuellement.",
                                                fontSize = 12.5.sp,
                                                color = Color.White.copy(alpha = 0.50f),
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 18.dp)
                                            )
                                            Spacer(Modifier.height(16.dp))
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
                                            if (onOpenLyricsPicker != null) {
                                                Spacer(Modifier.height(8.dp))
                                                Row(
                                                    modifier = Modifier
                                                        .height(36.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(Color.White.copy(alpha = 0.12f))
                                                        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(50))
                                                        .clickable { onOpenLyricsPicker(track) }
                                                        .padding(horizontal = 16.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Search,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = "Recherche manuelle…",
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Top floating lyrics controls (`Genius ↗` + `Chercher / Changer` + `Synchronisation`)
                                val trackGeniusUrl = remember(track.artist, track.title) {
                                    GeniusClient.buildDirectGeniusUrl(track.artist, track.title)
                                }
                                if (syncedLines.isNotEmpty() || track.plainLyrics.isNotBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (trackGeniusUrl.isNotBlank()) {
                                            Row(
                                                modifier = Modifier
                                                    .height(32.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(Color.Black.copy(alpha = 0.45f))
                                                    .border(0.8.dp, BrandGenius.copy(alpha = 0.45f), RoundedCornerShape(50))
                                                    .clickable {
                                                        runCatching { uriHandler.openUri(trackGeniusUrl) }
                                                    }
                                                    .padding(horizontal = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Genius",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandGenius
                                                )
                                                Spacer(Modifier.width(3.dp))
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowOutward,
                                                    contentDescription = "Voir sur Genius.com",
                                                    tint = BrandGenius,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        if (onOpenLyricsPicker != null) {
                                            Row(
                                                modifier = Modifier
                                                    .height(32.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(Color.Black.copy(alpha = 0.42f))
                                                    .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                                                    .clickable { onOpenLyricsPicker(track) }
                                                    .padding(horizontal = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Search,
                                                    contentDescription = "Rechercher d'autres paroles",
                                                    tint = Color.White.copy(alpha = 0.88f),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = "Chercher",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White.copy(alpha = 0.88f)
                                                )
                                            }
                                        }
                                        if (syncedLines.isNotEmpty() && onShiftLyrics != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (adjustingLyricsTiming) Color.White.copy(alpha = 0.24f)
                                                        else Color.Black.copy(alpha = 0.42f)
                                                    )
                                                    .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                                    .clickable { adjustingLyricsTiming = !adjustingLyricsTiming },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Timer,
                                                    contentDescription = "Ajuster la synchronisation des paroles",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Downtify `LyricsPanel.vue` timing offset float-bar (`-0.5s` / `+0.5s` / `Réinitialiser` / `Enregistrer`)
                                if (adjustingLyricsTiming && syncedLines.isNotEmpty() && onShiftLyrics != null) {
                                    val secVal = previewOffsetMs / 1000.0
                                    val offsetLabel = if (previewOffsetMs > 0) {
                                        String.format(java.util.Locale.US, "+%.1f s", secVal)
                                    } else {
                                        String.format(java.util.Locale.US, "%.1f s", secVal)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.Black.copy(alpha = 0.72f))
                                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            IconButton(
                                                onClick = { lyricsOffsetHalfSteps -= 1 },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Rounded.Remove, contentDescription = "Plus tôt", tint = Color.White, modifier = Modifier.size(17.dp))
                                            }
                                            Text(
                                                text = offsetLabel,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.width(54.dp)
                                            )
                                            IconButton(
                                                onClick = { lyricsOffsetHalfSteps += 1 },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Rounded.Add, contentDescription = "Plus tard", tint = Color.White, modifier = Modifier.size(17.dp))
                                            }
                                            if (lyricsOffsetHalfSteps != 0) {
                                                Text(
                                                    text = "Réinit.",
                                                    fontSize = 12.sp,
                                                    color = Color.White.copy(alpha = 0.75f),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .clickable { lyricsOffsetHalfSteps = 0 }
                                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .height(30.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(Color.White)
                                                        .clickable {
                                                            val toSave = previewOffsetMs
                                                            lyricsOffsetHalfSteps = 0
                                                            adjustingLyricsTiming = false
                                                            onShiftLyrics(track, toSave)
                                                        }
                                                        .padding(horizontal = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "Enregistrer",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF0A0B0D)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MobilePanel.QUEUE -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = "À suivre",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "${playerState.queue.size} titres",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.60f)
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
                                                    if (active) Color.White.copy(alpha = 0.12f)
                                                    else Color.Transparent
                                                )
                                                .clickable { onPlayQueueIndex(idx) }
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CoverArtwork(
                                                coverPath = item.coverPath,
                                                coverUrl = item.coverUrl,
                                                fallbackName = item.album.ifBlank { item.title },
                                                size = 40.dp,
                                                cornerRadius = 8.dp
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.title,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (active) NocturneAccent else Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.artist,
                                                    fontSize = 12.sp,
                                                    color = Color.White.copy(alpha = 0.60f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (active) {
                                                AnimatedEqualizerBars(isPlaying = playerState.isPlaying)
                                            } else {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (item.id.startsWith(PlayerUiState.STREAM_ID_PREFIX)) {
                                                        Text(
                                                            text = "STREAM",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = NocturneAccent,
                                                            modifier = Modifier.padding(end = 6.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = formatDurationSec(item.durationSec),
                                                        fontSize = 12.sp,
                                                        color = Color.White.copy(alpha = 0.60f)
                                                    )
                                                    if (onRemoveFromQueue != null) {
                                                        Spacer(Modifier.width(4.dp))
                                                        IconButton(
                                                            onClick = { onRemoveFromQueue(idx) },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Close,
                                                                contentDescription = "Retirer",
                                                                tint = Color.White.copy(alpha = 0.45f),
                                                                modifier = Modifier.size(15.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        MobilePanel.DETAILS -> {
                            val sizeBytes = remember(track.filePath) {
                                runCatching { File(track.filePath).length() }.getOrDefault(0L)
                            }
                            val buyLinks = remember(track.artist, track.title, track.album) {
                                BuyLinksBuilder.forTrack(track.artist, track.title, track.album)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                                    .padding(18.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Détails", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                DetailLine("Titre", track.title)
                                DetailLine("Artiste", track.artist)
                                if (track.album.isNotBlank()) DetailLine("Album", track.album)
                                if (track.albumArtist.isNotBlank()) DetailLine("Artiste de l'album", track.albumArtist)
                                if (track.releaseYear.isNotBlank()) DetailLine("Année", track.releaseYear)
                                DetailLine(
                                    "Format",
                                    if (isStream) "STREAMING COMPLET"
                                    else "${track.format.uppercase()} · ${formatDiskSize(sizeBytes)}"
                                )
                                DetailLine("Durée", formatDurationSec(track.durationSec))
                                if (!isStream) DetailLine("Écoutes", track.playCount.toString())

                                if (buyLinks.isNotEmpty() && track.format != "PODCAST") {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Soutenir l'artiste",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        buyLinks.forEach { link ->
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(Color.White.copy(alpha = 0.10f))
                                                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                                                    .clickable { runCatching { uriHandler.openUri(link.url) } }
                                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = link.storeName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowOutward,
                                                    contentDescription = null,
                                                    tint = Color.White.copy(alpha = 0.7f),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer: `WaveSeekBar` + Transport + Phone Extras (`NowPlaying.vue` lines 289-560)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(playerState.positionMs),
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.width(42.dp)
                    )
                    DowntifyWaveSeekBar(
                        positionMs = playerState.positionMs,
                        durationMs = playerState.durationMs.coerceAtLeast(1L),
                        isPlaying = playerState.isPlaying,
                        palette = palette,
                        onSeekTo = onSeekTo,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatDurationMs(playerState.durationMs),
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(42.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Transport Row (`wand`, `shuffle`, `prev`, `60dp white play`, `next`, `repeat`, `check`)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            onDismiss()
                            onFindSimilar(track)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Trouver des similaires",
                            tint = Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Aléatoire",
                            tint = if (playerState.shuffleEnabled) NocturneAccent else Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onPrevious) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Précédent",
                            tint = Color.White,
                            modifier = Modifier.size(29.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .shadow(16.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        if (playerState.isStreamResolving || playerState.isBuffering) {
                            CircularProgressIndicator(
                                color = NocturneOnInvert,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Lire / Pause",
                                tint = NocturneOnInvert,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    IconButton(onClick = onNext) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Suivant",
                            tint = Color.White,
                            modifier = Modifier.size(29.dp)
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
                                Color.White.copy(alpha = 0.80f)
                            },
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    if (isStream && playerState.previewTrack != null && onDownloadStreamTrack != null) {
                        IconButton(onClick = { onDownloadStreamTrack(playerState.previewTrack) }) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Télécharger hors-ligne",
                                tint = NocturneAccent,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Dans la bibliothèque",
                                tint = NocturneAccent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Phone Bottom Extras Row (`NowPlaying.vue` lines 505-560):
                // Sleep Timer on left + Pill Tabs (`bg-white text-[#0b0c0e]` when active) on right!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (sleepRemainingSec > 0) NocturneAccent.copy(alpha = 0.18f)
                                    else Color.White.copy(alpha = 0.08f)
                                )
                                .clickable { sleepMenuOpen = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = "Minuteur de veille",
                                tint = if (sleepRemainingSec > 0) NocturneAccent else Color.White.copy(alpha = 0.78f),
                                modifier = Modifier.size(18.dp)
                            )
                            if (sleepRemainingSec > 0) {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "${(sleepRemainingSec + 59) / 60}m",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneAccent
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = sleepMenuOpen,
                            onDismissRequest = { sleepMenuOpen = false }
                        ) {
                            listOf(
                                0 to "Désactiver le minuteur",
                                15 * 60 to "Dans 15 minutes",
                                30 * 60 to "Dans 30 minutes",
                                45 * 60 to "Dans 45 minutes",
                                60 * 60 to "Dans 1 heure"
                            ).forEach { (sec, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        sleepRemainingSec = sec
                                        sleepMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MobilePanelPill(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            label = "Paroles",
                            active = panel == MobilePanel.LYRICS,
                            onClick = {
                                panel = if (panel == MobilePanel.LYRICS) MobilePanel.NONE else MobilePanel.LYRICS
                            }
                        )
                        MobilePanelPill(
                            icon = Icons.Outlined.MicNone,
                            label = "Karaoké",
                            active = panel == MobilePanel.KARAOKE,
                            onClick = {
                                panel = if (panel == MobilePanel.KARAOKE) MobilePanel.NONE else MobilePanel.KARAOKE
                            }
                        )
                        MobilePanelPill(
                            icon = Icons.Outlined.QueueMusic,
                            label = "À suivre",
                            active = panel == MobilePanel.QUEUE,
                            onClick = {
                                panel = if (panel == MobilePanel.QUEUE) MobilePanel.NONE else MobilePanel.QUEUE
                            }
                        )
                        MobilePanelPill(
                            icon = Icons.Outlined.Info,
                            label = "Détails",
                            active = panel == MobilePanel.DETAILS,
                            onClick = {
                                panel = if (panel == MobilePanel.DETAILS) MobilePanel.NONE else MobilePanel.DETAILS
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MobilePanelPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(if (active) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = if (active) 13.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color(0xFF0B0C0E) else Color.White,
            modifier = Modifier.size(17.dp)
        )
        if (active) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0B0C0E)
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column {
        Text(label, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.55f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
    }
}

/**
 * 1:1 port of Downtify's `WaveSeekBar.vue` + `frontend/src/lib/wave.js`:
 * Draws the 3 animated liquid wave layers over the played section of the rounded bar.
 */
@Composable
private fun DowntifyWaveSeekBar(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    palette: CoverPalette,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }

    val shownFraction = dragFraction
        ?: (positionMs.toFloat() / durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

    val waveLevel by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "waveLevel"
    )

    val infinite = rememberInfiniteTransition(label = "waveClock")
    val clock by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (PI * 20.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "clock"
    )

    Canvas(
        modifier = modifier
            .height(44.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onSeekTo((frac * durationMs).toLong())
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragFraction?.let { frac ->
                            onSeekTo((frac * durationMs).toLong())
                        }
                        dragFraction = null
                    },
                    onDragCancel = { dragFraction = null }
                )
            }
    ) {
        val w = size.width
        val barH = 8.dp.toPx()
        val barY = size.height * 0.72f
        val endX = (w * shownFraction).coerceIn(0f, w)
        val maxWaveH = 21.dp.toPx()

        // Unplayed track pill
        drawRoundRect(
            color = Color.White.copy(alpha = 0.20f),
            topLeft = Offset(0f, barY - barH / 2f),
            size = Size(w, barH),
            cornerRadius = CornerRadius(barH / 2f, barH / 2f)
        )

        // 3 Downtify `WAVE_LAYERS` (`wave.js`)
        if (waveLevel > 0.01f && endX > 6f) {
            val layers = listOf(
                Triple(palette.soft.copy(alpha = 0.45f), 1.0f, Triple(230f, 0.55f, 0f)),
                Triple(palette.secondary.copy(alpha = 0.60f), 0.72f, Triple(160f, -0.80f, 2.1f)),
                Triple(palette.primary.copy(alpha = 0.90f), 0.42f, Triple(120f, 1.05f, 4.2f))
            )
            val taper = 36.dp.toPx()
            for ((color, heightScale, waveParams) in layers) {
                val (lenPx, speed, phase) = waveParams
                val path = Path().apply {
                    moveTo(0f, barY)
                    var x = 0f
                    while (x <= endX) {
                        val h = downtifyWaveHeight(
                            x = x,
                            end = endX,
                            t = clock,
                            length = lenPx,
                            speed = speed,
                            phase = phase,
                            height = heightScale,
                            taper = taper
                        ) * maxWaveH * waveLevel
                        lineTo(x, barY - h)
                        x += 4f
                    }
                    lineTo(endX, barY)
                    close()
                }
                drawPath(path = path, color = color)
            }
        }

        // Played pill
        if (endX > 0.5f) {
            drawRoundRect(
                color = palette.primary,
                topLeft = Offset(0f, barY - barH / 2f),
                size = Size(max(endX, barH), barH),
                cornerRadius = CornerRadius(barH / 2f, barH / 2f)
            )
        }

        // Glowing white/soft thumb (`20dp`)
        drawCircle(
            color = Color.Black.copy(alpha = 0.30f),
            radius = 11.dp.toPx(),
            center = Offset(endX, barY + 1.5f)
        )
        drawCircle(
            color = palette.soft,
            radius = 9.5.dp.toPx(),
            center = Offset(endX, barY)
        )
    }
}

private fun smoothstep(edge: Float, x: Float): Float {
    if (edge <= 0f) return 1f
    val t = min(1f, max(0f, x / edge))
    return t * t * (3f - 2f * t)
}

private fun downtifyWaveHeight(
    x: Float,
    end: Float,
    t: Float,
    length: Float,
    speed: Float,
    phase: Float,
    height: Float,
    taper: Float
): Float {
    if (x <= 0f || x >= end) return 0f
    val envelope = smoothstep(taper, x) * smoothstep(taper, end - x)
    val k = (PI * 2.0 / length.toDouble()).toFloat()
    val n = 0.62f * sin(x * k + t * speed + phase) +
        0.38f * sin(x * k * 1.93f - t * speed * 0.7f + phase * 1.7f)
    val hill = ((n + 1f) / 2f).pow(2)
    return envelope * hill * height
}

private suspend fun extractPaletteFromFile(coverPath: String): CoverPalette =
    withContext(Dispatchers.IO) {
        val fallback = CoverPalette(
            background = Color(0xFF1B2E36),
            primary = Color(0xFF8BE2EE),
            secondary = Color(0xFF5DA8B8),
            soft = Color(0xFFE6FAFD)
        )
        runCatching {
            if (coverPath.isBlank()) return@withContext fallback
            val file = File(coverPath)
            if (!file.exists()) return@withContext fallback

            val opts = BitmapFactory.Options().apply { inSampleSize = 16 }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return@withContext fallback

            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0L
            for (y in 0 until bmp.height step 2) {
                for (x in 0 until bmp.width step 2) {
                    val px = bmp.getPixel(x, y)
                    rSum += (px shr 16) and 0xFF
                    gSum += (px shr 8) and 0xFF
                    bSum += px and 0xFF
                    count++
                }
            }
            bmp.recycle()
            if (count == 0L) return@withContext fallback

            val r = (rSum / count).toFloat() / 255f
            val g = (gSum / count).toFloat() / 255f
            val b = (bSum / count).toFloat() / 255f

            val bg = Color(
                red = (r * 0.36f).coerceIn(0.05f, 0.38f),
                green = (g * 0.36f).coerceIn(0.05f, 0.38f),
                blue = (b * 0.36f).coerceIn(0.06f, 0.42f),
                alpha = 1f
            )
            val primary = Color(
                red = (0.45f + r * 0.55f).coerceIn(0.45f, 1f),
                green = (0.45f + g * 0.55f).coerceIn(0.45f, 1f),
                blue = (0.45f + b * 0.55f).coerceIn(0.45f, 1f),
                alpha = 1f
            )
            val secondary = Color(
                red = (0.25f + r * 0.55f).coerceIn(0.30f, 0.90f),
                green = (0.25f + g * 0.55f).coerceIn(0.30f, 0.90f),
                blue = (0.25f + b * 0.55f).coerceIn(0.30f, 0.90f),
                alpha = 1f
            )
            val soft = Color(
                red = (0.78f + r * 0.22f).coerceIn(0.80f, 1f),
                green = (0.78f + g * 0.22f).coerceIn(0.80f, 1f),
                blue = (0.78f + b * 0.22f).coerceIn(0.80f, 1f),
                alpha = 1f
            )
            CoverPalette(background = bg, primary = primary, secondary = secondary, soft = soft)
        }.getOrDefault(fallback)
    }
