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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.model.ChartBundle
import com.elfred434.loadtify.model.DiscoverBundle
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedArtistCard
import com.elfred434.loadtify.model.ResolvedPlaylistCard
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyChipsRow
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.DowntifyTabItem
import com.elfred434.loadtify.ui.components.DowntifyUnderlineTabs
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText

/**
 * 1:1 port of Downtify's `DiscoverHubView.vue`:
 * - Built-in quick Finder search bar (`Titres`, `Albums`, `Artistes`)
 * - Personalized `Artistes suggérés` (`Parce que vous écoutez …` + `Masquer` artist button)
 * - `Albums recommandés`, `Plus de vos artistes`, `Playlists 100%`
 * - Mood radio track feed (`Pour vous`, `Afrobeats`, `Rap FR`, `Chill & R&B`, `Électro`)
 */
@Composable
fun DiscoverScreen(
    isLoading: Boolean,
    seedArtistLabel: String,
    discoverBundle: DiscoverBundle = DiscoverBundle(),
    discoverTracks: List<ResolvedTrack>,
    finderQuery: String = "",
    isFinderSearching: Boolean = false,
    finderTracks: List<ResolvedTrack> = emptyList(),
    finderAlbums: List<ResolvedAlbumCard> = emptyList(),
    finderArtists: List<ResolvedArtistCard> = emptyList(),
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onRunFinder: (String) -> Unit = {},
    onClearFinder: () -> Unit = {},
    onBlockArtist: (String) -> Unit = {},
    onOpenAlbum: (ResolvedAlbumCard) -> Unit = {},
    onOpenArtist: (ResolvedArtistCard) -> Unit = {},
    onOpenPlaylist: (ResolvedPlaylistCard) -> Unit = {},
    onPlayMixedQueue: ((List<ResolvedTrack>, Int, Boolean) -> Unit)? = null,
    onSelectMood: (String) -> Unit,
    onRefresh: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onAddTrackToPlaylist: ((ResolvedTrack) -> Unit)? = null,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit
) {
    var selectedMood by remember { mutableStateOf("for_you") }
    var localFinderInput by remember(finderQuery) { mutableStateOf(finderQuery) }
    val taskByKey = remember(downloadTasks) {
        buildMap {
            for (t in downloadTasks) {
                put("${t.artist.lowercase().trim()}|${t.title.lowercase().trim()}", t)
                put(ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title), t)
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Découvrir",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = if (seedArtistLabel.isNotBlank()) {
                            "Inspiré par $seedArtistLabel"
                        } else {
                            "Suggestions basées sur votre bibliothèque et ambiances."
                        },
                        fontSize = 13.5.sp,
                        color = NocturneMuted
                    )
                }

                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NocturneSurface2)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                        .clickable(onClick = onRefresh)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = NocturneText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Actualiser", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                }
            }
        }

        // Quick Finder bar (`DiscoverHubView.vue` Finder)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine3, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = NocturneFaint, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (localFinderInput.isEmpty()) {
                        Text(
                            text = "Explorer rapidement un artiste, un album ou un style…",
                            fontSize = 13.sp,
                            color = NocturneFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = localFinderInput,
                        onValueChange = { localFinderInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = NocturneText, fontSize = 13.sp),
                        cursorBrush = SolidColor(NocturneAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { onRunFinder(localFinderInput) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (localFinderInput.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Effacer",
                        tint = NocturneFaint,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable {
                                localFinderInput = ""
                                onClearFinder()
                            }
                    )
                }
            }
        }

        if (finderQuery.isNotBlank()) {
            if (isFinderSearching) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = NocturneAccent)
                    }
                }
            } else {
                if (finderArtists.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Artistes trouvés", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NocturneText)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                finderArtists.forEach { art ->
                                    Box(modifier = Modifier.width(116.dp)) {
                                        DowntifyMediaTile(
                                            title = art.name,
                                            subtitle = "Artiste",
                                            coverUrl = art.pictureUrl,
                                            isRound = true,
                                            onClick = { onOpenArtist(art) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (finderAlbums.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Albums trouvés", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NocturneText)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                finderAlbums.forEach { alb ->
                                    Box(modifier = Modifier.width(142.dp)) {
                                        DowntifyMediaTile(
                                            title = alb.title,
                                            subtitle = alb.artist,
                                            coverUrl = alb.coverUrl,
                                            typeBadge = ReleaseClassifier.releaseTypeBadgeLabel(alb.recordType),
                                            onClick = { onOpenAlbum(alb) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                items(finderTracks, key = { "finder_${it.id}" }) { track ->
                    val key = track.contentKey
                    val canonKey = ReleaseClassifier.canonicalSongMatchKey(track.artist, track.title)
                    ResolvedTrackRow(
                        track = track,
                        isDownloaded = ReleaseClassifier.isTrackInKeySet(track.artist, track.title, downloadedKeys),
                        activeTask = taskByKey[key] ?: taskByKey[canonKey],
                        isPreviewPlaying = playerState.previewTrack?.contentKey == key && playerState.isPlaying,
                        onPreviewToggle = { onPreviewTrack(track) },
                        onFindSimilar = onFindSimilar,
                        onAddExistingToPlaylist = onAddTrackToPlaylist?.let { cb -> { cb(track) } },
                        onDownload = { onDownloadSingle(track) }
                    )
                }
            }
            return@LazyColumn
        }

        // Personalized Shelves when on `for_you`
        if (selectedMood == "for_you" && !isLoading) {
            if (discoverBundle.artists.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Artistes suggérés pour vous",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            discoverBundle.artists.forEach { sug ->
                                Column(
                                    modifier = Modifier
                                        .width(126.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(NocturneSurface)
                                        .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
                                        .clickable {
                                            onOpenArtist(
                                                ResolvedArtistCard(
                                                    id = sug.id,
                                                    name = sug.name,
                                                    pictureUrl = sug.pictureUrl,
                                                    sourceUrl = sug.sourceUrl
                                                )
                                            )
                                        }
                                        .padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        Box(modifier = Modifier.align(Alignment.Center)) {
                                            CoverArtwork(
                                                coverUrl = sug.pictureUrl,
                                                fallbackName = sug.name,
                                                size = 76.dp,
                                                isCircle = true
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(NocturneSurface2)
                                                .clickable { onBlockArtist(sug.name) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.VisibilityOff,
                                                contentDescription = "Masquer cet artiste",
                                                tint = NocturneMuted,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = sug.name,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NocturneText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    val reason = sug.because.firstOrNull()?.let { "Écoute de $it" } ?: "Recommandé"
                                    Text(
                                        text = reason,
                                        fontSize = 11.sp,
                                        color = NocturneMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (discoverBundle.recommendedAlbums.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Albums recommandés",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            discoverBundle.recommendedAlbums.forEach { album ->
                                Box(modifier = Modifier.width(146.dp)) {
                                    DowntifyMediaTile(
                                        title = album.title,
                                        subtitle = listOf(album.artist, album.reasonLabel)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        coverUrl = album.coverUrl,
                                        typeBadge = ReleaseClassifier.releaseTypeBadgeLabel(album.recordType),
                                        onClick = { onOpenAlbum(album) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (discoverBundle.moreByYourArtists.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "À découvrir chez vos artistes",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            discoverBundle.moreByYourArtists.forEach { album ->
                                Box(modifier = Modifier.width(146.dp)) {
                                    DowntifyMediaTile(
                                        title = album.title,
                                        subtitle = listOf(album.artist, album.releaseYear)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        coverUrl = album.coverUrl,
                                        typeBadge = ReleaseClassifier.releaseTypeBadgeLabel(album.recordType),
                                        onClick = { onOpenAlbum(album) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (discoverBundle.playlists.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Sélections & playlists",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            discoverBundle.playlists.forEach { pl ->
                                Box(modifier = Modifier.width(146.dp)) {
                                    DowntifyMediaTile(
                                        title = pl.title,
                                        subtitle = pl.subtitle,
                                        coverUrl = pl.coverUrl,
                                        typeBadge = "Playlist",
                                        onClick = { onOpenPlaylist(pl) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Mix & ambiances",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    if (discoverTracks.isNotEmpty() && onPlayMixedQueue != null) {
                        Row(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneButtonGreen)
                                .clickable { onPlayMixedQueue(discoverTracks, 0, false) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tout lire", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
                DowntifyChipsRow(
                    chips = listOf(
                        "for_you" to "Pour vous",
                        "afrobeats" to "Afrobeats",
                        "french_rap" to "Rap FR",
                        "chill" to "Chill & R&B",
                        "electro" to "Électro"
                    ),
                    selectedKey = selectedMood,
                    onSelect = { key ->
                        selectedMood = key
                        onSelectMood(key)
                    }
                )
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent)
                }
            }
        } else {
            itemsIndexed(discoverTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                val key = track.contentKey
                val canonKey = ReleaseClassifier.canonicalSongMatchKey(track.artist, track.title)
                val isRowPlaying = playerState.isPlaying && (
                    playerState.previewTrack?.contentKey == key ||
                        playerState.currentTrack?.let { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" == key } == true
                    )
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = ReleaseClassifier.isTrackInKeySet(track.artist, track.title, downloadedKeys),
                    activeTask = taskByKey[key] ?: taskByKey[canonKey],
                    isPreviewPlaying = isRowPlaying,
                    onPreviewToggle = {
                        if (onPlayMixedQueue != null && discoverTracks.size > 1) {
                            onPlayMixedQueue(discoverTracks, idx, false)
                        } else {
                            onPreviewTrack(track)
                        }
                    },
                    onFindSimilar = onFindSimilar,
                    onAddExistingToPlaylist = onAddTrackToPlaylist?.let { cb -> { cb(track) } },
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }
    }
}

/**
 * 1:1 port of Downtify's `ChartsView.vue`:
 * 4 live tabs (`Titres`, `Albums`, `Artistes`, `Playlists`) + genre filter chips + full-track mixed queue playback!
 */
@Composable
fun ChartsScreen(
    isLoading: Boolean,
    chartBundle: ChartBundle = ChartBundle(),
    chartTracks: List<ResolvedTrack>,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onSelectCategory: (String) -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAll: (List<ResolvedTrack>) -> Unit,
    onPlayMixedQueue: ((List<ResolvedTrack>, Int, Boolean) -> Unit)? = null,
    onOpenAlbum: (ResolvedAlbumCard) -> Unit = {},
    onOpenArtist: (ResolvedArtistCard) -> Unit = {},
    onOpenPlaylist: (ResolvedPlaylistCard) -> Unit = {},
    onAddTrackToPlaylist: ((ResolvedTrack) -> Unit)? = null,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit
) {
    var category by remember { mutableStateOf("top") }
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Titres, 1=Albums, 2=Artistes, 3=Playlists
    val taskByKey = remember(downloadTasks) {
        buildMap {
            for (t in downloadTasks) {
                put("${t.artist.lowercase().trim()}|${t.title.lowercase().trim()}", t)
                put(ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title), t)
            }
        }
    }
    val effectiveTracks = if (chartTracks.isNotEmpty()) chartTracks else chartBundle.tracks

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Classements",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "Tendances actuelles · Titres, albums, artistes & playlists.",
                        fontSize = 13.5.sp,
                        color = NocturneMuted
                    )
                }
                if (selectedTab == 0 && effectiveTracks.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (onPlayMixedQueue != null) {
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .clickable { onPlayMixedQueue(effectiveTracks, 0, false) }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Lire", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneButtonGreen)
                                .clickable { onDownloadAll(effectiveTracks) }
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tout (${effectiveTracks.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }
        }

        // 4 Tabs (`Titres | Albums | Artistes | Playlists`)
        item {
            DowntifyUnderlineTabs(
                tabs = listOf(
                    DowntifyTabItem("Titres", effectiveTracks.size),
                    DowntifyTabItem("Albums", chartBundle.albums.size),
                    DowntifyTabItem("Artistes", chartBundle.artists.size),
                    DowntifyTabItem("Playlists", chartBundle.playlists.size)
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it }
            )
        }

        if (selectedTab != 3) {
            item {
                DowntifyChipsRow(
                    chips = listOf(
                        "top" to "Mondial",
                        "pop" to "Pop Hits",
                        "rap" to "Hip-Hop & Rap",
                        "afro" to "Afrobeats",
                        "dance" to "Dance & Club"
                    ),
                    selectedKey = category,
                    onSelect = { key ->
                        category = key
                        onSelectCategory(key)
                    }
                )
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent)
                }
            }
            return@LazyColumn
        }

        when (selectedTab) {
            0 -> {
                itemsIndexed(effectiveTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                    val key = track.contentKey
                    val isRowPlaying = playerState.isPlaying && (
                        playerState.previewTrack?.contentKey == key ||
                            playerState.currentTrack?.let { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" == key } == true
                        )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = (idx + 1).toString(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (idx < 3) NocturneAccent else NocturneMuted,
                            modifier = Modifier.width(24.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            val canonKey = ReleaseClassifier.canonicalSongMatchKey(track.artist, track.title)
                            ResolvedTrackRow(
                                track = track,
                                isDownloaded = ReleaseClassifier.isTrackInKeySet(track.artist, track.title, downloadedKeys),
                                activeTask = taskByKey[key] ?: taskByKey[canonKey],
                                isPreviewPlaying = isRowPlaying,
                                onPreviewToggle = {
                                    if (onPlayMixedQueue != null && effectiveTracks.size > 1) {
                                        onPlayMixedQueue(effectiveTracks, idx, false)
                                    } else {
                                        onPreviewTrack(track)
                                    }
                                },
                                onFindSimilar = onFindSimilar,
                                onAddExistingToPlaylist = onAddTrackToPlaylist?.let { cb -> { cb(track) } },
                                onDownload = { onDownloadSingle(track) }
                            )
                        }
                    }
                }
            }

            1 -> {
                items(chartBundle.albums.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        pair.forEach { album ->
                            Box(modifier = Modifier.weight(1f)) {
                                DowntifyMediaTile(
                                    title = album.title,
                                    subtitle = album.artist,
                                    coverUrl = album.coverUrl,
                                    typeBadge = ReleaseClassifier.releaseTypeBadgeLabel(album.recordType),
                                    onClick = { onOpenAlbum(album) }
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            2 -> {
                items(chartBundle.artists.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        pair.forEach { artist ->
                            Box(modifier = Modifier.weight(1f)) {
                                DowntifyMediaTile(
                                    title = artist.name,
                                    subtitle = "Artiste",
                                    coverUrl = artist.pictureUrl,
                                    isRound = true,
                                    onClick = { onOpenArtist(artist) }
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            3 -> {
                items(chartBundle.playlists.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        pair.forEach { pl ->
                            val sub = buildString {
                                append(pl.subtitle)
                                if (pl.trackCount > 0) append(" · ${pl.trackCount} titres")
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                DowntifyMediaTile(
                                    title = pl.title,
                                    subtitle = sub,
                                    coverUrl = pl.coverUrl,
                                    typeBadge = "Playlist",
                                    onClick = { onOpenPlaylist(pl) }
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * 1:1 port of Downtify's `SimilarView.vue`:
 * - Dual `Artiste` + `Titre` inputs (matching `SimilarView.vue`)
 * - `Lecture` / `Aléatoire` mixed-queue playback + `Tout télécharger`
 * - `Charger la suite` endless radio pagination (`RDAMVM` YTM mix + Deezer fallback)
 */
@Composable
fun SimilarScreen(
    isLoading: Boolean,
    isLoadingMore: Boolean = false,
    seedTitle: String,
    seedArtist: String,
    seedCoverUrl: String,
    similarTracks: List<ResolvedTrack>,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onSearchSeed: (String) -> Unit,
    onSearchArtistAndTitle: ((String, String) -> Unit)? = null,
    onLoadMore: (() -> Unit)? = null,
    onPlayMixedQueue: ((List<ResolvedTrack>, Int, Boolean) -> Unit)? = null,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAll: (List<ResolvedTrack>) -> Unit,
    onAddTrackToPlaylist: ((ResolvedTrack) -> Unit)? = null,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit
) {
    var artistInput by remember(seedArtist) { mutableStateOf(seedArtist) }
    var titleInput by remember(seedTitle) { mutableStateOf(seedTitle) }
    val taskByKey = remember(downloadTasks) {
        buildMap {
            for (t in downloadTasks) {
                put("${t.artist.lowercase().trim()}|${t.title.lowercase().trim()}", t)
                put(ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title), t)
            }
        }
    }

    fun triggerSearch() {
        val a = artistInput.trim()
        val t = titleInput.trim()
        if (a.isBlank() && t.isBlank()) return
        if (onSearchArtistAndTitle != null) {
            onSearchArtistAndTitle(a, t)
        } else {
            onSearchSeed("$a $t".trim())
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column {
                Text(
                    text = "Similaires",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Radio intelligente infinie à partir d'un artiste et d'un morceau.",
                    fontSize = 13.5.sp,
                    color = NocturneMuted
                )
            }
        }

        // Dual Artist + Title form (`SimilarView.vue`)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(11.dp))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (artistInput.isEmpty()) {
                            Text("Artiste (ex. Chris Grey)", fontSize = 13.sp, color = NocturneFaint, maxLines = 1)
                        }
                        BasicTextField(
                            value = artistInput,
                            onValueChange = { artistInput = it },
                            singleLine = true,
                            textStyle = TextStyle(color = NocturneText, fontSize = 13.sp),
                            cursorBrush = SolidColor(NocturneAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(11.dp))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (titleInput.isEmpty()) {
                            Text("Titre (ex. HAUNTED)", fontSize = 13.sp, color = NocturneFaint, maxLines = 1)
                        }
                        BasicTextField(
                            value = titleInput,
                            onValueChange = { titleInput = it },
                            singleLine = true,
                            textStyle = TextStyle(color = NocturneText, fontSize = 13.sp),
                            cursorBrush = SolidColor(NocturneAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Button(
                    onClick = { triggerSearch() },
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Générer le mix similaire", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (seedTitle.isNotBlank()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArtwork(
                            coverUrl = seedCoverUrl,
                            fallbackName = seedTitle,
                            size = 48.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "BASÉ SUR",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = NocturneAccent
                            )
                            Text(
                                text = seedTitle,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = NocturneText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = seedArtist,
                                fontSize = 12.5.sp,
                                color = NocturneMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (similarTracks.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (onPlayMixedQueue != null) {
                                Row(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White)
                                        .clickable { onPlayMixedQueue(similarTracks, 0, false) }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Lecture", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                }
                                Row(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(NocturneSurface2)
                                        .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                        .clickable { onPlayMixedQueue(similarTracks, 0, true) }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = NocturneText, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Aléatoire", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneButtonGreen)
                                    .clickable { onDownloadAll(similarTracks) }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tout (${similarTracks.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent)
                }
            }
        } else {
            itemsIndexed(similarTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                val key = track.contentKey
                val canonKey = ReleaseClassifier.canonicalSongMatchKey(track.artist, track.title)
                val isRowPlaying = playerState.isPlaying && (
                    playerState.previewTrack?.contentKey == key ||
                        playerState.currentTrack?.let { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" == key } == true
                    )
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = ReleaseClassifier.isTrackInKeySet(track.artist, track.title, downloadedKeys),
                    activeTask = taskByKey[key] ?: taskByKey[canonKey],
                    isPreviewPlaying = isRowPlaying,
                    onPreviewToggle = {
                        if (onPlayMixedQueue != null && similarTracks.size > 1) {
                            onPlayMixedQueue(similarTracks, idx, false)
                        } else {
                            onPreviewTrack(track)
                        }
                    },
                    onFindSimilar = onFindSimilar,
                    onAddExistingToPlaylist = onAddTrackToPlaylist?.let { cb -> { cb(track) } },
                    onDownload = { onDownloadSingle(track) }
                )
            }

            if (similarTracks.isNotEmpty() && onLoadMore != null) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneSurface2)
                                .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                .clickable(enabled = !isLoadingMore) { onLoadMore() }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isLoadingMore) {
                                CircularProgressIndicator(
                                    color = NocturneAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Chargement…", fontSize = 13.sp, color = NocturneMuted)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = NocturneAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Charger la suite", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                            }
                        }
                    }
                }
            }
        }
    }
}
