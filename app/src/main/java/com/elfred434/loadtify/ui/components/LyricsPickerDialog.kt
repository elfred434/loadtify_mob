package com.elfred434.loadtify.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.platform.LocalUriHandler
import com.elfred434.loadtify.ui.theme.BrandGenius
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.model.LyricTrackMatch
import com.elfred434.loadtify.model.LyricsCandidate
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneButtonGreen
import com.elfred434.loadtify.ui.theme.NocturneFaint
import com.elfred434.loadtify.ui.theme.NocturneLine2
import com.elfred434.loadtify.ui.theme.NocturneLine3
import com.elfred434.loadtify.ui.theme.NocturneMuted
import com.elfred434.loadtify.ui.theme.NocturneOnAccent
import com.elfred434.loadtify.ui.theme.NocturneSurface
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import com.elfred434.loadtify.ui.theme.NocturneText2

/**
 * Interactive Nocturne 3.0 modal allowing the user to search & choose lyrics
 * across **LRCLIB**, **Kugou Music**, and **NetEase Cloud Music** with custom query,
 * synced `.LRC` vs plain badges, expandable preview, and 1-tap apply + embed!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsPickerBottomSheet(
    targetTrack: TrackEntity,
    initialQuery: String,
    isLoading: Boolean,
    candidates: List<LyricsCandidate>,
    onSearch: (String) -> Unit,
    onApplyCandidate: (LyricsCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current
    var localQuery by remember(targetTrack.id, initialQuery) { mutableStateOf(initialQuery) }
    var expandedId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocturneBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lyrics,
                    contentDescription = null,
                    tint = NocturneAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rechercher les paroles",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText
                    )
                    Text(
                        text = "${targetTrack.title} · ${targetTrack.artist}",
                        fontSize = 12.5.sp,
                        color = NocturneMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = NocturneMuted)
                }
            }

            Spacer(Modifier.height(10.dp))

            // Editable search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NocturneSurface)
                    .border(1.dp, NocturneLine3, RoundedCornerShape(12.dp))
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = NocturneFaint,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (localQuery.isEmpty()) {
                        Text(
                            text = "Artiste + titre ou lien genius.com/…",
                            fontSize = 13.5.sp,
                            color = NocturneFaint,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = localQuery,
                        onValueChange = { localQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = NocturneText, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(NocturneAccent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (localQuery.isNotBlank()) onSearch(localQuery.trim()) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (localQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { localQuery = "" },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Effacer",
                            tint = NocturneFaint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(NocturneAccent)
                        .clickable { if (localQuery.isNotBlank()) onSearch(localQuery.trim()) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chercher",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NocturneOnAccent
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = NocturneAccent, strokeWidth = 2.5.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Interrogation LRCLIB, Genius.com, Kugou & NetEase…",
                                fontSize = 13.sp,
                                color = NocturneMuted
                            )
                        }
                    }
                }

                candidates.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Aucune parole trouvée pour cette requête.\nEssayez sans parenthèses ou uniquement « Artiste Titre ».",
                            fontSize = 13.5.sp,
                            color = NocturneMuted
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(candidates, key = { it.id }) { cand ->
                            val isExpanded = expandedId == cand.id
                            val durLabel = if (cand.durationSec > 0) {
                                String.format(java.util.Locale.US, "%d:%02d", cand.durationSec / 60, cand.durationSec % 60)
                            } else ""

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(NocturneSurface)
                                    .border(
                                        1.dp,
                                        if (cand.isSynced) NocturneAccent.copy(alpha = 0.35f) else NocturneLine2,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { expandedId = if (isExpanded) null else cand.id }
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cand.trackName,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = NocturneText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                cand.artistName.takeIf { it.isNotBlank() },
                                                cand.albumName.takeIf { it.isNotBlank() },
                                                durLabel.takeIf { it.isNotBlank() }
                                            ).joinToString(" · "),
                                            fontSize = 12.sp,
                                            color = NocturneMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(NocturneButtonGreen)
                                            .clickable { onApplyCandidate(cand) }
                                            .padding(horizontal = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Choisir",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }

                                // Badges row (`Synchronisées .LRC` vs `Texte simple` + Provider + Genius link)
                                val isGenius = cand.provider.equals("Genius", ignoreCase = true)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (cand.isSynced) NocturneAccent.copy(alpha = 0.16f)
                                                else NocturneSurface2
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (cand.isSynced) "Synchronisées (.LRC)" else "Texte structuré",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (cand.isSynced) NocturneAccent else NocturneMuted
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(
                                                if (isGenius) BrandGenius.copy(alpha = 0.18f)
                                                else NocturneSurface2
                                            )
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (isGenius) "Genius.com" else cand.provider,
                                            fontSize = 11.sp,
                                            fontWeight = if (isGenius) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isGenius) BrandGenius else NocturneText2
                                        )
                                    }
                                    if (cand.sourceUrl.isNotBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(NocturneSurface2)
                                                .clickable {
                                                    runCatching { uriHandler.openUri(cand.sourceUrl) }
                                                }
                                                .padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Voir page",
                                                fontSize = 10.5.sp,
                                                color = NocturneMuted
                                            )
                                            Spacer(Modifier.width(2.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowOutward,
                                                contentDescription = null,
                                                tint = NocturneMuted,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }

                                val displayLyrics = if (isExpanded) {
                                    cand.plainLyrics.ifBlank { LrcParser.stripTimestamps(cand.syncedLyrics) }
                                } else {
                                    cand.previewSnippet
                                }
                                if (displayLyrics.isNotBlank()) {
                                    Text(
                                        text = displayLyrics,
                                        fontSize = 12.5.sp,
                                        color = NocturneText2,
                                        lineHeight = 18.sp,
                                        maxLines = if (isExpanded) 80 else 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-lyrics reader modal when inspecting a song matched via "Recherche par paroles".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullLyricsPreviewSheet(
    match: LyricTrackMatch,
    onPlayAtLine: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = LocalUriHandler.current
    val fullText = remember(match) {
        if (match.plainLyrics.isNotBlank()) match.plainLyrics
        else LrcParser.stripTimestamps(match.syncedLyrics)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NocturneBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtwork(
                    coverPath = "",
                    coverUrl = match.track.coverUrl,
                    fallbackName = match.track.title,
                    size = 48.dp,
                    cornerRadius = 10.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = match.track.title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocturneText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            match.track.artist,
                            match.track.album.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        fontSize = 12.5.sp,
                        color = NocturneMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = NocturneMuted)
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .clickable {
                            onPlayAtLine()
                            onDismiss()
                        }
                        .padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (match.matchedTimestampMs != null) {
                            val sec = (match.matchedTimestampMs / 1000L).toInt()
                            String.format(java.util.Locale.US, "Écouter au passage (%d:%02d)", sec / 60, sec % 60)
                        } else "Écouter le titre",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0A0B0D)
                    )
                }
                if (!match.isLocalLibraryMatch) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(NocturneButtonGreen)
                            .clickable {
                                onDownload()
                                onDismiss()
                            }
                            .padding(horizontal = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Télécharger",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
                if (match.geniusUrl.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BrandGenius.copy(alpha = 0.16f))
                            .border(1.dp, BrandGenius.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .clickable {
                                runCatching { uriHandler.openUri(match.geniusUrl) }
                            }
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Genius",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrandGenius
                        )
                        Spacer(Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            tint = BrandGenius,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = fullText.ifBlank { match.matchedSnippet },
                    fontSize = 15.5.sp,
                    color = NocturneText,
                    lineHeight = 26.sp
                )
            }
        }
    }
}
