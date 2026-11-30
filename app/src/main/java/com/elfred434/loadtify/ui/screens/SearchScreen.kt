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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.platform.LocalUriHandler
import com.elfred434.loadtify.ui.theme.BrandGenius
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.model.LyricTrackMatch
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedArtistCard
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyChipsRow
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.FullLyricsPreviewSheet
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.components.SourceBrandBadge
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneOnAccent
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2
import java.util.Locale

/**
 * 1:1 port of Downtify's `SearchView.vue` + dedicated **Recherche par paroles**:
 * - Mode switcher: `Catalogue` | `Paroles (trouver un son)`
 * - Empty state: Tip cards (`Cherchez par paroles`, `Cherchez par nom`, `Spotify`, `YouTube Music`) + `Recherches récentes`
 * - Active query: `Tout | Titres | Paroles | Albums | Artistes` chips + Song rows + Lyric match cards + Album/Artist tiles!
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
    searchByLyricsMode: Boolean = false,
    lyricsQuery: String = "",
    isSearchingByLyrics: Boolean = false,
    lyricsMatches: List<LyricTrackMatch> = emptyList(),
    onToggleLyricsMode: (Boolean) -> Unit = {},
    onSubmitLyricsSearch: (String) -> Unit = {},
    onPlayLyricMatch: (LyricTrackMatch) -> Unit = {},
    onRunRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onAddTrackToPlaylist: ((ResolvedTrack) -> Unit)? = null,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit,
    onOpenAlbum: (ResolvedAlbumCard) -> Unit,
    onOpenArtist: (ResolvedArtistCard) -> Unit
) {
    var activeFilter by remember(query) { mutableStateOf("all") }
    var lyricInputText by remember(lyricsQuery) { mutableStateOf(lyricsQuery.ifBlank { query }) }
    var previewingLyricMatch by remember { mutableStateOf<LyricTrackMatch?>(null) }

    val taskByKey = remember(downloadTasks) {
        buildMap {
            for (t in downloadTasks) {
                put("${t.artist.lowercase().trim()}|${t.title.lowercase().trim()}", t)
                put(ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title), t)
            }
        }
    }

    previewingLyricMatch?.let { selected ->
        FullLyricsPreviewSheet(
            match = selected,
            onPlayAtLine = { onPlayLyricMatch(selected) },
            onDownload = { onDownloadSingle(selected.track) },
            onDismiss = { previewingLyricMatch = null }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Top Mode Segmented Switcher (`Catalogue` vs `Recherche par paroles`)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (!searchByLyricsMode) NocturneSurface2 else Color.Transparent)
                        .clickable { onToggleLyricsMode(false) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (!searchByLyricsMode) NocturneText else NocturneMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Catalogue",
                        fontSize = 13.sp,
                        fontWeight = if (!searchByLyricsMode) FontWeight.Bold else FontWeight.Medium,
                        color = if (!searchByLyricsMode) NocturneText else NocturneMuted
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (searchByLyricsMode) NocturneAccent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { onToggleLyricsMode(true) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = if (searchByLyricsMode) NocturneAccent else NocturneMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Paroles",
                        fontSize = 13.sp,
                        fontWeight = if (searchByLyricsMode) FontWeight.Bold else FontWeight.Medium,
                        color = if (searchByLyricsMode) NocturneAccent else NocturneMuted
                    )
                }
            }
        }

        // === MODE 1: DEDICATED LYRICS SEARCH ("Trouver une chanson par ses paroles") ===
        if (searchByLyricsMode) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Recherche par paroles",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = "Saisissez quelques mots d'un refrain ou d'un couplet : recherche combinée via Genius.com, LRCLIB et YouTube Music.",
                        fontSize = 13.sp,
                        color = NocturneMuted,
                        lineHeight = 18.sp
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneAccent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = NocturneAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (lyricInputText.isEmpty()) {
                                Text(
                                    text = "Ex : send a chill down to your bones…",
                                    fontSize = 13.5.sp,
                                    color = NocturneFaint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = lyricInputText,
                                onValueChange = { lyricInputText = it },
                                singleLine = true,
                                textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(NocturneAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (lyricInputText.isNotBlank()) {
                                            onSubmitLyricsSearch(lyricInputText.trim())
                                        }
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (lyricInputText.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        lyricInputText = ""
                                        onSubmitLyricsSearch("")
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Effacer",
                                    tint = NocturneFaint,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(NocturneAccent)
                                .clickable {
                                    if (lyricInputText.isNotBlank()) {
                                        onSubmitLyricsSearch(lyricInputText.trim())
                                    }
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Trouver",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneOnAccent
                            )
                        }
                    }

                    // Example lyric pills when empty
                    if (lyricsQuery.isBlank() && !isSearchingByLyrics) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Exemples rapides :",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneMuted
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "send a chill down to your bones",
                                "i said ooh i'm blinded by the lights",
                                "dites-moi d'où il vient"
                            ).forEach { sample ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(NocturneSurface)
                                        .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                        .clickable {
                                            lyricInputText = sample
                                            onSubmitLyricsSearch(sample)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "« $sample »",
                                        fontSize = 12.sp,
                                        color = NocturneText2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isSearchingByLyrics) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = NocturneAccent)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Analyse Genius.com & paroles synchronisées…",
                                fontSize = 13.sp,
                                color = NocturneMuted
                            )
                        }
                    }
                }
                return@LazyColumn
            }

            if (lyricsQuery.isNotBlank() && lyricsMatches.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aucune chanson trouvée pour cet extrait « $lyricsQuery ».\nEssayez quelques mots supplémentaires du refrain.",
                            fontSize = 13.5.sp,
                            color = NocturneMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                return@LazyColumn
            }

            items(
                items = lyricsMatches,
                key = { "lyr_${it.track.id}_${it.track.artist}_${it.track.title}" }
            ) { match ->
                val key = ReleaseClassifier.canonicalSongMatchKey(match.track.artist, match.track.title)
                val inLib = match.isLocalLibraryMatch ||
                    ReleaseClassifier.isTrackInKeySet(match.track.artist, match.track.title, downloadedKeys)
                LyricMatchCard(
                    match = match,
                    isInLibrary = inLib,
                    isQueued = taskByKey[key] != null,
                    onPlayAtLine = { onPlayLyricMatch(match) },
                    onViewFullLyrics = { previewingLyricMatch = match },
                    onDownload = { onDownloadSingle(match.track) }
                )
            }
            return@LazyColumn
        }

        // === MODE 2: STANDARD CATALOG SEARCH (+ `Paroles` Tab!) ===
        if (query.isBlank()) {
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
                        text = "Trouvez titres, paroles, albums et artistes.",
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
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = NocturneAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        title = "Cherchez par paroles",
                        body = "Vous avez une phrase en tête ? Basculez sur l'onglet Paroles pour retrouver la chanson exacte.",
                        onClick = { onToggleLyricsMode(true) }
                    )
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
                        badge = { SourceBrandBadge("genius") },
                        title = "Genius.com intégré",
                        body = "Retrouvez les paroles structurées Genius ou collez directement un lien genius.com.",
                        onClick = { onToggleLyricsMode(true) }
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

        // Active Query Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Résultats pour « $query »",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    letterSpacing = (-0.4).sp
                )
                val lyricsChipLabel = if (lyricsMatches.isNotEmpty()) {
                    "Paroles (${lyricsMatches.size})"
                } else {
                    "Paroles"
                }
                DowntifyChipsRow(
                    chips = listOf(
                        "all" to "Tout",
                        "songs" to "Titres (${searchTracks.size})",
                        "lyrics" to lyricsChipLabel,
                        "albums" to "Albums (${searchAlbums.size})",
                        "artists" to "Artistes (${searchArtists.size})"
                    ),
                    selectedKey = activeFilter,
                    onSelect = { chosen ->
                        activeFilter = chosen
                        if (chosen == "lyrics" && lyricsQuery != query) {
                            onSubmitLyricsSearch(query)
                        }
                    }
                )
            }
        }

        if (activeFilter == "lyrics") {
            if (isSearchingByLyrics) {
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
            if (lyricsMatches.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aucune correspondance dans les paroles pour « $query ».",
                            color = NocturneMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                return@LazyColumn
            }
            items(lyricsMatches, key = { "tab_lyr_${it.track.id}_${it.track.title}" }) { match ->
                val key = ReleaseClassifier.canonicalSongMatchKey(match.track.artist, match.track.title)
                val inLib = match.isLocalLibraryMatch ||
                    ReleaseClassifier.isTrackInKeySet(match.track.artist, match.track.title, downloadedKeys)
                LyricMatchCard(
                    match = match,
                    isInLibrary = inLib,
                    isQueued = taskByKey[key] != null,
                    onPlayAtLine = { onPlayLyricMatch(match) },
                    onViewFullLyrics = { previewingLyricMatch = match },
                    onDownload = { onDownloadSingle(match.track) }
                )
            }
            return@LazyColumn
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

        // 0. If lyric matches were also found on a multi-word phrase in "Tout", highlight top lyric hit!
        if (activeFilter == "all" && lyricsMatches.any { it.exactLyricVerified }) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Trouvé dans les paroles", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NocturneText)
                    Text(
                        text = "Voir tout",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NocturneAccent,
                        modifier = Modifier.clickable { activeFilter = "lyrics" }
                    )
                }
            }
            val topLyricHits = lyricsMatches.filter { it.exactLyricVerified }.take(2)
            items(topLyricHits, key = { "all_lyr_${it.track.id}_${it.track.title}" }) { match ->
                val key = ReleaseClassifier.canonicalSongMatchKey(match.track.artist, match.track.title)
                val inLib = match.isLocalLibraryMatch ||
                    ReleaseClassifier.isTrackInKeySet(match.track.artist, match.track.title, downloadedKeys)
                LyricMatchCard(
                    match = match,
                    isInLibrary = inLib,
                    isQueued = taskByKey[key] != null,
                    onPlayAtLine = { onPlayLyricMatch(match) },
                    onViewFullLyrics = { previewingLyricMatch = match },
                    onDownload = { onDownloadSingle(match.track) }
                )
            }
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
                val key = ReleaseClassifier.canonicalSongMatchKey(track.artist, track.title)
                val isPlayingRow = playerState.isPlaying && (
                    playerState.previewTrack?.contentKey == track.contentKey ||
                        playerState.currentTrack?.let { "${it.artist.lowercase().trim()}|${it.title.lowercase().trim()}" == track.contentKey } == true
                    )
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = ReleaseClassifier.isTrackInKeySet(track.artist, track.title, downloadedKeys),
                    activeTask = taskByKey[key],
                    isPreviewPlaying = isPlayingRow,
                    onPreviewToggle = { onPreviewTrack(track) },
                    onFindSimilar = onFindSimilar,
                    onAddExistingToPlaylist = onAddTrackToPlaylist?.let { cb -> { cb(track) } },
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }

        // 2. Albums section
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

        // 3. Artists section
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
private fun LyricMatchCard(
    match: LyricTrackMatch,
    isInLibrary: Boolean,
    isQueued: Boolean,
    onPlayAtLine: () -> Unit,
    onViewFullLyrics: () -> Unit,
    onDownload: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val timeBadge = match.matchedTimestampMs?.let { ms ->
        val totalSec = (ms / 1000L).toInt()
        String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(NocturneSurface)
            .border(
                1.dp,
                if (match.exactLyricVerified) NocturneAccent.copy(alpha = 0.38f) else NocturneLine2,
                RoundedCornerShape(15.dp)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArtwork(
                coverPath = "",
                coverUrl = match.track.coverUrl,
                fallbackName = match.track.title,
                size = 52.dp,
                cornerRadius = 10.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = match.track.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        match.track.artist.takeIf { it.isNotBlank() },
                        match.track.album.takeIf { it.isNotBlank() }
                    ).joinToString(" · "),
                    fontSize = 12.5.sp,
                    color = NocturneMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (match.syncedLyrics.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(NocturneAccent.copy(alpha = 0.15f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = ".LRC",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneAccent
                    )
                }
            }
        }

        if (match.matchedSnippet.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface2)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = "« ${match.matchedSnippet} »",
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                    color = NocturneText,
                    lineHeight = 19.sp
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable(onClick = onPlayAtLine)
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF0A0B0D),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (timeBadge != null) "Lire ($timeBadge)" else "Lire",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0A0B0D)
                    )
                }

                if (match.syncedLyrics.isNotBlank() || match.plainLyrics.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NocturneSurface2)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                            .clickable(onClick = onViewFullLyrics)
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = NocturneText2,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Paroles",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NocturneText2
                        )
                    }
                }

                if (match.geniusUrl.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BrandGenius.copy(alpha = 0.14f))
                            .border(1.dp, BrandGenius.copy(alpha = 0.40f), RoundedCornerShape(50))
                            .clickable {
                                runCatching { uriHandler.openUri(match.geniusUrl) }
                            }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Genius",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrandGenius
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = "Voir sur Genius.com",
                            tint = BrandGenius,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            if (isInLibrary) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(NocturneButtonGreen.copy(alpha = 0.16f))
                        .padding(horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = NocturneButtonGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Bibliothèque",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NocturneButtonGreen
                    )
                }
            } else if (!isQueued) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(NocturneButtonGreen)
                        .clickable(onClick = onDownload)
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Télécharger",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            } else {
                Text(
                    text = "En file…",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = NocturneAccent
                )
            }
        }
    }
}

@Composable
private fun SearchTipCard(
    badge: @Composable () -> Unit,
    title: String,
    body: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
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
