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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.elfred434.loadtify.data.remote.GeniusClient
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.data.local.UserSettings
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.MissingLyricsScanState
import com.elfred434.loadtify.ui.UpdateUiState
import com.elfred434.loadtify.ui.components.DowntifyLogoMark
import com.elfred434.loadtify.ui.components.SourceBrandBadge
import com.elfred434.loadtify.ui.theme.BrandGenius
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneRaised
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText

@Composable
fun SettingsScreen(
    settings: UserSettings,
    tracksCount: Int,
    missingLyricsCount: Int = 0,
    missingLyricsScanState: MissingLyricsScanState = MissingLyricsScanState(),
    ytDlpVersion: String,
    updateState: UpdateUiState,
    onSelectFormat: (AudioFormat) -> Unit,
    onToggleAutoLyrics: (Boolean) -> Unit,
    onToggleLyricsSyncedOnly: (Boolean) -> Unit = {},
    onSaveGeniusToken: (String) -> Unit = {},
    onScanMissingLyrics: () -> Unit = {},
    onToggleExportPublicMusic: (Boolean) -> Unit,
    onUpdateYtDlpEngine: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    val availableRelease = updateState.availableRelease
    val uriHandler = LocalUriHandler.current
    var geniusTokenInput by remember(settings.geniusAccessToken) {
        mutableStateOf(settings.geniusAccessToken)
    }
    var showGeniusToken by remember { mutableStateOf(false) }
    val hasGithubGeniusSecret = remember { GeniusClient.hasBuildSecretToken() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneBg)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Paramètres",
                fontSize = 27.sp,
                fontWeight = FontWeight.ExtraBold,
                color = NocturneText,
                letterSpacing = (-0.7).sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Qualité audio, paroles, moteur autonome et mises à jour",
                fontSize = 13.sp,
                color = NocturneMuted
            )
        }

        // 1. In-App Update Card (`GitHub Releases`)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NocturneSurface)
                    .border(
                        1.dp,
                        if (availableRelease != null) NocturneAccent.copy(alpha = 0.5f) else NocturneLine2,
                        RoundedCornerShape(16.dp)
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mises à jour de l'application",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = NocturneText
                        )
                        Text(
                            text = "Version installée : v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                }

                if (availableRelease != null) {
                    Text(
                        text = "Nouvelle version disponible : ${availableRelease.tagName}",
                        fontWeight = FontWeight.SemiBold,
                        color = NocturneAccent,
                        fontSize = 13.5.sp
                    )
                    if (availableRelease.notes.isNotBlank()) {
                        Text(
                            text = availableRelease.notes.take(280),
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                    if (updateState.isDownloading) {
                        LinearProgressIndicator(
                            progress = { (updateState.downloadProgress / 100f).coerceIn(0.02f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = NocturneAccent,
                            trackColor = NocturneRaised
                        )
                    }
                    Button(
                        enabled = !updateState.isDownloading,
                        onClick = onInstallUpdate,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NocturneButtonGreen,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (updateState.isDownloading) {
                                "Téléchargement… ${updateState.downloadProgress.toInt()}%"
                            } else {
                                "Télécharger et installer ${availableRelease.tagName}"
                            }
                        )
                    }
                } else {
                    if (!updateState.statusMessage.isNullOrBlank()) {
                        Text(
                            text = updateState.statusMessage,
                            fontSize = 12.5.sp,
                            color = NocturneAccent
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NocturneSurface2)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                            .clickable(enabled = !updateState.isChecking, onClick = onCheckUpdates),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = NocturneAccent
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = NocturneText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Vérifier les mises à jour sur GitHub",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = NocturneText
                            )
                        }
                    }
                }
            }
        }

        // 2. Audio Format Selection Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.HighQuality, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Format audio de téléchargement",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = NocturneText
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioFormat.entries.forEach { fmt ->
                        val active = settings.audioFormat == fmt
                        NocturneOptionPill(
                            text = fmt.id.uppercase(),
                            active = active,
                            onClick = { onSelectFormat(fmt) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "${settings.audioFormat.label} — ${settings.audioFormat.subtitle}",
                    fontSize = 12.sp,
                    color = NocturneMuted
                )
            }
        }

        // 3. Synced Lyrics & Public Music Folder Toggles
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Paroles automatiques au téléchargement",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = NocturneText
                        )
                        Text(
                            "Recherche les paroles via LRCLIB, Genius.com, Kugou et NetEase.",
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                    Switch(
                        checked = settings.autoFetchLyrics,
                        onCheckedChange = onToggleAutoLyrics,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocturneButtonGreen
                        )
                    )
                }

                HorizontalDivider(color = NocturneLine2)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Paroles synchronisées uniquement (.lrc)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = NocturneText
                        )
                        Text(
                            "Ignore les paroles en texte brut sans horodatage lors de la recherche auto.",
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                    Switch(
                        checked = settings.lyricsSyncedOnly,
                        onCheckedChange = onToggleLyricsSyncedOnly,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocturneButtonGreen
                        )
                    )
                }

                HorizontalDivider(color = NocturneLine2)

                // Batch Missing Lyrics Scanner (`UpgradeView.vue` "Analyser et trouver les paroles")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Paroles manquantes dans la bibliothèque",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = NocturneText
                            )
                            Text(
                                text = if (missingLyricsCount == 0) {
                                    "Tous vos titres disposent déjà de paroles !"
                                } else {
                                    "$missingLyricsCount titre(s) sans paroles détecté(s)"
                                },
                                fontSize = 12.sp,
                                color = if (missingLyricsCount == 0) NocturneAccent else NocturneMuted
                            )
                        }
                    }

                    if (missingLyricsScanState.isScanning) {
                        val frac = if (missingLyricsScanState.total > 0) {
                            missingLyricsScanState.processed.toFloat() / missingLyricsScanState.total.toFloat()
                        } else 0f
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            color = NocturneAccent,
                            trackColor = NocturneSurface2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Text(
                            text = "${missingLyricsScanState.processed}/${missingLyricsScanState.total} · ${missingLyricsScanState.added} trouvée(s) · ${missingLyricsScanState.currentTitle}",
                            fontSize = 11.5.sp,
                            color = NocturneMuted,
                            maxLines = 1
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (missingLyricsCount > 0 && !missingLyricsScanState.isScanning) NocturneButtonGreen else NocturneSurface2)
                            .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                            .clickable(
                                enabled = !missingLyricsScanState.isScanning && tracksCount > 0,
                                onClick = onScanMissingLyrics
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (missingLyricsScanState.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = NocturneAccent
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Lyrics,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = if (missingLyricsScanState.isScanning) {
                                    "Analyse en cours…"
                                } else {
                                    "Analyser et trouver les paroles"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }

                HorizontalDivider(color = NocturneLine2)

                // Genius.com Status & Optional Client Access Token (`api.genius.com`)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SourceBrandBadge("genius")
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (hasGithubGeniusSecret) {
                                    "Genius.com (Secret GitHub actif)"
                                } else {
                                    "Genius.com (actif sans clé)"
                                },
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = NocturneText
                            )
                            Text(
                                text = "Les clés sensibles peuvent être définies dans GitHub Secrets ou masquées ci-dessous.",
                                fontSize = 12.sp,
                                color = NocturneMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(NocturneSurface2)
                                .border(1.dp, NocturneLine3, RoundedCornerShape(9.dp))
                                .padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (geniusTokenInput.isEmpty()) {
                                    Text(
                                        text = if (hasGithubGeniusSecret) "Configuré via GitHub Secrets ••••••••"
                                        else "Jeton Genius (facultatif, masqué)…",
                                        fontSize = 12.5.sp,
                                        color = NocturneFaint,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = geniusTokenInput,
                                    onValueChange = { geniusTokenInput = it },
                                    singleLine = true,
                                    visualTransformation = if (showGeniusToken) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    textStyle = TextStyle(color = NocturneText, fontSize = 12.5.sp),
                                    cursorBrush = SolidColor(BrandGenius),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (geniusTokenInput.isNotEmpty()) {
                                Icon(
                                    imageVector = if (showGeniusToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Afficher / masquer",
                                    tint = NocturneMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { showGeniusToken = !showGeniusToken }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (geniusTokenInput.trim() != settings.geniusAccessToken) BrandGenius
                                    else NocturneSurface2
                                )
                                .border(1.dp, NocturneLine3, RoundedCornerShape(9.dp))
                                .clickable { onSaveGeniusToken(geniusTokenInput.trim()) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Enregistrer",
                                tint = if (geniusTokenInput.trim() != settings.geniusAccessToken) Color(0xFF0A0B0D) else NocturneMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                runCatching { uriHandler.openUri("https://genius.com/api-clients") }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Créer un jeton gratuit sur genius.com/api-clients",
                            fontSize = 11.5.sp,
                            color = BrandGenius
                        )
                        Spacer(Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            tint = BrandGenius,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                HorizontalDivider(color = NocturneLine2)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Copier dans le dossier Musique public",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = NocturneText
                        )
                        Text(
                            "Rend vos morceaux visibles dans les autres lecteurs du téléphone.",
                            fontSize = 12.sp,
                            color = NocturneMuted
                        )
                    }
                    Switch(
                        checked = settings.exportToPublicMusic,
                        onCheckedChange = onToggleExportPublicMusic,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = NocturneButtonGreen
                        )
                    )
                }
            }
        }

        // 4. Extractor Engine Card (`yt-dlp` + QuickJS + FFmpeg)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Build, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Moteur d'extraction autonome",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = NocturneText
                        )
                        Text(
                            "yt-dlp $ytDlpVersion · QuickJS EJS · FFmpeg",
                            fontSize = 12.sp,
                            color = NocturneAccent
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NocturneSurface2)
                        .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                        .clickable(onClick = onUpdateYtDlpEngine),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = NocturneText,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "Mettre à jour yt-dlp (Nightly)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = NocturneText
                        )
                    }
                }
            }
        }

        // 5. Storage & Signature Info Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = NocturneAccent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "À propos & Stockage local",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = NocturneText
                    )
                }
                Text(
                    "Titres hors-ligne : $tracksCount · Aucun serveur requis",
                    fontSize = 13.sp,
                    color = NocturneText
                )
                HorizontalDivider(color = NocturneLine2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DowntifyLogoMark(size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Loadtify · Design Nocturne Downtify 3.0 · ${BuildConfig.APPLICATION_ID}",
                        fontSize = 11.5.sp,
                        color = NocturneMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun NocturneOptionPill(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) NocturneAccent.copy(alpha = 0.16f) else NocturneSurface2)
            .border(
                1.dp,
                if (active) NocturneAccent else NocturneLine3,
                RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) NocturneAccent else NocturneText
        )
    }
}
