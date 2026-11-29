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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import com.elfred434.loadtify.data.local.PlaylistEntity
import com.elfred434.loadtify.ui.components.DowntifyChipsRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.AnimatedEqualizerBars
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyCollectionHero
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.DowntifyTabItem
import com.elfred434.loadtify.ui.components.DowntifyUnderlineTabs
import com.elfred434.loadtify.ui.components.ExplicitBadge
import com.elfred434.loadtify.ui.components.FormatPill
import com.elfred434.loadtify.ui.components.formatDiskSize
import com.elfred434.loadtify.ui.components.formatDurationSec
import com.elfred434.loadtify.ui.components.formatTotalLengthLabel
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneDanger
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import java.io.File

private sealed interface LibraryDetail {
    data class Album(val name: String, val artist: String, val tracks: List<TrackEntity>) : LibraryDetail
    data class Artist(val name: String, val tracks: List<TrackEntity>) : LibraryDetail
    data class Playlist(val playlistId: Long) : LibraryDetail
    data object LikedPlaylist : LibraryDetail
}

private enum class LibrarySort(val label: String) {
    RECENT("Récents"),
    TITLE("Titre A–Z"),
    MOST_PLAYED("Plus écoutés")
}

/**
 * 1:1 port of Downtify's `LibraryView.vue`:
 * - Tabs: `ALBUMS | ARTISTES | PLAYLISTS | TITRES | FAVORIS`
 * - Filter + Sort bar
 * - 2-col square Album tiles, 2-col circular Artist tiles, 2-col 2x2 mosaic Playlist tiles
 * - `DowntifyCollectionHero` detail view + Per-track cover repair action!
 */
@Composable
fun LibraryScreen(
    allTracks: List<TrackEntity>,
    likedTracks: List<TrackEntity>,
    playlists: List<PlaylistWithTracks>,
    playerState: PlayerUiState,
    onPlayQueue: (List<TrackEntity>, Int) -> Unit,
    onShufflePlay: (List<TrackEntity>) -> Unit,
    onToggleLike: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    onShareTrack: (TrackEntity) -> Unit,
    onRefreshLyrics: (TrackEntity) -> Unit,
    onOpenLyricsPicker: ((TrackEntity) -> Unit)? = null,
    onRepairCover: (TrackEntity) -> Unit,
    onFindSimilar: (TrackEntity) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: ((Long, String) -> Unit)? = null,
    onSyncPlaylist: ((PlaylistEntity) -> Unit)? = null,
    onRemoveTrackFromPlaylist: ((Long, String) -> Unit)? = null,
    onOpenCatalogArtist: ((String) -> Unit)? = null,
    onOpenCatalogAlbum: ((String, String) -> Unit)? = null,
    onDeletePlaylist: (Long) -> Unit,
    onAddTrackToPlaylist: (Long, String) -> Unit,
    onCreateAndAddTrack: (String, String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(3) } // 0=Albums, 1=Artistes, 2=Playlists, 3=Titres (default!), 4=Favoris
    var filterQuery by remember { mutableStateOf("") }
    var formatFilter by remember { mutableStateOf("all") }
    var sortMode by remember { mutableStateOf(LibrarySort.RECENT) }
    var detail by remember { mutableStateOf<LibraryDetail?>(null) }
    var trackForPlaylistDialog by remember { mutableStateOf<TrackEntity?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renameTargetPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }

    val sortedAllTracks = remember(allTracks, sortMode) {
        when (sortMode) {
            LibrarySort.RECENT -> allTracks.sortedByDescending { it.addedAt }
            LibrarySort.TITLE -> allTracks.sortedBy { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> allTracks.sortedByDescending { it.playCount }
        }
    }

    val filteredTracks = remember(sortedAllTracks, filterQuery, formatFilter) {
        val byQuery = if (filterQuery.isBlank()) sortedAllTracks
        else {
            val q = filterQuery.lowercase().trim()
            sortedAllTracks.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q) ||
                    (q.length >= 3 && (it.plainLyrics.lowercase().contains(q) || it.syncedLyrics.lowercase().contains(q)))
            }
        }
        if (formatFilter == "all") byQuery
        else byQuery.filter { it.format.equals(formatFilter, ignoreCase = true) }
    }

    val availableFormats = remember(allTracks) {
        allTracks.map { it.format.uppercase() }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filteredLiked = remember(likedTracks, filterQuery, sortMode) {
        val base = when (sortMode) {
            LibrarySort.RECENT -> likedTracks.sortedByDescending { it.addedAt }
            LibrarySort.TITLE -> likedTracks.sortedBy { it.title.lowercase() }
            LibrarySort.MOST_PLAYED -> likedTracks.sortedByDescending { it.playCount }
        }
        if (filterQuery.isBlank()) base
        else {
            val q = filterQuery.lowercase().trim()
            base.filter {
                it.title.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q) ||
                    (q.length >= 3 && (it.plainLyrics.lowercase().contains(q) || it.syncedLyrics.lowercase().contains(q)))
            }
        }
    }

    val albumsGrouped = remember(filteredTracks) {
        ReleaseClassifier.groupLibraryAlbums(filteredTracks)
    }

    val artistsGrouped = remember(filteredTracks) {
        filteredTracks
            .groupBy { it.artist.ifBlank { "Artiste inconnu" } }
            .entries
            .map { (artist, list) -> artist to list }
    }

    val totalDiskBytes = remember(allTracks) {
        allTracks.sumOf { runCatching { File(it.filePath).length() }.getOrDefault(0L) }
    }

    trackForPlaylistDialog?.let { target ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { trackForPlaylistDialog = null },
            onSelectPlaylist = { pid -> onAddTrackToPlaylist(pid, target.id) },
            onCreateAndAdd = { name -> onCreateAndAddTrack(name, target.id) }
        )
    }

    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = NocturneSurface,
            title = { Text("Nouvelle playlist", color = NocturneText) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom de la playlist") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    onClick = {
                        onCreatePlaylist(name)
                        showCreatePlaylistDialog = false
                    }
                ) { Text("Créer") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text("Annuler", color = NocturneMuted)
                }
            }
        )
    }

    renameTargetPlaylist?.let { targetPl ->
        var editedName by remember(targetPl.playlistId) { mutableStateOf(targetPl.name) }
        AlertDialog(
            onDismissRequest = { renameTargetPlaylist = null },
            containerColor = NocturneSurface,
            title = { Text("Renommer la playlist", color = NocturneText) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("Nouveau nom") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    enabled = editedName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    onClick = {
                        onRenamePlaylist?.invoke(targetPl.playlistId, editedName)
                        renameTargetPlaylist = null
                    }
                ) { Text("Enregistrer") }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetPlaylist = null }) {
                    Text("Annuler", color = NocturneMuted)
                }
            }
        )
    }

    // Detail View (`CollectionHero.vue`)
    detail?.let { current ->
        val activePlaylistEntity = (current as? LibraryDetail.Playlist)?.let { dp ->
            playlists.firstOrNull { it.playlist.playlistId == dp.playlistId }?.playlist
        }
        val (kicker, title, subtitle, tracks, isRound, mosaic, deletePlaylistId) = when (current) {
            is LibraryDetail.Album -> {
                val liveAlbum = albumsGrouped.firstOrNull { (albName, _, _) ->
                    ReleaseClassifier.canonicalAlbumGroupKey(albName) ==
                        ReleaseClassifier.canonicalAlbumGroupKey(current.name)
                }
                val liveTracks = liveAlbum?.third ?: current.tracks
                val dur = formatTotalLengthLabel(liveTracks.sumOf { it.durationSec })
                DetailParams(
                    kicker = "Album",
                    title = liveAlbum?.first ?: current.name,
                    subtitle = listOfNotNull(
                        liveAlbum?.second ?: current.artist,
                        liveTracks.firstOrNull()?.releaseYear?.takeIf { it.isNotBlank() },
                        "${liveTracks.size} titre${if (liveTracks.size > 1) "s" else ""}",
                        dur.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    tracks = liveTracks,
                    isRound = false,
                    mosaic = emptyList(),
                    deletePlaylistId = null
                )
            }

            is LibraryDetail.Artist -> {
                val dur = formatTotalLengthLabel(current.tracks.sumOf { it.durationSec })
                DetailParams(
                    kicker = "Artiste",
                    title = current.name,
                    subtitle = listOfNotNull("${current.tracks.size} titres", dur.takeIf { it.isNotBlank() })
                        .joinToString(" · "),
                    tracks = current.tracks,
                    isRound = true,
                    mosaic = emptyList(),
                    deletePlaylistId = null
                )
            }

            is LibraryDetail.LikedPlaylist -> {
                val dur = formatTotalLengthLabel(likedTracks.sumOf { it.durationSec })
                DetailParams(
                    kicker = "Playlist automatique",
                    title = "Titres aimés",
                    subtitle = listOfNotNull("${likedTracks.size} titres", dur.takeIf { it.isNotBlank() })
                        .joinToString(" · "),
                    tracks = likedTracks,
                    isRound = false,
                    mosaic = likedTracks.map { it.coverPath.ifBlank { it.coverUrl } }.filter { it.isNotBlank() },
                    deletePlaylistId = null
                )
            }

            is LibraryDetail.Playlist -> {
                val pl = playlists.firstOrNull { it.playlist.playlistId == current.playlistId }
                val list = pl?.tracks.orEmpty()
                val expected = pl?.playlist?.expectedCount ?: 0
                val missing = (expected - list.size).coerceAtLeast(0)
                val countLabel = if (expected > list.size) {
                    "${list.size} / $expected titres · $missing manquants"
                } else {
                    "${list.size} titres"
                }
                val dur = formatTotalLengthLabel(list.sumOf { it.durationSec })
                DetailParams(
                    kicker = "Playlist",
                    title = pl?.playlist?.name ?: "Playlist",
                    subtitle = listOfNotNull(countLabel, dur.takeIf { it.isNotBlank() })
                        .joinToString(" · "),
                    tracks = list,
                    isRound = false,
                    mosaic = list.map { it.coverPath.ifBlank { it.coverUrl } }.filter { it.isNotBlank() },
                    deletePlaylistId = current.playlistId
                )
            }
        }

        val firstCover = tracks.firstOrNull()

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { detail = null }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Retour",
                            tint = NocturneMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Bibliothèque", fontSize = 13.5.sp, color = NocturneMuted)
                    }

                    if (deletePlaylistId != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (activePlaylistEntity != null && onRenamePlaylist != null) {
                                IconButton(onClick = { renameTargetPlaylist = activePlaylistEntity }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Renommer la playlist",
                                        tint = NocturneMuted
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    onDeletePlaylist(deletePlaylistId)
                                    detail = null
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Supprimer la playlist",
                                    tint = NocturneDanger
                                )
                            }
                        }
                    }
                }
            }

            item {
                DowntifyCollectionHero(
                    kicker = kicker,
                    title = title,
                    subtitle = subtitle,
                    coverPath = if (mosaic.size >= 2) "" else firstCover?.coverPath.orEmpty(),
                    coverUrl = if (mosaic.size >= 2) "" else firstCover?.coverUrl.orEmpty(),
                    mosaicCovers = mosaic,
                    isRound = isRound
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tracks.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneButtonGreen)
                                    .clickable { onPlayQueue(tracks, 0) }
                                    .padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Lire", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneSurface2)
                                    .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                    .clickable { onShufflePlay(tracks) }
                                    .padding(horizontal = 15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = NocturneText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Aléatoire", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                            }
                        }
                        if (activePlaylistEntity != null && activePlaylistEntity.sourceUrl.isNotBlank() && onSyncPlaylist != null) {
                            val missingCount = (activePlaylistEntity.expectedCount - tracks.size).coerceAtLeast(0)
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneSurface2)
                                    .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                    .clickable { onSyncPlaylist(activePlaylistEntity) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, tint = NocturneAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (missingCount > 0) "Manquants ($missingCount)" else "Synchroniser",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneAccent
                                )
                            }
                        }
                        if (current is LibraryDetail.Album && onOpenCatalogAlbum != null) {
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneSurface2)
                                    .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                    .clickable { onOpenCatalogAlbum(current.artist, current.name) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Album complet",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneAccent
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.ArrowOutward, contentDescription = null, tint = NocturneAccent, modifier = Modifier.size(14.dp))
                            }
                        }
                        if (current is LibraryDetail.Artist && onOpenCatalogArtist != null) {
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneSurface2)
                                    .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                    .clickable { onOpenCatalogArtist(current.name) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Catalogue",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneAccent
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.ArrowOutward, contentDescription = null, tint = NocturneAccent, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            itemsIndexed(tracks, key = { _, t -> t.id }) { idx, track ->
                Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                    LibrarySongRow(
                        index = idx + 1,
                        track = track,
                        isPlaying = playerState.currentTrack?.id == track.id && playerState.isPlaying,
                        isActive = playerState.currentTrack?.id == track.id,
                        onPlay = { onPlayQueue(tracks, idx) },
                        onToggleLike = { onToggleLike(track) },
                        onAddToPlaylist = { trackForPlaylistDialog = track },
                        onRemoveFromCurrentPlaylist = if (deletePlaylistId != null && onRemoveTrackFromPlaylist != null) {
                            { onRemoveTrackFromPlaylist(deletePlaylistId, track.id) }
                        } else null,
                        onRefreshLyrics = { onRefreshLyrics(track) },
                        onOpenLyricsPicker = onOpenLyricsPicker?.let { fn -> { fn(track) } },
                        onRepairCover = { onRepairCover(track) },
                        onFindSimilar = { onFindSimilar(track) },
                        onShare = { onShareTrack(track) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }
        }
        return
    }

    // Main Library View (`LibraryView.vue`)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Bibliothèque",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "${allTracks.size} titres · ${albumsGrouped.size} albums · ${formatDiskSize(totalDiskBytes)}",
                    fontSize = 12.5.sp,
                    color = NocturneMuted
                )
            }

            if (allTracks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(NocturneSurface2)
                            .border(1.dp, NocturneLine3, CircleShape)
                            .clickable { onShufflePlay(allTracks) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Aléatoire",
                            tint = NocturneText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NocturneButtonGreen)
                            .clickable { onPlayQueue(sortedAllTracks, 0) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tout lire", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Filter + Sort Row (`LibraryView.vue` lines 53-89)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = NocturneFaint, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (filterQuery.isEmpty()) {
                        Text(
                            text = "Filtrer titres, artistes ou paroles…",
                            fontSize = 13.sp,
                            color = NocturneFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = NocturneText, fontSize = 13.sp),
                        cursorBrush = SolidColor(NocturneAccent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (filterQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Effacer",
                        tint = NocturneFaint,
                        modifier = Modifier
                            .size(15.dp)
                            .clickable { filterQuery = "" }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                    .clickable {
                        sortMode = when (sortMode) {
                            LibrarySort.RECENT -> LibrarySort.TITLE
                            LibrarySort.TITLE -> LibrarySort.MOST_PLAYED
                            LibrarySort.MOST_PLAYED -> LibrarySort.RECENT
                        }
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                    contentDescription = "Trier",
                    tint = NocturneMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = sortMode.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = NocturneText
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Exact Downtify Tabs: `ALBUMS | ARTISTES | PLAYLISTS | TITRES | FAVORIS`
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

        Spacer(Modifier.height(14.dp))

        when (selectedTab) {
            0 -> {
                // ALBUMS
                if (albumsGrouped.isEmpty()) {
                    EmptyLibraryState("Aucun album téléchargé pour l'instant.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val rows = albumsGrouped.chunked(2)
                        itemsIndexed(rows) { _, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                pair.forEach { (albumName, artistName, list) ->
                                    val first = list.first()
                                    val playingAlbum = list.any { it.id == playerState.currentTrack?.id } && playerState.isPlaying
                                    Box(modifier = Modifier.weight(1f)) {
                                        DowntifyMediaTile(
                                            title = albumName,
                                            subtitle = "$artistName · ${list.size} titre${if (list.size > 1) "s" else ""}",
                                            coverPath = first.coverPath,
                                            coverUrl = first.coverUrl,
                                            isPlaying = playingAlbum,
                                            onClick = { detail = LibraryDetail.Album(albumName, artistName, list) },
                                            onPlayClick = { onPlayQueue(list, 0) }
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            1 -> {
                // ARTISTES (circular tiles!)
                if (artistsGrouped.isEmpty()) {
                    EmptyLibraryState("Aucun artiste dans votre bibliothèque.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val rows = artistsGrouped.chunked(2)
                        itemsIndexed(rows) { _, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                pair.forEach { (artistName, list) ->
                                    val first = list.first()
                                    Box(modifier = Modifier.weight(1f)) {
                                        DowntifyMediaTile(
                                            title = artistName,
                                            subtitle = "${list.size} titre${if (list.size > 1) "s" else ""}",
                                            coverPath = first.coverPath,
                                            coverUrl = first.coverUrl,
                                            isRound = true,
                                            onClick = { detail = LibraryDetail.Artist(artistName, list) },
                                            onPlayClick = { onPlayQueue(list, 0) }
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            2 -> {
                // PLAYLISTS (2x2 cover mosaic!)
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(NocturneSurface2)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                            .clickable { showCreatePlaylistDialog = true }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = NocturneAccent, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Nouvelle playlist", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                    }

                    Spacer(Modifier.height(14.dp))

                    if (playlists.isEmpty() && likedTracks.isEmpty()) {
                        EmptyLibraryState("Créez votre première playlist hors ligne.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(bottom = 18.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (likedTracks.isNotEmpty()) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(NocturneSurface)
                                            .border(1.dp, NocturneAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                            .clickable { detail = LibraryDetail.LikedPlaylist }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(NocturneAccent.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Favorite,
                                                contentDescription = null,
                                                tint = NocturneAccent,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Titres aimés",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = NocturneText
                                            )
                                            Text(
                                                text = "Épinglée · ${likedTracks.size} titre${if (likedTracks.size > 1) "s" else ""}",
                                                fontSize = 12.5.sp,
                                                color = NocturneAccent
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(NocturneAccent)
                                                .clickable { onPlayQueue(likedTracks, 0) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Lire les favoris",
                                                tint = Color.Black,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            val rows = playlists.chunked(2)
                            itemsIndexed(rows) { _, pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    pair.forEach { pl ->
                                        val mosaic = pl.tracks.map { it.coverPath.ifBlank { it.coverUrl } }
                                            .filter { it.isNotBlank() }
                                        val expected = pl.playlist.expectedCount
                                        val sub = if (expected > pl.tracks.size) {
                                            "${pl.tracks.size} / $expected titres"
                                        } else {
                                            "${pl.tracks.size} titre${if (pl.tracks.size > 1) "s" else ""}"
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            DowntifyMediaTile(
                                                title = pl.playlist.name,
                                                subtitle = sub,
                                                coverPath = if (mosaic.size < 2) pl.tracks.firstOrNull()?.coverPath.orEmpty() else "",
                                                coverUrl = if (mosaic.size < 2) {
                                                    pl.playlist.coverUrl.ifBlank { pl.tracks.firstOrNull()?.coverUrl.orEmpty() }
                                                } else "",
                                                mosaicCovers = mosaic,
                                                onClick = { detail = LibraryDetail.Playlist(pl.playlist.playlistId) },
                                                onPlayClick = if (pl.tracks.isNotEmpty()) {
                                                    { onPlayQueue(pl.tracks, 0) }
                                                } else null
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

            3 -> {
                // TITRES
                Column(modifier = Modifier.fillMaxSize()) {
                    if (availableFormats.size > 1) {
                        val chips = listOf("all" to "Tous") + availableFormats.map { it to it }
                        DowntifyChipsRow(
                            chips = chips,
                            selectedKey = formatFilter,
                            onSelect = { formatFilter = it },
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }
                    if (filteredTracks.isEmpty()) {
                        EmptyLibraryState("Votre bibliothèque est vide. Téléchargez vos premiers morceaux !")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            contentPadding = PaddingValues(bottom = 18.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filteredTracks, key = { _, t -> t.id }) { idx, track ->
                                LibrarySongRow(
                                    index = idx + 1,
                                    track = track,
                                    isPlaying = playerState.currentTrack?.id == track.id && playerState.isPlaying,
                                    isActive = playerState.currentTrack?.id == track.id,
                                    onPlay = { onPlayQueue(filteredTracks, idx) },
                                    onToggleLike = { onToggleLike(track) },
                                    onAddToPlaylist = { trackForPlaylistDialog = track },
                                    onRefreshLyrics = { onRefreshLyrics(track) },
                                    onOpenLyricsPicker = onOpenLyricsPicker?.let { fn -> { fn(track) } },
                                    onRepairCover = { onRepairCover(track) },
                                    onFindSimilar = { onFindSimilar(track) },
                                    onShare = { onShareTrack(track) },
                                    onDelete = { onDeleteTrack(track) }
                                )
                            }
                        }
                    }
                }
            }

            4 -> {
                // FAVORIS
                if (filteredLiked.isEmpty()) {
                    EmptyLibraryState("Appuyez sur le cœur d'un titre pour l'ajouter à vos Favoris.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(filteredLiked, key = { _, t -> t.id }) { idx, track ->
                            LibrarySongRow(
                                index = idx + 1,
                                track = track,
                                isPlaying = playerState.currentTrack?.id == track.id && playerState.isPlaying,
                                isActive = playerState.currentTrack?.id == track.id,
                                onPlay = { onPlayQueue(filteredLiked, idx) },
                                onToggleLike = { onToggleLike(track) },
                                onAddToPlaylist = { trackForPlaylistDialog = track },
                                onRefreshLyrics = { onRefreshLyrics(track) },
                                onOpenLyricsPicker = onOpenLyricsPicker?.let { fn -> { fn(track) } },
                                onRepairCover = { onRepairCover(track) },
                                onFindSimilar = { onFindSimilar(track) },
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

private data class DetailParams(
    val kicker: String,
    val title: String,
    val subtitle: String,
    val tracks: List<TrackEntity>,
    val isRound: Boolean,
    val mosaic: List<String>,
    val deletePlaylistId: Long?
)

@Composable
private fun EmptyLibraryState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = message, color = NocturneMuted, fontSize = 14.sp)
    }
}

@Composable
private fun LibrarySongRow(
    index: Int,
    track: TrackEntity,
    isPlaying: Boolean,
    isActive: Boolean,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromCurrentPlaylist: (() -> Unit)? = null,
    onRefreshLyrics: () -> Unit,
    onOpenLyricsPicker: (() -> Unit)? = null,
    onRepairCover: () -> Unit,
    onFindSimilar: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) NocturneSurface else Color.Transparent)
            .clickable(onClick = onPlay)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(24.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isActive) {
                AnimatedEqualizerBars(isPlaying = isPlaying)
            } else {
                Text(
                    text = index.toString(),
                    fontSize = 12.sp,
                    color = NocturneMuted
                )
            }
        }

        Spacer(Modifier.width(8.dp))
        CoverArtwork(
            coverPath = track.coverPath,
            coverUrl = track.coverUrl,
            fallbackName = track.album.ifBlank { track.title },
            size = 44.dp,
            cornerRadius = 8.dp
        )
        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) NocturneAccent else NocturneText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.explicit) {
                    Spacer(Modifier.width(5.dp))
                    ExplicitBadge()
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormatPill(track.format)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = ReleaseClassifier.formatTrackRowSubtitle(track),
                    fontSize = 12.sp,
                    color = NocturneMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.width(6.dp))
        Text(
            text = formatDurationSec(track.durationSec),
            fontSize = 12.sp,
            color = NocturneMuted
        )

        IconButton(onClick = onToggleLike, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favori",
                tint = if (track.liked) NocturneAccent else NocturneMuted,
                modifier = Modifier.size(17.dp)
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(30.dp)) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = NocturneMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Trouver des similaires") },
                    leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onFindSimilar()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Réparer la pochette & l'album") },
                    leadingIcon = { Icon(Icons.Rounded.ImageSearch, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRepairCover()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Ajouter à une playlist") },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist()
                    }
                )
                if (onRemoveFromCurrentPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text("Retirer de cette playlist") },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistRemove, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRemoveFromCurrentPlaylist()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Actualiser les paroles auto") },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onRefreshLyrics()
                    }
                )
                if (onOpenLyricsPicker != null) {
                    DropdownMenuItem(
                        text = { Text("Rechercher / choisir les paroles…") },
                        leadingIcon = { Icon(Icons.Rounded.Lyrics, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenLyricsPicker()
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Partager") },
                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onShare()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Supprimer", color = NocturneDanger) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = NocturneDanger)
                    },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}
