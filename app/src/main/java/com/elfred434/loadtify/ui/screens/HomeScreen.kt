package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.components.SourceBrandBadge
import com.elfred434.loadtify.ui.components.formatDiskSize
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import java.io.File
import java.util.Calendar

/**
 * 1:1 port of Downtify's `HomeView.vue`:
 * - Hero input card (`Bonjour` / `Bon après-midi` / `Bonsoir` / `Encore debout ?`) switching
 *   between `Rechercher` (opens Search) and `Récupérer` (opens dedicated `LinkScreen`!)
 * - Live `Téléchargement en cours` card when downloads are active, else `Votre bibliothèque` stats
 * - `Reprendre l'écoute` shelf + `Ajouts récents` 2-col `DowntifyMediaTile` grid + `Vos playlists`
 * - 3 Onboarding step cards when library is empty + `Titres populaires`
 */
@Composable
fun HomeScreen(
    libraryTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    downloadTasks: List<DownloadTaskEntity>,
    chartTracks: List<ResolvedTrack>,
    downloadedKeys: Set<String>,
    playerState: PlayerUiState,
    onSubmitQueryOrLink: (String) -> Unit,
    onOpenLyricsSearch: (String) -> Unit = {},
    onPlayLibraryTrack: (List<TrackEntity>, Int) -> Unit,
    onDownloadTrack: (ResolvedTrack) -> Unit,
    onAddTrackToPlaylist: ((ResolvedTrack) -> Unit)? = null,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit,
    onNavigateLibrary: () -> Unit,
    onNavigateQueue: () -> Unit,
    onNavigateCharts: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var heroInput by remember { mutableStateOf("") }
    val isLink = remember(heroInput) { LinkResolver.looksLikeSupportedLink(heroInput) }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 5 -> "Encore debout ?"
            hour < 12 -> "Bonjour"
            hour < 18 -> "Bon après-midi"
            else -> "Bonsoir"
        }
    }

    val activeTasks = remember(downloadTasks) {
        downloadTasks.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }
    }
    val taskByKey = remember(downloadTasks) {
        downloadTasks.associateBy { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" }
    }

    val albumsCount = remember(libraryTracks) {
        ReleaseClassifier.groupLibraryAlbums(libraryTracks).size
    }
    val artistsCount = remember(libraryTracks) {
        libraryTracks.map { it.artist.lowercase().trim() }.distinct().size
    }
    val totalDiskBytes = remember(libraryTracks) {
        libraryTracks.sumOf { runCatching { File(it.filePath).length() }.getOrDefault(0L) }
    }
    val recentPlayed = remember(libraryTracks) {
        libraryTracks.filter { it.playCount > 0 }
            .sortedByDescending { it.playCount }
            .take(8)
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. Exact Downtify Hero Card (`HomeView.vue` lines 5-90)
        item {
            val cardShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(NocturneSurface)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                NocturneAccent.copy(alpha = 0.13f),
                                Color.Transparent
                            ),
                            radius = 650f
                        )
                    )
                    .border(1.dp, NocturneLine3, cardShape)
                    .padding(20.dp)
            ) {
                Column {
                    Text(
                        text = greeting,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NocturneText,
                        letterSpacing = (-0.6).sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Collez un lien pour le télécharger, ou cherchez quelque chose de nouveau.",
                        fontSize = 14.5.sp,
                        color = NocturneMuted,
                        lineHeight = 20.sp
                    )

                    Spacer(Modifier.height(18.dp))

                    // Hero Input (`#0B0C0E`)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NocturneBg)
                            .border(
                                width = 1.dp,
                                color = if (isLink) NocturneAccent.copy(alpha = 0.65f) else NocturneLine3,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isLink) Icons.Rounded.Link else Icons.Rounded.Search,
                            contentDescription = null,
                            tint = if (isLink) NocturneAccent else NocturneFaint,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (heroInput.isEmpty()) {
                                Text(
                                    text = "Lien Spotify, YouTube Music, ou le nom d’un titre…",
                                    fontSize = 14.5.sp,
                                    color = NocturneFaint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = heroInput,
                                onValueChange = { heroInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = NocturneText, fontSize = 14.5.sp),
                                cursorBrush = SolidColor(NocturneAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (heroInput.isNotBlank()) {
                                            val q = heroInput.trim()
                                            heroInput = ""
                                            onSubmitQueryOrLink(q)
                                        }
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (heroInput.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { heroInput = "" },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Effacer",
                                    tint = NocturneFaint,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                        if (pasted.isNotEmpty()) {
                                            heroInput = pasted
                                            if (LinkResolver.looksLikeSupportedLink(pasted)) {
                                                heroInput = ""
                                                onSubmitQueryOrLink(pasted)
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = "Coller",
                                    tint = NocturneMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Full-width Emerald Action Button (`Rechercher` vs `Récupérer`)
                    Button(
                        onClick = {
                            if (heroInput.isNotBlank()) {
                                val q = heroInput.trim()
                                heroInput = ""
                                onSubmitQueryOrLink(q)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneButtonGreen,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(
                            imageVector = if (isLink) Icons.Rounded.ArrowOutward else Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isLink) "Récupérer" else "Rechercher",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Quick 1-tap Lyrics Search button right from Home!
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NocturneSurface2)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(12.dp))
                            .clickable {
                                val phrase = heroInput.trim().takeUnless { isLink }.orEmpty()
                                if (phrase.isNotEmpty()) heroInput = ""
                                onOpenLyricsSearch(phrase)
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = NocturneAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "Rechercher un titre par ses paroles",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    // Source Brand Hints (`Spotify`, `YouTube Music`, `Deezer`, `Genius`)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrandHint("spotify", "Spotify")
                        BrandHint("youtube", "YouTube")
                        BrandHint("deezer", "Deezer")
                        BrandHint("genius", "Genius")
                    }
                }
            }
        }

        // 2. Second Card (`HomeView.vue` lines 93-152):
        // Live `Téléchargement en cours` when downloads are active, else `Votre bibliothèque` stats!
        item {
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine3, shape)
                    .padding(20.dp)
            ) {
                if (activeTasks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Téléchargement en cours",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText
                        )
                        Text(
                            text = "Ouvrir la file",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = NocturneAccent,
                            modifier = Modifier.clickable(onClick = onNavigateQueue)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    activeTasks.take(3).forEachIndexed { idx, task ->
                        if (idx > 0) Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoverArtwork(
                                coverUrl = task.coverUrl,
                                fallbackName = task.album.ifBlank { task.title },
                                size = 38.dp,
                                cornerRadius = 7.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = task.artist,
                                    fontSize = 11.5.sp,
                                    color = NocturneMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(5.dp))
                                if (task.status == DownloadStatus.DOWNLOADING && task.progress > 0f) {
                                    LinearProgressIndicator(
                                        progress = { (task.progress / 100f).coerceIn(0f, 1f) },
                                        color = NocturneAccent,
                                        trackColor = NocturneLine,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = NocturneAccent,
                                        trackColor = NocturneLine,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (task.status == DownloadStatus.DOWNLOADING) "${task.progress.toInt()}%" else "File",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneAccent
                            )
                        }
                    }

                    if (activeTasks.size > 3) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "${activeTasks.size - 3} autres en attente",
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Votre bibliothèque",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText
                        )
                        Text(
                            text = "Ouvrir la bibliothèque",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = NocturneAccent,
                            modifier = Modifier.clickable(onClick = onNavigateLibrary)
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatCell(
                            value = libraryTracks.size.toString(),
                            label = "Titres",
                            modifier = Modifier.weight(1f)
                        )
                        StatCell(
                            value = albumsCount.toString(),
                            label = "Albums",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatCell(
                            value = artistsCount.toString(),
                            label = "Artistes",
                            modifier = Modifier.weight(1f)
                        )
                        StatCell(
                            value = formatDiskSize(totalDiskBytes),
                            label = "Sur le disque",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 3. `Reprendre l'écoute` (`HomeView.vue` line 155)
        if (recentPlayed.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Reprendre l’écoute",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(recentPlayed, key = { it.id }) { track ->
                            val idxInAll = libraryTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                            Row(
                                modifier = Modifier
                                    .width(220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NocturneSurface)
                                    .border(1.dp, NocturneLine3, RoundedCornerShape(12.dp))
                                    .clickable { onPlayLibraryTrack(libraryTracks, idxInAll) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CoverArtwork(
                                    coverPath = track.coverPath,
                                    coverUrl = track.coverUrl,
                                    fallbackName = track.album.ifBlank { track.title },
                                    size = 46.dp,
                                    cornerRadius = 8.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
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
                                        fontSize = 11.5.sp,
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
        }

        // 4. `Ajouts récents` (`HomeView.vue` line 183 — 2-col `DowntifyMediaTile` grid!)
        if (libraryTracks.isNotEmpty()) {
            item {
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
                    Text(
                        text = "Voir tout",
                        fontSize = 13.sp,
                        color = NocturneAccent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onNavigateLibrary)
                    )
                }
            }

            items(libraryTracks.take(6).chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { track ->
                        val idxInAll = libraryTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = track.title,
                                subtitle = track.artist,
                                coverPath = track.coverPath,
                                coverUrl = track.coverUrl,
                                isPlaying = playerState.currentTrack?.id == track.id && playerState.isPlaying,
                                onClick = { onPlayLibraryTrack(libraryTracks, idxInAll) },
                                onPlayClick = { onPlayLibraryTrack(libraryTracks, idxInAll) }
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            // 3 Onboarding Step Cards when library is empty (`HomeView.vue` lines 253-283)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OnboardingStepCard(
                        num = "1",
                        icon = Icons.Rounded.Search,
                        title = "Trouvez de la musique",
                        body = "Collez un lien Spotify ou YouTube Music, ou cherchez n’importe quel titre, album ou artiste."
                    )
                    OnboardingStepCard(
                        num = "2",
                        icon = Icons.Rounded.Download,
                        title = "Téléchargez-la",
                        body = "Chaque titre est enregistré avec sa vraie pochette d'album, ses tags et ses paroles synchronisées."
                    )
                    OnboardingStepCard(
                        num = "3",
                        icon = Icons.Rounded.MusicNote,
                        title = "Écoutez partout",
                        body = "Profitez de votre musique hors ligne avec le mode karaoké et le lecteur complet."
                    )
                }
            }
        }

        // 5. `Vos playlists` with 2x2 Mosaic (`HomeView.vue` line 218)
        if (playlists.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Vos playlists",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    Text(
                        text = "Ouvrir la bibliothèque",
                        fontSize = 13.sp,
                        color = NocturneAccent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onNavigateLibrary)
                    )
                }
            }

            items(playlists.take(4).chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { pl ->
                        val mosaic = pl.tracks.map { it.coverPath.ifBlank { it.coverUrl } }.filter { it.isNotBlank() }
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = pl.playlist.name,
                                subtitle = "${pl.tracks.size} titre${if (pl.tracks.size > 1) "s" else ""}",
                                coverPath = if (mosaic.size < 2) pl.tracks.firstOrNull()?.coverPath.orEmpty() else "",
                                coverUrl = if (mosaic.size < 2) {
                                    pl.playlist.coverUrl.ifBlank { pl.tracks.firstOrNull()?.coverUrl.orEmpty() }
                                } else "",
                                mosaicCovers = mosaic,
                                onClick = onNavigateLibrary,
                                onPlayClick = if (pl.tracks.isNotEmpty()) {
                                    { onPlayLibraryTrack(pl.tracks, 0) }
                                } else null
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // 6. `Titres populaires` (`Charts`)
        if (chartTracks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Titres populaires",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    Text(
                        text = "Classements",
                        fontSize = 13.sp,
                        color = NocturneAccent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onNavigateCharts)
                    )
                }
            }

            items(chartTracks.take(10), key = { "${it.id}_${it.title}" }) { track ->
                val key = "${track.artist.lowercase().trim()}|${track.title.lowercase().trim()}"
                val canonKey = ReleaseClassifier.canonicalSongMatchKey(track.artist, track.title)
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = ReleaseClassifier.isTrackInKeySet(track.artist, track.title, downloadedKeys),
                    activeTask = taskByKey[key] ?: taskByKey[canonKey],
                    isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                    onPreviewToggle = { onPreviewTrack(track) },
                    onFindSimilar = onFindSimilar,
                    onAddExistingToPlaylist = onAddTrackToPlaylist?.let { cb -> { cb(track) } },
                    onDownload = { onDownloadTrack(track) }
                )
            }
        }
    }
}

@Composable
private fun OnboardingStepCard(
    num: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(NocturneAccent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = NocturneAccent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "ÉTAPE $num",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = NocturneAccent
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = NocturneText
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = body,
                fontSize = 12.5.sp,
                color = NocturneMuted,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun BrandHint(kind: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SourceBrandBadge(kind = kind)
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = NocturneMuted,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = NocturneText,
            letterSpacing = (-0.5).sp
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = NocturneMuted
        )
    }
}
