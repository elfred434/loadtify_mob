package com.elfred434.loadtify.model

import java.net.URLEncoder

enum class AudioFormat(
    val id: String,
    val extension: String,
    val ytdlpFormat: String,
    val qualityArg: String,
    val label: String,
    val subtitle: String
) {
    M4A(
        id = "m4a",
        extension = "m4a",
        ytdlpFormat = "m4a",
        qualityArg = "0",
        label = "M4A (AAC Haute Qualité)",
        subtitle = "Rapide, tags MP4 + pochette haute résolution"
    ),
    MP3(
        id = "mp3",
        extension = "mp3",
        ytdlpFormat = "mp3",
        qualityArg = "320K",
        label = "MP3 (320 kbps)",
        subtitle = "Compatibilité universelle ID3v2.3 + pochette"
    ),
    OPUS(
        id = "opus",
        extension = "opus",
        ytdlpFormat = "opus",
        qualityArg = "0",
        label = "Opus (Audio Optimal)",
        subtitle = "Meilleur rapport qualité/taille moderne"
    ),
    FLAC(
        id = "flac",
        extension = "flac",
        ytdlpFormat = "flac",
        qualityArg = "0",
        label = "FLAC (Conteneur Sans Perte)",
        subtitle = "Tags Vorbis + Picture complète"
    );

    companion object {
        fun fromId(id: String?): AudioFormat =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: M4A
    }
}

data class ResolvedTrack(
    val id: String,
    val source: String,
    val title: String,
    val artist: String,
    val artists: List<String> = listOf(artist),
    val album: String = "",
    val albumArtist: String = artist,
    val durationSec: Int = 0,
    val trackNumber: Int = 0,
    val releaseYear: String = "",
    val coverUrl: String = "",
    val explicit: Boolean = false,
    val previewUrl: String = "",
    val directMediaUrl: String = "",
    val sourceUrl: String = ""
) {
    val contentKey: String
        get() = "${artist.trim().lowercase()}|${title.trim().lowercase()}"
}

data class ResolvedAlbumCard(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String,
    val recordType: String = "album", // album, single, ep
    val releaseYear: String = "",
    val sourceUrl: String,
    val reasonLabel: String = ""
)

data class ResolvedArtistCard(
    val id: String,
    val name: String,
    val pictureUrl: String,
    val sourceUrl: String
)

data class ResolvedPlaylistCard(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val trackCount: Int = 0,
    val sourceUrl: String
)

data class ChartBundle(
    val tracks: List<ResolvedTrack> = emptyList(),
    val albums: List<ResolvedAlbumCard> = emptyList(),
    val artists: List<ResolvedArtistCard> = emptyList(),
    val playlists: List<ResolvedPlaylistCard> = emptyList()
)

data class DiscoverSuggestionArtist(
    val id: String,
    val name: String,
    val pictureUrl: String,
    val sourceUrl: String,
    val because: List<String> = emptyList()
)

data class DiscoverBundle(
    val artists: List<DiscoverSuggestionArtist> = emptyList(),
    val recommendedAlbums: List<ResolvedAlbumCard> = emptyList(),
    val moreByYourArtists: List<ResolvedAlbumCard> = emptyList(),
    val playlists: List<ResolvedPlaylistCard> = emptyList(),
    val fallbackTracks: List<ResolvedTrack> = emptyList()
)

data class PodcastShowCard(
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val artworkUrl: String = "",
    val genre: String = "",
    val episodeCount: Int = 0
)

data class PodcastEpisodeItem(
    val guid: String,
    val title: String,
    val showTitle: String,
    val author: String = "",
    val audioUrl: String,
    val artworkUrl: String = "",
    val publishedLabel: String = "",
    val durationSec: Int = 0,
    val description: String = ""
) {
    fun toResolvedTrack(): ResolvedTrack = ResolvedTrack(
        id = "podcast:${guid.ifBlank { audioUrl }.hashCode()}",
        source = "podcast",
        title = title,
        artist = showTitle.ifBlank { author.ifBlank { "Podcast" } },
        album = showTitle,
        albumArtist = author.ifBlank { showTitle },
        durationSec = durationSec,
        coverUrl = artworkUrl,
        previewUrl = audioUrl,
        directMediaUrl = audioUrl,
        sourceUrl = audioUrl
    )
}

data class BuyLinkItem(
    val store: String,
    val label: String,
    val subtitle: String,
    val url: String
) {
    val storeName: String get() = label
}

object BuyLinksBuilder {
    fun forTrack(artist: String, title: String, album: String = ""): List<BuyLinkItem> {
        val q = "$artist $title".trim()
        val enc = URLEncoder.encode(q, "UTF-8")
        val qobuzEnc = URLEncoder.encode(q, "UTF-8").replace("+", "%20")
        return listOf(
            BuyLinkItem(
                store = "bandcamp",
                label = "Bandcamp",
                subtitle = "Soutien direct aux artistes indépendants",
                url = "https://bandcamp.com/search?q=$enc&item_type=t"
            ),
            BuyLinkItem(
                store = "qobuz",
                label = "Qobuz",
                subtitle = "Téléchargement Hi-Res & CD sans perte",
                url = "https://www.qobuz.com/fr-fr/search/tracks/$qobuzEnc"
            ),
            BuyLinkItem(
                store = "7digital",
                label = "7digital",
                subtitle = "Catalogue FLAC & M4A sans DRM",
                url = "https://fr.7digital.com/search?q=$enc"
            ),
            BuyLinkItem(
                store = "itunes",
                label = "Apple Music",
                subtitle = "Catalogue officiel Apple",
                url = "https://music.apple.com/fr/search?term=$enc"
            ),
            BuyLinkItem(
                store = "amazon",
                label = "Amazon Music",
                subtitle = "Téléchargement numérique MP3",
                url = "https://www.amazon.fr/s?k=$enc&i=digital-music"
            )
        )
    }
}

data class ResolvedCollection(
    val kind: String, // "track", "album", "playlist", "artist"
    val title: String,
    val subtitle: String,
    val coverUrl: String,
    val source: String,
    val sourceUrl: String = "",
    val releaseYear: String = "",
    val tracks: List<ResolvedTrack>,
    val albums: List<ResolvedAlbumCard> = emptyList()
)

data class LrcLine(
    val timeMs: Long,
    val text: String
)

object LrcParser {
    private val LINE_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parse(lrcText: String?): List<LrcLine> {
        if (lrcText.isNullOrBlank()) return emptyList()
        val result = mutableListOf<LrcLine>()
        for (rawLine in lrcText.lineSequence()) {
            val matches = LINE_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val lyricBody = rawLine.substring(matches.last().range.last + 1).trim()
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fractionRaw = match.groupValues[3]
                val millis = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fractionRaw.take(3).toLongOrNull() ?: 0L
                }
                val totalMs = minutes * 60_000L + seconds * 1_000L + millis
                result.add(LrcLine(timeMs = totalMs, text = lyricBody))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun activeLineIndex(lines: List<LrcLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= positionMs + 150L) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}
