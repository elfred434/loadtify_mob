package com.elfred434.loadtify.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.ui.UpdateUiState
import com.elfred434.loadtify.ui.components.AnimatedEqualizerBars
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.components.SourceBrandBadge
import com.elfred434.loadtify.ui.components.formatDiskSize
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneDanger
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneRaised
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2
import java.io.File
import java.util.Calendar

private fun currentDowntifyGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Bonjour"
        in 12..17 -> "Bon après-midi"
        in 18..23 -> "Bonsoir"
        else -> "Encore debout ?"
    }
}

@Composable
fun HomeScreen(
    linkInput: String,
    isResolvingLink: Boolean,
    resolvedCollection: ResolvedCollection?,
    linkError: String?,
    trendingTracks: List<ResolvedTrack>,
    isLoadingTrending: Boolean,
    selectedChartGenre: String,
    libraryTracks: List<TrackEntity>,
    recentTracks: List<TrackEntity>,
    currentPlayingTrack: TrackEntity?,
    isPlaying: Boolean,
    downloadTasks: List<DownloadTaskEntity>,
    downloadedKeys: Set<String>,
    previewPlayingId: String?,
    updateState: UpdateUiState,
    onLinkInputChange: (String) -> Unit,
    onSubmitInput: (String) -> Unit,
    onDismissResolved: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAllResolved: (ResolvedCollection) -> Unit,
    onTogglePreview: (ResolvedTrack) -> Unit,
    onPlayLibraryTrack: (TrackEntity, List<TrackEntity>) -> Unit,
    onSelectChartGenre: (String) -> Unit,
    onRefreshTrending: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenQueue: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val greeting = remember { currentDowntifyGreeting() }

    val albumsCount = remember(libraryTracks) {
        libraryTracks.map { it.album.lowercase().trim() }.distinct().size
    }
    val artistsCount = remember(libraryTracks) {
        libraryTracks.map { it.artist.lowercase().trim() }.distinct().size
    }
    val diskBytes = remember(libraryTracks) {
        libraryTracks.sumOf { runCatching { File(it.filePath).length() }.getOrDefault(0L) }
    }

    val activeTask = remember(downloadTasks) {
        downloadTasks.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
            ?: downloadTasks.firstOrNull { it.status == DownloadStatus.QUEUED }
    }

    val resumeTrack = currentPlayingTrack
        ?: remember(libraryTracks) {
            libraryTracks.filter { it.playCount > 0 }.maxByOrNull { it.playCount }
                ?: libraryTracks.firstOrNull()
        }

    val availableRelease = updateState.availableRelease

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneBg),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Optional In-App Update Card
        if (availableRelease != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = NocturneAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mise à jour ${availableRelease.tagName} disponible",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText
                        )
                        Text(
                            text = if (updateState.isDownloading) {
                                "Téléchargement APK… ${updateState.downloadProgress.toInt()}%"
                            } else {
                                "Installation directe sans conflit"
                            },
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                    Button(
                        enabled = !updateState.isDownloading,
                        onClick = onInstallUpdate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneButtonGreen,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Installer", fontSize = 12.5.sp)
                    }
                }
            }
        }

        // 1. Greeting Hero Card (1:1 `phones.png` left phone & `home-dark.png`)
        item {
            val heroShape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .background(NocturneSurface)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                NocturneAccent.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(110f, 70f),
                            radius = 520f
                        )
                    )
                    .border(1.dp, NocturneLine2, heroShape)
                    .padding(18.dp)
            ) {
                Column {
                    Text(
                        text = greeting,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Collez un lien ou recherchez un titre à ajouter à votre bibliothèque.",
                        fontSize = 13.5.sp,
                        color = NocturneMuted,
                        lineHeight = 19.sp
                    )

                    Spacer(Modifier.height(16.dp))

                    // Inner `#0B0C0E` Link/Search Input Box
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NocturneBg)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = NocturneMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (linkInput.isEmpty()) {
                                Text(
                                    text = "https://open.spotify.com/track/… ou recherch…",
                                    fontSize = 13.sp,
                                    color = NocturneFaint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = linkInput,
                                onValueChange = onLinkInputChange,
                                singleLine = true,
                                textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(NocturneAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(
                                    onGo = { onSubmitInput(linkInput) }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (linkInput.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Effacer",
                                tint = NocturneMuted,
                                modifier = Modifier
                                    .size(17.dp)
                                    .clickable { onLinkInputChange("") }
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Coller",
                                tint = NocturneMuted,
                                modifier = Modifier
                                    .size(17.dp)
                                    .clickable {
                                        val clip = clipboard.getText()?.text.orEmpty().trim()
                                        if (clip.isNotBlank()) {
                                            onLinkInputChange(clip)
                                            onSubmitInput(clip)
                                        }
                                    }
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Full-width Downtify Emerald CTA Button (`#198C44`)
                    Button(
                        onClick = { onSubmitInput(linkInput) },
                        enabled = !isResolvingLink,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneButtonGreen,
                            contentColor = Color.White,
                            disabledContainerColor = NocturneButtonGreen.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        if (isResolvingLink) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(17.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Analyse du lien…", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        } else {
                            Text(
                                text = "Rechercher ou télécharger",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    if (linkError != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = linkError,
                            color = NocturneDanger,
                            fontSize = 12.5.sp
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // Source Brand Row (`Spotify · YouTube · Deezer · SoundCloud`)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrandLabelItem("spotify", "Spotify")
                        BrandLabelItem("youtube", "YouTube")
                        BrandLabelItem("deezer", "Deezer")
                        BrandLabelItem("soundcloud", "SoundCloud")
                    }
                }
            }
        }

        // Resolved Link Collection Preview (Track / Album / Playlist)
        if (resolvedCollection != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneAccent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArtwork(
                            coverUrl = resolvedCollection.coverUrl,
                            size = 60.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resolvedCollection.kind.uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = NocturneAccent
                            )
                            Text(
                                text = resolvedCollection.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = NocturneText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${resolvedCollection.subtitle} · ${resolvedCollection.tracks.size} titre(s)",
                                fontSize = 12.5.sp,
                                color = NocturneMuted
                            )
                        }
                        IconButton(onClick = onDismissResolved) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = NocturneMuted)
                        }
                    }

                    Button(
                        onClick = { onDownloadAllResolved(resolvedCollection) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneButtonGreen,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (resolvedCollection.tracks.size == 1) {
                                "Télécharger le titre"
                            } else {
                                "Tout télécharger (${resolvedCollection.tracks.size} titres)"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    resolvedCollection.tracks.take(15).forEach { track ->
                        ResolvedTrackRow(
                            track = track,
                            isDownloaded = downloadedKeys.contains(track.contentKey),
                            isPreviewPlaying = previewPlayingId == track.id,
                            onPreviewToggle = { onTogglePreview(track) },
                            onDownload = { onDownloadSingle(track) }
                        )
                    }
                }
            }
        }

        // Live Active Download Card (`Téléchargements` widget from `home-dark.png`)
        if (activeTask != null) {
            item {
                val frac = (activeTask.progress / 100f).coerceIn(0.04f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine2, RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenQueue)
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Téléchargements",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        Text(
                            text = "File →",
                            fontSize = 12.sp,
                            color = NocturneAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArtwork(coverUrl = activeTask.coverUrl, size = 42.dp, cornerRadius = 8.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTask.title,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${activeTask.artist} · ${activeTask.progress.toInt()}%",
                                fontSize = 12.sp,
                                color = NocturneMuted,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = NocturneAccent,
                        trackColor = NocturneRaised
                    )
                }
            }
        }

        // 2. `Votre bibliothèque` 2x2 Metrics Card (1:1 `phones.png` left phone!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenLibrary)
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Votre bibliothèque",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = NocturneMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    LibraryMetricCell(
                        value = libraryTracks.size.toString(),
                        label = "Titres",
                        modifier = Modifier.weight(1f)
                    )
                    LibraryMetricCell(
                        value = albumsCount.toString(),
                        label = "Albums",
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = NocturneLine2, thickness = 1.dp)
                Spacer(Modifier.height(14.dp))

                Row(modifier = Modifier.fillMaxWidth()) {
                    LibraryMetricCell(
                        value = artistsCount.toString(),
                        label = "Artistes",
                        modifier = Modifier.weight(1f)
                    )
                    LibraryMetricCell(
                        value = formatDiskSize(diskBytes),
                        label = "Sur le disque",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. `Reprendre l'écoute` Card (`home-dark.png`)
        if (resumeTrack != null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine2, RoundedCornerShape(18.dp))
                        .clickable { onPlayLibraryTrack(resumeTrack, libraryTracks) }
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Reprendre l'écoute",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArtwork(
                            coverPath = resumeTrack.coverPath,
                            coverUrl = resumeTrack.coverUrl,
                            size = 52.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = resumeTrack.title,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${resumeTrack.artist} · ${resumeTrack.album}",
                                fontSize = 12.5.sp,
                                color = NocturneMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (currentPlayingTrack?.id == resumeTrack.id && isPlaying) {
                            AnimatedEqualizerBars(isPlaying = true)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(NocturneRaised),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Lire",
                                    tint = NocturneText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. `Ajouts récents` Horizontal Shelf (`home-dark.png`)
        if (recentTracks.isNotEmpty()) {
            item {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ajouts récents",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        TextButton(onClick = onOpenLibrary) {
                            Text("Tout voir →", color = NocturneMuted, fontSize = 12.5.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recentTracks, key = { it.id }) { track ->
                            Column(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clickable { onPlayLibraryTrack(track, recentTracks) }
                            ) {
                                CoverArtwork(
                                    coverPath = track.coverPath,
                                    coverUrl = track.coverUrl,
                                    size = 136.dp,
                                    cornerRadius = 12.dp
                                )
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    text = track.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    fontSize = 12.sp,
                                    color = NocturneMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. `Classements` (`Charts` from `home-dark.png`)
        item {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Classements",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    IconButton(onClick = onRefreshTrending) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Actualiser",
                            tint = NocturneMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                val genres = listOf(
                    "all" to "Populaires",
                    "hiphop" to "Hip-Hop / Rap",
                    "afro" to "Afrobeats",
                    "pop" to "Pop & Hits"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    genres.forEach { (key, label) ->
                        val active = selectedChartGenre == key
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (active) NocturneAccent.copy(alpha = 0.16f)
                                    else NocturneSurface
                                )
                                .border(
                                    1.dp,
                                    if (active) NocturneAccent.copy(alpha = 0.6f) else NocturneLine2,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { onSelectChartGenre(key) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) NocturneAccent else NocturneText2
                            )
                        }
                    }
                }
            }
        }

        if (isLoadingTrending && trendingTracks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent, strokeWidth = 2.5.dp)
                }
            }
        } else {
            items(trendingTracks, key = { "${it.source}_${it.id}" }) { track ->
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = downloadedKeys.contains(track.contentKey),
                    isPreviewPlaying = previewPlayingId == track.id,
                    onPreviewToggle = { onTogglePreview(track) },
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }
    }
}

@Composable
private fun BrandLabelItem(kind: String, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SourceBrandBadge(kind = kind)
        Spacer(Modifier.width(6.dp))
        Text(
            text = name,
            fontSize = 12.sp,
            color = NocturneMuted
        )
    }
}

@Composable
private fun LibraryMetricCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            color = NocturneText,
            letterSpacing = (-0.5).sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = NocturneMuted
        )
    }
}
