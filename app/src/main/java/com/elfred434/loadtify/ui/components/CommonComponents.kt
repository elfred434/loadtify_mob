package com.elfred434.loadtify.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.theme.BrandDeezer
import com.elfred434.loadtify.ui.theme.BrandSoundCloud
import com.elfred434.loadtify.ui.theme.BrandSpotify
import com.elfred434.loadtify.ui.theme.BrandYouTube
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneGlass
import com.elfred434.loadtify.ui.theme.NocturneLine
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneRaised
import com.elfred434.loadtify.ui.theme.NocturneSide
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2
import java.io.File

private const val DOWNTIFY_ARROW_SVG_PATH =
    "M 480.6,111.5 H 406.5 V 35.6 c 0,-10.7 -8.3,-19.6 -19,-20.4 -104,-7.5 -200.4,-3.7 -263,0.8 -10.7,0.8 -19,9.8 -19,20.5 v 74.9 H 31.4 c -10.9,0 -20.9,8.8 -20.6,22 40.6,166 230.9,361.7 230.9,361.7 9.8,10.8 25.6,4 28.6,0 0,0 177.1,-165.8 230.3,-359.4 1.6,-5.8 -0.5,-24.3 -20,-24.2 z"

fun formatDurationSec(seconds: Int): String {
    if (seconds <= 0) return ""
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

fun formatDiskSize(bytes: Long): String {
    if (bytes <= 0L) return "0 Mo"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        "%.1f Go".format(mb / 1024.0)
    } else if (mb >= 10.0) {
        "${mb.toInt()} Mo"
    } else {
        "%.1f Mo".format(mb)
    }
}

/**
 * Renders the exact Downtify green circle + curved black arrow logo (`icon-without-backgroud.svg`).
 */
@Composable
fun DowntifyLogoMark(
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val arrowPath = remember { PathParser().parsePathString(DOWNTIFY_ARROW_SVG_PATH).toPath() }
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        drawCircle(color = Color(0xFF1AD35D), radius = radius)
        val scaleFactor = this.size.minDimension / 820f
        withTransform({
            translate(left = this.size.width * 0.19f, top = this.size.height * 0.20f)
            scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero)
        }) {
            drawPath(path = arrowPath, color = Color(0xFF040000))
        }
    }
}

/**
 * Custom `||\` Library bookshelf icon matching Downtify's `phones.png` navigation bar.
 */
@Composable
fun BookshelfIcon(
    tint: Color,
    size: Dp = 22.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f
        // Two vertical spines + one leaning book spine on the right (`||\`)
        drawLine(
            color = tint,
            start = Offset(w * 0.22f, h * 0.16f),
            end = Offset(w * 0.22f, h * 0.84f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.46f, h * 0.16f),
            end = Offset(w * 0.46f, h * 0.84f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.66f, h * 0.18f),
            end = Offset(w * 0.84f, h * 0.84f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Animated 3-bar emerald equalizer (`ılı`) shown next to playing tracks in Downtify.
 */
@Composable
fun AnimatedEqualizerBars(
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val b1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
        label = "b1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "b2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse),
        label = "b3"
    )

    Canvas(modifier = modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val barW = w * 0.22f
        val heights = if (isPlaying) listOf(b1, b2, b3) else listOf(0.4f, 0.7f, 0.5f)
        heights.forEachIndexed { idx, frac ->
            val bh = h * frac
            val x = idx * (barW + w * 0.16f)
            drawRoundRect(
                color = NocturneAccent,
                topLeft = Offset(x, h - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Top header bar identical to `phones.png`: Downtify logo mark on left + global search/paste pill.
 */
@Composable
fun DowntifyTopBar(
    onLogoClick: () -> Unit,
    onSubmitQuery: (String) -> Unit
) {
    var topQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NocturneBg)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DowntifyLogoMark(
                size = 28.dp,
                modifier = Modifier.clickable(onClick = onLogoClick)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(10.dp))
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = NocturneFaint,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (topQuery.isEmpty()) {
                            Text(
                                text = "Rechercher, ou coller un lien Spotify ou YouTube…",
                                fontSize = 13.sp,
                                color = NocturneFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = topQuery,
                            onValueChange = { topQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = NocturneText,
                                fontSize = 13.sp
                            ),
                            cursorBrush = SolidColor(NocturneAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (topQuery.isNotBlank()) {
                                        val q = topQuery
                                        topQuery = ""
                                        onSubmitQuery(q)
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (topQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Effacer",
                            tint = NocturneMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { topQuery = "" }
                        )
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(NocturneLine)
        )
    }
}

/**
 * Custom 5-item Downtify bottom navigation bar matching `phones.png` (`Accueil`, `Recherche`, `Bibliothèque`, `File`, `Plus`).
 */
@Composable
fun DowntifyBottomNav(
    currentRoute: String,
    activeDownloadsCount: Int,
    hasUpdateAvailable: Boolean,
    onNavigate: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NocturneSide)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(NocturneLine)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavCell(
                label = "Accueil",
                selected = currentRoute == "home",
                onClick = { onNavigate("home") }
            ) { tint ->
                Icon(
                    imageVector = if (currentRoute == "home") Icons.Rounded.Home else Icons.Outlined.Home,
                    contentDescription = "Accueil",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }

            BottomNavCell(
                label = "Recherche",
                selected = currentRoute == "search",
                onClick = { onNavigate("search") }
            ) { tint ->
                Icon(
                    imageVector = if (currentRoute == "search") Icons.Rounded.Search else Icons.Outlined.Search,
                    contentDescription = "Recherche",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }

            BottomNavCell(
                label = "Bibliothèque",
                selected = currentRoute == "library",
                onClick = { onNavigate("library") }
            ) { tint ->
                BookshelfIcon(tint = tint, size = 22.dp)
            }

            BottomNavCell(
                label = "File",
                selected = currentRoute == "queue",
                badgeCount = activeDownloadsCount,
                onClick = { onNavigate("queue") }
            ) { tint ->
                Icon(
                    imageVector = if (currentRoute == "queue") Icons.Rounded.Download else Icons.Outlined.Download,
                    contentDescription = "File",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }

            BottomNavCell(
                label = "Plus",
                selected = currentRoute == "settings",
                showDot = hasUpdateAvailable,
                onClick = { onNavigate("settings") }
            ) { tint ->
                Icon(
                    imageVector = if (currentRoute == "settings") Icons.Rounded.MoreHoriz else Icons.Outlined.MoreHoriz,
                    contentDescription = "Plus",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun BottomNavCell(
    label: String,
    selected: Boolean,
    badgeCount: Int = 0,
    showDot: Boolean = false,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val tint = if (selected) NocturneAccent else NocturneMuted
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            icon(tint)
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(NocturneAccent)
                        .padding(horizontal = 4.dp, vertical = 0.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeCount.toString(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneBg
                    )
                }
            } else if (showDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(NocturneAccent)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) NocturneText else NocturneMuted,
            maxLines = 1
        )
    }
}

/**
 * Underline Tabs with Pill Badges matching Downtify's `Library` & `Queue` (`ALBUMS [12]`).
 */
data class DowntifyTabItem(
    val label: String,
    val count: Int? = null
)

@Composable
fun DowntifyUnderlineTabs(
    tabs: List<DowntifyTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            tabs.forEachIndexed { idx, item ->
                val active = idx == selectedIndex
                Column(
                    modifier = Modifier
                        .clickable { onSelect(idx) }
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 9.dp)
                    ) {
                        Text(
                            text = item.label.uppercase(),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            color = if (active) NocturneText else NocturneMuted
                        )
                        if (item.count != null) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (active) NocturneAccent.copy(alpha = 0.18f)
                                        else NocturneRaised
                                    )
                                    .padding(horizontal = 6.5.dp, vertical = 1.5.dp)
                            ) {
                                Text(
                                    text = item.count.toString(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) NocturneAccent else NocturneMuted
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .height(2.dp)
                            .width(56.dp)
                            .background(if (active) NocturneAccent else Color.Transparent)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(NocturneLine2)
        )
    }
}

/**
 * Brand source indicator icon for the Home card (`spotify`, `youtube`, `deezer`, `soundcloud`).
 */
@Composable
fun SourceBrandBadge(kind: String) {
    when (kind) {
        "spotify" -> Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(BrandSpotify),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(8.dp)) {
                val h = size.height
                val w = size.width
                drawLine(Color.Black, Offset(0f, h * 0.28f), Offset(w, h * 0.28f), strokeWidth = 1.4f)
                drawLine(Color.Black, Offset(w * 0.08f, h * 0.55f), Offset(w * 0.92f, h * 0.55f), strokeWidth = 1.3f)
                drawLine(Color.Black, Offset(w * 0.16f, h * 0.82f), Offset(w * 0.84f, h * 0.82f), strokeWidth = 1.2f)
            }
        }

        "youtube" -> Box(
            modifier = Modifier
                .width(15.dp)
                .height(11.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(BrandYouTube),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(9.dp)
            )
        }

        "deezer" -> Canvas(modifier = Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            val bw = w * 0.18f
            listOf(0.45f, 0.75f, 0.55f, 0.95f).forEachIndexed { idx, frac ->
                val bh = h * frac
                drawRoundRect(
                    color = BrandDeezer,
                    topLeft = Offset(idx * (bw + w * 0.08f), h - bh),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        }

        else -> Box(
            modifier = Modifier
                .width(15.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(BrandSoundCloud)
        )
    }
}

@Composable
fun CoverArtwork(
    coverPath: String = "",
    coverUrl: String = "",
    size: Dp = 52.dp,
    cornerRadius: Dp = 12.dp,
    isCircle: Boolean = false
) {
    val model: Any? = remember(coverPath, coverUrl) {
        when {
            coverPath.isNotBlank() && File(coverPath).exists() -> File(coverPath)
            coverUrl.isNotBlank() -> coverUrl
            else -> null
        }
    }
    val shape = if (isCircle) CircleShape else RoundedCornerShape(cornerRadius)

    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(NocturneSurface2)
            .border(0.5.dp, NocturneLine3, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = NocturneFaint,
            modifier = Modifier.size(size * 0.42f)
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun ExplicitBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(NocturneRaised)
            .padding(horizontal = 4.5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "E",
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = NocturneMuted
        )
    }
}

@Composable
fun FormatPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(NocturneRaised)
            .border(0.5.dp, NocturneLine3, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 1.5.dp)
    ) {
        Text(
            text = text.uppercase(),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = NocturneText2,
            letterSpacing = 0.4.sp
        )
    }
}

@Composable
fun ResolvedTrackRow(
    track: ResolvedTrack,
    isDownloaded: Boolean,
    isPreviewPlaying: Boolean,
    onPreviewToggle: () -> Unit,
    onDownload: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine2, RoundedCornerShape(12.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.Center) {
            CoverArtwork(coverUrl = track.coverUrl, size = 46.dp, cornerRadius = 8.dp)
            if (track.previewUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable(onClick = onPreviewToggle),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Aperçu 30s",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(11.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = NocturneText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.explicit) {
                    Spacer(modifier = Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(track.artist)
                    if (track.album.isNotBlank() && !track.album.equals(track.title, ignoreCase = true)) {
                        append(" · ${track.album}")
                    }
                    if (track.durationSec > 0) {
                        append(" · ${formatDurationSec(track.durationSec)}")
                    }
                },
                fontSize = 12.5.sp,
                color = NocturneMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (isDownloaded) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Dans la bibliothèque",
                tint = NocturneAccent,
                modifier = Modifier
                    .padding(8.dp)
                    .size(20.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(NocturneSurface2)
                    .border(1.dp, NocturneLine3, RoundedCornerShape(9.dp))
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Télécharger",
                    tint = NocturneAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Floating Glass MiniPlayer Bar identical to `phones.png` (`--c-glass`, 1dp border,
 * cover + shuffle/prev/play/next/repeat/check/close + bottom green progress line).
 */
@Composable
fun MiniPlayerBar(
    playerState: PlayerUiState,
    onExpand: () -> Unit,
    onToggleShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRepeat: () -> Unit,
    onDismissPlayer: () -> Unit
) {
    val track = playerState.currentTrack
    val preview = playerState.previewTrack
    if (track == null && preview == null) return

    val title = track?.title ?: "${preview?.title.orEmpty()} (Aperçu)"
    val artist = track?.artist ?: preview?.artist.orEmpty()
    val coverPath = track?.coverPath.orEmpty()
    val coverUrl = track?.coverUrl ?: preview?.coverUrl.orEmpty()
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val barShape = RoundedCornerShape(14.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .shadow(elevation = 16.dp, shape = barShape)
            .clip(barShape)
            .background(NocturneGlass)
            .border(1.dp, NocturneLine3, barShape)
            .clickable(enabled = track != null, onClick = onExpand)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtwork(
                    coverPath = coverPath,
                    coverUrl = coverUrl,
                    size = 38.dp,
                    cornerRadius = 8.dp
                )
                Spacer(modifier = Modifier.width(9.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (playerState.isPlaying && track != null) {
                            Spacer(Modifier.width(6.dp))
                            AnimatedEqualizerBars(isPlaying = true, modifier = Modifier.size(12.dp))
                        }
                    }
                    Text(
                        text = artist,
                        fontSize = 11.5.sp,
                        color = NocturneMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (track != null) {
                    MiniIconBtn(
                        icon = Icons.Rounded.Shuffle,
                        tint = if (playerState.shuffleEnabled) NocturneAccent else NocturneMuted,
                        onClick = onToggleShuffle
                    )
                    MiniIconBtn(
                        icon = Icons.Rounded.SkipPrevious,
                        tint = NocturneText2,
                        onClick = onPrevious
                    )
                }
                MiniIconBtn(
                    icon = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    tint = NocturneText,
                    size = 22.dp,
                    onClick = onTogglePlayPause
                )
                if (track != null) {
                    MiniIconBtn(
                        icon = Icons.Rounded.SkipNext,
                        tint = NocturneText2,
                        onClick = onNext
                    )
                    MiniIconBtn(
                        icon = if (playerState.repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        tint = if (playerState.repeatMode != Player.REPEAT_MODE_OFF) NocturneAccent else NocturneMuted,
                        onClick = onCycleRepeat
                    )
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = NocturneAccent,
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(15.dp)
                    )
                }
                MiniIconBtn(
                    icon = Icons.Rounded.Close,
                    tint = NocturneMuted,
                    size = 17.dp,
                    onClick = onDismissPlayer
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = NocturneAccent,
                trackColor = Color.Transparent
            )
        }
    }
}

@Composable
private fun MiniIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    size: Dp = 18.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistWithTracks>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit
) {
    var newPlaylistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NocturneSurface,
        title = { Text("Ajouter à une playlist", color = NocturneText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                playlists.forEach { item ->
                    Surface(
                        color = NocturneSurface2,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectPlaylist(item.playlist.playlistId)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.playlist.name, fontWeight = FontWeight.Medium, color = NocturneText)
                            Text("${item.tracks.size} titres", color = NocturneMuted, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Nouvelle playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = newPlaylistName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NocturneButtonGreen,
                    contentColor = Color.White
                ),
                onClick = {
                    onCreateAndAdd(newPlaylistName)
                    onDismiss()
                }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Créer et ajouter")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer", color = NocturneMuted)
            }
        }
    )
}
