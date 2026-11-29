package com.elfred434.loadtify.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.ui.components.AnimatedEqualizerBars
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyTabItem
import com.elfred434.loadtify.ui.components.DowntifyUnderlineTabs
import com.elfred434.loadtify.ui.components.ExplicitBadge
import com.elfred434.loadtify.ui.components.formatDiskSize
import com.elfred434.loadtify.ui.components.formatDurationSec
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneDanger
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import java.io.File

private sealed interface SelectedCollection {
    data class Album(val name: String, val artist: String, val tracks: List<TrackEntity>) : SelectedCollection
    data class Artist(val name: String, val tracks: List<TrackEntity>) : SelectedCollection
    data class Playlist(val data: PlaylistWithTracks) : SelectedCollection
}

private enum class LibrarySort(val label: String) {
    RECENT("Récemment ajoutés"),
    ALPHA("A → Z"),
    PLAYS("Plus écoutés")
}

@Composable
fun LibraryScreen(
    allTracks: List<TrackEntity>,
    likedTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    currentPlayingId: String?,
    isPlaying: Boolean,
    onPlayTrack: (TrackEntity, List<TrackEntity>) -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    onShareTrack: (TrackEntity) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onGoToHomeDownload: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 Albums, 1 Artistes, 2 Playlists, 3 Titres, 4 Favoris
    var filterQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(LibrarySort.RECENT) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var gridView by remember { mutableStateOf(true) }
    var selectedCollection by remember { mutableStateOf<SelectedCollection?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val sortedTracks = remember(allTracks, sortMode) {
        when (sortMode) {
            LibrarySort.RECENT -> allTracks.sortedByDescending { it.addedAt }
            LibrarySort.ALPHA -> allTracks.sortedBy { it.title.lowercase() }
            LibrarySort.PLAYS -> allTracks.sortedByDescending { it.playCount }
        }
    }

    val filteredTracks = remember(sortedTracks, filterQuery) {
        if (filterQuery.isBlank()) sortedTracks
        else sortedTracks.filter {
            it.title.contains(filterQuery, ignoreCase = true) ||
                it.artist.contains(filterQuery, ignoreCase = true) ||
                it.album.contains(filterQuery, ignoreCase = true)
        }
    }

    val albumsGrouped = remember(filteredTracks) {
        filteredTracks.groupBy { it.album.ifBlank { "Singles" } }.entries.toList()
    }
    val artistsGrouped = remember(filteredTracks) {
        filteredTracks.groupBy { it.artist.ifBlank { "Artiste inconnu" } }.entries.toList()
    }
    val filteredPlaylists = remember(playlists, filterQuery) {
        if (filterQuery.isBlank()) playlists
        else playlists.filter { it.playlist.name.contains(filterQuery, ignoreCase = true) }
    }
    val filteredLiked = remember(likedTracks, filterQuery) {
        if (filterQuery.isBlank()) likedTracks
        else likedTracks.filter {
            it.title.contains(filterQuery, ignoreCase = true) ||
                it.artist.contains(filterQuery, ignoreCase = true)
        }
    }

    val totalDiskBytes = remember(allTracks) {
        allTracks.sumOf { runCatching { File(it.filePath).length() }.getOrDefault(0L) }
    }
    val totalAlbumsCount = remember(allTracks) {
        allTracks.map { it.album.lowercase().trim() }.distinct().size
    }
    val totalArtistsCount = remember(allTracks) {
        allTracks.map { it.artist.lowercase().trim() }.distinct().size
    }

    if (selectedCollection != null) {
        BackHandler { selectedCollection = null }
        val col = selectedCollection!!
        val title = when (col) {
            is SelectedCollection.Album -> col.name
            is SelectedCollection.Artist -> col.name
            is SelectedCollection.Playlist -> col.data.playlist.name
        }
        val eyebrow = when (col) {
            is SelectedCollection.Album -> "ALBUM"
            is SelectedCollection.Artist -> "ARTISTE"
            is SelectedCollection.Playlist -> "PLAYLIST"
        }
        val subtitle = when (col) {
            is SelectedCollection.Album -> "${col.artist} · ${col.tracks.size} titres"
            is SelectedCollection.Artist -> "${col.tracks.size} titres dans la bibliothèque"
            is SelectedCollection.Playlist -> "${col.data.tracks.size} titres"
        }
        val tracks = when (col) {
            is SelectedCollection.Album -> col.tracks
            is SelectedCollection.Artist -> col.tracks
            is SelectedCollection.Playlist -> col.data.tracks
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(NocturneBg)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareToolbarButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Retour",
                    onClick = { selectedCollection = null }
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Bibliothèque",
                    fontSize = 14.sp,
                    color = NocturneMuted
                )
            }

            Spacer(Modifier.height(16.dp))

            // Downtify CollectionHero Header
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArtwork(
                    coverPath = tracks.firstOrNull()?.coverPath.orEmpty(),
                    coverUrl = tracks.firstOrNull()?.coverUrl.orEmpty(),
                    size = 104.dp,
                    cornerRadius = 14.dp,
                    isCircle = col is SelectedCollection.Artist
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = eyebrow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                        color = NocturneAccent
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = title,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NocturneText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        fontSize = 12.5.sp,
                        color = NocturneMuted
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (tracks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onPlayTrack(tracks.first(), tracks) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneButtonGreen,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lire", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            val shuffled = tracks.shuffled()
                            onPlayTrack(shuffled.first(), shuffled)
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = null,
                            tint = NocturneText,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Aléatoire", color = NocturneText)
                    }
                    if (col is SelectedCollection.Playlist) {
                        Spacer(Modifier.weight(1f))
                        IconButton(
                            onClick = {
                                onDeletePlaylist(col.data.playlist.playlistId)
                                selectedCollection = null
                            }
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Supprimer",
                                tint = NocturneDanger
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                contentPadding = PaddingValues(bottom = 148.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(tracks, key = { _, t -> t.id }) { idx, track ->
                    LibraryTrackRow(
                        index = idx + 1,
                        track = track,
                        isPlayingCurrent = currentPlayingId == track.id,
                        isPlaying = isPlaying,
                        onPlay = { onPlayTrack(track, tracks) },
                        onToggleLike = { onToggleLike(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onShare = { onShareTrack(track) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }
        }
        return
    }

    // Main Downtify Library View (`phones.png` right phone!)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneBg)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))

        Text(
            text = "Bibliothèque",
            fontSize = 27.sp,
            fontWeight = FontWeight.ExtraBold,
            color = NocturneText,
            letterSpacing = (-0.7).sp
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "${allTracks.size} titres · $totalAlbumsCount albums · $totalArtistsCount artistes · ${formatDiskSize(totalDiskBytes)}",
            fontSize = 13.sp,
            color = NocturneMuted
        )

        Spacer(Modifier.height(12.dp))

        // Square Action Icon Toolbar (`phones.png` right phone: Shuffle, Play, Add Playlist, Download)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SquareToolbarButton(
                icon = Icons.Rounded.Shuffle,
                contentDescription = "Lecture aléatoire",
                onClick = {
                    if (allTracks.isNotEmpty()) {
                        val s = allTracks.shuffled()
                        onPlayTrack(s.first(), s)
                    }
                }
            )
            SquareToolbarButton(
                icon = Icons.Rounded.PlayArrow,
                contentDescription = "Tout lire",
                onClick = {
                    if (allTracks.isNotEmpty()) {
                        onPlayTrack(allTracks.first(), allTracks)
                    }
                }
            )
            SquareToolbarButton(
                icon = Icons.Rounded.Add,
                contentDescription = "Nouvelle playlist",
                onClick = { showCreatePlaylistDialog = true }
            )
            SquareToolbarButton(
                icon = Icons.Rounded.Download,
                contentDescription = "Télécharger un lien",
                onClick = onGoToHomeDownload
            )
        }

        Spacer(Modifier.height(14.dp))

        // Downtify Underline Tabs with Pill Counts (`ALBUMS [12]`, `ARTISTES [12]`, `PLAYLISTS [4]`, `TITRES [41]`, `FAVORIS`)
        DowntifyUnderlineTabs(
            tabs = listOf(
                DowntifyTabItem("Albums", albumsGrouped.size),
                DowntifyTabItem("Artistes", artistsGrouped.size),
                DowntifyTabItem("Playlists", playlists.size),
                DowntifyTabItem("Titres", filteredTracks.size),
                DowntifyTabItem("Favoris", filteredLiked.size)
            ),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
        )

        Spacer(Modifier.height(12.dp))

        // Filter Input + Sort Selector + Grid/List Switch (`phones.png` right phone)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // `Filtrer` input
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = NocturneFaint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (filterQuery.isEmpty()) {
                        Text("Filtrer", fontSize = 12.5.sp, color = NocturneFaint)
                    }
                    BasicTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = NocturneText, fontSize = 12.5.sp),
                        cursorBrush = SolidColor(NocturneAccent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (filterQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = NocturneMuted,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { filterQuery = "" }
                    )
                }
            }

            // Sort Dropdown (`Récemment ajoutés ▾`)
            Box {
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine2, RoundedCornerShape(10.dp))
                        .clickable { sortMenuOpen = true }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = sortMode.label,
                        fontSize = 12.sp,
                        color = NocturneText,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = NocturneMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false }
                ) {
                    LibrarySort.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            onClick = {
                                sortMode = mode
                                sortMenuOpen = false
                            }
                        )
                    }
                }
            }

            // Grid / List segmented toggle (`⊞ | ☰`)
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(10.dp))
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (gridView) NocturneSurface2 else Color.Transparent)
                        .clickable { gridView = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = "Grille",
                        tint = if (gridView) NocturneText else NocturneMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!gridView) NocturneSurface2 else Color.Transparent)
                        .clickable { gridView = false },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ViewList,
                        contentDescription = "Liste",
                        tint = if (!gridView) NocturneText else NocturneMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (allTracks.isEmpty()) {
            EmptyLibraryPlaceholder(onGoToHomeDownload = onGoToHomeDownload)
        } else {
            when (selectedTab) {
                // ALBUMS
                0 -> {
                    if (gridView) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(bottom = 148.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(albumsGrouped, key = { it.key }) { (albumName, tracks) ->
                                val lead = tracks.first()
                                DowntifyAlbumGridCard(
                                    title = albumName,
                                    subtitle = "${lead.artist} · ${tracks.size} titre${if (tracks.size > 1) "s" else ""}",
                                    coverPath = lead.coverPath,
                                    coverUrl = lead.coverUrl,
                                    onClick = {
                                        selectedCollection = SelectedCollection.Album(albumName, lead.artist, tracks)
                                    },
                                    onPlayNow = { onPlayTrack(lead, tracks) }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 148.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(albumsGrouped) { _, (albumName, tracks) ->
                                val lead = tracks.first()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(NocturneSurface)
                                        .border(1.dp, NocturneLine2, RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedCollection = SelectedCollection.Album(albumName, lead.artist, tracks)
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArtwork(coverPath = lead.coverPath, coverUrl = lead.coverUrl, size = 48.dp, cornerRadius = 8.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(albumName, fontWeight = FontWeight.SemiBold, color = NocturneText, maxLines = 1)
                                        Text("${lead.artist} · ${tracks.size} titres", fontSize = 12.sp, color = NocturneMuted)
                                    }
                                    IconButton(onClick = { onPlayTrack(lead, tracks) }) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Lire", tint = NocturneAccent)
                                    }
                                }
                            }
                        }
                    }
                }

                // ARTISTES
                1 -> {
                    if (gridView) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(bottom = 148.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(artistsGrouped, key = { it.key }) { (artistName, tracks) ->
                                val lead = tracks.first()
                                DowntifyAlbumGridCard(
                                    title = artistName,
                                    subtitle = "${tracks.size} titre${if (tracks.size > 1) "s" else ""}",
                                    coverPath = lead.coverPath,
                                    coverUrl = lead.coverUrl,
                                    onClick = {
                                        selectedCollection = SelectedCollection.Artist(artistName, tracks)
                                    },
                                    onPlayNow = { onPlayTrack(lead, tracks) }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 148.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(artistsGrouped) { _, (artistName, tracks) ->
                                val lead = tracks.first()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(NocturneSurface)
                                        .border(1.dp, NocturneLine2, RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedCollection = SelectedCollection.Artist(artistName, tracks)
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArtwork(
                                        coverPath = lead.coverPath,
                                        coverUrl = lead.coverUrl,
                                        size = 48.dp,
                                        isCircle = true
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(artistName, fontWeight = FontWeight.SemiBold, color = NocturneText)
                                        Text("${tracks.size} titres", fontSize = 12.sp, color = NocturneMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                // PLAYLISTS
                2 -> {
                    if (filteredPlaylists.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Aucune playlist créée", color = NocturneMuted)
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { showCreatePlaylistDialog = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NocturneButtonGreen,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Nouvelle playlist")
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(bottom = 148.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(filteredPlaylists, key = { it.playlist.playlistId }) { pl ->
                                val lead = pl.tracks.firstOrNull()
                                DowntifyAlbumGridCard(
                                    title = pl.playlist.name,
                                    subtitle = "${pl.tracks.size} titre${if (pl.tracks.size > 1) "s" else ""}",
                                    coverPath = lead?.coverPath.orEmpty(),
                                    coverUrl = lead?.coverUrl.orEmpty(),
                                    onClick = { selectedCollection = SelectedCollection.Playlist(pl) },
                                    onPlayNow = {
                                        if (pl.tracks.isNotEmpty()) {
                                            onPlayTrack(pl.tracks.first(), pl.tracks)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // TITRES
                3 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 148.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(filteredTracks, key = { _, t -> t.id }) { idx, track ->
                            LibraryTrackRow(
                                index = idx + 1,
                                track = track,
                                isPlayingCurrent = currentPlayingId == track.id,
                                isPlaying = isPlaying,
                                onPlay = { onPlayTrack(track, filteredTracks) },
                                onToggleLike = { onToggleLike(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onShare = { onShareTrack(track) },
                                onDelete = { onDeleteTrack(track) }
                            )
                        }
                    }
                }

                // FAVORIS
                4 -> {
                    if (filteredLiked.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 42.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Aucun titre favori pour le moment.", color = NocturneMuted)
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 148.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(filteredLiked, key = { _, t -> t.id }) { idx, track ->
                                LibraryTrackRow(
                                    index = idx + 1,
                                    track = track,
                                    isPlayingCurrent = currentPlayingId == track.id,
                                    isPlaying = isPlaying,
                                    onPlay = { onPlayTrack(track, filteredLiked) },
                                    onToggleLike = { onToggleLike(track) },
                                    onAddToPlaylist = { onAddToPlaylist(track) },
                                    onShare = { onShareTrack(track) },
                                    onDelete = { onDeleteTrack(track) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = NocturneSurface,
            title = { Text("Nouvelle playlist", color = NocturneText) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Nom de la playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newPlaylistName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    onClick = {
                        onCreatePlaylist(newPlaylistName)
                        newPlaylistName = ""
                        showCreatePlaylistDialog = false
                    }
                ) {
                    Text("Créer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text("Annuler", color = NocturneMuted)
                }
            }
        )
    }
}

@Composable
private fun SquareToolbarButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine2, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = NocturneText,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * 1:1 Downtify Album Grid Card (`phones.png` right phone):
 * Square `12.dp` cover artwork + translucent top-right `•••` button + bold title & muted artist/count.
 */
@Composable
private fun DowntifyAlbumGridCard(
    title: String,
    subtitle: String,
    coverPath: String,
    coverUrl: String,
    onClick: () -> Unit,
    onPlayNow: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val model: Any? = remember(coverPath, coverUrl) {
        when {
            coverPath.isNotBlank() && File(coverPath).exists() -> File(coverPath)
            coverUrl.isNotBlank() -> coverUrl
            else -> null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(NocturneSurface2)
                .border(0.5.dp, NocturneLine3, RoundedCornerShape(12.dp))
        ) {
            if (model != null) {
                AsyncImage(
                    model = model,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CoverArtwork(size = 84.dp, cornerRadius = 12.dp)
                }
            }

            // Top-right translucent `•••` button exactly like `phones.png`
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Options",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Lire maintenant") },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onPlayNow()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Ouvrir") },
                        onClick = {
                            menuOpen = false
                            onClick()
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = NocturneText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            fontSize = 12.sp,
            color = NocturneMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LibraryTrackRow(
    index: Int,
    track: TrackEntity,
    isPlayingCurrent: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isPlayingCurrent) NocturneAccent.copy(alpha = 0.11f)
                else Color.Transparent
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(24.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (isPlayingCurrent) {
                AnimatedEqualizerBars(isPlaying = isPlaying)
            } else {
                Text(
                    text = index.toString(),
                    fontSize = 12.sp,
                    color = NocturneFaint
                )
            }
        }

        CoverArtwork(
            coverPath = track.coverPath,
            coverUrl = track.coverUrl,
            size = 42.dp,
            cornerRadius = 8.dp
        )
        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isPlayingCurrent) NocturneAccent else NocturneText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.explicit) {
                    Spacer(Modifier.width(6.dp))
                    ExplicitBadge()
                }
            }
            Text(
                text = "${track.artist} · ${formatDurationSec(track.durationSec)}",
                fontSize = 12.sp,
                color = NocturneMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onToggleLike, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favori",
                tint = if (track.liked) NocturneAccent else NocturneMuted,
                modifier = Modifier.size(18.dp)
            )
        }

        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Options",
                    tint = NocturneMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Ajouter à une playlist") },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onAddToPlaylist()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Partager le fichier") },
                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onShare()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Supprimer de l'appareil", color = NocturneDanger) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = NocturneDanger
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryPlaceholder(onGoToHomeDownload: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine2, RoundedCornerShape(18.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Votre bibliothèque est vide",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = NocturneText
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Collez un lien Spotify / YouTube ou recherchez un titre pour le télécharger hors-ligne.",
            fontSize = 13.sp,
            color = NocturneMuted
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onGoToHomeDownload,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = NocturneButtonGreen,
                contentColor = Color.White
            )
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Ajouter de la musique")
        }
    }
}
