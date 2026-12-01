package com.elfred434.loadtify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.elfred434.loadtify.data.local.PlaylistWithOrderedTracks
import com.elfred434.loadtify.data.local.QueueTaskEntity
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LyricsPayload
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyBorder
import com.elfred434.loadtify.ui.theme.DowntifySurface
import com.elfred434.loadtify.ui.theme.DowntifySurfaceHigh
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary

fun formatSeconds(sec: Int): String {
    if (sec <= 0) return ""
    val m = sec / 60
    val s = sec % 60
    return "%d:%02d".format(m, s)
}

fun formatMillis(ms: Long): String = formatSeconds((ms / 1000L).toInt())

@Composable
fun CoverArtwork(
    model: Any?,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1A2535), Color(0xFF10151E))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = DowntifyTextSecondary.copy(alpha = 0.45f),
            modifier = Modifier.size(size * 0.44f)
        )
        if (model != null && model.toString().isNotBlank()) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Direct port of Downtify's `LinkView.vue` / `PlaylistView.vue` 2x2 4-cover mosaic:
 * Renders a 2x2 grid of distinct song covers when a playlist has no custom cover image (e.g. 'Moi').
 */
@Composable
fun PlaylistMosaicCover(
    explicitCoverUrl: String,
    mosaicModels: List<Any>,
    size: Dp,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    if (explicitCoverUrl.isNotBlank()) {
        CoverArtwork(model = explicitCoverUrl, size = size, cornerRadius = cornerRadius, modifier = modifier)
        return
    }
    if (mosaicModels.size >= 4) {
        val half = size / 2
        Column(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
        ) {
            Row(modifier = Modifier.height(half)) {
                CoverArtwork(model = mosaicModels[0], size = half, cornerRadius = 0.dp)
                CoverArtwork(model = mosaicModels[1], size = half, cornerRadius = 0.dp)
            }
            Row(modifier = Modifier.height(half)) {
                CoverArtwork(model = mosaicModels[2], size = half, cornerRadius = 0.dp)
                CoverArtwork(model = mosaicModels[3], size = half, cornerRadius = 0.dp)
            }
        }
    } else {
        CoverArtwork(
            model = mosaicModels.firstOrNull(),
            size = size,
            cornerRadius = cornerRadius,
            modifier = modifier
        )
    }
}

@Composable
fun CatalogSongRow(
    song: CatalogSong,
    inLibraryTrack: TrackEntity?,
    inQueueTask: QueueTaskEntity?,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onFindSimilarClick: (() -> Unit)? = null,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    trackIndexBadge: Int? = null
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (selectionMode && onToggleSelect != null) onToggleSelect() else onPlayClick()
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode && onToggleSelect != null) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() }
            )
            Spacer(Modifier.width(4.dp))
        } else if (trackIndexBadge != null && trackIndexBadge > 0) {
            Text(
                text = trackIndexBadge.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = DowntifyTextSecondary,
                modifier = Modifier.width(26.dp)
            )
        }

        CoverArtwork(
            model = inLibraryTrack?.bestArtworkModel ?: song.coverUrl,
            size = 48.dp,
            cornerRadius = 8.dp
        )

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.explicit) {
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(DowntifySurfaceHigh)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text("E", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = DowntifyTextSecondary)
                    }
                }
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val subParts = buildList {
                if (song.artistLine.isNotBlank()) add(song.artistLine)
                if (song.albumName.isNotBlank()) add(song.albumName)
                val dur = formatSeconds(song.durationSec)
                if (dur.isNotBlank()) add(dur)
            }
            Text(
                text = subParts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = DowntifyTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(6.dp))

        when {
            inLibraryTrack != null -> {
                Surface(
                    shape = CircleShape,
                    color = DowntifyAccent.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Dans la bibliothèque",
                            tint = DowntifyAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Local", fontSize = 11.sp, color = DowntifyAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            inQueueTask != null -> {
                Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    if (inQueueTask.progress > 0.05f) {
                        CircularProgressIndicator(
                            progress = { inQueueTask.progress },
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = DowntifyAccent
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.HourglassTop,
                            contentDescription = "En attente",
                            tint = DowntifyAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            else -> {
                IconButton(onClick = onDownloadClick) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Télécharger",
                        tint = DowntifyAccent
                    )
                }
            }
        }

        if (onAddToPlaylistClick != null || onFindSimilarClick != null) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options", tint = DowntifyTextSecondary)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (inLibraryTrack == null) {
                        DropdownMenuItem(
                            text = { Text("Télécharger") },
                            leadingIcon = { Icon(Icons.Rounded.Download, null) },
                            onClick = {
                                menuOpen = false
                                onDownloadClick()
                            }
                        )
                    }
                    if (onAddToPlaylistClick != null) {
                        DropdownMenuItem(
                            text = { Text(if (inLibraryTrack != null) "Lier à une playlist" else "Télécharger vers une playlist") },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                            onClick = {
                                menuOpen = false
                                onAddToPlaylistClick()
                            }
                        )
                    }
                    if (onFindSimilarClick != null && song.primaryArtist.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Similaires à ${song.primaryArtist}") },
                            leadingIcon = { Icon(Icons.Rounded.Radar, null) },
                            onClick = {
                                menuOpen = false
                                onFindSimilarClick()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LocalTrackRow(
    track: TrackEntity,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenLyricsPicker: () -> Unit,
    onEditMetadata: () -> Unit,
    onReplaceAudio: () -> Unit,
    onFindSimilar: () -> Unit,
    onMoveToTrash: () -> Unit,
    trailingExtraLabel: String? = null
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArtwork(model = track.bestArtworkModel, size = 50.dp, cornerRadius = 9.dp)
        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val info = buildList {
                add(track.artist)
                if (track.album.isNotBlank()) add(track.album)
                val dur = formatMillis(track.durationMs)
                if (dur.isNotBlank()) add(dur)
            }
            Text(
                text = info.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = DowntifyTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = track.format,
                    fontSize = 10.sp,
                    color = DowntifyAccent,
                    fontWeight = FontWeight.Bold
                )
                if (track.syncedLyrics.isNotBlank()) {
                    Text("LRC", fontSize = 10.sp, color = Color(0xFF5CE1E6), fontWeight = FontWeight.SemiBold)
                }
                if (trailingExtraLabel != null) {
                    Text(trailingExtraLabel, fontSize = 10.sp, color = DowntifyTextSecondary)
                }
            }
        }

        IconButton(onClick = onToggleLike) {
            Icon(
                imageVector = if (track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favori",
                tint = if (track.liked) DowntifyAccent else DowntifyTextSecondary
            )
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Plus", tint = DowntifyTextSecondary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Ajouter à une playlist") },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                    onClick = { menuOpen = false; onAddToPlaylist() }
                )
                DropdownMenuItem(
                    text = { Text("Paroles synchronisées (LRC)") },
                    leadingIcon = { Icon(Icons.Rounded.Lyrics, null) },
                    onClick = { menuOpen = false; onOpenLyricsPicker() }
                )
                DropdownMenuItem(
                    text = { Text("Modifier les métadonnées") },
                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                    onClick = { menuOpen = false; onEditMetadata() }
                )
                DropdownMenuItem(
                    text = { Text("Remplacer l'audio (ID YouTube / URL)") },
                    leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null) },
                    onClick = { menuOpen = false; onReplaceAudio() }
                )
                DropdownMenuItem(
                    text = { Text("Artistes & titres similaires") },
                    leadingIcon = { Icon(Icons.Rounded.Radar, null) },
                    onClick = { menuOpen = false; onFindSimilar() }
                )
                DropdownMenuItem(
                    text = { Text("Déplacer vers la corbeille") },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                    onClick = { menuOpen = false; onMoveToTrash() }
                )
            }
        }
    }
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistWithOrderedTracks>,
    onCreateNewPlaylist: (String) -> Unit,
    onSelectPlaylist: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DowntifySurface,
        title = { Text("Choisir une playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("Nouvelle playlist…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreateNewPlaylist(newName.trim())
                                newName = ""
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Créer", tint = DowntifyAccent)
                    }
                }

                if (playlists.isEmpty()) {
                    Text(
                        "Créez une première playlist ci-dessus.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowntifyTextSecondary
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(playlists, key = { it.playlist.playlistId }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectPlaylist(pl.playlist.playlistId)
                                        onDismiss()
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlaylistMosaicCover(
                                    explicitCoverUrl = pl.playlist.coverUrl,
                                    mosaicModels = pl.mosaicCovers,
                                    size = 40.dp,
                                    cornerRadius = 8.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.playlist.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${pl.tracks.size} titres",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DowntifyTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}

@Composable
fun ReplaceAudioDialog(
    trackTitle: String,
    initialValue: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DowntifySurface,
        title = { Text("Remplacer la source audio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Comme dans Downtify, collez un ID vidéo YouTube (11 caractères), un lien YouTube ou un lien SoundCloud pour « $trackTitle » :",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DowntifyTextSecondary
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("ex: dQw4w9WgXcQ ou https://soundcloud.com/…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (input.isNotBlank()) {
                        onConfirm(input.trim())
                        onDismiss()
                    }
                }
            ) {
                Text("Télécharger cette source", color = DowntifyAccent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
fun MetadataEditorDialog(
    track: TrackEntity,
    onSave: (title: String, artist: String, album: String, albumArtist: String, trackNum: Int, year: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.album) }
    var albumArtist by remember { mutableStateOf(track.albumArtist.ifBlank { track.artist }) }
    var trackNum by remember { mutableStateOf(track.trackNumber.takeIf { it > 0 }?.toString().orEmpty()) }
    var year by remember { mutableStateOf(track.releaseYear) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DowntifySurface,
        title = { Text("Modifier les métadonnées") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Titre") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artiste") }, singleLine = true)
                OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true)
                OutlinedTextField(value = albumArtist, onValueChange = { albumArtist = it }, label = { Text("Artiste de l'album") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = trackNum,
                        onValueChange = { trackNum = it },
                        label = { Text("Piste #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = year,
                        onValueChange = { year = it },
                        label = { Text("Année") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(title, artist, album, albumArtist, trackNum.toIntOrNull() ?: 0, year)
                    onDismiss()
                }
            ) {
                Text("Enregistrer", color = DowntifyAccent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
fun LyricsPickerDialog(
    track: TrackEntity,
    loadCandidates: suspend (String, String) -> List<LyricsPayload>,
    onSelect: (LyricsPayload) -> Unit,
    onDismiss: () -> Unit
) {
    var isLoading by remember { mutableStateOf(true) }
    var candidates by remember { mutableStateOf<List<LyricsPayload>>(emptyList()) }

    LaunchedEffect(track.id) {
        isLoading = true
        candidates = loadCandidates(track.title, track.artist)
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DowntifySurface,
        title = { Text("Paroles synchronisées (LRCLIB)") },
        text = {
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 360.dp)) {
                when {
                    isLoading -> CircularProgressIndicator(
                        color = DowntifyAccent,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    candidates.isEmpty() -> Text(
                        "Aucune parole trouvée sur LRCLIB pour « ${track.title} ».",
                        color = DowntifyTextSecondary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(candidates) { cand ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, DowntifyBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelect(cand)
                                        onDismiss()
                                    }
                                    .padding(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${cand.trackTitle} — ${cand.artistName}",
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (cand.hasSynced) {
                                        Text("SYNC LRC", fontSize = 10.sp, color = DowntifyAccent, fontWeight = FontWeight.Bold)
                                    }
                                }
                                val preview = cand.plainLyrics.ifBlank { cand.syncedLrc }
                                    .lineSequence().take(3).joinToString("\n")
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DowntifyTextSecondary,
                                    maxLines = 3
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}
