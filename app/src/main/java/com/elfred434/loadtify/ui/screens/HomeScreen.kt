package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.ExploreUiState
import com.elfred434.loadtify.ui.UpdateUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.theme.EmeraldPrimary
import com.elfred434.loadtify.ui.theme.SurfaceElevated
import com.elfred434.loadtify.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    exploreState: ExploreUiState,
    libraryTracks: List<TrackEntity>,
    playerState: PlayerUiState,
    updateState: UpdateUiState,
    onSubmitLinkOrSearch: (String) -> Unit,
    onDownloadTrack: (ResolvedTrack) -> Unit,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onPlayLibraryTrack: (Int) -> Unit,
    onOpenSettingsForUpdate: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var quickInput by remember { mutableStateOf("") }
    val downloadedKeys = remember(libraryTracks) {
        libraryTracks.map { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }.toSet()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Column {
                Text(
                    text = "Loadtify",
                    style = MaterialTheme.typography.headlineMedium,
                    color = EmeraldPrimary
                )
                Text(
                    text = "Collez un lien Spotify, Deezer, YouTube ou recherchez un titre — 100% autonome.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // Update banner when new GitHub Release is available
        if (updateState.availableRelease != null) {
            item {
                Surface(
                    color = EmeraldPrimary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSettingsForUpdate)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = EmeraldPrimary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mise à jour ${updateState.availableRelease.versionName} disponible",
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary
                            )
                            Text(
                                text = "Touchez pour installer sans conflit de package",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Icon(Icons.Rounded.ArrowForward, contentDescription = null, tint = EmeraldPrimary)
                    }
                }
            }
        }

        // Quick Paste & Search Hero Card
        item {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = EmeraldPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Téléchargement direct & Recherche",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = quickInput,
                        onValueChange = { quickInput = it },
                        placeholder = {
                            Text("Lien Spotify / Deezer / YouTube ou nom d'un titre…")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (quickInput.isNotBlank()) onSubmitLinkOrSearch(quickInput)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clip = clipboard.getText()?.text?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    quickInput = clip
                                    onSubmitLinkOrSearch(clip)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Coller & Lancer")
                        }
                        Button(
                            enabled = quickInput.isNotBlank(),
                            onClick = { onSubmitLinkOrSearch(quickInput) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Analyser")
                        }
                    }
                }
            }
        }

        // Library Quick Stats
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    label = "Titres hors-ligne",
                    value = libraryTracks.size.toString(),
                    modifier = Modifier.weight(1f)
                )
                val albumCount = remember(libraryTracks) {
                    libraryTracks.map { it.album.lowercase() }.distinct().size
                }
                StatCard(
                    label = "Albums",
                    value = albumCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                val likedCount = remember(libraryTracks) { libraryTracks.count { it.liked } }
                StatCard(
                    label = "Favoris",
                    value = likedCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Recently Added Shelf
        if (libraryTracks.isNotEmpty()) {
            item {
                Column {
                    Text("Ajouts récents", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val recent = libraryTracks.take(10)
                        items(recent.size) { index ->
                            val track = recent[index]
                            Column(
                                modifier = Modifier
                                    .width(124.dp)
                                    .clickable { onPlayLibraryTrack(index) }
                            ) {
                                CoverArtwork(
                                    coverPath = track.coverPath,
                                    coverUrl = track.coverUrl,
                                    size = 124.dp,
                                    cornerRadius = 14.dp
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Global Trending Charts
        item {
            Text("Tendances du moment", style = MaterialTheme.typography.titleLarge)
        }

        if (exploreState.isTrendingLoading && exploreState.trendingTracks.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = EmeraldPrimary)
                }
            }
        } else {
            items(exploreState.trendingTracks, key = { it.id }) { track ->
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = track.contentKey in downloadedKeys,
                    isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                    onPreviewToggle = { onPreviewTrack(track) },
                    onDownload = { onDownloadTrack(track) }
                )
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(
                text = value,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = EmeraldPrimary
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
