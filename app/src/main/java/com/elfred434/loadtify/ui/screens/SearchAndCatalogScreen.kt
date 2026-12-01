package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.CatalogSongRow
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifySurfaceHigh
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary

@Composable
fun SearchScreen(
    vm: MainViewModel,
    onOpenCatalogAlbum: (CatalogAlbum) -> Unit,
    onOpenCatalogArtist: (CatalogArtist) -> Unit,
    onOpenSimilar: (String) -> Unit
) {
    val state by vm.searchState.collectAsState()
    val library by vm.activeTracks.collectAsState()
    val queue by vm.queueTasks.collectAsState()
    val playlists by vm.playlistsWithTracks.collectAsState()

    var songForPlaylistDialog by remember { mutableStateOf<CatalogSong?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Recherche", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = state.query,
                onValueChange = { vm.updateSearchQuery(it) },
                placeholder = {
                    Text(
                        if (state.tab == 3) "Tapez quelques paroles dont vous vous souvenez…"
                        else "Titre, artiste, album (YouTube Music 1200px & Deezer)…"
                    )
                },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { vm.updateSearchQuery("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Effacer")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.performSearch() }),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tabs = listOf("Titres", "Albums", "Artistes", "Paroles (Finder)")
                itemsIndexed(tabs) { idx, label ->
                    FilterChip(
                        selected = state.tab == idx,
                        onClick = { vm.setSearchTab(idx) },
                        label = { Text(label) }
                    )
                }
            }
        }

        when {
            state.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DowntifyAccent)
                }
            }
            state.error.isNotBlank() -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 110.dp)
                ) {
                    when (state.tab) {
                        0 -> {
                            items(state.songs, key = { it.id }) { song ->
                                CatalogSongRow(
                                    song = song,
                                    inLibraryTrack = vm.isSongInLibrary(song, library),
                                    inQueueTask = vm.isSongInQueue(song, queue),
                                    onPlayClick = { vm.playOrStreamSong(song) },
                                    onDownloadClick = { vm.downloadCatalogSong(song) },
                                    onAddToPlaylistClick = { songForPlaylistDialog = song },
                                    onFindSimilarClick = { onOpenSimilar(song.primaryArtist) }
                                )
                            }
                        }
                        1 -> {
                            items(state.albums, key = { it.id }) { alb ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenCatalogAlbum(alb) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArtwork(model = alb.coverUrl, size = 56.dp, cornerRadius = 10.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(alb.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOf(alb.releaseKind.labelFr.dropLast(1), alb.artist, alb.year)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = DowntifyTextSecondary
                                        )
                                    }
                                }
                            }
                        }
                        2 -> {
                            items(state.artists, key = { it.id }) { art ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenCatalogArtist(art) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArtwork(model = art.photoUrl, size = 54.dp, cornerRadius = 27.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text(art.name, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                        3 -> {
                            items(state.lyricsMatches, key = { it.id }) { song ->
                                CatalogSongRow(
                                    song = song,
                                    inLibraryTrack = vm.isSongInLibrary(song, library),
                                    inQueueTask = vm.isSongInQueue(song, queue),
                                    onPlayClick = { vm.playOrStreamSong(song) },
                                    onDownloadClick = { vm.downloadCatalogSong(song) },
                                    onAddToPlaylistClick = { songForPlaylistDialog = song },
                                    onFindSimilarClick = { onOpenSimilar(song.primaryArtist) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    songForPlaylistDialog?.let { targetSong ->
        AddToPlaylistDialog(
            playlists = playlists,
            onCreateNewPlaylist = { vm.createPlaylist(it) },
            onSelectPlaylist = { plId -> vm.downloadCatalogSong(targetSong, targetPlaylistId = plId) },
            onDismiss = { songForPlaylistDialog = null }
        )
    }
}

@Composable
fun CatalogAlbumDetailScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenSimilar: (String) -> Unit
) {
    val album by vm.catalogAlbumDetail.collectAsState()
    val isLoading by vm.isDetailLoading.collectAsState()
    val library by vm.activeTracks.collectAsState()
    val queue by vm.queueTasks.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text(album?.name ?: "Album", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        if (isLoading && album?.tracks.isNullOrEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DowntifyAccent)
            }
            return
        }

        val alb = album ?: return
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CoverArtwork(model = alb.coverUrl, size = 190.dp, cornerRadius = 16.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(alb.name, style = MaterialTheme.typography.headlineMedium, maxLines = 2)
                    Text(
                        listOf(alb.artist, alb.year, "${alb.tracks.size} titres")
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        color = DowntifyTextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val resolved = ResolvedLink(
                                    kind = LinkKind.ALBUM,
                                    provider = alb.provider,
                                    id = alb.id,
                                    title = alb.name,
                                    subtitle = alb.artist,
                                    coverUrl = alb.coverUrl,
                                    sourceUrl = alb.sourceUrl,
                                    releaseYear = alb.year,
                                    releaseKind = alb.releaseKind,
                                    tracks = alb.tracks
                                )
                                vm.downloadResolvedCollection(resolved, createLocalPlaylist = false)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                        ) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Télécharger l'album", fontWeight = FontWeight.Bold)
                        }
                        if (alb.tracks.isNotEmpty()) {
                            OutlinedButton(onClick = { vm.playOrStreamSong(alb.tracks.first()) }) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = DowntifyAccent)
                                Spacer(Modifier.width(4.dp))
                                Text("Écouter")
                            }
                        }
                    }
                }
            }

            itemsIndexed(alb.tracks, key = { idx, s -> "${s.id}_$idx" }) { idx, song ->
                CatalogSongRow(
                    song = song,
                    inLibraryTrack = vm.isSongInLibrary(song, library),
                    inQueueTask = vm.isSongInQueue(song, queue),
                    onPlayClick = { vm.playOrStreamSong(song) },
                    onDownloadClick = { vm.downloadCatalogSong(song) },
                    onFindSimilarClick = { onOpenSimilar(song.primaryArtist) },
                    trackIndexBadge = song.trackNumber.takeIf { it > 0 } ?: (idx + 1)
                )
            }
        }
    }
}

@Composable
fun CatalogArtistDetailScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenAlbum: (CatalogAlbum) -> Unit,
    onOpenArtist: (CatalogArtist) -> Unit
) {
    val artist by vm.catalogArtistDetail.collectAsState()
    val isLoading by vm.isDetailLoading.collectAsState()
    val library by vm.activeTracks.collectAsState()
    val queue by vm.queueTasks.collectAsState()
    var releaseFilter by remember { mutableStateOf<ReleaseKind?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text(artist?.name ?: "Artiste", style = MaterialTheme.typography.titleLarge)
        }

        if (isLoading && artist == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DowntifyAccent)
            }
            return
        }

        val art = artist ?: return
        val filteredReleases = remember(art.releases, releaseFilter) {
            if (releaseFilter == null) art.releases else art.releases.filter { it.releaseKind == releaseFilter }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CoverArtwork(model = art.photoUrl.ifBlank { art.headerUrl }, size = 140.dp, cornerRadius = 70.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(art.name, style = MaterialTheme.typography.headlineMedium)
                    if (art.sourceUrl.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { vm.watchUrl(art.sourceUrl) }) {
                            Icon(Icons.Rounded.Visibility, null, tint = DowntifyAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Surveiller les sorties")
                        }
                    }
                }
            }

            if (art.topSongs.isNotEmpty()) {
                item {
                    Text(
                        "Titres populaires",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(art.topSongs.take(10), key = { it.id }) { song ->
                    CatalogSongRow(
                        song = song,
                        inLibraryTrack = vm.isSongInLibrary(song, library),
                        inQueueTask = vm.isSongInQueue(song, queue),
                        onPlayClick = { vm.playOrStreamSong(song) },
                        onDownloadClick = { vm.downloadCatalogSong(song) }
                    )
                }
            }

            if (art.releases.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("Discographie (${art.releases.size})", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = releaseFilter == null,
                                    onClick = { releaseFilter = null },
                                    label = { Text("Tout") }
                                )
                            }
                            items(listOf(ReleaseKind.ALBUM, ReleaseKind.EP, ReleaseKind.SINGLE)) { kind ->
                                FilterChip(
                                    selected = releaseFilter == kind,
                                    onClick = { releaseFilter = kind },
                                    label = { Text(kind.labelFr) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(filteredReleases, key = { it.id }) { rel ->
                                Column(
                                    modifier = Modifier
                                        .width(136.dp)
                                        .clickable { onOpenAlbum(rel) }
                                ) {
                                    CoverArtwork(model = rel.coverUrl, size = 136.dp, cornerRadius = 12.dp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(rel.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOf(rel.releaseKind.code, rel.year).filter { it.isNotBlank() }.joinToString(" · "),
                                        fontSize = 11.sp,
                                        color = DowntifyTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (art.relatedArtists.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("Artistes similaires", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(art.relatedArtists, key = { it.id }) { relArt ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(96.dp)
                                        .clickable { onOpenArtist(relArt) }
                                ) {
                                    CoverArtwork(model = relArt.photoUrl, size = 80.dp, cornerRadius = 40.dp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(relArt.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
