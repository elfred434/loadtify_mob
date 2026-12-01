package com.elfred434.loadtify.model

import java.text.Normalizer
import kotlin.math.abs

enum class AudioFormat(
    val extension: String,
    val label: String,
    val subtitle: String,
    val mimeType: String,
    val targetBitrateKbps: Int
) {
    MP3("mp3", "MP3 320 kbps", "Compatibilité universelle + tags ID3v2.3", "audio/mpeg", 320),
    M4A("m4a", "M4A AAC 256 kbps", "Flux natif rapide + pochette MP4 haute qualité", "audio/mp4", 256),
    OPUS("opus", "OPUS 160 kbps", "Très haute efficacité sonore, taille réduite", "audio/ogg", 160),
    FLAC("flac", "FLAC Lossless", "Archivage sans perte (conteneur FLAC)", "audio/flac", 1000);

    companion object {
        fun fromName(value: String?): AudioFormat =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) || it.extension.equals(value, ignoreCase = true) }
                ?: MP3
    }
}

enum class ArtworkPreference(val id: String, val label: String) {
    HIGHEST("highest", "Plus haute résolution (1200px+ auto)"),
    YOUTUBE_MUSIC("youtube-music", "YouTube Music (1200×1200)"),
    ITUNES("itunes", "Apple iTunes (1200×1200)"),
    DEEZER("deezer", "Deezer (1000×1000)"),
    SPOTIFY("spotify", "Spotify (640×640)");

    companion object {
        fun fromId(id: String?): ArtworkPreference =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) }
                ?: HIGHEST
    }
}

enum class ReleaseKind(val code: String, val labelFr: String) {
    ALBUM("ALBUM", "Albums"),
    EP("EP", "EP"),
    SINGLE("SINGLE", "Singles"),
    COMPILATION("COMPILATION", "Compilations");

    companion object {
        fun fromCode(raw: String?, trackCount: Int = 0, albumTitle: String = "", trackTitle: String = ""): ReleaseKind {
            val upper = raw?.trim()?.uppercase().orEmpty()
            when (upper) {
                "ALBUM", "LP" -> return ALBUM
                "EP" -> return EP
                "SINGLE" -> return SINGLE
                "COMPILATION" -> return COMPILATION
            }
            if (albumTitle.contains(" - EP", ignoreCase = true) || albumTitle.endsWith(" EP", ignoreCase = true)) {
                return EP
            }
            if (albumTitle.isBlank() ||
                albumTitle.equals("Single", ignoreCase = true) ||
                albumTitle.contains(" - Single", ignoreCase = true)
            ) {
                return SINGLE
            }
            if (trackCount in 1..3 && SongIdentity.titleKey(albumTitle) == SongIdentity.titleKey(trackTitle)) {
                return SINGLE
            }
            if (trackCount in 4..6) return EP
            return if (trackCount >= 7 || albumTitle.isNotBlank()) ALBUM else SINGLE
        }
    }
}

enum class LinkKind(val labelFr: String) {
    TRACK("Titre"),
    ALBUM("Album"),
    PLAYLIST("Playlist"),
    ARTIST("Artiste"),
    PODCAST("Podcast")
}

data class CatalogSong(
    val id: String,
    val title: String,
    val artists: List<String>,
    val albumName: String = "",
    val albumId: String = "",
    val albumArtist: String = "",
    val coverUrl: String = "",
    val durationSec: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 1,
    val releaseYear: String = "",
    val releaseDate: String = "",
    val isrc: String = "",
    val explicit: Boolean = false,
    val sourceUrl: String = "",
    val spotifyId: String = "",
    val youtubeVideoId: String = "",
    val previewUrl: String = "",
    val releaseKind: ReleaseKind = ReleaseKind.ALBUM
) {
    val primaryArtist: String
        get() = artists.firstOrNull()?.trim().orEmpty()

    val artistLine: String
        get() = artists.filter { it.isNotBlank() }.joinToString(", ")

    val effectiveAlbumArtist: String
        get() = albumArtist.trim().ifBlank { primaryArtist }

    val songKey: String
        get() = SongIdentity.buildKey(primaryArtist, title)
}

data class CatalogAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val artists: List<String> = listOfNotNull(artist.takeIf { it.isNotBlank() }),
    val coverUrl: String = "",
    val year: String = "",
    val releaseKind: ReleaseKind = ReleaseKind.ALBUM,
    val trackCount: Int = 0,
    val sourceUrl: String = "",
    val provider: String = "ytmusic",
    val tracks: List<CatalogSong> = emptyList()
)

data class CatalogArtist(
    val id: String,
    val name: String,
    val photoUrl: String = "",
    val headerUrl: String = "",
    val bio: String = "",
    val sourceUrl: String = "",
    val provider: String = "ytmusic",
    val topSongs: List<CatalogSong> = emptyList(),
    val releases: List<CatalogAlbum> = emptyList(),
    val relatedArtists: List<CatalogArtist> = emptyList()
)

data class ResolvedLink(
    val kind: LinkKind,
    val provider: String,
    val id: String,
    val title: String,
    val subtitle: String = "",
    val coverUrl: String = "",
    val sourceUrl: String,
    val releaseYear: String = "",
    val releaseKind: ReleaseKind = ReleaseKind.ALBUM,
    val tracks: List<CatalogSong> = emptyList(),
    val albums: List<CatalogAlbum> = emptyList(),
    val relatedArtists: List<CatalogArtist> = emptyList()
) {
    /**
     * Up to 4 distinct release covers for Downtify's 2x2 playlist mosaic hero
     * when the playlist itself has no custom cover image (e.g. Spotify user playlist 'Moi').
     */
    val mosaicCovers: List<String>
        get() = tracks.asSequence()
            .map { it.coverUrl }
            .filter { it.isNotBlank() && !ArtworkUrls.isNonReleaseCoverUrl(it) }
            .distinct()
            .take(4)
            .toList()
}

data class LrcLine(
    val timeMs: Long,
    val text: String
)

data class LyricsPayload(
    val syncedLrc: String = "",
    val plainLyrics: String = "",
    val provider: String = "",
    val trackTitle: String = "",
    val artistName: String = ""
) {
    val hasSynced: Boolean get() = syncedLrc.isNotBlank()
    val isEmpty: Boolean get() = syncedLrc.isBlank() && plainLyrics.isBlank()

    fun parseSyncedLines(): List<LrcLine> = LyricsParser.parseLrc(syncedLrc)
}

data class PodcastShow(
    val id: String,
    val title: String,
    val author: String,
    val feedUrl: String,
    val artworkUrl: String,
    val description: String = "",
    val episodeCount: Int = 0
)

data class PodcastEpisode(
    val guid: String,
    val showTitle: String,
    val showArtworkUrl: String,
    val title: String,
    val audioUrl: String,
    val pubDate: String = "",
    val durationSec: Int = 0,
    val description: String = ""
)

/**
 * Direct Kotlin port of Downtify's `downtify/library_songs.py` + `library_catalog.py`:
 * Normalizes song identity across Spotify, YouTube Music, Deezer, iTunes, and CSV imports
 * so an already-downloaded recording is NEVER downloaded twice, while preserving distinct
 * recordings like `(Slowed)`, `(Remix)`, `(Live)`, or `(Acoustic)`.
 */
object SongIdentity {

    const val SAME_SONG_SECONDS = 4
    const val ISRC_SECONDS = 10

    private val SPOTIFY_ID_REGEX = Regex("""^[A-Za-z0-9]{22}$""")
    private val YOUTUBE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val SPOTIFY_TRACK_URL_REGEX = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?track/([A-Za-z0-9]{22})""", RegexOption.IGNORE_CASE)
    private val YOUTUBE_WATCH_REGEX = Regex("""(?:youtube\.com/watch\?v=|youtu\.be/|music\.youtube\.com/watch\?v=)([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE)

    // Folded away just like downtify/library_songs.py `_SAME_RECORDING_TAG` + feat/remaster suffixes
    private val FOLDED_TITLE_TAGS = listOf(
        Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?|with|avec|prod\.?\s*by)\s+[^\)\]]+[\)\]]""", RegexOption.IGNORE_CASE),
        Regex("""\s+(?:feat\.?|ft\.?)\s+.+$""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\(\[]\s*(?:album|explicit|original|lp|official(?:\s+audio|\s+video|\s+music\s+video|\s+lyric\s+video)?|lyrics?|audio|visualizer|hd|hq|4k)(?:\s+(?:version|mix))?\s*[\)\]]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\(\[]\s*(?:\d{4}\s+)?remaster(?:ed)?(?:\s+\d{4})?\s*[\)\]]""", RegexOption.IGNORE_CASE),
        Regex("""\s+-\s+(?:\d{4}\s+)?remaster(?:ed)?(?:\s+\d{4})?\s*$""", RegexOption.IGNORE_CASE),
        Regex("""\s+-\s+(?:album|explicit|original|lp)\s+(?:version|mix)\s*$""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\(\[]\s*from\s+[^\)\]]+[\)\]]""", RegexOption.IGNORE_CASE)
    )

    private val SPLIT_ARTISTS_REGEX = Regex("""\s*(?:,|;|\bfeat\.?\b|\bft\.?\b|\bwith\b|/)\s*""", RegexOption.IGNORE_CASE)

    fun normalizeToken(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{Mn}+"""), "")
            .replace("&", " and ")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")
    }

    fun primaryArtistToken(artistRaw: String): String {
        val trimmed = artistRaw.trim()
        if (trimmed.isEmpty()) return ""
        val first = SPLIT_ARTISTS_REGEX.split(trimmed).firstOrNull()?.trim().orEmpty()
        return normalizeToken(first.ifBlank { trimmed })
    }

    fun titleKey(titleRaw: String): String {
        var cleaned = titleRaw.trim()
        if (cleaned.isEmpty()) return ""
        for (rx in FOLDED_TITLE_TAGS) {
            cleaned = rx.replace(cleaned, "")
        }
        return normalizeToken(cleaned)
    }

    fun buildKey(artistRaw: String, titleRaw: String): String {
        val a = primaryArtistToken(artistRaw)
        val t = titleKey(titleRaw)
        return if (a.isNotBlank() && t.isNotBlank()) "$a|$t" else ""
    }

    fun normalizeIsrc(raw: String?): String {
        val cleaned = raw?.trim()?.uppercase()?.replace(Regex("""[^A-Z0-9]"""), "").orEmpty()
        return if (cleaned.length == 12) cleaned else ""
    }

    fun extractSpotifyTrackId(idOrUrl: String?): String {
        val v = idOrUrl?.trim().orEmpty()
        if (SPOTIFY_ID_REGEX.matches(v)) return v
        if (v.startsWith("spotify:track:")) {
            val id = v.removePrefix("spotify:track:").trim()
            if (SPOTIFY_ID_REGEX.matches(id)) return id
        }
        return SPOTIFY_TRACK_URL_REGEX.find(v)?.groupValues?.get(1).orEmpty()
    }

    fun extractYoutubeVideoId(idOrUrl: String?): String {
        val v = idOrUrl?.trim().orEmpty()
        if (YOUTUBE_ID_REGEX.matches(v)) return v
        return YOUTUBE_WATCH_REGEX.find(v)?.groupValues?.get(1).orEmpty()
    }

    fun isSameRecording(
        spotifyIdA: String = "",
        spotifyIdB: String = "",
        isrcA: String = "",
        isrcB: String = "",
        youtubeIdA: String = "",
        youtubeIdB: String = "",
        songKeyA: String = "",
        songKeyB: String = "",
        durationSecA: Int = 0,
        durationSecB: Int = 0
    ): Boolean {
        if (spotifyIdA.isNotBlank() && spotifyIdA == spotifyIdB) return true
        if (youtubeIdA.isNotBlank() && youtubeIdA == youtubeIdB) return true

        val normIsrcA = normalizeIsrc(isrcA)
        val normIsrcB = normalizeIsrc(isrcB)
        if (normIsrcA.isNotBlank() && normIsrcA == normIsrcB) {
            return durationSecA <= 0 || durationSecB <= 0 || abs(durationSecA - durationSecB) <= ISRC_SECONDS
        }

        if (songKeyA.isNotBlank() && songKeyA == songKeyB) {
            return durationSecA <= 0 || durationSecB <= 0 || abs(durationSecA - durationSecB) <= SAME_SONG_SECONDS
        }
        return false
    }

    fun sanitizeFileSegment(raw: String, fallback: String = "Unknown"): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimEnd('.')
        return cleaned.take(110).ifBlank { fallback }
    }
}

/**
 * Port of Downtify's `cover_sources.py` + `spotify.largest_cover_url` + `providers.resize_thumbnail`:
 * Upgrades artwork URLs to maximum resolution and strictly filters out playlist mosaics & artist portraits.
 */
object ArtworkUrls {

    fun isNonReleaseCoverUrl(url: String?): Boolean {
        val lower = url?.trim()?.lowercase().orEmpty()
        if (lower.isEmpty()) return true
        return lower.contains("mosaic.scdn.co") ||
            lower.contains("image-cdn-ak.spotifycdn.com") ||
            lower.contains("image-cdn-fa.spotifycdn.com") ||
            lower.contains("ab67706c") || // Spotify custom playlist cover
            lower.contains("ab67706f") || // Spotify editorial playlist cover
            lower.contains("ab676161") || // Spotify artist avatar
            lower.contains("/images/artist/") ||
            lower.contains("/images/playlist/")
    }

    fun upgradeToHighRes(url: String?, px: Int = 1200): String {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return when {
            raw.contains("i.scdn.co/image/") -> raw
                .replace("ab67616d00004851", "ab67616d0000b273")
                .replace("ab67616d00001e02", "ab67616d0000b273")
            raw.contains("googleusercontent.com/") || raw.contains("ggpht.com/") -> {
                val base = raw.substringBefore("=w").substringBefore("=s")
                "$base=w$px-h$px-l90-rj"
            }
            raw.contains("mzstatic.com/") -> raw
                .replace(Regex("""/\d+x\d+(?:bb|sr|cc)?\."""), "/${px}x${px}bb.")
            raw.contains("dzcdn.net/images/cover/") -> raw
                .replace(Regex("""/\d+x\d+-"""), "/1000x1000-")
            else -> raw
        }
    }
}

object LyricsParser {
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parseLrc(lrc: String): List<LrcLine> {
        if (lrc.isBlank()) return emptyList()
        val out = mutableListOf<LrcLine>()
        for (rawLine in lrc.lineSequence()) {
            val matches = TIMESTAMP_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                out += LrcLine(timeMs = min * 60_000L + sec * 1_000L + ms, text = text)
            }
        }
        return out.sortedBy { it.timeMs }
    }
}
