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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.elfred434.loadtify.data.local.PodcastSubscriptionEntity
import com.elfred434.loadtify.data.local.WatchEntryEntity
import com.elfred434.loadtify.model.PodcastEpisodeItem
import com.elfred434.loadtify.model.PodcastShowCard
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyCollectionHero
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.formatDurationSec
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneDanger
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 1:1 port of Downtify's `MonitorView.vue` (`Suivis`):
 * Follow Spotify / Deezer / YouTube playlists & artists and sync new songs automatically in 1 tap.
 */
@Composable
fun MonitorScreen(
    watchedEntries: List<WatchEntryEntity>,
    isChecking: Boolean,
    onAddWatchUrl: (String) -> Unit,
    onCheckAllNow: () -> Unit,
    onOpenWatchedUrl: (String) -> Unit,
    onRemoveWatch: (Long) -> Unit
) {
    var urlInput by remember { mutableStateOf("") }
    val playlistsWatched = remember(watchedEntries) { watchedEntries.filter { it.kind != "artist" } }
    val artistsWatched = remember(watchedEntries) { watchedEntries.filter { it.kind == "artist" } }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        text = "Suivis",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "Surveillez vos playlists et artistes pour récupérer les nouveautés.",
                        fontSize = 13.5.sp,
                        color = NocturneMuted
                    )
                }

                if (watchedEntries.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NocturneButtonGreen)
                            .clickable(enabled = !isChecking, onClick = onCheckAllNow)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isChecking) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text("Vérifier", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }
            }
        }

        // Add URL input bar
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
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = NocturneFaint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (urlInput.isEmpty()) {
                            Text(
                                text = "Lien playlist ou artiste (Spotify, Deezer, YT)…",
                                fontSize = 13.sp,
                                color = NocturneFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            singleLine = true,
                            textStyle = TextStyle(color = NocturneText, fontSize = 13.sp),
                            cursorBrush = SolidColor(NocturneAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (urlInput.isNotBlank()) {
                                        onAddWatchUrl(urlInput)
                                        urlInput = ""
                                    }
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Button(
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            onAddWatchUrl(urlInput)
                            urlInput = ""
                        }
                    },
                    enabled = !isChecking && urlInput.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Suivre", modifier = Modifier.size(18.dp))
                }
            }
        }

        if (watchedEntries.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(NocturneSurface)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = NocturneAccent,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Aucun suivi actif",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Collez le lien d'une playlist ou d'un artiste ci-dessus, ou appuyez sur « Suivre » depuis n'importe quel aperçu de lien.",
                        fontSize = 13.sp,
                        color = NocturneMuted
                    )
                }
            }
            return@LazyColumn
        }

        if (playlistsWatched.isNotEmpty()) {
            item {
                Text(
                    text = "Playlists suivies (${playlistsWatched.size})",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText
                )
            }
            items(playlistsWatched, key = { it.watchId }) { entry ->
                WatchRowCard(
                    entry = entry,
                    onOpen = { onOpenWatchedUrl(entry.sourceUrl) },
                    onRemove = { onRemoveWatch(entry.watchId) }
                )
            }
        }

        if (artistsWatched.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Artistes suivis (${artistsWatched.size})",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText
                )
            }
            items(artistsWatched, key = { it.watchId }) { entry ->
                WatchRowCard(
                    entry = entry,
                    onOpen = { onOpenWatchedUrl(entry.sourceUrl) },
                    onRemove = { onRemoveWatch(entry.watchId) }
                )
            }
        }
    }
}

@Composable
private fun WatchRowCard(
    entry: WatchEntryEntity,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE) }
    val checkedLabel = if (entry.lastCheckedAt > 0L) {
        "Vérifié ${dateFmt.format(Date(entry.lastCheckedAt))}"
    } else "Non vérifié"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(NocturneSurface)
            .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArtwork(
            coverUrl = entry.coverUrl,
            fallbackName = entry.name,
            size = 50.dp,
            cornerRadius = 10.dp,
            isCircle = entry.kind == "artist"
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = NocturneText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val countWord = if (entry.kind == "artist") "sorties" else "titres"
            Text(
                text = "${entry.lastKnownCount} $countWord · $checkedLabel",
                fontSize = 12.sp,
                color = NocturneMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = "Supprimer le suivi",
                tint = NocturneDanger,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * 1:1 port of Downtify's `PodcastsView.vue`:
 * Search Apple Podcasts directory or paste an RSS feed, subscribe, and stream or download episodes!
 */
@Composable
fun PodcastsScreen(
    subscriptions: List<PodcastSubscriptionEntity>,
    searchResults: List<PodcastShowCard>,
    isSearching: Boolean,
    activeShow: PodcastShowCard?,
    activeEpisodes: List<PodcastEpisodeItem>,
    isLoadingEpisodes: Boolean,
    playerState: PlayerUiState,
    onSearch: (String) -> Unit,
    onOpenShow: (PodcastShowCard) -> Unit,
    onCloseShow: () -> Unit,
    onToggleSubscribe: (PodcastShowCard) -> Unit,
    onPlayEpisode: (PodcastEpisodeItem) -> Unit,
    onDownloadEpisode: (PodcastEpisodeItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val subscribedUrls = remember(subscriptions) { subscriptions.map { it.feedUrl }.toSet() }

    if (activeShow != null) {
        val isSub = subscribedUrls.contains(activeShow.feedUrl)
        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCloseShow)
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
                        Text("Podcasts", fontSize = 13.5.sp, color = NocturneMuted)
                    }
                }
            }

            item {
                DowntifyCollectionHero(
                    kicker = listOf("Podcast", activeShow.genre).filter { it.isNotBlank() }.joinToString(" · "),
                    title = activeShow.title,
                    subtitle = listOf(activeShow.author, "${activeEpisodes.size} épisodes")
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    coverUrl = activeShow.artworkUrl
                ) {
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isSub) NocturneAccent.copy(alpha = 0.16f) else NocturneButtonGreen)
                            .border(
                                1.dp,
                                if (isSub) NocturneAccent.copy(alpha = 0.55f) else Color.Transparent,
                                RoundedCornerShape(50)
                            )
                            .clickable { onToggleSubscribe(activeShow) }
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isSub) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            tint = if (isSub) NocturneAccent else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isSub) "Abonné" else "S'abonner",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSub) NocturneAccent else Color.White
                        )
                    }
                }
            }

            if (isLoadingEpisodes) {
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
                items(activeEpisodes, key = { it.guid }) { ep ->
                    val epKey = ep.toResolvedTrack().contentKey
                    val playing = playerState.previewTrack?.contentKey == epKey && playerState.isPlaying
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(14.dp))
                            .clickable { onPlayEpisode(ep) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArtwork(
                            coverUrl = ep.artworkUrl.ifBlank { activeShow.artworkUrl },
                            fallbackName = ep.title,
                            size = 48.dp,
                            cornerRadius = 10.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ep.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (playing) NocturneAccent else NocturneText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            val meta = listOfNotNull(
                                ep.publishedLabel.takeIf { it.isNotBlank() },
                                formatDurationSec(ep.durationSec).takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(text = meta, fontSize = 11.5.sp, color = NocturneMuted)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(NocturneSurface2)
                                .clickable { onPlayEpisode(ep) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Écouter l'épisode",
                                tint = NocturneAccent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(NocturneSurface2)
                                .clickable { onDownloadEpisode(ep) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Télécharger l'épisode",
                                tint = NocturneText,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column {
                Text(
                    text = "Podcasts",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = "Recherchez une émission ou collez l'URL d'un flux RSS.",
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
                        if (query.isEmpty()) {
                            Text(
                                text = "Nom d'un podcast ou URL RSS…",
                                fontSize = 13.5.sp,
                                color = NocturneFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(NocturneAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Button(
                    onClick = { onSearch(query) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NocturneButtonGreen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(Icons.Rounded.Podcasts, contentDescription = "Chercher", modifier = Modifier.size(18.dp))
                }
            }
        }

        if (subscriptions.isNotEmpty() && searchResults.isEmpty()) {
            item {
                Text(
                    text = "Vos abonnements (${subscriptions.size})",
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText
                )
            }
            items(subscriptions.chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { sub ->
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = sub.title,
                                subtitle = sub.author,
                                coverUrl = sub.artworkUrl,
                                typeBadge = "Podcast",
                                onClick = {
                                    onOpenShow(
                                        PodcastShowCard(
                                            feedUrl = sub.feedUrl,
                                            title = sub.title,
                                            author = sub.author,
                                            artworkUrl = sub.artworkUrl
                                        )
                                    )
                                }
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (isSearching) {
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
        } else if (searchResults.isNotEmpty()) {
            item {
                Text(
                    text = "Résultats (${searchResults.size})",
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText
                )
            }
            items(searchResults.chunked(2)) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { show ->
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = show.title,
                                subtitle = show.author,
                                coverUrl = show.artworkUrl,
                                typeBadge = show.genre.ifBlank { "Podcast" },
                                onClick = { onOpenShow(show) }
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
