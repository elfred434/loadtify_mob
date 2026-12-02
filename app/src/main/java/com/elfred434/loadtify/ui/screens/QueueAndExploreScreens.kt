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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.QueueTaskEntity
import com.elfred434.loadtify.data.local.TaskState
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.PodcastShow
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.CatalogSongRow
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.ReplaceAudioDialog
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyDanger
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary
import com.elfred434.loadtify.ui.theme.DowntifyWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QueueScreen(vm: MainViewModel) {
    val tasks by vm.queueTasks.collectAsState()
    val isPaused by vm.downloadManager.isPaused.collectAsState()
    val pauseReason by vm.downloadManager.pauseReason.collectAsState()
    val playlists by vm.playlistsWithTracks.collectAsState()
    var taskForCustomAudio by remember { mutableStateOf<QueueTaskEntity?>(null) }
    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=Active, 2=Still Missing, 3=Completed

    val activeCount = tasks.count { it.status == TaskState.DOWNLOADING || it.status == TaskState.QUEUED }
    val failedCount = tasks.count { it.status == TaskState.FAILED }
    val stillMissingTasks = tasks.filter { it.status == TaskState.FAILED && it.stillMissing }
    val completedCount = tasks.count { it.status == TaskState.COMPLETED }
    // PR #713 Wanted count: missing expected tracks across playlists + stillMissing queue tasks
    val wantedFromPlaylists = playlists.sumOf { (it.playlist.expectedCount - it.tracks.size).coerceAtLeast(0) }
    val wantedTotal = maxOf(stillMissingTasks.size, wantedFromPlaylists)

    val visibleTasks = when (filterTab) {
        1 -> tasks.filter { it.status == TaskState.DOWNLOADING || it.status == TaskState.QUEUED }
        2 -> stillMissingTasks
        3 -> tasks.filter { it.status == TaskState.COMPLETED }
        else -> tasks
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("File de téléchargement", style = MaterialTheme.typography.headlineMedium)
            Text(
                "$activeCount actif(s) · $completedCount terminé(s) · $failedCount échec(s)" +
                    if (wantedTotal > 0) " · $wantedTotal recherché(s)" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = DowntifyTextSecondary
            )

            // PR #736 Disk Space Guard auto-pause warning banner
            if (isPaused && pauseReason.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DowntifyWarning.copy(alpha = 0.16f))
                        .border(1.dp, DowntifyWarning, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = DowntifyWarning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(pauseReason, fontSize = 12.sp, color = DowntifyWarning, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (isPaused) vm.downloadManager.resumeQueue() else vm.downloadManager.pauseQueue()
                    }
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = DowntifyAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPaused) "Reprendre" else "Pause")
                }
                if (failedCount > 0) {
                    OutlinedButton(onClick = { vm.downloadManager.retryAllFailed() }) {
                        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = DowntifyAccent)
                        Spacer(Modifier.width(4.dp))
                        Text("Tout relancer ($failedCount)")
                    }
                }
                OutlinedButton(onClick = { vm.downloadManager.clearFinishedTasks() }) {
                    Icon(Icons.Rounded.ClearAll, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Nettoyer")
                }
            }

            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tabs = listOf(
                    "Tous (${tasks.size})",
                    "Actifs ($activeCount)",
                    "Toujours manquants (${stillMissingTasks.size})",
                    "Terminés ($completedCount)"
                )
                itemsIndexed(tabs) { idx, label ->
                    FilterChip(
                        selected = filterTab == idx,
                        onClick = { filterTab = idx },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (visibleTasks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (filterTab == 2) "Aucune piste toujours manquante."
                    else "Aucun téléchargement dans cette vue.",
                    color = DowntifyTextSecondary
                )
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                items(visibleTasks, key = { it.taskId }) { task ->
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoverArtwork(model = task.coverUrl, size = 46.dp, cornerRadius = 8.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOf(task.artist, task.album).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DowntifyTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val statusColor = when (task.status) {
                                    TaskState.COMPLETED -> DowntifyAccent
                                    TaskState.FAILED -> DowntifyDanger
                                    else -> DowntifyTextSecondary
                                }
                                Text(
                                    text = if (task.status == TaskState.FAILED && task.errorMessage.isNotBlank()) {
                                        "Échec (${task.failureCount}×) : ${task.errorMessage}"
                                    } else {
                                        task.statusDetail
                                    },
                                    fontSize = 11.sp,
                                    color = statusColor,
                                    maxLines = 2
                                )
                            }

                            if (task.status == TaskState.DOWNLOADING || task.status == TaskState.QUEUED) {
                                IconButton(onClick = { vm.downloadManager.cancelTask(task.taskId) }) {
                                    Icon(Icons.Rounded.Cancel, contentDescription = "Annuler", tint = DowntifyDanger)
                                }
                            } else {
                                IconButton(onClick = { taskForCustomAudio = task }) {
                                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Source audio personnalisée", tint = DowntifyAccent)
                                }
                                IconButton(onClick = { vm.downloadManager.retryTask(task.taskId) }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Relancer", tint = DowntifyAccent)
                                }
                                if (filterTab == 2 && task.stillMissing) {
                                    IconButton(onClick = { vm.downloadManager.dismissStillMissing(task.taskId) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Ignorer", tint = DowntifyTextSecondary)
                                    }
                                }
                            }
                        }

                        // PR #725 `FailedBySource.vue`: Per-source attempt breakdown
                        val attempts = task.sourceAttempts
                        if (attempts.isNotEmpty() && task.status == TaskState.FAILED) {
                            Spacer(Modifier.height(8.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text("Détail par source audio :", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = DowntifyTextSecondary)
                                attempts.forEach { rec ->
                                    val c = when (rec.outcome) {
                                        "OK" -> DowntifyAccent
                                        "FAILED" -> DowntifyDanger
                                        else -> DowntifyTextSecondary
                                    }
                                    Text(
                                        text = "• ${rec.source} [${rec.outcome}] — ${rec.detail}",
                                        fontSize = 10.sp,
                                        color = c,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (task.status == TaskState.DOWNLOADING) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { task.progress.coerceIn(0.02f, 1f) },
                                color = DowntifyAccent,
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }
        }
    }

    taskForCustomAudio?.let { t ->
        ReplaceAudioDialog(
            trackTitle = t.title,
            initialValue = t.audioOverride,
            onConfirm = { customSrc -> vm.downloadManager.retryTask(t.taskId, customSrc) },
            onDismiss = { taskForCustomAudio = null }
        )
    }
}

@Composable
fun DiscoverChartsSimilarScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenAlbum: (CatalogAlbum) -> Unit,
    onOpenArtist: (CatalogArtist) -> Unit
) {
    val state by vm.discoverState.collectAsState()
    val settings by vm.settings.collectAsState()
    val library by vm.activeTracks.collectAsState()
    val queue by vm.queueTasks.collectAsState()

    var tab by remember { mutableIntStateOf(if (state.similarSeedArtist.isNotBlank()) 2 else 0) }
    var artistInput by remember(state.similarSeedArtist) { mutableStateOf(state.similarSeedArtist) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Découvrir, Charts & Similaires", style = MaterialTheme.typography.titleLarge)
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val labels = listOf("Top Pays (${settings.countryCode})", "Top Global", "Artistes Similaires")
            itemsIndexed(labels) { idx, l ->
                FilterChip(selected = tab == idx, onClick = { tab = idx }, label = { Text(l) })
            }
        }

        if (tab == 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val countries = listOf("FR", "BJ", "CI", "SN", "BE", "CA", "US", "GB")
                items(countries) { cc ->
                    FilterChip(
                        selected = settings.countryCode.equals(cc, true),
                        onClick = { vm.setCountryCode(cc) },
                        label = { Text(cc) }
                    )
                }
            }
        }

        if (tab == 2) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = artistInput,
                    onValueChange = { artistInput = it },
                    placeholder = { Text("Nom d'un artiste (ex: Damso, Suspect 95…)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.loadSimilarForArtist(artistInput) }),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { vm.loadSimilarForArtist(artistInput) },
                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                ) {
                    Text("Trouver", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (state.isLoading || state.isSimilarLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DowntifyAccent)
            }
            return
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
            when (tab) {
                0 -> {
                    itemsIndexed(state.countryTopSongs, key = { i, s -> "${s.id}_$i" }) { idx, song ->
                        CatalogSongRow(
                            song = song,
                            inLibraryTrack = vm.isSongInLibrary(song, library),
                            inQueueTask = vm.isSongInQueue(song, queue),
                            onPlayClick = { vm.playOrStreamSong(song) },
                            onDownloadClick = { vm.downloadCatalogSong(song) },
                            onFindSimilarClick = {
                                artistInput = song.primaryArtist
                                vm.loadSimilarForArtist(song.primaryArtist)
                                tab = 2
                            },
                            trackIndexBadge = idx + 1
                        )
                    }
                }
                1 -> {
                    if (state.topAlbums.isNotEmpty()) {
                        item {
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    "Top Albums",
                                    style = MaterialTheme.typography.titleLarge,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(state.topAlbums, key = { it.id }) { alb ->
                                        Column(
                                            modifier = Modifier
                                                .width(132.dp)
                                                .clickable { onOpenAlbum(alb) }
                                        ) {
                                            CoverArtwork(model = alb.coverUrl, size = 132.dp, cornerRadius = 12.dp)
                                            Spacer(Modifier.height(4.dp))
                                            Text(alb.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(alb.artist, fontSize = 12.sp, color = DowntifyTextSecondary, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(state.globalTopSongs, key = { i, s -> "${s.id}_$i" }) { idx, song ->
                        CatalogSongRow(
                            song = song,
                            inLibraryTrack = vm.isSongInLibrary(song, library),
                            inQueueTask = vm.isSongInQueue(song, queue),
                            onPlayClick = { vm.playOrStreamSong(song) },
                            onDownloadClick = { vm.downloadCatalogSong(song) },
                            trackIndexBadge = idx + 1
                        )
                    }
                }
                2 -> {
                    if (state.similarArtists.isNotEmpty()) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(state.similarArtists, key = { it.id }) { art ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.width(92.dp).clickable { onOpenArtist(art) }
                                    ) {
                                        CoverArtwork(model = art.photoUrl, size = 76.dp, cornerRadius = 38.dp)
                                        Spacer(Modifier.height(4.dp))
                                        Text(art.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    items(state.similarSongs, key = { it.id }) { song ->
                        CatalogSongRow(
                            song = song,
                            inLibraryTrack = vm.isSongInLibrary(song, library),
                            inQueueTask = vm.isSongInQueue(song, queue),
                            onPlayClick = { vm.playOrStreamSong(song) },
                            onDownloadClick = { vm.downloadCatalogSong(song) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WatchMonitorScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val items by vm.watchItems.collectAsState()
    var urlInput by remember { mutableStateOf("") }

    val unreadableCount = items.count { it.consecutiveReadFailures > 0 }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Surveillance (Watch)", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (items.isNotEmpty()) {
                OutlinedButton(onClick = { vm.syncAllWatchItems() }) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp), tint = DowntifyAccent)
                    Spacer(Modifier.width(4.dp))
                    Text("Tout sync")
                }
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                "Surveillez une playlist ou un artiste Spotify / Deezer / YouTube Music : suivi automatique des renommages, des nouvelles sorties inédites et des pochettes.",
                style = MaterialTheme.typography.bodyMedium,
                color = DowntifyTextSecondary
            )

            // PR #737 (`watch_reads.py`): Banner when watched playlists become private/unreadable
            if (unreadableCount > 0) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DowntifyDanger.copy(alpha = 0.14f))
                        .border(1.dp, DowntifyDanger, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Warning, null, tint = DowntifyDanger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "$unreadableCount élément(s) surveillé(s) inaccessible(s) (playlist devenue privée ou supprimée).",
                        fontSize = 12.sp,
                        color = DowntifyDanger
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text("https://open.spotify.com/playlist/… ou /artist/…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            vm.watchUrl(urlInput.trim())
                            urlInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                ) {
                    Text("Ajouter", fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
            items(items, key = { it.watchId }) { w ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoverArtwork(model = w.coverUrl, size = 54.dp, cornerRadius = 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(w.name, style = MaterialTheme.typography.titleMedium)
                            val kindLabel = if (w.kind == "ARTIST") "${w.lastKnownCount} sorties suivies" else "${w.lastKnownCount} titres suivis"
                            val newBadge = if (w.lastSyncedNewCount > 0) " · +${w.lastSyncedNewCount} nouveau(x)" else ""
                            Text(
                                "${w.kind} · $kindLabel$newBadge",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DowntifyTextSecondary
                            )
                            if (w.consecutiveReadFailures > 0) {
                                Text(
                                    "Inaccessible (${w.consecutiveReadFailures}×) : ${w.lastReadError}",
                                    fontSize = 11.sp,
                                    color = DowntifyDanger,
                                    maxLines = 2
                                )
                            }
                        }
                        IconButton(onClick = { vm.syncWatchItem(w) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Synchroniser", tint = DowntifyAccent)
                        }
                        IconButton(onClick = { vm.removeWatchItem(w.watchId) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Supprimer", tint = DowntifyTextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastsScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val state by vm.podcastState.collectAsState()
    val subs by vm.podcastSubs.collectAsState()
    val progressMap by vm.podcastProgressMap.collectAsState()

    val activeShow = state.activeShow
    if (activeShow != null) {
        val isSub = subs.any { it.feedUrl == activeShow.feedUrl }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                IconButton(onClick = { vm.closePodcastShow() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                }
                Text(activeShow.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { vm.togglePodcastSubscription(activeShow) }) {
                    Text(if (isSub) "Abonné ✓" else "S'abonner")
                }
            }

            if (state.isShowLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DowntifyAccent)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
                    items(state.activeEpisodes, key = { it.guid }) { ep ->
                        val savedProg = progressMap[ep.guid]
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.playPodcastEpisodeWithResume(ep, activeShow.feedUrl) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CoverArtwork(model = ep.showArtworkUrl, size = 48.dp, cornerRadius = 8.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (savedProg?.completed == true) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = "Écouté",
                                                tint = DowntifyAccent,
                                                modifier = Modifier.size(15.dp).padding(end = 4.dp)
                                            )
                                        }
                                        Text(ep.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    val subText = buildString {
                                        append(ep.pubDate)
                                        if (savedProg != null && !savedProg.completed && savedProg.positionMs > 3_000L) {
                                            append(" · Reprendre à ${savedProg.positionMs / 60_000L} min")
                                        } else if (savedProg?.completed == true) {
                                            append(" · Écouté")
                                        }
                                    }
                                    Text(subText, style = MaterialTheme.typography.bodyMedium, color = DowntifyTextSecondary)
                                }
                                IconButton(onClick = { vm.downloadPodcastEpisode(ep) }) {
                                    Icon(Icons.Rounded.Download, contentDescription = "Télécharger", tint = DowntifyAccent)
                                }
                            }
                            if (savedProg != null && savedProg.durationMs > 0L && !savedProg.completed && savedProg.positionMs > 0L) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (savedProg.positionMs.toFloat() / savedProg.durationMs.toFloat()).coerceIn(0f, 1f) },
                                    color = DowntifyAccent,
                                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Podcasts", style = MaterialTheme.typography.titleLarge)
        }

        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { vm.setPodcastQuery(it) },
                placeholder = { Text("Rechercher un podcast…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.searchPodcasts() }),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { vm.searchPodcasts() },
                colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
            ) {
                Text("Chercher", fontWeight = FontWeight.Bold)
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 110.dp)) {
            if (subs.isNotEmpty() && state.searchResults.isEmpty()) {
                item {
                    Text(
                        "Vos abonnements",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(subs, key = { it.feedUrl }) { sub ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                vm.openPodcastShow(
                                    PodcastShow(
                                        id = sub.feedUrl,
                                        title = sub.title,
                                        author = sub.author,
                                        feedUrl = sub.feedUrl,
                                        artworkUrl = sub.artworkUrl
                                    )
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArtwork(model = sub.artworkUrl, size = 56.dp, cornerRadius = 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sub.title, style = MaterialTheme.typography.titleMedium)
                            Text(sub.author, style = MaterialTheme.typography.bodyMedium, color = DowntifyTextSecondary)
                        }
                    }
                }
            }

            items(state.searchResults, key = { it.id }) { show ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.openPodcastShow(show) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverArtwork(model = show.artworkUrl, size = 56.dp, cornerRadius = 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(show.title, style = MaterialTheme.typography.titleMedium)
                        Text(show.author, style = MaterialTheme.typography.bodyMedium, color = DowntifyTextSecondary)
                    }
                }
            }
        }
    }
}
