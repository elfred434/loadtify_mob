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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.TaskState
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.PlaylistMosaicCover
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onResolveUrlAndOpenLink: (String) -> Unit,
    onPickCsvFile: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenWatch: () -> Unit,
    onOpenPodcasts: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenDoctor: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val tracks by vm.activeTracks.collectAsState()
    val playlists by vm.playlistsWithTracks.collectAsState()
    val savedLinks by vm.savedLinks.collectAsState()
    val queueTasks by vm.queueTasks.collectAsState()
    val updateState by vm.updateState.collectAsState()
    val clipboard = LocalClipboardManager.current

    var quickUrl by remember { mutableStateOf("") }
    val activeDownloadCount = queueTasks.count { it.status == TaskState.DOWNLOADING || it.status == TaskState.QUEUED }
    val visiblePlaylists = playlists.filter { !it.playlist.isHidden }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Loadtify", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Moteur Downtify · Haute fidélité hors-ligne",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowntifyTextSecondary
                    )
                }
                if (updateState.availableRelease != null) {
                    Surface(
                        shape = CircleShape,
                        color = DowntifyAccent.copy(alpha = 0.2f),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clickable(onClick = onOpenSettings)
                    ) {
                        Text(
                            text = "MAJ ${updateState.availableRelease?.tagName}",
                            color = DowntifyAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Paramètres")
                }
            }
        }

        // Quick URL Paste + CSV Import Card
        item {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Coller un lien Spotify, YouTube Music, Deezer, SoundCloud…",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedTextField(
                    value = quickUrl,
                    onValueChange = { quickUrl = it },
                    placeholder = { Text("https://open.spotify.com/playlist/…") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val clip = clipboard.getText()?.text?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    quickUrl = clip
                                    onResolveUrlAndOpenLink(clip)
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Coller", tint = DowntifyAccent)
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            if (quickUrl.isNotBlank()) onResolveUrlAndOpenLink(quickUrl.trim())
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val target = quickUrl.trim().ifBlank { clipboard.getText()?.text?.trim().orEmpty() }
                            if (target.isNotBlank()) {
                                quickUrl = target
                                onResolveUrlAndOpenLink(target)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Analyser le lien", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onPickCsvFile) {
                        Icon(Icons.Rounded.FileUpload, null, Modifier.size(18.dp), tint = DowntifyAccent)
                        Spacer(Modifier.width(6.dp))
                        Text("CSV")
                    }
                }
            }
        }

        // Active Download Banner
        if (activeDownloadCount > 0) {
            item {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(DowntifyAccent.copy(alpha = 0.14f))
                        .border(1.dp, DowntifyAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenQueue)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Download, null, tint = DowntifyAccent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "$activeDownloadCount téléchargement(s) actif(s) — voir la file",
                        fontWeight = FontWeight.SemiBold,
                        color = DowntifyAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Downtify Feature Hub Grid (6 tiles: Charts, Watch, Stats, Doctor & Stockage, Podcasts, Corbeille)
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text("Explorer & Outils", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    HubTile(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Charts & Similaires",
                        subtitle = "Top pays & radios",
                        onClick = onOpenDiscover,
                        modifier = Modifier.weight(1f)
                    )
                    HubTile(
                        icon = Icons.Rounded.Visibility,
                        title = "Surveillance",
                        subtitle = "Playlists & artistes",
                        onClick = onOpenWatch,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    HubTile(
                        icon = Icons.Rounded.BarChart,
                        title = "Statistiques",
                        subtitle = "Écoutes & activité",
                        onClick = onOpenStats,
                        modifier = Modifier.weight(1f)
                    )
                    HubTile(
                        icon = Icons.Rounded.HealthAndSafety,
                        title = "Doctor & Disque",
                        subtitle = "Audit, RG & stockage",
                        onClick = onOpenDoctor,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    HubTile(
                        icon = Icons.Rounded.Podcasts,
                        title = "Podcasts",
                        subtitle = "Flux RSS & reprise",
                        onClick = onOpenPodcasts,
                        modifier = Modifier.weight(1f)
                    )
                    HubTile(
                        icon = Icons.Rounded.DeleteSweep,
                        title = "Corbeille",
                        subtitle = "Restaurer / purger",
                        onClick = onOpenTrash,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Saved Streaming Links Carousel (PR #732)
        if (savedLinks.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(
                        "Liens sauvegardés · Streaming",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(savedLinks, key = { it.url }) { link ->
                            Column(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onResolveUrlAndOpenLink(link.url) }
                                    .padding(4.dp)
                            ) {
                                PlaylistMosaicCover(
                                    explicitCoverUrl = link.coverUrl,
                                    mosaicModels = link.mosaicCovers,
                                    size = 128.dp,
                                    cornerRadius = 14.dp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = link.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${link.provider.uppercase()} · ${link.trackCount} titres",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DowntifyTextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Local Offline Playlists Section
        if (visiblePlaylists.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Text(
                        "Vos Playlists",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visiblePlaylists, key = { it.playlist.playlistId }) { pl ->
                            Column(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenPlaylist(pl.playlist.playlistId) }
                                    .padding(4.dp)
                            ) {
                                PlaylistMosaicCover(
                                    explicitCoverUrl = pl.playlist.coverUrl,
                                    mosaicModels = pl.mosaicCovers,
                                    size = 128.dp,
                                    cornerRadius = 14.dp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = pl.playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${pl.tracks.size} titres",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DowntifyTextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recently Added Tracks
        if (tracks.isNotEmpty()) {
            item {
                Text(
                    "Récemment téléchargés (${tracks.size})",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            val recent = tracks.take(15)
            itemsIndexed(recent, key = { _, t -> t.id }) { index, track ->
                HomeRecentRow(
                    track = track,
                    onClick = { vm.playerController.playLocalTracks(recent, index) }
                )
            }
        } else {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Collez un lien Spotify / YouTube Music ou recherchez un titre pour lancer votre bibliothèque hors-ligne.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowntifyTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun HubTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DowntifyAccent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = DowntifyAccent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 11.sp, color = DowntifyTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HomeRecentRow(
    track: TrackEntity,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArtwork(model = track.bestArtworkModel, size = 48.dp, cornerRadius = 9.dp)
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
        Text(track.format, fontSize = 11.sp, color = DowntifyAccent, fontWeight = FontWeight.Bold)
    }
}
