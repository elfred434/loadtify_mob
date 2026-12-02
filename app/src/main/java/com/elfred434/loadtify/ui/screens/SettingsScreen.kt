package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.model.AppThemeMode
import com.elfred434.loadtify.model.ArtworkPreference
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.CookiesHealthChecker
import com.elfred434.loadtify.model.CookiesHealthState
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyDanger
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary
import com.elfred434.loadtify.ui.theme.DowntifyWarning
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenDoctor: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenTrash: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsState()
    val updateState by vm.updateState.collectAsState()
    val engineStatus by vm.downloadManager.engineStatus.collectAsState()
    val activeTracks by vm.activeTracks.collectAsState()
    val trashTracks by vm.trashTracks.collectAsState()

    var cookiesDraft by remember(settings.youtubeCookies) { mutableStateOf(settings.youtubeCookies) }
    var geniusDraft by remember(settings.customGeniusToken) { mutableStateOf(settings.customGeniusToken) }
    val certShort = remember { AppUpdater.installedSignatureSha256(context).take(23) + "…" }
    val totalLibraryMb = remember(activeTracks) {
        activeTracks.sumOf { it.fileSizeBytes } / (1024.0 * 1024.0)
    }
    val cookiesHealth = remember(cookiesDraft) {
        CookiesHealthChecker.inspect(cookiesDraft)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Paramètres & Mise à jour", style = MaterialTheme.typography.titleLarge)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Self-Update Card (`AppUpdater.kt` preserved)
            item {
                SettingsCard(title = "Mise à jour Loadtify (GitHub Releases)") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Verified, null, tint = DowntifyAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Version installée : v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "Signature X.509 : $certShort",
                        fontSize = 11.sp,
                        color = DowntifyTextSecondary
                    )
                    if (updateState.statusMessage.isNotBlank()) {
                        Text(
                            text = updateState.statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (updateState.availableRelease != null) DowntifyAccent else DowntifyTextSecondary
                        )
                    }
                    if (updateState.isDownloadingApk) {
                        LinearProgressIndicator(
                            progress = { (updateState.downloadProgress / 100f).coerceIn(0f, 1f) },
                            color = DowntifyAccent,
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { vm.checkForAppUpdates(context, silentWhenUpToDate = false) },
                            enabled = !updateState.isChecking && !updateState.isDownloadingApk
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(18.dp), tint = DowntifyAccent)
                            Spacer(Modifier.width(6.dp))
                            Text("Vérifier")
                        }

                        val rel = updateState.availableRelease
                        if (rel != null) {
                            Button(
                                onClick = { vm.downloadAndInstallUpdate(context, rel) },
                                enabled = !updateState.isDownloadingApk,
                                colors = ButtonDefaults.buttonColors(containerColor = DowntifyAccent, contentColor = Color.Black)
                            ) {
                                Text("Installer ${rel.tagName}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 2. Theme Mode (`PR #727` Dark / Grey / AMOLED)
            item {
                SettingsCard(title = "Apparence & Thème") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }

            // 3. Audio Format, Integrity, Quality Guard & ReplayGain (`PR #751`, `PR #752`, `PR #755`)
            item {
                SettingsCard(title = "Format audio, Qualité & ReplayGain") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = settings.audioFormat == fmt,
                                onClick = { vm.setAudioFormat(fmt) },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                    Text(
                        settings.audioFormat.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowntifyTextSecondary
                    )

                    SettingsToggleRow(
                        title = "Vérification d'intégrité par décodage FFmpeg",
                        subtitle = "Décode chaque téléchargement une fois avant de l'accepter dans la bibliothèque",
                        checked = settings.verifyAudioIntegrity,
                        onCheckedChange = { vm.setVerifyAudioIntegrity(it) }
                    )
                    SettingsToggleRow(
                        title = "Ne remplacer qu'avec un audio égal ou meilleur",
                        subtitle = "Conserve un fichier lossless ou de meilleur débit lors d'un retéléchargement",
                        checked = settings.keepBetterAudioOnly,
                        onCheckedChange = { vm.setKeepBetterAudioOnly(it) }
                    )
                    SettingsToggleRow(
                        title = "Écrire les tags ReplayGain 2.0 / Opus R128",
                        subtitle = "Mesure l'intensité EBU R128 (-18 LUFS / -23 LUFS) dans les métadonnées",
                        checked = settings.writeReplayGainTags,
                        onCheckedChange = { vm.setWriteReplayGainTags(it) }
                    )
                    SettingsToggleRow(
                        title = "Normaliser le volume de lecture",
                        subtitle = "Ajuste automatiquement le niveau sonore d'après la mesure ReplayGain",
                        checked = settings.normalizePlaybackLoudness,
                        onCheckedChange = { vm.setNormalizePlaybackLoudness(it) }
                    )
                }
            }

            // 4. Artwork Source (`downtify/cover_sources.py`)
            item {
                SettingsCard(title = "Source des pochettes individuelles") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArtworkPreference.entries.forEach { pref ->
                            FilterChip(
                                selected = settings.artworkPreference == pref,
                                onClick = { vm.setArtworkPref(pref) },
                                label = { Text(pref.label) }
                            )
                        }
                    }
                    Text(
                        "Mesure la résolution réelle des pochettes (YouTube Music 1200px, iTunes 1200px, Deezer 1000px, Spotify 640px) et n'utilise jamais la couverture d'une playlist.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DowntifyTextSecondary
                    )
                }
            }

            // 5. Duration Ceiling, Concurrency & Disk Space Guard (`PR #705`, `PR #736`)
            item {
                SettingsCard(title = "Plafond de durée, Parallélisme & Garde-fou Disque") {
                    Text("Durée maximale d'une piste :", fontWeight = FontWeight.Medium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10 to "10 min", 15 to "15 min", 30 to "30 min", 0 to "Jusqu'à 6h").forEach { (minVal, label) ->
                            FilterChip(
                                selected = settings.maxTrackDurationMinutes == minVal,
                                onClick = { vm.setMaxDurationMin(minVal) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Text("Téléchargements simultanés :", fontWeight = FontWeight.Medium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3, 4).forEach { n ->
                            FilterChip(
                                selected = settings.concurrentDownloads == n,
                                onClick = { vm.setConcurrentDownloads(n) },
                                label = { Text("$n×") }
                            )
                        }
                    }
                    Text("Pause automatique si l'espace libre descend sous :", fontWeight = FontWeight.Medium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Désactivé", 250 to "250 Mo", 500 to "500 Mo", 1024 to "1 Go").forEach { (mbVal, label) ->
                            FilterChip(
                                selected = settings.minFreeDiskMb == mbVal,
                                onClick = { vm.setMinFreeDiskMb(mbVal) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // 6. Filesystem Organization, LRC, M3U & Auto Watch Sync
            item {
                SettingsCard(title = "Dossiers Music/Loadtify, .lrc, .m3u & Surveillance") {
                    SettingsToggleRow(
                        title = "Exporter vers Music/Loadtify/{Artiste}/{Album}/",
                        subtitle = "Réutilise les dossiers existants sans sensibilité à la casse",
                        checked = settings.exportPublicMusicFolder,
                        onCheckedChange = { vm.setExportPublicMusic(it) }
                    )
                    SettingsToggleRow(
                        title = "Enregistrer les paroles synchronisées (.lrc)",
                        subtitle = "LRCLIB + NetEase côte à côte avec l'audio",
                        checked = settings.saveSyncedLrcSidecar,
                        onCheckedChange = { vm.setSaveLrc(it) }
                    )
                    SettingsToggleRow(
                        title = "Vérifier automatiquement les éléments surveillés",
                        subtitle = "Synchronisation planifiée avec budget temps maîtrisé au démarrage",
                        checked = settings.autoSyncWatchesOnStart,
                        onCheckedChange = { vm.setAutoSyncWatchesOnStart(it) }
                    )
                }
            }

            // 7. yt-dlp Auto-Update & YouTube Cookies Health (`PR #733`, `PR #707`)
            item {
                SettingsCard(title = "Moteur yt-dlp & Cookies YouTube") {
                    Text("État : $engineStatus", color = DowntifyAccent, fontWeight = FontWeight.SemiBold)
                    SettingsToggleRow(
                        title = "Mettre à jour yt-dlp automatiquement",
                        subtitle = "Vérification quotidienne + mise à jour d'urgence si YouTube change ses pages",
                        checked = settings.autoUpdateYtDlp,
                        onCheckedChange = { vm.setAutoUpdateYtDlp(it) }
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                vm.downloadManager.updateYtDlpNightly()
                                    .onSuccess { vm.emitToast(it) }
                            }
                        }
                    ) {
                        Text("Mettre à jour yt-dlp maintenant (Nightly)")
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = cookiesDraft,
                        onValueChange = { cookiesDraft = it },
                        label = { Text("cookies.txt YouTube (optionnel, pistes restreintes par âge)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val healthColor = when (cookiesHealth.state) {
                        CookiesHealthState.VALID_AUTHENTICATED -> DowntifyAccent
                        CookiesHealthState.SIGNED_OUT, CookiesHealthState.EXPIRED -> DowntifyWarning
                        CookiesHealthState.NOT_CONFIGURED -> DowntifyTextSecondary
                    }
                    Text(cookiesHealth.messageFr, fontSize = 12.sp, color = healthColor)
                    OutlinedButton(onClick = { vm.setYoutubeCookies(cookiesDraft) }) {
                        Text("Enregistrer cookies.txt")
                    }
                }
            }

            // 8. Doctor, Stats, Trash & Genius Token
            item {
                SettingsCard(title = "Doctor, Statistiques, Corbeille & Jeton Genius") {
                    Text(
                        "Bibliothèque : ${activeTracks.size} titres (${String.format(Locale.FRANCE, "%.1f", totalLibraryMb)} Mo) · Corbeille : ${trashTracks.size} titres",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenDoctor) {
                            Icon(Icons.Rounded.HealthAndSafety, null, Modifier.size(16.dp), tint = DowntifyAccent)
                            Spacer(Modifier.width(6.dp))
                            Text("Doctor & Stockage")
                        }
                        OutlinedButton(onClick = onOpenStats) {
                            Icon(Icons.Rounded.BarChart, null, Modifier.size(16.dp), tint = DowntifyAccent)
                            Spacer(Modifier.width(6.dp))
                            Text("Statistiques")
                        }
                        OutlinedButton(onClick = onOpenTrash) {
                            Text("Corbeille (${trashTracks.size})")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = geniusDraft,
                        onValueChange = { geniusDraft = it },
                        label = { Text("Jeton d'accès Genius personnalisé (optionnel)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = { vm.setCustomGeniusToken(geniusDraft) }) {
                        Text("Enregistrer le jeton Genius")
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = DowntifyTextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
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
        content()
    }
}
