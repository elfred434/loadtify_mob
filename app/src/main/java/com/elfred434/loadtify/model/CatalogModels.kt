package com.elfred434.loadtify.model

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
    val sourceUrl: String
)

data class ResolvedArtistCard(
    val id: String,
    val name: String,
    val pictureUrl: String,
    val sourceUrl: String
)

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
