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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyChipsRow
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText

/**
 * Downtify `DiscoverView.vue` replica:
 * Personalized recommendations based on your top listened artists + curated vibe shelves.
 */
@Composable
fun DiscoverScreen(
    isLoading: Boolean,
    seedArtistLabel: String,
    discoverTracks: List<ResolvedTrack>,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onSelectMood: (String) -> Unit,
    onRefresh: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit
) {
    var selectedMood by remember { mutableStateOf("for_you") }
    val taskByKey = remember(downloadTasks) {
        downloadTasks.associateBy { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Découvrir",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = if (seedArtistLabel.isNotBlank()) {
                            "Inspiré par $seedArtistLabel"
                        } else {
                            "Sélections personnalisées et ambiances du moment."
                        },
                        fontSize = 13.5.sp,
                        color = NocturneMuted
                    )
                }

                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NocturneSurface2)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                        .clickable(onClick = onRefresh)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = NocturneText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Actualiser", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                }
            }
        }

        item {
            DowntifyChipsRow(
                chips = listOf(
                    "for_you" to "Pour vous",
                    "afrobeats" to "Afrobeats",
                    "french_rap" to "Rap FR",
                    "chill" to "Chill & R&B",
                    "electro" to "Électro"
                ),
                selectedKey = selectedMood,
                onSelect = { key ->
                    selectedMood = key
                    onSelectMood(key)
                }
            )
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent)
                }
            }
        } else {
            items(discoverTracks, key = { "${it.id}_${it.title}_${it.artist}" }) { track ->
                val key = "${track.artist.lowercase().trim()}|${track.title.lowercase().trim()}"
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = downloadedKeys.contains(key),
                    activeTask = taskByKey[key],
                    isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                    onPreviewToggle = { onPreviewTrack(track) },
                    onFindSimilar = onFindSimilar,
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }
    }
}

/**
 * Downtify `ChartsView.vue` replica:
 * Top charts with rank numbers & genre filter chips.
 */
@Composable
fun ChartsScreen(
    isLoading: Boolean,
    chartTracks: List<ResolvedTrack>,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onSelectCategory: (String) -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAll: (List<ResolvedTrack>) -> Unit,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit
) {
    var category by remember { mutableStateOf("top") }
    val taskByKey = remember(downloadTasks) {
        downloadTasks.associateBy { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Classements",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "Les titres les plus écoutés en ce moment.",
                        fontSize = 13.5.sp,
                        color = NocturneMuted
                    )
                }
                if (chartTracks.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NocturneButtonGreen)
                            .clickable { onDownloadAll(chartTracks) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Tout (${chartTracks.size})", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        }

        item {
            DowntifyChipsRow(
                chips = listOf(
                    "top" to "Mondial",
                    "pop" to "Pop Hits",
                    "rap" to "Hip-Hop & Rap",
                    "afro" to "Afrobeats",
                    "dance" to "Dance & Club"
                ),
                selectedKey = category,
                onSelect = { key ->
                    category = key
                    onSelectCategory(key)
                }
            )
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent)
                }
            }
        } else {
            itemsIndexed(chartTracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                val key = "${track.artist.lowercase().trim()}|${track.title.lowercase().trim()}"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = (idx + 1).toString(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (idx < 3) NocturneAccent else NocturneMuted,
                        modifier = Modifier.width(24.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        ResolvedTrackRow(
                            track = track,
                            isDownloaded = downloadedKeys.contains(key),
                            activeTask = taskByKey[key],
                            isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                            onPreviewToggle = { onPreviewTrack(track) },
                            onFindSimilar = onFindSimilar,
                            onDownload = { onDownloadSingle(track) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Downtify `SimilarView.vue` replica:
 * Enter or pick any song to find 25 similar tracks with genuine release artwork.
 */
@Composable
fun SimilarScreen(
    isLoading: Boolean,
    seedTitle: String,
    seedArtist: String,
    seedCoverUrl: String,
    similarTracks: List<ResolvedTrack>,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onSearchSeed: (String) -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAll: (List<ResolvedTrack>) -> Unit,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit
) {
    var seedInput by remember { mutableStateOf("") }
    val taskByKey = remember(downloadTasks) {
        downloadTasks.associateBy { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column {
                Text(
                    text = "Similaires",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Trouvez des titres dans le même esprit qu'un morceau que vous aimez.",
                    fontSize = 13.5.sp,
                    color = NocturneMuted
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = NocturneFaint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (seedInput.isEmpty()) {
                            Text(
                                text = "Titre et artiste de référence…",
                                fontSize = 13.5.sp,
                                color = NocturneFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = seedInput,
                            onValueChange = { seedInput = it },
                            singleLine = true,
                            textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(NocturneAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (seedInput.isNotBlank()) onSearchSeed(seedInput.trim())
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Button(
                    onClick = { if (seedInput.isNotBlank()) onSearchSeed(seedInput.trim()) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
                }
            }
        }

        if (seedTitle.isNotBlank()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverArtwork(
                        coverUrl = seedCoverUrl,
                        fallbackName = seedTitle,
                        size = 48.dp,
                        cornerRadius = 10.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "BASÉ SUR",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = NocturneAccent
                        )
                        Text(
                            text = seedTitle,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = seedArtist,
                            fontSize = 12.5.sp,
                            color = NocturneMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (similarTracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneButtonGreen)
                                .clickable { onDownloadAll(similarTracks) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tout", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NocturneAccent)
                }
            }
        } else {
            items(similarTracks, key = { "${it.id}_${it.title}_${it.artist}" }) { track ->
                val key = "${track.artist.lowercase().trim()}|${track.title.lowercase().trim()}"
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = downloadedKeys.contains(key),
                    activeTask = taskByKey[key],
                    isPreviewPlaying = playerState.previewTrack?.id == track.id && playerState.isPlaying,
                    onPreviewToggle = { onPreviewTrack(track) },
                    onFindSimilar = onFindSimilar,
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }
    }
}
