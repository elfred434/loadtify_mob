package com.elfred434.loadtify.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.FormatPill
import com.elfred434.loadtify.ui.theme.DangerRed
import com.elfred434.loadtify.ui.theme.EmeraldPrimary
import com.elfred434.loadtify.ui.theme.SurfaceElevated
import com.elfred434.loadtify.ui.theme.SurfaceHighlight
import com.elfred434.loadtify.ui.theme.TextSecondary

@Composable
fun QueueScreen(
    tasks: List<DownloadTaskEntity>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearFinished: () -> Unit
) {
    val hasFailed = tasks.any {
        it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
    }
    val hasFinished = tasks.any {
        it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.CANCELED
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "File de téléchargement",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f)
            )
            Row {
                if (hasFailed) {
                    TextButton(onClick = onRetryAllFailed) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = EmeraldPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Tout relancer", color = EmeraldPrimary)
                    }
                }
                if (hasFinished) {
                    TextButton(onClick = onClearFinished) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Nettoyer")
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (tasks.isEmpty()) {
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    Text(
                        text = "Aucun téléchargement en cours",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Les titres, albums et playlists que vous lancez apparaîtront ici avec leur progression en temps réel.",
                        color = TextSecondary
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tasks, key = { it.taskId }) { task ->
                DownloadTaskCard(
                    task = task,
                    onCancel = { onCancel(task.taskId) },
                    onRetry = { onRetry(task.taskId) }
                )
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskEntity,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArtwork(coverUrl = task.coverUrl, size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = task.artist,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        FormatPill(task.format)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = task.statusMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = when (task.status) {
                            DownloadStatus.FAILED -> DangerRed
                            DownloadStatus.COMPLETED -> EmeraldPrimary
                            else -> TextSecondary
                        },
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when (task.status) {
                    DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Annuler", tint = TextSecondary)
                        }
                    }
                    DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Relancer", tint = EmeraldPrimary)
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Terminé",
                            tint = EmeraldPrimary,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }

            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (task.progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp),
                    color = EmeraldPrimary,
                    trackColor = SurfaceHighlight
                )
            }
        }
    }
}
