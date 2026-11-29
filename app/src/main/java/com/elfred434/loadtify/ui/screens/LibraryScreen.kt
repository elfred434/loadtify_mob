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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.ExplicitBadge
import com.elfred434.loadtify.ui.components.FormatPill
import com.elfred434.loadtify.ui.components.formatDurationSec
import com.elfred434.loadtify.ui.theme.DangerRed
import com.elfred434.loadtify.ui.theme.EmeraldPrimary
import com.elfred434.loadtify.ui.theme.SurfaceElevated
import com.elfred434.loadtify.ui.theme.TextSecondary

@Composable
fun LibraryScreen(
    allTracks: List<TrackEntity>,
    likedTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    currentPlayingId: String?,
    onPlayQueue: (List<TrackEntity>, Int) -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    onRequestAddToPlaylist: (TrackEntity) -> Unit,
    onShareTrack: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (Long) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var filterQuery by remember { mutableStateOf("") }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val tabs = listOf("Titres", "Favoris", "Albums", "Playlists")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bibliothèque", style = MaterialTheme.typography.headlineMedium)
            if (selectedTab == 3) {
                OutlinedButton(onClick = { showCreatePlaylistDialog = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Playlist")
                }
            } else if (allTracks.isNotEmpty()) {
                Button(onClick = { onPlayQueue(allTracks, 0) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tout lire")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    label = { Text(label) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = filterQuery,
            onValueChange = { filterQuery = it },
            placeholder = { Text("Filtrer votre bibliothèque…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))

        when (selectedTab) {
            0, 1 -> {
                val baseList = if (selectedTab == 0) allTracks else likedTracks
                val filtered = remember(baseList, filterQuery) {
                    if (filterQuery.isBlank()) baseList
                    else baseList.filter {
                        it.title.contains(filterQuery, ignoreCase = true) ||
                            it.artist.contains(filterQuery, ignoreCase = true) ||
                            it.album.contains(filterQuery, ignoreCase = true)
                    }
                }

                if (filtered.isEmpty()) {
                    EmptyLibraryCard(
                        text = if (selectedTab == 1) {
                            "Aucun titre en favori pour le moment."
                        } else {
                            "Votre bibliothèque hors-ligne est vide. Téléchargez un titre depuis l'Accueil ou la Recherche !"
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(filtered, key = { _, t -> t.id }) { idx, track ->
                            LibraryTrackRow(
                                track = track,
                                isPlaying = track.id == currentPlayingId,
                                onClick = { onPlayQueue(filtered, idx) },
                                onToggleLike = { onToggleLike(track) },
                                onAddToPlaylist = { onRequestAddToPlaylist(track) },
                                onShare = { onShareTrack(track) },
                                onDelete = { onDeleteTrack(track) }
                            )
                        }
                    }
                }
            }

            2 -> {
                val albumGroups = remember(allTracks, filterQuery) {
                    allTracks
                        .filter {
                            filterQuery.isBlank() ||
                                it.album.contains(filterQuery, ignoreCase = true) ||
                                it.albumArtist.contains(filterQuery, ignoreCase = true)
                        }
                        .groupBy { "${it.albumArtist.lowercase()}|${it.album.lowercase()}" }
                        .values
                        .toList()
                }
                if (albumGroups.isEmpty()) {
                    EmptyLibraryCard("Aucun album trouvé.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(albumGroups) { _, tracks ->
                            val first = tracks.first()
                            Surface(
                                color = SurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayQueue(tracks, 0) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArtwork(
                                        coverPath = first.coverPath,
                                        coverUrl = first.coverUrl,
                                        size = 56.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = first.album,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${first.albumArtist} • ${tracks.size} titre(s)",
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = EmeraldPrimary)
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                if (playlists.isEmpty()) {
                    EmptyLibraryCard("Créez votre première playlist hors-ligne avec le bouton « + Playlist ».")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(playlists, key = { _, p -> p.playlist.playlistId }) { _, pwt ->
                            val lead = pwt.tracks.firstOrNull()
                            Surface(
                                color = SurfaceElevated,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = pwt.tracks.isNotEmpty()) {
                                        onPlayQueue(pwt.tracks, 0)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CoverArtwork(
                                        coverPath = lead?.coverPath.orEmpty(),
                                        coverUrl = lead?.coverUrl.orEmpty(),
                                        size = 54.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pwt.playlist.name,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "${pwt.tracks.size} titre(s)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary
                                        )
                                    }
                                    IconButton(onClick = { onDeletePlaylist(pwt.playlist.playlistId) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Supprimer", tint = TextSecondary)
                                    }
                                }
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
            title = { Text("Nouvelle playlist") },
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
                    Text("Annuler")
                }
            }
        )
    }
}

@Composable
private fun EmptyLibraryCard(text: String) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            color = TextSecondary,
            modifier = Modifier.padding(20.dp)
        )
    }
}

@Composable
private fun LibraryTrackRow(
    track: TrackEntity,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArtwork(coverPath = track.coverPath, coverUrl = track.coverUrl, size = 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (track.explicit) {
                        ExplicitBadge()
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isPlaying) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = buildString {
                            append(track.artist)
                            if (track.durationSec > 0) {
                                append(" • ${formatDurationSec(track.durationSec)}")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    FormatPill(track.format)
                }
            }

            IconButton(onClick = onToggleLike) {
                Icon(
                    imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favori",
                    tint = if (track.liked) EmeraldPrimary else TextSecondary
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options", tint = TextSecondary)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Ajouter à une playlist") },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Partager le fichier audio") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Supprimer", color = DangerRed) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = DangerRed) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}
