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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.DowntifyTabItem
import com.elfred434.loadtify.ui.components.DowntifyUnderlineTabs
import com.elfred434.loadtify.ui.components.FormatPill
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneDanger
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneRaised
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneText

@Composable
fun QueueScreen(
    tasks: List<DownloadTaskEntity>,
    isQueuePaused: Boolean = false,
    onToggleQueuePause: (() -> Unit)? = null,
    onRetryTask: (DownloadTaskEntity) -> Unit,
    onRetryAllFailed: () -> Unit,
    onRemoveTask: (DownloadTaskEntity) -> Unit,
    onClearCompleted: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(4) } // TOUS by default

    val runningTasks = remember(tasks) { tasks.filter { it.status == DownloadStatus.DOWNLOADING } }
    val pendingTasks = remember(tasks) { tasks.filter { it.status == DownloadStatus.QUEUED } }
    val doneTasks = remember(tasks) { tasks.filter { it.status == DownloadStatus.COMPLETED } }
    val failedTasks = remember(tasks) {
        tasks.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
    }

    val visibleTasks = when (selectedTab) {
        0 -> runningTasks
        1 -> pendingTasks
        2 -> doneTasks
        3 -> failedTasks
        else -> tasks
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneBg)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "File de téléchargement",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = NocturneText,
                    letterSpacing = (-0.7).sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${runningTasks.size} en cours · ${pendingTasks.size} en attente · ${doneTasks.size} terminés",
                    fontSize = 12.5.sp,
                    color = NocturneMuted
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if ((runningTasks.isNotEmpty() || pendingTasks.isNotEmpty() || isQueuePaused) && onToggleQueuePause != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isQueuePaused) NocturneAccent.copy(alpha = 0.16f) else NocturneSurface)
                            .border(
                                1.dp,
                                if (isQueuePaused) NocturneAccent.copy(alpha = 0.55f) else NocturneLine2,
                                RoundedCornerShape(9.dp)
                            )
                            .clickable(onClick = onToggleQueuePause)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isQueuePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                tint = if (isQueuePaused) NocturneAccent else NocturneText,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isQueuePaused) "Reprendre" else "Pause",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isQueuePaused) NocturneAccent else NocturneText
                            )
                        }
                    }
                }
                if (failedTasks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneLine2, RoundedCornerShape(9.dp))
                            .clickable(onClick = onRetryAllFailed)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = NocturneAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Relancer", fontSize = 12.sp, color = NocturneText)
                        }
                    }
                }
                if (doneTasks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneLine2, RoundedCornerShape(9.dp))
                            .clickable(onClick = onClearCompleted),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = "Nettoyer terminés",
                            tint = NocturneMuted,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Downtify Queue Tabs (`EN COURS`, `EN ATTENTE`, `TERMINÉS`, `ÉCHECS`, `TOUS`)
        DowntifyUnderlineTabs(
            tabs = listOf(
                DowntifyTabItem("En cours", runningTasks.size),
                DowntifyTabItem("En attente", pendingTasks.size),
                DowntifyTabItem("Terminés", doneTasks.size),
                DowntifyTabItem("Échecs", failedTasks.size),
                DowntifyTabItem("Tous", tasks.size)
            ),
            selectedIndex = selectedTab,
            onSelect = { selectedTab = it }
        )

        Spacer(Modifier.height(14.dp))

        if (visibleTasks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine2, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Aucun téléchargement dans cet onglet.",
                    color = NocturneMuted,
                    fontSize = 13.5.sp
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visibleTasks, key = { it.taskId }) { task ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneLine2, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoverArtwork(coverUrl = task.coverUrl, size = 46.dp, cornerRadius = 8.dp)
                            Spacer(Modifier.width(11.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = task.title,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NocturneText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    FormatPill(task.format)
                                }
                                Text(
                                    text = "${task.artist} · ${task.album}",
                                    fontSize = 12.sp,
                                    color = NocturneMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                when (task.status) {
                                    DownloadStatus.QUEUED -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.HourglassEmpty,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp),
                                            tint = NocturneMuted
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("En attente…", fontSize = 11.5.sp, color = NocturneMuted)
                                    }

                                    DownloadStatus.DOWNLOADING -> Text(
                                        text = "${task.statusMessage} (${task.progress.toInt()}%)",
                                        fontSize = 11.5.sp,
                                        color = NocturneAccent,
                                        fontWeight = FontWeight.Medium
                                    )

                                    DownloadStatus.COMPLETED -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp),
                                            tint = NocturneAccent
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            task.statusMessage.ifBlank { "Enregistré dans la bibliothèque" },
                                            fontSize = 11.5.sp,
                                            color = NocturneAccent
                                        )
                                    }

                                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp),
                                            tint = NocturneDanger
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = task.statusMessage.ifBlank { "Échec du téléchargement" },
                                            fontSize = 11.5.sp,
                                            color = NocturneDanger,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (task.status == DownloadStatus.FAILED || task.status == DownloadStatus.CANCELED) {
                                if (task.statusMessage.isNotBlank()) {
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(task.statusMessage)) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ContentCopy,
                                            contentDescription = "Copier l'erreur",
                                            tint = NocturneMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onRetryTask(task) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = "Réessayer",
                                        tint = NocturneAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemoveTask(task) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Supprimer",
                                    tint = NocturneMuted,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        if (task.status == DownloadStatus.DOWNLOADING) {
                            Spacer(Modifier.height(9.dp))
                            LinearProgressIndicator(
                                progress = { (task.progress / 100f).coerceIn(0.03f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = NocturneAccent,
                                trackColor = NocturneRaised
                            )
                        }
                    }
                }
            }
        }
    }
}
