package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.model.RankedStatItem
import com.elfred434.loadtify.model.StatsBucket
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyBorder
import com.elfred434.loadtify.ui.theme.DowntifyDanger
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary
import com.elfred434.loadtify.ui.theme.DowntifyWarning
import java.util.Locale

private fun formatBytesHuman(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.FRANCE, "%.2f Go", mb / 1024.0)
    } else {
        String.format(Locale.FRANCE, "%.1f Mo", mb)
    }
}

/**
 * Port of Downtify PR #772 (`frontend/src/views/StatsView.vue` + `downtify/account_stats.py`):
 * Timezone-aware listening & download statistics across 7d, 30d, 90d, 365d, and All-Time.
 */
@Composable
fun StatsScreen(
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val periodDays by vm.statsPeriodDays.collectAsState()
    val report by vm.statsReport.collectAsState()

    val periodChoices = listOf(
        7 to "7 jours",
        30 to "30 jours",
        90 to "90 jours",
        365 to "1 an",
        0 to "Tout"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Statistiques d'écoute & téléchargements", style = MaterialTheme.typography.titleLarge)
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(periodChoices) { (days, label) ->
                FilterChip(
                    selected = periodDays == days,
                    onClick = { vm.setStatsPeriodDays(days) },
                    label = { Text(label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // KPI Summary Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StatKpiCard(
                            label = "Écoutes",
                            value = report.totalPlays.toString(),
                            subtitle = "titres lus",
                            modifier = Modifier.weight(1f)
                        )
                        StatKpiCard(
                            label = "Temps d'écoute",
                            value = if (report.totalMinutesPlayed >= 60) {
                                "${report.totalMinutesPlayed / 60}h ${report.totalMinutesPlayed % 60}m"
                            } else {
                                "${report.totalMinutesPlayed} min"
                            },
                            subtitle = "sur la période",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StatKpiCard(
                            label = "Téléchargés",
                            value = report.downloadedTracksInPeriod.toString(),
                            subtitle = "nouveaux titres",
                            modifier = Modifier.weight(1f)
                        )
                        StatKpiCard(
                            label = "Volume ajouté",
                            value = formatBytesHuman(report.downloadedBytesInPeriod),
                            subtitle = "dans la bibliothèque",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Activity Bar Chart
            if (report.buckets.isNotEmpty()) {
                item {
                    StatsActivityChartCard(
                        buckets = report.buckets,
                        unitLabel = report.bucketUnit
                    )
                }
            }

            // Top Played Songs
            if (report.topSongs.isNotEmpty()) {
                item {
                    RankedStatsSection(
                        title = "Titres les plus écoutés",
                        items = report.topSongs,
                        unitSuffix = "écoute(s)"
                    )
                }
            }

            // Top Played Artists
            if (report.topPlayedArtists.isNotEmpty()) {
                item {
                    RankedStatsSection(
                        title = "Artistes les plus écoutés",
                        items = report.topPlayedArtists,
                        unitSuffix = "écoute(s)"
                    )
                }
            }

            // Top Downloaded Artists
            if (report.topDownloadedArtists.isNotEmpty()) {
                item {
                    RankedStatsSection(
                        title = "Artistes les plus téléchargés",
                        items = report.topDownloadedArtists,
                        unitSuffix = "titre(s)"
                    )
                }
            }

            if (report.totalPlays == 0 && report.downloadedTracksInPeriod == 0) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Aucune écoute ou téléchargement enregistré sur cette période.",
                            color = DowntifyTextSecondary
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun StatKpiCard(
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(label, fontSize = 12.sp, color = DowntifyTextSecondary)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = DowntifyAccent)
        Text(subtitle, fontSize = 11.sp, color = DowntifyTextSecondary)
    }
}

@Composable
private fun StatsActivityChartCard(
    buckets: List<StatsBucket>,
    unitLabel: String
) {
    val visible = if (buckets.size > 16) buckets.takeLast(16) else buckets
    val maxVal = visible.maxOfOrNull { maxOf(it.playCount, it.downloadsCount) }?.coerceAtLeast(1) ?: 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text("Activité par $unitLabel", style = MaterialTheme.typography.titleMedium)
        Text(
            "Vert : écoutes · Cyan : téléchargements",
            fontSize = 11.sp,
            color = DowntifyTextSecondary
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            visible.forEach { b ->
                val playFrac = (b.playCount.toFloat() / maxVal.toFloat()).coerceIn(0.04f, 1f)
                val dlFrac = (b.downloadsCount.toFloat() / maxVal.toFloat()).coerceIn(0.04f, 1f)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .width(6.dp)
                                .fillMaxHeight(if (b.playCount > 0) playFrac else 0.03f)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(if (b.playCount > 0) DowntifyAccent else DowntifyBorder)
                        )
                        Spacer(Modifier.width(2.dp))
                        Box(
                            modifier = Modifier
                                .width(6.dp)
                                .fillMaxHeight(if (b.downloadsCount > 0) dlFrac else 0.03f)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(if (b.downloadsCount > 0) Color(0xFF5CE1E6) else DowntifyBorder)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = b.label,
                        fontSize = 9.sp,
                        color = DowntifyTextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun RankedStatsSection(
    title: String,
    items: List<RankedStatItem>,
    unitSuffix: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        items.forEachIndexed { idx, entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${idx + 1}",
                    fontWeight = FontWeight.Bold,
                    color = DowntifyAccent,
                    modifier = Modifier.width(24.dp)
                )
                CoverArtwork(model = entry.artworkUrl, size = 42.dp, cornerRadius = 8.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.subtitle.isNotBlank()) {
                        Text(entry.subtitle, fontSize = 12.sp, color = DowntifyTextSecondary, maxLines = 1)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${entry.count} $unitSuffix", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DowntifyAccent)
                    if (entry.secondaryLabel.isNotBlank()) {
                        Text(entry.secondaryLabel, fontSize = 11.sp, color = DowntifyTextSecondary)
                    }
                }
            }
        }
    }
}

/**
 * Port of Downtify's:
 * - `StorageView.vue` + `StorageForecast.vue` (PR #738) + `disk_guard.py` (PR #736)
 * - `BrokenSection.vue` + `broken_songs.py` (PR #746 Doctor Broken Songs scanner & repair)
 * - `LowBitrateView.vue` (`low_bitrate.py` audio upgrade)
 * - `UpgradeView.vue` (`library_upgrade.py` + PR #752 ReplayGain / Lyrics / 1200px Cover backfill)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorAndStorageScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenTrash: () -> Unit
) {
    val activeTracks by vm.activeTracks.collectAsState()
    val docState by vm.doctorState.collectAsState()
    val settings by vm.settings.collectAsState()
    val pauseReason by vm.downloadManager.pauseReason.collectAsState()

    var tab by remember { mutableIntStateOf(0) } // 0=Storage, 1=Doctor Broken, 2=Low Bitrate, 3=Upgrade
    var doLyrics by remember { mutableStateOf(true) }
    var doCovers by remember { mutableStateOf(true) }
    var doReplayGain by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        vm.refreshStorageMetrics()
    }

    val forecast = remember(docState, activeTracks, settings.minFreeDiskMb) {
        vm.computeStorageForecast()
    }

    val lowBitrateTracks = remember(activeTracks, docState.lowBitrateThresholdKbps) {
        activeTracks.filter { !it.isLossless && it.bitrateKbps in 1 until docState.lowBitrateThresholdKbps }
    }

    val missingLyricsCount = remember(activeTracks) {
        activeTracks.count { it.syncedLyrics.isBlank() && it.plainLyrics.isBlank() }
    }
    val missingCoverCount = remember(activeTracks) {
        activeTracks.count { it.coverPath.isBlank() }
    }
    val missingReplayGainCount = remember(activeTracks) {
        activeTracks.count { !it.hasReplayGain }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Doctor, Qualité & Stockage", style = MaterialTheme.typography.titleLarge)
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val tabs = listOf(
                "Stockage" to Icons.Rounded.Storage,
                "Doctor Audio" to Icons.Rounded.HealthAndSafety,
                "Faible débit (${lowBitrateTracks.size})" to Icons.Rounded.GraphicEq,
                "Enrichir" to Icons.Rounded.AutoFixHigh
            )
            itemsIndexed(tabs) { idx, (label, icon) ->
                FilterChip(
                    selected = tab == idx,
                    onClick = { tab = idx },
                    leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) },
                    label = { Text(label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tab) {
                0 -> {
                    if (pauseReason.startsWith("Pause auto")) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(DowntifyWarning.copy(alpha = 0.16f))
                                    .border(1.dp, DowntifyWarning, RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Warning, null, tint = DowntifyWarning)
                                Spacer(Modifier.width(10.dp))
                                Text(pauseReason, color = DowntifyWarning, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Espace disque & Prévision", style = MaterialTheme.typography.titleMedium)
                            val usedRatio = if (forecast.totalBytes > 0L) {
                                ((forecast.totalBytes - forecast.freeBytes).toFloat() / forecast.totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            LinearProgressIndicator(
                                progress = { usedRatio },
                                color = if (usedRatio > 0.9f) DowntifyDanger else DowntifyAccent,
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                "Libre : ${formatBytesHuman(forecast.freeBytes)} sur ${formatBytesHuman(forecast.totalBytes)}",
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "• Bibliothèque hors-ligne (${activeTracks.size} titres) : ${formatBytesHuman(forecast.libraryBytes)}\n" +
                                    "• Cache de streaming : ${formatBytesHuman(forecast.streamCacheBytes)}\n" +
                                    "• Corbeille : ${formatBytesHuman(forecast.trashBytes)}\n" +
                                    "• Garde-fou auto-pause : ${if (settings.minFreeDiskMb > 0) "${settings.minFreeDiskMb} Mo" else "Désactivé"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DowntifyTextSecondary
                            )

                            // Storage Forecast (PR #738)
                            val forecastText = when {
                                forecast.steadyBytesPerDay <= 0L ->
                                    "Prévision : croissance stable négligeable — aucune saturation prévue."
                                forecast.estimatedDaysRemaining == null ->
                                    "Prévision : rythme moyen ${formatBytesHuman(forecast.steadyBytesPerDay)}/jour (hors pics d'import) — plus de 10 ans d'autonomie."
                                else ->
                                    "Prévision : au rythme régulier de ${formatBytesHuman(forecast.steadyBytesPerDay)}/jour, saturation estimée dans ~${forecast.estimatedDaysRemaining} jour(s)."
                            }
                            Text(forecastText, color = DowntifyAccent, fontSize = 13.sp, fontWeight = FontWeight.Medium)

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { vm.clearStreamCache() }) {
                                    Icon(Icons.Rounded.CleaningServices, null, Modifier.size(16.dp), tint = DowntifyAccent)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Vider le cache de streaming")
                                }
                                if (forecast.trashBytes > 0L) {
                                    OutlinedButton(onClick = onOpenTrash) {
                                        Text("Gérer la corbeille")
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Doctor — Scanner les morceaux corrompus", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Décode intégralement chaque piste de la bibliothèque avec FFmpeg pour détecter les fichiers manquants, tronqués ou illisibles, puis les retélécharge proprement.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DowntifyTextSecondary
                            )
                            if (docState.isScanningBroken) {
                                LinearProgressIndicator(
                                    progress = { docState.scanProgress },
                                    color = DowntifyAccent,
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                                )
                                Text("Analyse FFmpeg en cours… ${(docState.scanProgress * 100).toInt()}%", color = DowntifyAccent)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { vm.scanBrokenLibrarySongs() },
                                    enabled = !docState.isScanningBroken,
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Icon(Icons.Rounded.HealthAndSafety, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Lancer l'audit audio (${activeTracks.size})", fontWeight = FontWeight.Bold)
                                }
                                if (docState.brokenTracks.isNotEmpty()) {
                                    OutlinedButton(onClick = { vm.repairBrokenTracks(docState.brokenTracks) }) {
                                        Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp), tint = DowntifyAccent)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Tout réparer (${docState.brokenTracks.size})")
                                    }
                                }
                            }
                            if (docState.hasScannedBroken && docState.brokenTracks.isEmpty() && !docState.isScanningBroken) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = DowntifyAccent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tous vos fichiers audio sont intacts et décodables à 100%.", color = DowntifyAccent)
                                }
                            }
                        }
                    }

                    items(docState.brokenTracks, key = { it.track.id }) { broken ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArtwork(model = broken.track.bestArtworkModel, size = 46.dp, cornerRadius = 8.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(broken.track.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(broken.track.artist, fontSize = 12.sp, color = DowntifyTextSecondary)
                                Text(broken.reason, fontSize = 11.sp, color = DowntifyDanger)
                            }
                            OutlinedButton(onClick = { vm.repairBrokenTracks(listOf(broken)) }) {
                                Text("Réparer")
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Pistes à faible débit audio", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Repérez les morceaux encodés sous un débit cible et remplacez-les par un flux supérieur (protégé par overwrite_keep_better).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DowntifyTextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(160, 192, 256, 320).forEach { kbps ->
                                    FilterChip(
                                        selected = docState.lowBitrateThresholdKbps == kbps,
                                        onClick = { vm.setLowBitrateThreshold(kbps) },
                                        label = { Text("< $kbps kbps") }
                                    )
                                }
                            }
                            if (lowBitrateTracks.isNotEmpty()) {
                                Button(
                                    onClick = { vm.upgradeLowBitrateTracks(lowBitrateTracks) },
                                    colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                                ) {
                                    Text("Mettre à niveau ${lowBitrateTracks.size} titre(s)", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text("Aucun titre en dessous de ${docState.lowBitrateThresholdKbps} kbps.", color = DowntifyAccent)
                            }
                        }
                    }

                    items(lowBitrateTracks, key = { it.id }) { t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CoverArtwork(model = t.bestArtworkModel, size = 46.dp, cornerRadius = 8.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("${t.artist} · ${t.format} ${t.bitrateKbps} kbps", fontSize = 12.sp, color = DowntifyTextSecondary)
                            }
                            OutlinedButton(onClick = { vm.upgradeLowBitrateTracks(listOf(t)) }) {
                                Text("Améliorer")
                            }
                        }
                    }
                }

                3 -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Enrichir la bibliothèque existante", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Complète en tâche de fond vos fichiers déjà téléchargés sans retélécharger l'audio.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DowntifyTextSecondary
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = doLyrics, onCheckedChange = { doLyrics = it })
                                Text("Paroles synchronisées .lrc manquantes ($missingLyricsCount titres)")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = doCovers, onCheckedChange = { doCovers = it })
                                Text("Pochettes HD 1200×1200 manquantes ($missingCoverCount titres)")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = doReplayGain, onCheckedChange = { doReplayGain = it })
                                Text("Mesure & tags ReplayGain 2.0 / R128 ($missingReplayGainCount titres)")
                            }

                            if (docState.isUpgrading) {
                                LinearProgressIndicator(
                                    progress = { docState.upgradeProgress },
                                    color = DowntifyAccent,
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                                )
                                Text("Mise à niveau… ${(docState.upgradeProgress * 100).toInt()}%", color = DowntifyAccent)
                            }

                            docState.lastUpgradeSummary?.let { sum ->
                                Text(
                                    "Dernier enrichissement : +${sum.lyricsAdded} paroles · +${sum.coversUpgraded} pochettes · +${sum.replayGainTagged} ReplayGain",
                                    color = DowntifyAccent,
                                    fontSize = 13.sp
                                )
                            }

                            Button(
                                onClick = { vm.runLibraryUpgrade(doLyrics, doCovers, doReplayGain) },
                                enabled = !docState.isUpgrading && (doLyrics || doCovers || doReplayGain),
                                colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Lancer l'enrichissement", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}
