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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Link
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
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.theme.BrandDeezer
import com.elfred434.loadtify.ui.theme.BrandGenius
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
import com.elfred434.loadtify.ui.theme.NocturneOnAccent
import com.elfred434.loadtify.ui.theme.NocturneRaised
import com.elfred434.loadtify.ui.theme.NocturneSide
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2
import java.io.File
import kotlin.math.abs

private const val DOWNTIFY_ARROW_SVG_PATH =
    "M 480.6,111.5 H 406.5 V 35.6 c 0,-10.7 -8.3,-19.6 -19,-20.4 -104,-7.5 -200.4,-3.7 -263,0.8 -10.7,0.8 -19,9.8 -19,20.5 v 74.9 H 31.4 c -10.9,0 -20.9,8.8 -20.6,22 40.6,166 230.9,361.7 230.9,361.7 9.8,10.8 25.6,4 28.6,0 0,0 177.1,-165.8 230.3,-359.4 1.6,-5.8 -0.5,-24.3 -20,-24.2 z"

fun formatDurationSec(seconds: Int): String {
    if (seconds <= 0) return ""
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}

fun formatTotalLengthLabel(totalSec: Int): String {
    if (totalSec <= 0) return ""
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    return if (hours > 0) "${hours} h ${mins} min" else "$mins min"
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
    return when {
        mb >= 1024.0 -> "%.1f Go".format(mb / 1024.0)
        mb >= 10.0 -> "${mb.toInt()} Mo"
        else -> "%.1f Mo".format(mb)
    }
}

/**
 * Deterministic tinted dark surface color for cover placeholders & CollectionHero,
 * matching Downtify's `hueFor(name)` (`frontend/src/lib/format.js`).
 */
fun downtifyTintForName(name: String, alpha: Float = 1f): Color {
    if (name.isBlank()) return NocturneSurface2.copy(alpha = alpha)
    val hue = (abs(name.hashCode()) % 360).toFloat()
    return Color.hsv(hue = hue, saturation = 0.34f, value = 0.24f, alpha = alpha)
}

fun downtifyInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return ""
    return if (words.size == 1) {
        words[0].take(2).uppercase()
    } else {
        "${words[0].first()}${words[1].first()}".uppercase()
    }
}

/**
 * Renders the exact Downtify green circle + curved black arrow logo (`icon-without-backgroud.svg`).
 */
@Composable
fun DowntifyLogoMark(
    size: Dp = 30.dp,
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
 * Custom `||\` Library bookshelf icon matching Downtify's `icons.js` (`library`).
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
 * Animated 3-bar emerald equalizer (`EqBars.vue`) shown on active tracks.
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

    Canvas(modifier = modifier.size(13.dp)) {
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
 * 1:1 port of Downtify's `TopBar.vue` + `GlobalSearch.vue`:
 * - Sticky `60dp` `#0B0C0E` top bar with `DowntifyLogoMark(30dp)` on mobile
 * - `GlobalSearch` rounded `12dp` `#141518` input:
 *   - Dynamically detects links (`LinkResolver.looksLikeSupportedLink`) -> switches border & icon
 *     to emerald `#1AD05C` and displays the green `Ouvrir ↗` button right inside the bar!
 */
@Composable
fun DowntifyTopBar(
    externalTextMirror: String = "",
    onLogoClick: () -> Unit,
    onSubmitQueryOrLink: (String) -> Unit
) {
    var topQuery by remember(externalTextMirror) { mutableStateOf(externalTextMirror) }
    val isLink = remember(topQuery) { LinkResolver.looksLikeSupportedLink(topQuery) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NocturneBg.copy(alpha = 0.94f))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DowntifyLogoMark(
                size = 30.dp,
                modifier = Modifier.clickable(onClick = onLogoClick)
            )
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NocturneSurface)
                    .border(
                        width = 1.dp,
                        color = if (isLink) NocturneAccent.copy(alpha = 0.6f) else NocturneLine2,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isLink) Icons.Rounded.Link else Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (isLink) NocturneAccent else NocturneFaint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(9.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (topQuery.isEmpty()) {
                        Text(
                            text = "Cherchez, ou collez un lien Spotify ou YouTube Music",
                            fontSize = 13.5.sp,
                            color = NocturneFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = topQuery,
                        onValueChange = { topQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(NocturneAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (topQuery.isNotBlank()) {
                                    onSubmitQueryOrLink(topQuery.trim())
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (topQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { topQuery = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Effacer",
                            tint = NocturneFaint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (isLink) {
                    Spacer(Modifier.width(2.dp))
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(NocturneAccent)
                            .clickable { onSubmitQueryOrLink(topQuery.trim()) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            tint = NocturneOnAccent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Ouvrir",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneOnAccent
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
 * 1:1 port of Downtify's `BottomNav.vue`:
 * - 5 items: `Accueil`, `Recherche` (matches `link` too), `Bibliothèque`, `File d'attente`, `Plus`
 * - Tapping `Plus` opens Downtify's rounded-top `[22dp]` Modal Bottom Sheet with `Découvrir`,
 *   `Classements`, `Similaires`, `Paramètres`, and Update notice!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DowntifyBottomNav(
    currentRoute: String,
    activeDownloadsCount: Int,
    updateVersionLabel: String?,
    onNavigate: (String) -> Unit,
    onInstallUpdate: () -> Unit
) {
    var moreSheetOpen by remember { mutableStateOf(false) }
    val searchMatched = currentRoute == "search" || currentRoute == "link"
    val moreMatched = currentRoute in setOf("discover", "monitor", "podcasts", "charts", "similar", "settings")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NocturneSide.copy(alpha = 0.96f))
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
                .height(62.dp)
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
                selected = searchMatched,
                onClick = { onNavigate("search") }
            ) { tint ->
                Icon(
                    imageVector = if (searchMatched) Icons.Rounded.Search else Icons.Outlined.Search,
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
                    contentDescription = "File d'attente",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }

            BottomNavCell(
                label = "Plus",
                selected = moreMatched,
                showDot = updateVersionLabel != null,
                onClick = { moreSheetOpen = true }
            ) { tint ->
                Icon(
                    imageVector = if (moreMatched) Icons.Rounded.MoreHoriz else Icons.Outlined.MoreHoriz,
                    contentDescription = "Plus",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    if (moreSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { moreSheetOpen = false },
            containerColor = NocturneSurface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(NocturneLine3)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (updateVersionLabel != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                moreSheetOpen = false
                                onInstallUpdate()
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(NocturneAccent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = NocturneAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = "Mise à jour $updateVersionLabel disponible",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneAccent,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            tint = NocturneAccent,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                MoreSheetItemRow(
                    icon = Icons.Outlined.AutoAwesome,
                    label = "Découvrir",
                    active = currentRoute == "discover"
                ) {
                    moreSheetOpen = false
                    onNavigate("discover")
                }
                MoreSheetItemRow(
                    icon = Icons.Outlined.Notifications,
                    label = "Suivis",
                    active = currentRoute == "monitor"
                ) {
                    moreSheetOpen = false
                    onNavigate("monitor")
                }
                MoreSheetItemRow(
                    icon = Icons.Outlined.Podcasts,
                    label = "Podcasts",
                    active = currentRoute == "podcasts"
                ) {
                    moreSheetOpen = false
                    onNavigate("podcasts")
                }
                MoreSheetItemRow(
                    icon = Icons.AutoMirrored.Rounded.TrendingUp,
                    label = "Classements",
                    active = currentRoute == "charts"
                ) {
                    moreSheetOpen = false
                    onNavigate("charts")
                }
                MoreSheetItemRow(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = "Similaires",
                    active = currentRoute == "similar"
                ) {
                    moreSheetOpen = false
                    onNavigate("similar")
                }
                MoreSheetItemRow(
                    icon = Icons.Outlined.Settings,
                    label = "Paramètres",
                    active = currentRoute == "settings"
                ) {
                    moreSheetOpen = false
                    onNavigate("settings")
                }
            }
        }
    }
}

@Composable
private fun MoreSheetItemRow(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (active) NocturneAccent.copy(alpha = 0.16f) else NocturneSurface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) NocturneAccent else NocturneText2,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) NocturneAccent else NocturneText,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = NocturneFaint,
            modifier = Modifier.size(20.dp)
        )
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
    val iconTint = if (selected) NocturneAccent else NocturneFaint
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            icon(iconTint)
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(NocturneAccent)
                        .padding(horizontal = 4.5.dp, vertical = 0.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeCount.toString(),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneOnAccent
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
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) NocturneText else NocturneFaint,
            maxLines = 1
        )
    }
}

/**
 * Underline Tabs with Pill Badges (`UiTabs.vue`).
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
 * Filter / Category Chips (`UiChips.vue`).
 */
@Composable
fun DowntifyChipsRow(
    chips: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        chips.forEach { (key, label) ->
            val active = key == selectedKey
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (active) NocturneAccent.copy(alpha = 0.16f)
                        else NocturneSurface2
                    )
                    .border(
                        width = 1.dp,
                        color = if (active) NocturneAccent.copy(alpha = 0.6f) else NocturneLine3,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onSelect(key) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) NocturneAccent else NocturneText2
                )
            }
        }
    }
}

/**
 * 1:1 port of Downtify's `CollectionHero.vue`:
 * Tinted vertical backdrop, centered `184dp` shadowed cover (or 2x2 mosaic / circular artist),
 * uppercase kicker, bold display title, subtitle, and wrapped action slot.
 */
@Composable
fun DowntifyCollectionHero(
    kicker: String,
    title: String,
    subtitle: String,
    coverPath: String = "",
    coverUrl: String = "",
    mosaicCovers: List<String> = emptyList(),
    isRound: Boolean = false,
    actions: @Composable () -> Unit
) {
    val tint = remember(title) { downtifyTintForName(title, alpha = 0.65f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(tint, NocturneBg)
                )
            )
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.shadow(
                    elevation = 24.dp,
                    shape = if (isRound) CircleShape else RoundedCornerShape(16.dp)
                )
            ) {
                CoverArtwork(
                    coverPath = coverPath,
                    coverUrl = coverUrl,
                    mosaicCovers = mosaicCovers,
                    fallbackName = title,
                    size = 184.dp,
                    cornerRadius = 16.dp,
                    isCircle = isRound
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = kicker.uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                color = NocturneText2
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = NocturneText,
                textAlign = TextAlign.Center,
                lineHeight = 32.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.5.sp,
                    color = NocturneMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(16.dp))
            actions()
        }
    }
}

/**
 * Brand source indicator icon (`spotify`, `youtube`, `deezer`, `soundcloud`).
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

        "genius" -> Box(
            modifier = Modifier
                .size(15.dp)
                .clip(RoundedCornerShape(3.5.dp))
                .background(BrandGenius),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "G",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF0A0B0D),
                lineHeight = 10.sp
            )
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

/**
 * 1:1 port of Downtify's `CoverArt.vue`:
 * - Supports 2x2 playlist cover mosaic (`mosaicCovers`)
 * - Deterministic tinted background + bold translucent initials when no cover is set
 * - Local file or remote URL rendering
 */
@Composable
fun CoverArtwork(
    coverPath: String = "",
    coverUrl: String = "",
    mosaicCovers: List<String> = emptyList(),
    fallbackName: String = "",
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
    val validMosaic = remember(mosaicCovers) {
        mosaicCovers.filter { it.isNotBlank() }.distinct().take(4)
    }
    val shape = if (isCircle) CircleShape else RoundedCornerShape(cornerRadius)
    val bgTint = remember(fallbackName) { downtifyTintForName(fallbackName) }
    val initials = remember(fallbackName) { downtifyInitials(fallbackName) }

    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(bgTint)
            .border(0.5.dp, NocturneLine3, shape),
        contentAlignment = Alignment.Center
    ) {
        if (model == null && validMosaic.size >= 2) {
            val cells = if (validMosaic.size >= 4) validMosaic.take(4) else validMosaic.take(2)
            if (cells.size == 4) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        MosaicCell(cells[0], Modifier.weight(1f).fillMaxHeight())
                        MosaicCell(cells[1], Modifier.weight(1f).fillMaxHeight())
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        MosaicCell(cells[2], Modifier.weight(1f).fillMaxHeight())
                        MosaicCell(cells[3], Modifier.weight(1f).fillMaxHeight())
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    MosaicCell(cells[0], Modifier.weight(1f).fillMaxHeight())
                    MosaicCell(cells[1], Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            if (initials.isNotBlank()) {
                Text(
                    text = initials,
                    fontSize = (size.value * 0.34f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White.copy(alpha = 0.24f)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.30f),
                    modifier = Modifier.size(size * 0.42f)
                )
            }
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
}

@Composable
private fun MosaicCell(source: String, modifier: Modifier) {
    val imgModel: Any = remember(source) {
        val f = File(source)
        if (f.exists()) f else source
    }
    AsyncImage(
        model = imgModel,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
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

/**
 * 1:1 port of Downtify's `TrackDownPlay.vue` / `SongRow` (`LinkView.vue` & `SearchView.vue`):
 * - Optional multi-selection checkbox (`selectable`, `selected`)
 * - 44dp (`size-11`) rounded `8dp` INDIVIDUAL SONG COVER + 30s preview overlay
 * - Title + ExplicitBadge + Artist · Real Album Name
 * - Duration + `Similaires` wand icon + live `DownloadState` (idle download button,
 *   active progress spinner + %, or green `✓` in library).
 */
@Composable
fun ResolvedTrackRow(
    track: ResolvedTrack,
    isDownloaded: Boolean,
    activeTask: DownloadTaskEntity? = null,
    isPreviewPlaying: Boolean = false,
    selectable: Boolean = false,
    selected: Boolean = false,
    isInTargetPlaylist: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onPreviewToggle: () -> Unit,
    onFindSimilar: ((ResolvedTrack) -> Unit)? = null,
    onAddExistingToPlaylist: (() -> Unit)? = null,
    onDownload: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    selected -> NocturneAccent.copy(alpha = 0.09f)
                    isPreviewPlaying -> NocturneSurface
                    else -> Color.Transparent
                }
            )
            .clickable {
                when {
                    track.previewUrl.isNotBlank() -> onPreviewToggle()
                    (isDownloaded || activeTask?.status == DownloadStatus.COMPLETED) &&
                        !isInTargetPlaylist && onAddExistingToPlaylist != null -> onAddExistingToPlaylist()
                    else -> onDownload()
                }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectable && onToggleSelect != null) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (selected) NocturneAccent else Color.Transparent)
                    .border(
                        width = 1.5.dp,
                        color = if (selected) NocturneAccent else NocturneLine3,
                        shape = RoundedCornerShape(5.dp)
                    )
                    .clickable(onClick = onToggleSelect),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = NocturneOnAccent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
        }

        Box(contentAlignment = Alignment.Center) {
            CoverArtwork(
                coverUrl = track.coverUrl,
                fallbackName = track.album.ifBlank { track.title },
                size = 44.dp,
                cornerRadius = 8.dp
            )
            if (track.previewUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .clickable(onClick = onPreviewToggle),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPreviewPlaying) {
                        AnimatedEqualizerBars(isPlaying = true, modifier = Modifier.size(11.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Aperçu 30s",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(11.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isPreviewPlaying) NocturneAccent else NocturneText,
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
                },
                fontSize = 12.5.sp,
                color = NocturneMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (track.durationSec > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = formatDurationSec(track.durationSec),
                fontSize = 12.sp,
                color = NocturneMuted
            )
        }

        if (onFindSimilar != null) {
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { onFindSimilar(track) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = "Similaires",
                    tint = NocturneMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Exact Downtify `DownloadState` slot + direct Playlist-Add action for existing tracks
        when {
            isDownloaded || activeTask?.status == DownloadStatus.COMPLETED -> {
                if (!isInTargetPlaylist && onAddExistingToPlaylist != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NocturneAccent.copy(alpha = 0.14f))
                            .border(1.dp, NocturneAccent.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onAddExistingToPlaylist)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Déjà téléchargé",
                            tint = NocturneAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = "Ajouter à la playlist sans retélécharger",
                            tint = NocturneAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NocturneAccent.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Dans la bibliothèque",
                            tint = NocturneAccent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            activeTask != null && (
                activeTask.status == DownloadStatus.DOWNLOADING ||
                    activeTask.status == DownloadStatus.QUEUED
                ) -> {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NocturneSurface2)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.8.dp,
                        color = NocturneAccent
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (activeTask.status == DownloadStatus.DOWNLOADING) {
                            "${activeTask.progress.toInt()}%"
                        } else "File",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NocturneAccent
                    )
                }
            }

            else -> {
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
                        tint = NocturneText,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

/**
 * 1:1 port of Downtify's `MediaTile.vue`:
 * Square `12dp` (or `CircleShape` for artists) cover with floating green Play button,
 * `En lecture` pill badge when playing, optional top-right `•••` overlay, and clean typography.
 */
@Composable
fun DowntifyMediaTile(
    title: String,
    subtitle: String,
    coverPath: String = "",
    coverUrl: String = "",
    mosaicCovers: List<String> = emptyList(),
    isRound: Boolean = false,
    isPlaying: Boolean = false,
    typeBadge: String = "",
    onClick: () -> Unit,
    onPlayClick: (() -> Unit)? = null,
    overlayContent: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        horizontalAlignment = if (isRound) Alignment.CenterHorizontally else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            CoverArtwork(
                coverPath = coverPath,
                coverUrl = coverUrl,
                mosaicCovers = mosaicCovers,
                fallbackName = title,
                size = 220.dp,
                cornerRadius = 12.dp,
                isCircle = isRound
            )

            if (isPlaying) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedEqualizerBars(isPlaying = true, modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "En lecture",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            } else if (typeBadge.isNotBlank() && !isRound) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.5.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = typeBadge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }

            if (overlayContent != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    overlayContent()
                }
            }

            if (onPlayClick != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = if (isRound) 4.dp else 10.dp, bottom = 10.dp)
                        .size(40.dp)
                        .shadow(10.dp, CircleShape)
                        .clip(CircleShape)
                        .background(NocturneAccent)
                        .clickable(onClick = onPlayClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Lire",
                        tint = NocturneOnAccent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = NocturneText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isRound) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                color = NocturneMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (isRound) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 1:1 port of Downtify's `MiniPlayer.vue`:
 * - `64dp` (`h-16`) floating `rounded-[16px]` glass bar (`--c-glass`, `border-line-3`)
 * - `44dp` (`size-11`) `rounded-[10px]` cover + Title + `Artist · Album` + Heart `LikeButton`
 * - Transport controls (`prev`, `play/pause`, `next`, green `✓`, `✕`)
 * - `2dp` hairline progress bar along the bottom (`inset-x-3 bottom-0`)
 */
@Composable
fun MiniPlayerBar(
    playerState: PlayerUiState,
    onExpand: () -> Unit,
    onToggleLike: ((TrackEntity) -> Unit)? = null,
    onDownloadStreamTrack: ((ResolvedTrack) -> Unit)? = null,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onDismissPlayer: () -> Unit
) {
    val track = playerState.currentTrack
    val preview = playerState.previewTrack
    if (track == null && preview == null) return

    val isStream = playerState.isStreamingCurrent
    val title = track?.title ?: preview?.title.orEmpty()
    val subtitle = when {
        playerState.streamError != null -> playerState.streamError
        playerState.isStreamResolving -> "Chargement du titre complet…"
        track != null -> listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
        else -> preview?.artist.orEmpty()
    }
    val coverPath = track?.coverPath.orEmpty()
    val coverUrl = track?.coverUrl ?: preview?.coverUrl.orEmpty()
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val barShape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .shadow(elevation = 18.dp, shape = barShape)
            .clip(barShape)
            .background(NocturneGlass)
            .border(1.dp, NocturneLine3, barShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = track != null, onClick = onExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtwork(
                    coverPath = coverPath,
                    coverUrl = coverUrl,
                    fallbackName = title,
                    size = 44.dp,
                    cornerRadius = 10.dp
                )
                Spacer(modifier = Modifier.width(10.dp))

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
                        if (track?.explicit == true) {
                            Spacer(Modifier.width(5.dp))
                            ExplicitBadge()
                        }
                        if (isStream) {
                            Spacer(Modifier.width(5.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NocturneAccent.copy(alpha = 0.16f))
                                    .padding(horizontal = 4.5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = if (track?.format == "PODCAST") "PODCAST" else "STREAM",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NocturneAccent
                                )
                            }
                        }
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = if (playerState.streamError != null) Color(0xFFFF7A7A) else NocturneMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (track != null && !isStream && onToggleLike != null) {
                MiniIconBtn(
                    icon = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    tint = if (track.liked) NocturneAccent else NocturneMuted,
                    size = 18.dp,
                    onClick = { onToggleLike(track) }
                )
            }

            if (track != null && playerState.queue.size > 1) {
                MiniIconBtn(
                    icon = Icons.Rounded.SkipPrevious,
                    tint = NocturneText,
                    size = 20.dp,
                    onClick = onPrevious
                )
            }
            if (playerState.isStreamResolving || playerState.isBuffering) {
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = NocturneAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                MiniIconBtn(
                    icon = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    tint = NocturneText,
                    size = 22.dp,
                    onClick = onTogglePlayPause
                )
            }
            if (track != null && playerState.queue.size > 1) {
                MiniIconBtn(
                    icon = Icons.Rounded.SkipNext,
                    tint = NocturneText,
                    size = 20.dp,
                    onClick = onNext
                )
            }
            if (isStream && preview != null && onDownloadStreamTrack != null) {
                MiniIconBtn(
                    icon = Icons.Rounded.Download,
                    tint = NocturneAccent,
                    size = 18.dp,
                    onClick = { onDownloadStreamTrack(preview) }
                )
            } else if (track != null && !isStream) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Dans la bibliothèque",
                    tint = NocturneAccent,
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(16.dp)
                )
            }
            MiniIconBtn(
                icon = Icons.Rounded.Close,
                tint = NocturneMuted,
                size = 17.dp,
                onClick = onDismissPlayer
            )
        }

        // Bottom hairline progress (`inset-x-3 bottom-0 h-0.5`)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(2.dp)
                .background(NocturneLine2)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .background(NocturneAccent)
            )
        }
    }
}

@Composable
private fun MiniIconBtn(
    icon: ImageVector,
    tint: Color,
    size: Dp = 18.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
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
