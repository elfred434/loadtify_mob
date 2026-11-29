package com.elfred434.loadtify.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.ExploreUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.FormatPill
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.theme.DangerRed
import com.elfred434.loadtify.ui.theme.EmeraldPrimary
import com.elfred434.loadtify.ui.theme.SurfaceElevated
import com.elfred434.loadtify.ui.theme.TextSecondary

@Composable
fun SearchScreen(
    exploreState: ExploreUiState,
    libraryTracks: List<TrackEntity>,
    playerState: PlayerUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAll: (ResolvedCollection) -> Unit,
    onPreviewToggle: (ResolvedTrack) -> Unit
) {
    val downloadedKeys = remember(libraryTracks) {
        libraryTracks.map { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }.toSet()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        OutlinedTextField(
            value = exploreState.queryInput,
            onValueChange = onQueryChange,
            placeholder = { Text("Rechercher ou coller un lien Spotify / Deezer / YT…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (exploreState.queryInput.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Effacer")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (exploreState.isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 42.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = EmeraldPrimary)
                Spacer(Modifier.height(12.dp))
                Text("Analyse des métadonnées…", color = TextSecondary)
            }
            return@Column
        }

        if (exploreState.errorMessage != null) {
            Surface(
                color = DangerRed.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = exploreState.errorMessage,
                    color = DangerRed,
                    modifier = Modifier.padding(14.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        val collection = exploreState.resolvedCollection
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (collection != null) {
                item {
                    CollectionHeaderCard(
                        collection = collection,
                        onDownloadAll = { onDownloadAll(collection) }
                    )
                }
                items(collection.tracks, key = { it.id }) { track ->
                    ResolvedTrackRow(
                        track = track,
                        isDownloaded = track.contentKey in downloadedKeys,
                        isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                        onPreviewToggle = { onPreviewToggle(track) },
                        onDownload = { onDownloadSingle(track) }
                    )
                }
            } else if (exploreState.searchResults.isNotEmpty()) {
                items(exploreState.searchResults, key = { it.id }) { track ->
                    ResolvedTrackRow(
                        track = track,
                        isDownloaded = track.contentKey in downloadedKeys,
                        isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                        onPreviewToggle = { onPreviewToggle(track) },
                        onDownload = { onDownloadSingle(track) }
                    )
                }
            } else {
                item {
                    Surface(
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = "Sources prises en charge",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "• Spotify : titres, albums, playlists et artistes (sans compte ni clé API)\n" +
                                    "• Deezer : titres, albums, playlists, artistes + écoute 30s\n" +
                                    "• YouTube & YouTube Music : vidéos et playlists\n" +
                                    "• SoundCloud : pistes directes\n" +
                                    "• Astuce : utilisez aussi « Partager → Loadtify » depuis vos applications !",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionHeaderCard(
    collection: ResolvedCollection,
    onDownloadAll: () -> Unit
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArtwork(coverUrl = collection.coverUrl, size = 84.dp, cornerRadius = 14.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FormatPill(collection.source)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = collection.kind.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = collection.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(collection.subtitle)
                            if (collection.releaseYear.isNotBlank()) {
                                append(" • ${collection.releaseYear}")
                            }
                            append(" • ${collection.tracks.size} titre(s)")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
            if (collection.tracks.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onDownloadAll,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (collection.tracks.size == 1) {
                            "Télécharger ce titre"
                        } else {
                            "Tout télécharger (${collection.tracks.size} titres)"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
