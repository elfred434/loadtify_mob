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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.ui.components.CoverArtwork
import com.elfred434.loadtify.ui.components.ResolvedTrackRow
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2

@Composable
fun SearchScreen(
    query: String,
    isSearching: Boolean,
    results: List<ResolvedTrack>,
    resolvedCollection: ResolvedCollection?,
    downloadedKeys: Set<String>,
    previewPlayingId: String?,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onDownloadSingle: (ResolvedTrack) -> Unit,
    onDownloadAllCollection: (ResolvedCollection) -> Unit,
    onDismissCollection: () -> Unit,
    onTogglePreview: (ResolvedTrack) -> Unit
) {
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NocturneBg)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Recherche",
            fontSize = 27.sp,
            fontWeight = FontWeight.ExtraBold,
            color = NocturneText,
            letterSpacing = (-0.7).sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Titres, artistes, albums ou liens directs",
            fontSize = 13.sp,
            color = NocturneMuted
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine3, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = NocturneMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Artiste, titre ou lien URL…",
                            fontSize = 13.5.sp,
                            color = NocturneFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(NocturneAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                onSearch()
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Effacer",
                        tint = NocturneMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onQueryChange("") }
                    )
                }
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    onSearch()
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NocturneButtonGreen,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(42.dp)
            ) {
                Text("Chercher", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isSearching) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = NocturneAccent, strokeWidth = 2.5.dp)
                    }
                }
            }

            if (resolvedCollection != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(NocturneSurface)
                            .border(1.dp, NocturneAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoverArtwork(coverUrl = resolvedCollection.coverUrl, size = 56.dp, cornerRadius = 10.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = resolvedCollection.kind.uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NocturneAccent,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = resolvedCollection.title,
                                    fontWeight = FontWeight.Bold,
                                    color = NocturneText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${resolvedCollection.subtitle} · ${resolvedCollection.tracks.size} titres",
                                    fontSize = 12.sp,
                                    color = NocturneMuted
                                )
                            }
                            IconButton(onClick = onDismissCollection) {
                                Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = NocturneMuted)
                            }
                        }

                        Button(
                            onClick = { onDownloadAllCollection(resolvedCollection) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NocturneButtonGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Tout télécharger (${resolvedCollection.tracks.size} titres)")
                        }
                    }
                }
                items(resolvedCollection.tracks, key = { "${it.source}_${it.id}" }) { track ->
                    ResolvedTrackRow(
                        track = track,
                        isDownloaded = downloadedKeys.contains(track.contentKey),
                        isPreviewPlaying = previewPlayingId == track.id,
                        onPreviewToggle = { onTogglePreview(track) },
                        onDownload = { onDownloadSingle(track) }
                    )
                }
            } else if (results.isEmpty() && !isSearching) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Recherches rapides",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = NocturneText
                        )
                        val suggestions = listOf(
                            "Damso",
                            "Burna Boy",
                            "The Weeknd",
                            "Aya Nakamura",
                            "Gazo",
                            "Rema",
                            "Ninho",
                            "Daft Punk"
                        )
                        suggestions.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { artist ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NocturneSurface)
                                            .border(1.dp, NocturneLine2, RoundedCornerShape(12.dp))
                                            .clickable {
                                                onQueryChange(artist)
                                                onSearch()
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = artist,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.5.sp,
                                            color = NocturneText2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(results, key = { "${it.source}_${it.id}" }) { track ->
                    ResolvedTrackRow(
                        track = track,
                        isDownloaded = downloadedKeys.contains(track.contentKey),
                        isPreviewPlaying = previewPlayingId == track.id,
                        onPreviewToggle = { onTogglePreview(track) },
                        onDownload = { onDownloadSingle(track) }
                    )
                }
            }
        }
    }
}
