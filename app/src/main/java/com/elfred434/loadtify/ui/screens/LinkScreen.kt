package com.elfred434.loadtify.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import com.elfred434.loadtify.model.ReleaseClassifier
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.player.PlayerUiState
import com.elfred434.loadtify.ui.components.DowntifyChipsRow
import com.elfred434.loadtify.ui.components.DowntifyCollectionHero
import com.elfred434.loadtify.ui.components.DowntifyMediaTile
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.components.formatTotalLengthLabel
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneDanger
import com.elfred434.loadtify.ui.theme.NocturneLine
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneOnAccent
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2

/**
 * 1:1 port of Downtify's `LinkView.vue`:
 * Dedicated view for any Spotify / YouTube Music / Deezer / SoundCloud link (track, album,
 * playlist, artist) with per-track cover art, filters, multi-select, `Télécharger comme un album`,
 * and `Ajouter à mes playlists`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkScreen(
    isLoading: Boolean,
    errorMessage: String?,
    collection: ResolvedCollection?,
    downloadedKeys: Set<String>,
    downloadTasks: List<DownloadTaskEntity>,
    playlists: List<PlaylistWithTracks> = emptyList(),
    playerState: PlayerUiState,
    isWatched: Boolean = false,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadSelection: (List<ResolvedTrack>) -> Unit,
    onDownloadAllNew: (ResolvedCollection) -> Unit,
    onAddCollectionToPlaylists: (ResolvedCollection) -> Unit,
    onAddTrackToAnyPlaylist: ((ResolvedTrack) -> Unit)? = null,
    onToggleWatch: ((ResolvedCollection) -> Unit)? = null,
    onPlayMixedQueue: ((List<ResolvedTrack>, Int, Boolean) -> Unit)? = null,
    onPreviewTrack: (ResolvedTrack) -> Unit,
    onFindSimilar: (ResolvedTrack) -> Unit,
    onOpenAlbumCard: (ResolvedAlbumCard) -> Unit,
    onOpenParentAlbum: ((String, String) -> Unit)? = null
) {
    val context = LocalContext.current
    var activeFilter by remember(collection?.title) { mutableStateOf("all") }
    var selectedIds by remember(collection?.title) { mutableStateOf(setOf<String>()) }

    val taskByKey = remember(downloadTasks) {
        buildMap {
            for (t in downloadTasks) {
                put("${t.artist.lowercase().trim()}|${t.title.lowercase().trim()}", t)
                put(ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title), t)
            }
        }
    }

    fun trackKey(t: ResolvedTrack): String =
        ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title)

    fun isTrackInLibrary(t: ResolvedTrack): Boolean =
        ReleaseClassifier.isTrackInKeySet(t.artist, t.title, downloadedKeys)

    fun activeTaskFor(t: ResolvedTrack): DownloadTaskEntity? =
        taskByKey[trackKey(t)] ?: taskByKey["${t.artist.lowercase().trim()}|${t.title.lowercase().trim()}"]

    fun isTrackInQueue(t: ResolvedTrack): Boolean {
        val task = activeTaskFor(t) ?: return false
        return task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Back bar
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
                        .clickable(onClick = onBack)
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
                    Text("Retour", fontSize = 13.5.sp, color = NocturneMuted)
                }
            }
        }

        // 1. Loading skeleton (`LinkView.vue` lines 5-21)
        if (isLoading) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(184.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(NocturneSurface2),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = NocturneAccent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "Lecture du lien…",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = NocturneMuted
                    )
                }
            }
            return@LazyColumn
        }

        // 2. Error state (`LinkView.vue` lines 23-39)
        if (errorMessage != null && collection == null) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(NocturneDanger.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = NocturneDanger,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = errorMessage,
                        fontSize = 14.5.sp,
                        color = NocturneText,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NocturneSurface2)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = NocturneText, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Réessayer", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = NocturneText)
                    }
                }
            }
            return@LazyColumn
        }

        val col = collection ?: return@LazyColumn
        val allTracks = col.tracks
        val matchingLocalPlaylist = if (col.kind == "playlist") {
            val cleanUrl = col.sourceUrl.trim()
            val cleanName = col.title.trim()
            playlists.firstOrNull {
                (cleanUrl.isNotBlank() && it.playlist.sourceUrl.equals(cleanUrl, ignoreCase = true)) ||
                    it.playlist.name.equals(cleanName, ignoreCase = true)
            }
        } else null
        val inTargetPlaylistKeys = if (matchingLocalPlaylist != null) {
            matchingLocalPlaylist.tracks.flatMap {
                listOf(
                    "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}",
                    ReleaseClassifier.canonicalSongMatchKey(it.artist, it.title)
                )
            }.toSet()
        } else emptySet()

        fun isTrackInTargetPlaylist(t: ResolvedTrack): Boolean =
            col.kind == "playlist" && ReleaseClassifier.isTrackInKeySet(t.artist, t.title, inTargetPlaylistKeys)

        val inLibCount = allTracks.count { isTrackInLibrary(it) }
        val inQueueCount = allTracks.count { isTrackInQueue(it) }
        val newCount = allTracks.count { !isTrackInLibrary(it) && !isTrackInQueue(it) }
        val unlinkedExistingCount = if (col.kind == "playlist") {
            allTracks.count { isTrackInLibrary(it) && !isTrackInTargetPlaylist(it) }
        } else 0
        val totalDurationLabel = formatTotalLengthLabel(allTracks.sumOf { it.durationSec })

        val kicker = buildString {
            append(
                when (col.kind) {
                    "playlist" -> "Playlist"
                    "album" -> "Album"
                    "artist" -> "Artiste"
                    else -> "Titre simple"
                }
            )
            val provider = when (col.source.lowercase()) {
                "spotify" -> "Spotify"
                "youtube" -> "YouTube Music"
                "deezer" -> "Deezer"
                "soundcloud" -> "SoundCloud"
                else -> ""
            }
            if (provider.isNotBlank()) append(" · $provider")
        }

        val subtitle = listOfNotNull(
            col.subtitle.takeIf { it.isNotBlank() },
            col.releaseYear.takeIf { it.isNotBlank() },
            "${allTracks.size} titre${if (allTracks.size > 1) "s" else ""}",
            totalDurationLabel.takeIf { it.isNotBlank() }
        ).joinToString(" · ")

        val primaryTrack = allTracks.firstOrNull()
        val parentAlbumForSingle = if (col.kind == "track" && primaryTrack != null) {
            primaryTrack.album.trim().takeUnless { ReleaseClassifier.isSingleTitleMarker(it) }.orEmpty()
        } else ""

        // 3. CollectionHero (`LinkView.vue` lines 42-122)
        item {
            DowntifyCollectionHero(
                kicker = kicker,
                title = col.title,
                subtitle = subtitle,
                coverUrl = col.coverUrl,
                mosaicCovers = allTracks.map { it.coverUrl }.filter { it.isNotBlank() }.take(4),
                isRound = col.kind == "artist"
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (parentAlbumForSingle.isNotBlank() && primaryTrack != null) {
                        val trackPosSuffix = if (primaryTrack.trackNumber > 0) " · Piste ${primaryTrack.trackNumber}" else ""
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(NocturneAccent.copy(alpha = 0.14f))
                                .border(1.dp, NocturneAccent.copy(alpha = 0.45f), RoundedCornerShape(50))
                                .then(
                                    if (onOpenParentAlbum != null) {
                                        Modifier.clickable {
                                            onOpenParentAlbum(
                                                primaryTrack.albumArtist.ifBlank { primaryTrack.artist },
                                                parentAlbumForSingle
                                            )
                                        }
                                    } else Modifier
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Album,
                                contentDescription = null,
                                tint = NocturneAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Issu de l'album « $parentAlbumForSingle »$trackPosSuffix",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneAccent
                            )
                            if (onOpenParentAlbum != null) {
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ArrowOutward,
                                    contentDescription = null,
                                    tint = NocturneAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }

                    FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Play All / Shuffle (`LinkView.vue` mixed-queue playback!)
                    if (allTracks.isNotEmpty() && onPlayMixedQueue != null) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White)
                                .clickable { onPlayMixedQueue(allTracks, 0, false) }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF0A0B0D),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Lecture",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0A0B0D)
                            )
                        }
                        if (allTracks.size > 1) {
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(NocturneSurface2)
                                    .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                    .clickable { onPlayMixedQueue(allTracks, 0, true) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = NocturneText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Aléatoire",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NocturneText
                                )
                            }
                        }
                    }

                    // Primary Download / Link-Existing-to-Playlist button
                    if (newCount > 0 || unlinkedExistingCount > 0) {
                        val primaryLabel = when (col.kind) {
                            "playlist" -> when {
                                newCount == 0 ->
                                    "Ajouter $unlinkedExistingCount existant${if (unlinkedExistingCount > 1) "s" else ""} à la playlist"
                                unlinkedExistingCount > 0 ->
                                    "Télécharger $newCount + lier $unlinkedExistingCount existant${if (unlinkedExistingCount > 1) "s" else ""}"
                                newCount == allTracks.size ->
                                    "Télécharger la playlist (${allTracks.size})"
                                else ->
                                    "Télécharger $newCount nouveaux (Playlist)"
                            }
                            "album" -> if (newCount == allTracks.size) {
                                "Télécharger l’album (${allTracks.size})"
                            } else {
                                "Télécharger $newCount nouveaux (Album)"
                            }
                            "artist" -> "Tout télécharger ($newCount)"
                            else -> if (allTracks.size <= 1) {
                                "Télécharger le titre"
                            } else {
                                "Télécharger le single ($newCount)"
                            }
                        }
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneButtonGreen)
                                .clickable { onDownloadAllNew(col) }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (newCount == 0 && col.kind == "playlist") {
                                    Icons.AutoMirrored.Rounded.PlaylistAdd
                                } else {
                                    Icons.Rounded.Download
                                },
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = primaryLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    } else if (allTracks.isNotEmpty() && inQueueCount == 0) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = NocturneAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (col.kind == "playlist") {
                                    "Déjà dans cette playlist"
                                } else {
                                    "Tout est dans votre bibliothèque"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneAccent
                            )
                        }
                    }

                    // Secondary: `Ajouter à mes playlists` (`LinkView.vue` line 96)
                    if (col.kind == "playlist") {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneSurface2)
                                .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                .clickable { onAddCollectionToPlaylists(col) }
                                .padding(horizontal = 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = NocturneText,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Ajouter à mes playlists",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NocturneText
                            )
                        }
                    }

                    // Watch / Monitor toggle (`Suivre` / `Suivi` for playlists & artists)
                    if ((col.kind == "playlist" || col.kind == "artist") && onToggleWatch != null && col.sourceUrl.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (isWatched) NocturneAccent.copy(alpha = 0.16f) else NocturneSurface2)
                                .border(
                                    1.dp,
                                    if (isWatched) NocturneAccent.copy(alpha = 0.55f) else NocturneLine3,
                                    RoundedCornerShape(50)
                                )
                                .clickable { onToggleWatch(col) }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isWatched) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = if (isWatched) NocturneAccent else NocturneText,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isWatched) "Suivi" else "Suivre",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isWatched) NocturneAccent else NocturneText
                            )
                        }
                    }

                    // External source link (`Ouvrir dans Spotify/Deezer...`)
                    if (col.sourceUrl.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(50))
                                .background(NocturneSurface2)
                                .border(1.dp, NocturneLine3, RoundedCornerShape(50))
                                .clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(col.sourceUrl))
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowOutward,
                                contentDescription = "Ouvrir le lien externe",
                                tint = NocturneText2,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    }
                }
            }
        }

        // 4. Filter Chips + Multi-Select Toolbar (`LinkView.vue` lines 125-166)
        if (allTracks.size > 1) {
            item {
                val chips = buildList {
                    add("all" to "Tout (${allTracks.size})")
                    add("new" to "Nouveaux ($newCount)")
                    if (inLibCount > 0) add("lib" to "Dans la bibliothèque ($inLibCount)")
                    if (inQueueCount > 0) add("queue" to "Dans la file ($inQueueCount)")
                }
                DowntifyChipsRow(
                    chips = chips,
                    selectedKey = activeFilter,
                    onSelect = { activeFilter = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            val visibleTracks = allTracks.filter { t ->
                when (activeFilter) {
                    "new" -> !isTrackInLibrary(t) && !isTrackInQueue(t)
                    "lib" -> isTrackInLibrary(t)
                    "queue" -> isTrackInQueue(t)
                    else -> true
                }
            }
            val selectableNew = visibleTracks.filter { t ->
                val actionableExistingInPlaylist = col.kind == "playlist" && isTrackInLibrary(t) && !isTrackInTargetPlaylist(t)
                (!isTrackInLibrary(t) || actionableExistingInPlaylist) && !isTrackInQueue(t)
            }

            if (selectableNew.isNotEmpty()) {
                item {
                    val allSelected = selectableNew.all { selectedIds.contains(trackKey(it)) }
                    val pickedTracks = allTracks.filter { selectedIds.contains(trackKey(it)) }
                    val allPickedAlreadyLocal = pickedTracks.isNotEmpty() && pickedTracks.all { isTrackInLibrary(it) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selectedIds.isNotEmpty()) NocturneSurface else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (allSelected) NocturneAccent else Color.Transparent)
                                .border(
                                    1.5.dp,
                                    if (allSelected) NocturneAccent else NocturneLine3,
                                    RoundedCornerShape(5.dp)
                                )
                                .clickable {
                                    selectedIds = if (allSelected) {
                                        emptySet()
                                    } else {
                                        selectableNew.map { trackKey(it) }.toSet()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (allSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = NocturneOnAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (selectedIds.isEmpty()) {
                                "Tout sélectionner"
                            } else {
                                "${selectedIds.size} sélectionné${if (selectedIds.size > 1) "s" else ""}"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selectedIds.isNotEmpty()) NocturneText else NocturneMuted,
                            modifier = Modifier.weight(1f)
                        )

                        if (selectedIds.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NocturneButtonGreen)
                                    .clickable {
                                        val picked = allTracks.filter { selectedIds.contains(trackKey(it)) }
                                        onDownloadSelection(picked)
                                        selectedIds = emptySet()
                                    }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (allPickedAlreadyLocal && col.kind == "playlist") {
                                        Icons.AutoMirrored.Rounded.PlaylistAdd
                                    } else {
                                        Icons.Rounded.Download
                                    },
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (allPickedAlreadyLocal && col.kind == "playlist") {
                                        "Ajouter à la playlist"
                                    } else {
                                        "Télécharger la sélection"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable { selectedIds = emptySet() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Annuler",
                                    tint = NocturneMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Filtered Tracklist (each track shows its OWN individual release cover!)
        val visibleTracks = allTracks.filter { t ->
            when (activeFilter) {
                "new" -> !isTrackInLibrary(t) && !isTrackInQueue(t)
                "lib" -> isTrackInLibrary(t)
                "queue" -> isTrackInQueue(t)
                else -> true
            }
        }

        items(
            items = visibleTracks,
            key = { "${it.id}_${it.title}_${it.artist}" }
        ) { track ->
            val key = trackKey(track)
            val inLib = isTrackInLibrary(track)
            val inTargetPlaylist = isTrackInTargetPlaylist(track)
            val task = activeTaskFor(track)
            val canSelect = allTracks.size > 1 &&
                (!inLib || (col.kind == "playlist" && !inTargetPlaylist)) &&
                task == null

            val isRowPlaying = playerState.isPlaying && (
                playerState.previewTrack?.contentKey == track.contentKey ||
                    playerState.currentTrack?.let {
                        ReleaseClassifier.canonicalSongMatchKey(it.artist, it.title) == key
                    } == true
                )

            Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                ResolvedTrackRow(
                    track = track,
                    isDownloaded = inLib,
                    activeTask = task,
                    isPreviewPlaying = isRowPlaying,
                    selectable = canSelect,
                    selected = selectedIds.contains(key),
                    isInTargetPlaylist = inTargetPlaylist,
                    onToggleSelect = {
                        selectedIds = if (selectedIds.contains(key)) {
                            selectedIds - key
                        } else {
                            selectedIds + key
                        }
                    },
                    onPreviewToggle = {
                        val idxInVisible = visibleTracks.indexOfFirst { it.contentKey == track.contentKey }
                        if (onPlayMixedQueue != null && visibleTracks.size > 1 && idxInVisible >= 0) {
                            onPlayMixedQueue(visibleTracks, idxInVisible, false)
                        } else {
                            onPreviewTrack(track)
                        }
                    },
                    onFindSimilar = onFindSimilar,
                    onAddExistingToPlaylist = when {
                        col.kind == "playlist" -> ({ onDownloadSingle(track) })
                        onAddTrackToAnyPlaylist != null -> ({ onAddTrackToAnyPlaylist(track) })
                        else -> null
                    },
                    onDownload = { onDownloadSingle(track) }
                )
            }
        }

        // 6. Artist Discography (`col.albums`) when browsing an Artist link
        if (col.albums.isNotEmpty()) {
            item {
                Spacer(Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(1.dp)
                        .background(NocturneLine)
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Sorties & albums",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = NocturneText,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            items(col.albums.chunked(2)) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    pair.forEach { album ->
                        Box(modifier = Modifier.weight(1f)) {
                            DowntifyMediaTile(
                                title = album.title,
                                subtitle = listOf(album.artist, album.releaseYear)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                coverUrl = album.coverUrl,
                                typeBadge = ReleaseClassifier.releaseTypeBadgeLabel(album.recordType),
                                onClick = { onOpenAlbumCard(album) }
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
