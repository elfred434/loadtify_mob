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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedArtistCard
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.DowntifyChipsRow
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.components.SourceBrandBadge
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2

/**
 * 1:1 port of Downtify's `SearchView.vue`:
 * - Empty state: 3 Tip cards (`Cherchez par nom`, `Collez un lien Spotify`, `Collez un lien YouTube Music`)
 *   + `Recherches récentes` pills
 * - Active query: `Tout | Titres | Albums | Artistes` chips + Song rows + 2-col Album tiles +
 *   2-col circular Artist tiles!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    query: String,
    isLoading: Boolean,
    errorMessage: String?,
    searchTracks: List<ResolvedTrack>,
    searchAlbums: List<ResolvedAlbumCard>,
    searchArtists: List<ResolvedArtistCard>,
    recentSearches: List<String>,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playerState: PlayerUiState,
    onRunRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit,
    onOpenAlbum: (ResolvedAlbumCard) -> Unit,
    onOpenArtist: (ResolvedArtistCard) -> Unit
) {
    var activeFilter by remember(query) { mutableStateOf("all") }
    val taskByKey = remember(downloadTasks) {
        downloadTasks.associateBy { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (query.isBlank()) {
            // Empty state (`SearchView.vue` lines 5-47)
            item {
                Column {
                    Text(
                        text = "Recherche",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Trouvez titres, albums et artistes.",
                        fontSize = 14.sp,
                        color = NocturneMuted
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchTipCard(
                        badge = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = NocturneAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        title = "Cherchez par nom",
                        body = "Tapez un titre, un artiste ou un album dans la barre en haut."
                    )
                    SearchTipCard(
                        badge = { SourceBrandBadge("spotify") },
                        title = "Collez un lien Spotify",
                        body = "Les titres, albums, playlists et artistes s'ouvrent avec leurs vraies pochettes."
                    )
                    SearchTipCard(
                        badge = { SourceBrandBadge("youtube") },
                        title = "Collez un lien YouTube Music",
                        body = "Collez n'importe quel lien YouTube ou YouTube Music et appuyez sur Ouvrir."
                    )
                }
            }

            if (recentSearches.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recherches récentes",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = NocturneText
                            )
                            Text(
                                text = "Effacer",
                                fontSize = 12.5.sp,
                                color = NocturneMuted,
                                modifier = Modifier.clickable(onClick = onClearRecentSearches)
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            recentSearches.forEach { q ->
                                Row(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(NocturneSurface)
                                        .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                        .clickable { onRunRecentSearch(q) }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = NocturneMuted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = q,
                                        fontSize = 13.sp,
                                        color = NocturneText2
                                    )
                                }
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // Active Query Header (`SearchView.vue` line 51)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Résultats pour « $query »",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    letterSpacing = (-0.4).sp
                )
                DowntifyChipsRow(
                    chips = listOf(
                        "all" to "Tout",
                        "songs" to "Titres (${searchTracks.size})",
                        "albums" to "Albums (${searchAlbums.size})",
                        "artists" to "Artistes (${searchArtists.size})"
                    ),
                    selectedKey = activeFilter,
                    onSelect = { activeFilter = it }
                )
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
            return@LazyColumn
        }

        if (errorMessage != null && searchTracks.isEmpty() && searchAlbums.isEmpty() && searchArtists.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = errorMessage,
                        color = NocturneMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
            return@LazyColumn
        }

        // 1. Songs section
        val showSongs = (activeFilter == "all" || activeFilter == "songs") && searchTracks.isNotEmpty()
        if (showSongs) {
            if (activeFilter == "all") {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Titres", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NocturneText)
                        if (searchTracks.size > 6) {
                            Text(
                                text = "Voir tout",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneAccent,
                                modifier = Modifier.clickable { activeFilter = "songs" }
                            )
                        }
                    }
                }
            }

            val tracksToShow = if (activeFilter == "all") searchTracks.take(6) else searchTracks
            items(tracksToShow, key = { "${it.id}_${it.title}_${it.artist}" }) { track ->
                val key = "${track.artist.lowercase().trim()}|${track.title.lowercase().trim()}"
                val isPlayingRow = playerState.isPlaying && (
                    playerState.previewTrack?.contentKey == track.contentKey ||
                        playerState.currentTrack?.let { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" == track.contentKey } == true
                    )
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = downloadedKeys.contains(key),
                    activeTask = taskByKey[key],
                    isPreviewPlaying = isPlayingRow,
                    onPreviewToggle = { onPreviewTrack(track) },
                    onFindSimilar = onFindSimilar,
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }

        // 2. Albums section (`SearchView.vue` lines 105-128)
        val showAlbums = (activeFilter == "all" || activeFilter == "albums") && searchAlbums.isNotEmpty()
        if (showAlbums) {
            if (activeFilter == "all") {
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Albums", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NocturneText)
                        if (searchAlbums.size > 6) {
                            Text(
                                text = "Voir tout",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneAccent,
                                modifier = Modifier.clickable { activeFilter = "albums" }
                            )
                        }
                    }
                }
            }

            val albumsToShow = if (activeFilter == "all") searchAlbums.take(6) else searchAlbums
            items(albumsToShow.chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { album ->
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = album.title,
                                subtitle = album.artist,
                                coverUrl = album.coverUrl,
                                typeBadge = ReleaseClassifier.releaseTypeBadgeLabel(album.recordType),
                                onClick = { onOpenAlbum(album) }
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // 3. Artists section (`SearchView.vue` lines 131-151 — circular tiles!)
        val showArtists = (activeFilter == "all" || activeFilter == "artists") && searchArtists.isNotEmpty()
        if (showArtists) {
            if (activeFilter == "all") {
                item {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Artistes", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NocturneText)
                        if (searchArtists.size > 6) {
                            Text(
                                text = "Voir tout",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneAccent,
                                modifier = Modifier.clickable { activeFilter = "artists" }
                            )
                        }
                    }
                }
            }

            val artistsToShow = if (activeFilter == "all") searchArtists.take(6) else searchArtists
            items(artistsToShow.chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { artist ->
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = artist.name,
                                subtitle = "Artiste",
                                coverUrl = artist.pictureUrl,
                                isRound = true,
                                onClick = { onOpenArtist(artist) }
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SearchTipCard(
    badge: @Composable () -> Unit,
    title: String,
    body: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
            .padding(15.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(NocturneSurface2),
            contentAlignment = Alignment.Center
        ) {
            badge()
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
            Spacer(Modifier.height(2.dp))
            Text(body, fontSize = 12.5.sp, color = NocturneMuted, lineHeight = 18.sp)
        }
    }
}
