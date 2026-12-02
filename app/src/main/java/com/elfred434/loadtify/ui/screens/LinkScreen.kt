package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.CatalogSongRow
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.PlaylistMosaicCover
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkScreen(
    vm: MainViewModel,
    onPickCsvFile: () -> Unit,
    onOpenCatalogAlbum: (CatalogAlbum) -> Unit,
    onOpenSimilar: (String) -> Unit
) {
    val state by vm.linkState.collectAsState()
    val library by vm.activeTracks.collectAsState()
    val queue by vm.queueTasks.collectAsState()
    val playlists by vm.playlistsWithTracks.collectAsState()
    val savedLinks by vm.savedLinks.collectAsState()
    val clipboard = LocalClipboardManager.current

    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=New, 2=In Library, 3=In Queue
    var innerQuery by remember { mutableStateOf("") }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var songForPlaylistDialog by remember { mutableStateOf<CatalogSong?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        // Top Input Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Lien, Streaming & Import CSV", style = MaterialTheme.typography.headlineMedium)
                OutlinedTextField(
                    value = state.inputUrl,
                    onValueChange = { vm.setLinkInput(it) },
                    placeholder = { Text("https://open.spotify.com/playlist/…") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val clip = clipboard.getText()?.text?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    vm.resolveUrl(clip)
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Coller", tint = DowntifyAccent)
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { vm.resolveUrl(state.inputUrl) }),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { vm.resolveUrl(state.inputUrl) },
                        colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Résoudre le lien", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onPickCsvFile) {
                        Icon(Icons.Rounded.FileUpload, null, Modifier.size(18.dp), tint = DowntifyAccent)
                        Spacer(Modifier.width(6.dp))
                        Text("Importer CSV")
                    }
                }
            }
        }

        if (state.isLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = DowntifyAccent)
                        Spacer(Modifier.height(10.dp))
                        Text("Extraction des métadonnées & pochettes…", color = DowntifyTextSecondary)
                    }
                }
            }
        } else if (state.error.isNotBlank()) {
            item {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f))
                        .padding(14.dp)
                ) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        val resolved = state.resolved
        if (resolved == null && !state.isLoading && savedLinks.isNotEmpty()) {
            // Saved Links quick-access section (PR #732 `SavedLinks.vue`)
            item {
                Text(
                    "Liens sauvegardés pour streaming (${savedLinks.size})",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            items(savedLinks, key = { it.url }) { saved ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.resolveUrl(saved.url) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlaylistMosaicCover(
                        explicitCoverUrl = saved.coverUrl,
                        mosaicModels = saved.mosaicCovers,
                        size = 54.dp,
                        cornerRadius = 10.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(saved.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(saved.provider.uppercase(), saved.subtitle, "${saved.trackCount} titres")
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DowntifyTextSecondary,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { vm.removeSavedLink(saved.url) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Retirer", tint = DowntifyTextSecondary)
                    }
                }
            }
        }

        if (resolved != null && !state.isLoading) {
            val allSongs = resolved.tracks
            val inLibraryCount = allSongs.count { vm.isSongInLibrary(it, library) != null }
            val inQueueCount = allSongs.count { vm.isSongInQueue(it, queue) != null }
            val newSongs = allSongs.filter {
                vm.isSongInLibrary(it, library) == null && vm.isSongInQueue(it, queue) == null
            }
            val isBookmarked = savedLinks.any { it.url.equals(resolved.sourceUrl, ignoreCase = true) }

            val visibleSongs = allSongs.filter { song ->
                val matchesTab = when (filterTab) {
                    1 -> vm.isSongInLibrary(song, library) == null && vm.isSongInQueue(song, queue) == null
                    2 -> vm.isSongInLibrary(song, library) != null
                    3 -> vm.isSongInQueue(song, queue) != null
                    else -> true
                }
                val matchesSearch = innerQuery.isBlank() ||
                    song.title.contains(innerQuery, ignoreCase = true) ||
                    song.artistLine.contains(innerQuery, ignoreCase = true) ||
                    song.albumName.contains(innerQuery, ignoreCase = true)
                matchesTab && matchesSearch
            }

            // Downtify LinkView Hero Card
            item {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlaylistMosaicCover(
                            explicitCoverUrl = resolved.coverUrl,
                            mosaicModels = resolved.mosaicCovers,
                            size = 96.dp,
                            cornerRadius = 14.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = DowntifyAccent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "${resolved.kind.labelFr.uppercase()} · ${resolved.provider.uppercase()}",
                                    color = DowntifyAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = resolved.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildList {
                                if (resolved.subtitle.isNotBlank()) add(resolved.subtitle)
                                if (resolved.releaseYear.isNotBlank()) add(resolved.releaseYear)
                                add("${allSongs.size} titres")
                            }
                            Text(
                                text = meta.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = DowntifyTextSecondary
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when {
                            selectionMode -> {
                                Button(
                                    onClick = {
                                        val chosen = allSongs.filter { it.id in selectedIds }
                                        vm.downloadResolvedCollection(
                                            resolved = resolved,
                                            selectedSongs = chosen,
                                            createLocalPlaylist = resolved.kind == LinkKind.PLAYLIST
                                        )
                                        selectionMode = false
                                        selectedIds.clear()
                                    },
                                    enabled = selectedIds.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Télécharger la sélection (${selectedIds.size})", fontWeight = FontWeight.Bold)
                                }
                            }
                            newSongs.isEmpty() && allSongs.isNotEmpty() -> {
                                Button(
                                    onClick = {
                                        vm.downloadResolvedCollection(
                                            resolved = resolved,
                                            createLocalPlaylist = resolved.kind == LinkKind.PLAYLIST,
                                            forceRedownload = false
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Icon(Icons.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tout en bibliothèque (Lier)", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        vm.downloadResolvedCollection(resolved = resolved, forceRedownload = true)
                                    }
                                ) {
                                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Retélécharger")
                                }
                            }
                            newSongs.size < allSongs.size -> {
                                Button(
                                    onClick = {
                                        vm.downloadResolvedCollection(
                                            resolved = resolved,
                                            selectedSongs = allSongs,
                                            createLocalPlaylist = resolved.kind == LinkKind.PLAYLIST
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Télécharger les nouveaux (${newSongs.size})", fontWeight = FontWeight.Bold)
                                }
                            }
                            else -> {
                                Button(
                                    onClick = {
                                        vm.downloadResolvedCollection(
                                            resolved = resolved,
                                            selectedSongs = allSongs,
                                            createLocalPlaylist = resolved.kind == LinkKind.PLAYLIST
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tout télécharger (${allSongs.size})", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Stream entire playlist/album without downloading (PR #732)
                        if (allSongs.isNotEmpty()) {
                            OutlinedButton(onClick = { vm.streamResolvedCollection(resolved, 0) }) {
                                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp), tint = DowntifyAccent)
                                Spacer(Modifier.width(4.dp))
                                Text("Écouter en streaming")
                            }
                        }

                        // Bookmark / Saved Link button (`downtify/saved_links.py`, PR #732)
                        if ((resolved.kind == LinkKind.PLAYLIST || resolved.kind == LinkKind.ALBUM) &&
                            resolved.sourceUrl.startsWith("http")
                        ) {
                            OutlinedButton(onClick = { vm.toggleSavedLink(resolved) }) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = DowntifyAccent
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isBookmarked) "Sauvegardé ✓" else "Sauvegarder le lien")
                            }
                        }

                        if (resolved.kind == LinkKind.PLAYLIST && allSongs.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    vm.downloadResolvedCollection(
                                        resolved = resolved,
                                        selectedSongs = allSongs,
                                        createLocalPlaylist = true,
                                        compileAsAlbum = true
                                    )
                                }
                            ) {
                                Icon(Icons.Rounded.Album, null, Modifier.size(16.dp), tint = DowntifyAccent)
                                Spacer(Modifier.width(6.dp))
                                Text("Comme un album")
                            }
                        }

                        if ((resolved.kind == LinkKind.PLAYLIST || resolved.kind == LinkKind.ARTIST) && resolved.sourceUrl.isNotBlank()) {
                            OutlinedButton(onClick = { vm.watchUrl(resolved.sourceUrl) }) {
                                Icon(Icons.Rounded.Visibility, null, Modifier.size(16.dp), tint = DowntifyAccent)
                                Spacer(Modifier.width(6.dp))
                                Text("Surveiller")
                            }
                        }

                        if (allSongs.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    selectionMode = !selectionMode
                                    if (!selectionMode) selectedIds.clear()
                                }
                            ) {
                                Icon(Icons.Rounded.CheckBox, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (selectionMode) "Annuler" else "Sélectionner")
                            }
                        }
                    }
                }
            }

            if (resolved.albums.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Discographie (${resolved.albums.size})", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(resolved.albums, key = { it.id }) { alb ->
                                Column(
                                    modifier = Modifier
                                        .width(132.dp)
                                        .clickable { onOpenCatalogAlbum(alb) }
                                ) {
                                    CoverArtwork(model = alb.coverUrl, size = 132.dp, cornerRadius = 12.dp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(alb.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOf(alb.releaseKind.code, alb.year).filter { it.isNotBlank() }.joinToString(" · "),
                                        fontSize = 11.sp,
                                        color = DowntifyTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (allSongs.size > 1) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = filterTab == 0,
                                    onClick = { filterTab = 0 },
                                    label = { Text("Tout (${allSongs.size})") }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filterTab == 1,
                                    onClick = { filterTab = 1 },
                                    label = { Text("Nouveaux (${newSongs.size})") }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filterTab == 2,
                                    onClick = { filterTab = 2 },
                                    label = { Text("En bibliothèque ($inLibraryCount)") }
                                )
                            }
                            if (inQueueCount > 0) {
                                item {
                                    FilterChip(
                                        selected = filterTab == 3,
                                        onClick = { filterTab = 3 },
                                        label = { Text("En file ($inQueueCount)") }
                                    )
                                }
                            }
                        }
                        if (allSongs.size >= 8) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = innerQuery,
                                onValueChange = { innerQuery = it },
                                placeholder = { Text("Filtrer dans « ${resolved.title} »…") },
                                singleLine = true,
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            itemsIndexed(visibleSongs, key = { idx, s -> "${s.id}_$idx" }) { idx, song ->
                val isChecked = song.id in selectedIds
                CatalogSongRow(
                    song = song,
                    inLibraryTrack = vm.isSongInLibrary(song, library),
                    inQueueTask = vm.isSongInQueue(song, queue),
                    onPlayClick = { vm.playOrStreamSong(song) },
                    onDownloadClick = { vm.downloadCatalogSong(song) },
                    onAddToPlaylistClick = { songForPlaylistDialog = song },
                    onFindSimilarClick = { onOpenSimilar(song.primaryArtist) },
                    selectionMode = selectionMode,
                    isSelected = isChecked,
                    onToggleSelect = {
                        if (isChecked) selectedIds.remove(song.id) else selectedIds.add(song.id)
                    },
                    trackIndexBadge = idx + 1
                )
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
