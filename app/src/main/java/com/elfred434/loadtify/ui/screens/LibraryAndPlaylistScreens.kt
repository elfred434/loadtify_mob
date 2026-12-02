package com.elfred434.loadtify.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.ui.LocalAlbumGroup
import com.elfred434.loadtify.ui.LocalArtistGroup
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.LocalTrackRow
import com.elfred434.loadtify.ui.components.LyricsPickerDialog
import com.elfred434.loadtify.ui.components.MetadataEditorDialog
import com.elfred434.loadtify.ui.components.PlaylistMosaicCover
import com.elfred434.loadtify.ui.components.ReplaceAudioDialog
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyDanger
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary

@Composable
fun LibraryScreen(
    vm: MainViewModel,
    onOpenPlaylist: (Long) -> Unit,
    onOpenSavedLink: (String) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSimilar: (String) -> Unit
) {
    val tracks by vm.activeTracks.collectAsState()
    val liked by vm.likedTracks.collectAsState()
    val albums by vm.localAlbums.collectAsState()
    val artists by vm.localArtists.collectAsState()
    val playlists by vm.playlistsWithTracks.collectAsState()
    val savedLinks by vm.savedLinks.collectAsState()
    val trash by vm.trashTracks.collectAsState()

    var tab by remember { mutableIntStateOf(0) } // 0=Titres, 1=Albums, 2=Artistes, 3=Playlists, 4=Favoris
    var query by remember { mutableStateOf("") }
    var showHiddenPlaylists by remember { mutableStateOf(false) }
    var albumKindFilter by remember { mutableStateOf<ReleaseKind?>(null) }
    var selectedLocalAlbum by remember { mutableStateOf<LocalAlbumGroup?>(null) }
    var selectedLocalArtist by remember { mutableStateOf<LocalArtistGroup?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    var trackForPlaylist by remember { mutableStateOf<TrackEntity?>(null) }
    var trackForLyrics by remember { mutableStateOf<TrackEntity?>(null) }
    var trackForMetadata by remember { mutableStateOf<TrackEntity?>(null) }
    var trackForAudioReplace by remember { mutableStateOf<TrackEntity?>(null) }

    selectedLocalAlbum?.let { alb ->
        LocalGroupDetailView(
            title = alb.name,
            subtitle = listOf(alb.releaseKind.labelFr.dropLast(1), alb.artist, alb.year, "${alb.tracks.size} titres")
                .filter { it.isNotBlank() }.joinToString(" · "),
            artworkModel = alb.artworkModel,
            tracks = alb.tracks,
            vm = vm,
            onBack = { selectedLocalAlbum = null },
            onAddToPlaylist = { trackForPlaylist = it },
            onLyrics = { trackForLyrics = it },
            onEditMeta = { trackForMetadata = it },
            onReplaceAudio = { trackForAudioReplace = it },
            onSimilar = { onOpenSimilar(it.artist) }
        )
        return
    }

    selectedLocalArtist?.let { art ->
        LocalGroupDetailView(
            title = art.name,
            subtitle = "${art.tracks.size} titres hors-ligne · ${art.albumCount} album(s)",
            artworkModel = art.artworkModel,
            tracks = art.tracks,
            vm = vm,
            onBack = { selectedLocalArtist = null },
            onAddToPlaylist = { trackForPlaylist = it },
            onLyrics = { trackForLyrics = it },
            onEditMeta = { trackForMetadata = it },
            onReplaceAudio = { trackForAudioReplace = it },
            onSimilar = { onOpenSimilar(it.artist) }
        )
        return
    }

    val unhiddenPlaylistsCount = playlists.count { !it.playlist.isHidden }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bibliothèque", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                if (trash.isNotEmpty()) {
                    OutlinedButton(onClick = onOpenTrash) {
                        Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(16.dp), tint = DowntifyAccent)
                        Spacer(Modifier.width(4.dp))
                        Text("Corbeille (${trash.size})")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filtrer votre bibliothèque…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tabs = listOf(
                    "Titres (${tracks.size})",
                    "Albums (${albums.size})",
                    "Artistes (${artists.size})",
                    "Playlists (${unhiddenPlaylistsCount + savedLinks.size})",
                    "Favoris (${liked.size})"
                )
                itemsIndexed(tabs) { idx, label ->
                    FilterChip(
                        selected = tab == idx,
                        onClick = { tab = idx },
                        label = { Text(label) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            when (tab) {
                0, 4 -> {
                    val baseList = if (tab == 4) liked else tracks
                    val filtered = baseList.filter {
                        query.isBlank() ||
                            it.title.contains(query, true) ||
                            it.artist.contains(query, true) ||
                            it.album.contains(query, true)
                    }
                    if (filtered.isNotEmpty()) {
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Button(
                                    onClick = { vm.playerController.playLocalTracks(filtered, 0) },
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tout lire", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { vm.playerController.playLocalTracks(filtered.shuffled(), 0) }
                                ) {
                                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp), tint = DowntifyAccent)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Aléatoire")
                                }
                            }
                        }
                    }
                    itemsIndexed(filtered, key = { _, t -> t.id }) { idx, track ->
                        LocalTrackRow(
                            track = track,
                            onPlay = { vm.playerController.playLocalTracks(filtered, idx) },
                            onToggleLike = { vm.toggleTrackLike(track) },
                            onAddToPlaylist = { trackForPlaylist = track },
                            onOpenLyricsPicker = { trackForLyrics = track },
                            onEditMetadata = { trackForMetadata = track },
                            onReplaceAudio = { trackForAudioReplace = track },
                            onFindSimilar = { onOpenSimilar(track.artist) },
                            onMoveToTrash = { vm.moveTrackToTrash(track) },
                            trailingExtraLabel = if (track.hasReplayGain) "RG" else null
                        )
                    }
                }
                1 -> {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = albumKindFilter == null,
                                    onClick = { albumKindFilter = null },
                                    label = { Text("Tous") }
                                )
                            }
                            items(ReleaseKind.entries) { k ->
                                FilterChip(
                                    selected = albumKindFilter == k,
                                    onClick = { albumKindFilter = k },
                                    label = { Text(k.labelFr) }
                                )
                            }
                        }
                    }
                    val visibleAlbums = albums.filter {
                        (albumKindFilter == null || it.releaseKind == albumKindFilter) &&
                            (query.isBlank() || it.name.contains(query, true) || it.artist.contains(query, true))
                    }
                    items(visibleAlbums, key = { it.key }) { alb ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedLocalAlbum = alb }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArtwork(model = alb.artworkModel, size = 58.dp, cornerRadius = 10.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(alb.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(alb.releaseKind.code, alb.artist, alb.year, "${alb.tracks.size} piste(s)")
                                        .filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DowntifyTextSecondary
                                )
                            }
                        }
                    }
                }
                2 -> {
                    val visibleArtists = artists.filter {
                        query.isBlank() || it.name.contains(query, true)
                    }
                    items(visibleArtists, key = { it.name }) { art ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedLocalArtist = art }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArtwork(model = art.artworkModel, size = 54.dp, cornerRadius = 27.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(art.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${art.tracks.size} titre(s) · ${art.albumCount} sortie(s)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DowntifyTextSecondary
                                )
                            }
                        }
                    }
                }
                3 -> {
                    val hiddenCount = playlists.count { it.playlist.isHidden }
                    item {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { showCreatePlaylistDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Nouvelle playlist", fontWeight = FontWeight.Bold)
                            }
                            if (hiddenCount > 0) {
                                FilterChip(
                                    selected = showHiddenPlaylists,
                                    onClick = { showHiddenPlaylists = !showHiddenPlaylists },
                                    leadingIcon = {
                                        Icon(
                                            if (showHiddenPlaylists) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                            null,
                                            Modifier.size(16.dp)
                                        )
                                    },
                                    label = { Text("Masquées ($hiddenCount)") }
                                )
                            }
                        }
                    }

                    val visiblePlaylists = playlists.filter {
                        (showHiddenPlaylists || !it.playlist.isHidden) &&
                            (query.isBlank() || it.playlist.name.contains(query, true))
                    }
                    items(visiblePlaylists, key = { it.playlist.playlistId }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPlaylist(pl.playlist.playlistId) }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlaylistMosaicCover(
                                explicitCoverUrl = pl.playlist.coverUrl,
                                mosaicModels = pl.mosaicCovers,
                                size = 58.dp,
                                cornerRadius = 12.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pl.playlist.isHidden) "${pl.playlist.name} (masquée)" else pl.playlist.name,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                val countText = if (pl.playlist.expectedCount > pl.tracks.size) {
                                    "${pl.tracks.size} / ${pl.playlist.expectedCount} titres disponibles"
                                } else {
                                    "${pl.tracks.size} titres"
                                }
                                Text(countText, style = MaterialTheme.typography.bodyMedium, color = DowntifyTextSecondary)
                            }
                            IconButton(onClick = { vm.deletePlaylist(pl.playlist.playlistId) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Supprimer", tint = DowntifyTextSecondary)
                            }
                        }
                    }

                    // Saved Links for instant streaming (`SavedLinks.vue`, PR #732)
                    val visibleSaved = savedLinks.filter {
                        query.isBlank() || it.title.contains(query, true) || it.subtitle.contains(query, true)
                    }
                    if (visibleSaved.isNotEmpty()) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Rounded.Bookmark, null, tint = DowntifyAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Liens sauvegardés · Streaming (${visibleSaved.size})",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                        items(visibleSaved, key = { "saved_${it.url}" }) { link ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSavedLink(link.url) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlaylistMosaicCover(
                                    explicitCoverUrl = link.coverUrl,
                                    mosaicModels = link.mosaicCovers,
                                    size = 54.dp,
                                    cornerRadius = 10.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(link.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${link.provider.uppercase()} · ${link.trackCount} titres · Sans téléchargement",
                                        fontSize = 12.sp,
                                        color = DowntifyTextSecondary
                                    )
                                }
                                IconButton(onClick = { vm.removeSavedLink(link.url) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Retirer", tint = DowntifyTextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Nouvelle playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Nom de la playlist") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            vm.createPlaylist(name)
                            showCreatePlaylistDialog = false
                        }
                    }
                ) { Text("Créer", color = DowntifyAccent) }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Annuler") }
            }
        )
    }

    trackForPlaylist?.let { t ->
        AddToPlaylistDialog(
            playlists = playlists,
            onCreateNewPlaylist = { vm.createPlaylist(it) },
            onSelectPlaylist = { plId -> vm.addTrackToPlaylist(plId, t.id) },
            onDismiss = { trackForPlaylist = null }
        )
    }

    trackForLyrics?.let { t ->
        LyricsPickerDialog(
            track = t,
            loadCandidates = { title, artist -> vm.searchLyricsForTrack(title, artist) },
            onSelect = { payload -> vm.applyLyricsToTrack(t.id, payload) },
            onDismiss = { trackForLyrics = null }
        )
    }

    trackForMetadata?.let { t ->
        MetadataEditorDialog(
            track = t,
            onSave = { title, artist, album, albumArtist, num, yr ->
                vm.saveTrackMetadata(t, title, artist, album, albumArtist, num, yr)
            },
            onDismiss = { trackForMetadata = null }
        )
    }

    trackForAudioReplace?.let { t ->
        ReplaceAudioDialog(
            trackTitle = t.title,
            onConfirm = { src -> vm.downloadManager.replaceTrackAudio(t, src) },
            onDismiss = { trackForAudioReplace = null }
        )
    }
}

@Composable
private fun LocalGroupDetailView(
    title: String,
    subtitle: String,
    artworkModel: Any?,
    tracks: List<TrackEntity>,
    vm: MainViewModel,
    onBack: () -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onLyrics: (TrackEntity) -> Unit,
    onEditMeta: (TrackEntity) -> Unit,
    onReplaceAudio: (TrackEntity) -> Unit,
    onSimilar: (TrackEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                }
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CoverArtwork(model = artworkModel, size = 180.dp, cornerRadius = 16.dp)
                Spacer(Modifier.height(10.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 2)
                Text(subtitle, color = DowntifyTextSecondary)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { vm.playerController.playLocalTracks(tracks, 0) },
                        colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Écouter", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = { vm.playerController.playLocalTracks(tracks.shuffled(), 0) }) {
                        Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp), tint = DowntifyAccent)
                        Spacer(Modifier.width(4.dp))
                        Text("Aléatoire")
                    }
                }
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { idx, track ->
            LocalTrackRow(
                track = track,
                onPlay = { vm.playerController.playLocalTracks(tracks, idx) },
                onToggleLike = { vm.toggleTrackLike(track) },
                onAddToPlaylist = { onAddToPlaylist(track) },
                onOpenLyricsPicker = { onLyrics(track) },
                onEditMetadata = { onEditMeta(track) },
                onReplaceAudio = { onReplaceAudio(track) },
                onFindSimilar = { onSimilar(track) },
                onMoveToTrash = { vm.moveTrackToTrash(track) },
                trailingExtraLabel = track.trackNumber.takeIf { it > 0 }?.let { "#$it" }
            )
        }
    }
}

@Composable
fun LocalPlaylistDetailScreen(
    playlistId: Long,
    vm: MainViewModel,
    onBack: () -> Unit,
    onSyncSourceUrl: (String) -> Unit
) {
    val playlists by vm.playlistsWithTracks.collectAsState()
    val plWithTracks = playlists.firstOrNull { it.playlist.playlistId == playlistId }
    var showRenameDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text(
                plWithTracks?.playlist?.name ?: "Playlist",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (plWithTracks != null) {
                IconButton(onClick = { showRenameDialog = true }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Renommer")
                }
                IconButton(onClick = { vm.togglePlaylistHidden(plWithTracks.playlist) }) {
                    Icon(
                        if (plWithTracks.playlist.isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = "Masquer / Afficher"
                    )
                }
            }
        }

        if (plWithTracks == null) return
        val pl = plWithTracks.playlist
        val tracks = plWithTracks.tracks

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PlaylistMosaicCover(
                        explicitCoverUrl = pl.coverUrl,
                        mosaicModels = plWithTracks.mosaicCovers,
                        size = 176.dp,
                        cornerRadius = 16.dp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(pl.name, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        buildString {
                            append("${tracks.size} titres")
                            if (pl.m3uPath.isNotBlank()) append(" · M3U synchronisé")
                            if (pl.isHidden) append(" · Masquée")
                        },
                        color = DowntifyTextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (tracks.isNotEmpty()) {
                            Button(
                                onClick = { vm.playerController.playLocalTracks(tracks, 0) },
                                colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Lire", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = { vm.playerController.playLocalTracks(tracks.shuffled(), 0) }) {
                                Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp), tint = DowntifyAccent)
                                Spacer(Modifier.width(4.dp))
                                Text("Aléatoire")
                            }
                        }
                        if (pl.sourceUrl.isNotBlank()) {
                            OutlinedButton(onClick = { onSyncSourceUrl(pl.sourceUrl) }) {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = DowntifyAccent)
                                Spacer(Modifier.width(4.dp))
                                Text("Source")
                            }
                        }
                    }
                }
            }

            itemsIndexed(tracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.playerController.playLocalTracks(tracks, idx) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${idx + 1}", color = DowntifyTextSecondary, modifier = Modifier.width(26.dp))
                    CoverArtwork(model = track.bestArtworkModel, size = 48.dp, cornerRadius = 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DowntifyTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { vm.removeTrackFromPlaylist(pl.playlistId, track.id) }) {
                        Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Retirer", tint = DowntifyTextSecondary)
                    }
                }
            }
        }

        if (showRenameDialog) {
            var draft by remember { mutableStateOf(pl.name) }
            AlertDialog(
                onDismissRequest = { showRenameDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Renommer la playlist") },
                text = {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            vm.renamePlaylist(pl.playlistId, draft)
                            showRenameDialog = false
                        }
                    ) {
                        Text("Enregistrer", color = DowntifyAccent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameDialog = false }) { Text("Annuler") }
                }
            )
        }
    }
}

@Composable
fun TrashScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val trash by vm.trashTracks.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Corbeille (${trash.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (trash.isNotEmpty()) {
                TextButton(onClick = { vm.emptyTrash() }) {
                    Text("Tout vider", color = DowntifyDanger, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (trash.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("La corbeille est vide.", color = DowntifyTextSecondary)
            }
            return
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
            items(trash, key = { it.id }) { track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverArtwork(model = track.bestArtworkModel, size = 48.dp, cornerRadius = 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = DowntifyTextSecondary)
                    }
                    IconButton(onClick = { vm.restoreFromTrash(track) }) {
                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restaurer", tint = DowntifyAccent)
                    }
                    IconButton(onClick = { vm.deletePermanently(track) }) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = "Supprimer définitivement", tint = DowntifyDanger)
                    }
                }
            }
        }
    }
}
