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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.data.local.UserSettings
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.ui.UpdateUiState
import com.elfred434.loadtify.ui.theme.EmeraldPrimary
import com.elfred434.loadtify.ui.theme.SurfaceElevated
import com.elfred434.loadtify.ui.theme.SurfaceHighlight
import com.elfred434.loadtify.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: UserSettings,
    updateState: UpdateUiState,
    ytDlpVersion: String,
    onSelectFormat: (AudioFormat) -> Unit,
    onToggleAutoLyrics: (Boolean) -> Unit,
    onToggleExportPublicMusic: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onUpdateYtDlpEngine: () -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Paramètres & Mises à jour", style = MaterialTheme.typography.headlineMedium)
        }

        // Conflict-Free GitHub Releases In-App Updater Card
        item {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = EmeraldPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Mises à jour sans conflit (GitHub Releases)",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Version installée : v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})\n" +
                            "Package : ${BuildConfig.APPLICATION_ID}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Security,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "SHA-256 : ${updateState.signatureSha256.take(29)}…",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = TextSecondary
                        )
                    }

                    if (!updateState.statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = updateState.statusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldPrimary
                        )
                    }

                    val rel = updateState.availableRelease
                    if (rel != null) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = SurfaceHighlight,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = rel.title,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldPrimary
                                )
                                if (rel.notes.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = rel.notes.take(400),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }
                                if (rel.selectedAsset != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "APK compatible : ${rel.selectedAsset.name}",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    if (updateState.isDownloading) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (updateState.downloadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = EmeraldPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Téléchargement : ${updateState.downloadProgress.toInt()}%",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            enabled = !updateState.isChecking && !updateState.isDownloading,
                            onClick = onCheckUpdatesNow,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = EmeraldPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Vérifier")
                        }

                        if (rel != null && rel.selectedAsset != null) {
                            Button(
                                enabled = !updateState.isDownloading,
                                onClick = onDownloadAndInstallUpdate,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Installer v${rel.versionName}")
                            }
                        }
                    }
                }
            }
        }

        // Audio Format Picker
        item {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Format audio de téléchargement", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    AudioFormat.entries.forEach { fmt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectFormat(fmt) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.audioFormat == fmt,
                                onClick = { onSelectFormat(fmt) },
                                colors = RadioButtonDefaults.colors(selectedColor = EmeraldPrimary)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(fmt.label, fontWeight = FontWeight.Medium)
                                Text(fmt.subtitle, fontSize = 12.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Toggles
        item {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SettingSwitchRow(
                        title = "Paroles synchronisées automatiques",
                        subtitle = "Récupère et intègre les paroles .lrc depuis LRCLIB au téléchargement",
                        checked = settings.autoFetchLyrics,
                        onCheckedChange = onToggleAutoLyrics
                    )
                    SettingSwitchRow(
                        title = "Exporter dans Musique/Loadtify",
                        subtitle = "Rend les fichiers téléchargés visibles dans les autres lecteurs du téléphone",
                        checked = settings.exportToPublicMusic,
                        onCheckedChange = onToggleExportPublicMusic
                    )
                    SettingSwitchRow(
                        title = "Vérifier les mises à jour au démarrage",
                        subtitle = "Interroge automatiquement le dépôt GitHub elfred434/loadtify_mob",
                        checked = settings.autoCheckUpdates,
                        onCheckedChange = onToggleAutoCheckUpdates
                    )
                }
            }
        }

        // Embedded Extractor Engine Maintenance
        item {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Build, contentDescription = null, tint = EmeraldPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Moteur d'extraction audio embarqué", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Version yt-dlp actuelle : $ytDlpVersion\n" +
                            "Si YouTube modifie sa protection anti-bot, mettez à jour le binaire yt-dlp directement sur le téléphone sans réinstaller l'application.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onUpdateYtDlpEngine,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Mettre à jour le moteur yt-dlp (Nightly)")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, fontSize = 12.sp, color = TextSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
