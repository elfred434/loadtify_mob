package com.elfred434.loadtify.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

enum class AppThemeMode(val id: String, val label: String) {
    DARK("dark", "Sombre (Downtify)"),
    GREY("grey", "Gris Ardoise"),
    AMOLED("amoled", "Noir AMOLED");

    companion object {
        fun fromId(value: String?): AppThemeMode =
            entries.firstOrNull { it.id.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: DARK
    }
}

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

/**
 * Port of Downtify PR #725 (`FailedBySource.vue` + per-source attempt diagnostics):
 * Records what each audio provider attempted on a track so the Queue screen shows exact breakdown.
 */
@Serializable
data class SourceAttemptRecord(
    val source: String,
    val outcome: String, // "OK", "SKIPPED", "FAILED"
    val detail: String
)

object SourceAttemptsCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(records: List<SourceAttemptRecord>): String =
        if (records.isEmpty()) "" else runCatching { json.encodeToString(records) }.getOrDefault("")

    fun decode(raw: String): List<SourceAttemptRecord> =
        if (raw.isBlank()) emptyList() else runCatching { json.decodeFromString<List<SourceAttemptRecord>>(raw) }.getOrDefault(emptyList())
}

/**
 * Port of Downtify PR #707 (`youtube_cookies` signed-out & expiry notification):
 * Inspects Netscape `cookies.txt` content without ever logging cookie values.
 */
enum class CookiesHealthState {
    NOT_CONFIGURED,
    VALID_AUTHENTICATED,
    SIGNED_OUT,
    EXPIRED
}

data class CookiesHealthReport(
    val state: CookiesHealthState,
    val messageFr: String
)

object CookiesHealthChecker {
    private val AUTH_COOKIE_NAMES = setOf(
        "SAPISID",
        "__Secure-1PSID",
        "__Secure-3PSID",
        "__Secure-1PAPISID",
        "__Secure-3PAPISID",
        "SID",
        "LOGIN_INFO"
    )

    fun inspect(cookiesTxt: String, nowEpochSec: Long = System.currentTimeMillis() / 1000L): CookiesHealthReport {
        val trimmed = cookiesTxt.trim()
        if (trimmed.isEmpty()) {
            return CookiesHealthReport(
                state = CookiesHealthState.NOT_CONFIGURED,
                messageFr = "Aucun fichier cookies.txt configuré (optionnel)."
            )
        }
        var youtubeLines = 0
        var foundAuth = 0
        var validAuth = 0
        for (rawLine in trimmed.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || (line.startsWith("#") && !line.startsWith("#HttpOnly_"))) continue
            val normalized = line.removePrefix("#HttpOnly_")
            val cols = normalized.split('\t')
            if (cols.size < 7) continue
            val domain = cols[0].lowercase()
            if (!domain.contains("youtube.com") && !domain.contains("google.com")) continue
            youtubeLines++
            val expiry = cols[4].trim().toLongOrNull() ?: 0L
            val name = cols[5].trim()
            val value = cols[6].trim()
            if (name in AUTH_COOKIE_NAMES && value.isNotEmpty() && value != "EXPIRED") {
                foundAuth++
                if (expiry == 0L || expiry > nowEpochSec) {
                    validAuth++
                }
            }
        }
        return when {
            youtubeLines == 0 -> CookiesHealthReport(
                state = CookiesHealthState.SIGNED_OUT,
                messageFr = "Format cookies.txt invalide ou aucun domaine youtube.com/google.com détecté."
            )
            foundAuth == 0 -> CookiesHealthReport(
                state = CookiesHealthState.SIGNED_OUT,
                messageFr = "Session YouTube déconnectée dans cookies.txt (aucun jeton SID/SAPISID actif)."
            )
            validAuth == 0 -> CookiesHealthReport(
                state = CookiesHealthState.EXPIRED,
                messageFr = "Les cookies d'authentification YouTube ont expiré — exportez un nouveau cookies.txt."
            )
            else -> CookiesHealthReport(
                state = CookiesHealthState.VALID_AUTHENTICATED,
                messageFr = "Cookies YouTube authentifiés et valides ($validAuth jetons actifs)."
            )
        }
    }
}

/**
 * Port of Downtify PR #726 (`downtify/retry_backoff.py`):
 * Exponential retry backoff for failing tracks (`1h -> 2h -> 4h -> ... -> max 7d`),
 * reset immediately whenever `yt-dlp` updates.
 */
object RetryBackoffPolicy {
    const val BASE_DELAY_MS = 60L * 60L * 1000L // 1 hour
    const val MAX_DELAY_MS = 7L * 24L * 60L * 60L * 1000L // 7 days

    fun computeNextRetryMs(failureCount: Int, nowMs: Long = System.currentTimeMillis()): Long {
        if (failureCount <= 0) return nowMs
        val shift = (failureCount - 1).coerceIn(0, 8)
        val delay = min(BASE_DELAY_MS shl shift, MAX_DELAY_MS)
        return nowMs + delay
    }
}

/**
 * Port of Downtify PR #738 (`downtify/storage_forecast.py`):
 * Forecasts remaining days before storage reaches the safety floor, excluding one-off mass-import burst days.
 */
data class StorageForecastResult(
    val freeBytes: Long,
    val totalBytes: Long,
    val libraryBytes: Long,
    val streamCacheBytes: Long,
    val trashBytes: Long,
    val steadyBytesPerDay: Long,
    val estimatedDaysRemaining: Int? // null when steady growth is negligible or > 3650 days
)

object StorageForecastCalculator {
    fun computeSteadyBytesPerDay(
        addedTrackEvents: List<Pair<Long, Long>>, // (addedAtMs, fileSizeBytes)
        nowMs: Long = System.currentTimeMillis(),
        windowDays: Int = 30,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (addedTrackEvents.isEmpty() || windowDays <= 0) return 0L
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        val cutoffDate = today.minusDays((windowDays - 1).toLong())

        val dailyTotals = HashMap<LocalDate, Long>()
        for ((ts, bytes) in addedTrackEvents) {
            if (bytes <= 0L || ts <= 0L) continue
            val d = Instant.ofEpochMilli(ts).atZone(zoneId).toLocalDate()
            if (!d.isBefore(cutoffDate) && !d.isAfter(today)) {
                dailyTotals[d] = (dailyTotals[d] ?: 0L) + bytes
            }
        }
        if (dailyTotals.isEmpty()) return 0L

        // Exclude one-off mass-import burst outliers (> 4x median active day when >= 3 active days exist)
        val nonZero = dailyTotals.values.sorted()
        val filteredTotal = if (nonZero.size >= 3) {
            val median = nonZero[nonZero.size / 2]
            val burstCap = median * 4L
            dailyTotals.values.sumOf { min(it, burstCap) }
        } else {
            dailyTotals.values.sum()
        }
        return (filteredTotal.toDouble() / windowDays.toDouble()).roundToLong().coerceAtLeast(0L)
    }

    fun estimateDaysRemaining(
        freeBytes: Long,
        reserveBytes: Long,
        steadyBytesPerDay: Long
    ): Int? {
        val usable = (freeBytes - reserveBytes).coerceAtLeast(0L)
        if (steadyBytesPerDay < 256L * 1024L) return null // < 256 KB/day -> effectively unlimited
        val days = (usable.toDouble() / steadyBytesPerDay.toDouble()).toInt()
        return if (days > 3650) null else days
    }
}

/**
 * Port of Downtify PR #772 (`downtify/account_stats.py` + `StatsView.vue`):
 * Pure timezone-aware calculation of listening & download statistics across 7d, 30d, 90d, 365d, or All-Time (0).
 */
data class StatsBucket(
    val label: String,
    val playCount: Int,
    val minutesPlayed: Double,
    val downloadsCount: Int
)

data class RankedStatItem(
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val count: Int,
    val secondaryLabel: String = ""
)

data class AccountStatsReport(
    val periodDays: Int, // 7, 30, 90, 365, or 0 (all-time)
    val bucketUnit: String, // "jour", "semaine", "mois"
    val totalPlays: Int,
    val totalMinutesPlayed: Int,
    val downloadedTracksInPeriod: Int,
    val downloadedBytesInPeriod: Long,
    val buckets: List<StatsBucket>,
    val topSongs: List<RankedStatItem>,
    val topPlayedArtists: List<RankedStatItem>,
    val topDownloadedArtists: List<RankedStatItem>
)

data class PlayEventInput(
    val songKey: String,
    val title: String,
    val artist: String,
    val coverUrl: String,
    val durationPlayedMs: Long,
    val playedAtMs: Long
)

data class DownloadEventInput(
    val artist: String,
    val coverUrl: String,
    val fileSizeBytes: Long,
    val addedAtMs: Long
)

object StatsCalculator {
    val PERIODS = listOf(7, 30, 90, 365, 0)
    private val DAY_FMT = DateTimeFormatter.ofPattern("dd/MM")
    private val MONTH_FMT = DateTimeFormatter.ofPattern("MM/yy")

    fun compute(
        periodDays: Int,
        plays: List<PlayEventInput>,
        downloads: List<DownloadEventInput>,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AccountStatsReport {
        val cleanPeriod = if (periodDays in PERIODS) periodDays else 30
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

        val startDate: LocalDate = if (cleanPeriod > 0) {
            today.minusDays((cleanPeriod - 1).toLong())
        } else {
            val earliestMs = listOfNotNull(
                plays.minOfOrNull { it.playedAtMs },
                downloads.minOfOrNull { it.addedAtMs }
            ).filter { it > 0L }.minOrNull()
            if (earliestMs != null) {
                Instant.ofEpochMilli(earliestMs).atZone(zoneId).toLocalDate()
            } else {
                today.minusDays(29)
            }
        }

        val spanDays = ChronoUnit.DAYS.between(startDate, today).toInt().coerceAtLeast(1) + 1
        val unit = when {
            cleanPeriod in listOf(7, 30) || (cleanPeriod == 0 && spanDays <= 45) -> "jour"
            cleanPeriod == 90 || (cleanPeriod == 0 && spanDays <= 180) -> "semaine"
            else -> "mois"
        }

        val playsInWindow = plays.filter {
            val d = Instant.ofEpochMilli(it.playedAtMs).atZone(zoneId).toLocalDate()
            !d.isBefore(startDate) && !d.isAfter(today)
        }
        val downloadsInWindow = downloads.filter {
            val d = Instant.ofEpochMilli(it.addedAtMs).atZone(zoneId).toLocalDate()
            !d.isBefore(startDate) && !d.isAfter(today)
        }

        val buckets = buildBuckets(startDate, today, unit, playsInWindow, downloadsInWindow, zoneId)

        val topSongs = playsInWindow
            .groupBy { it.songKey.ifBlank { "${it.artist}|${it.title}".lowercase() } }
            .values
            .map { grp ->
                val sample = grp.first()
                val mins = (grp.sumOf { it.durationPlayedMs } / 60_000.0).toInt()
                RankedStatItem(
                    title = sample.title,
                    subtitle = sample.artist,
                    artworkUrl = grp.firstNotNullOfOrNull { it.coverUrl.takeIf(String::isNotBlank) }.orEmpty(),
                    count = grp.size,
                    secondaryLabel = if (mins > 0) "${mins} min" else ""
                )
            }
            .sortedByDescending { it.count }
            .take(10)

        val topArtists = playsInWindow
            .groupBy { SongIdentity.primaryArtistToken(it.artist).ifBlank { it.artist.lowercase() } }
            .values
            .map { grp ->
                val sample = grp.first()
                val display = sample.artist.substringBefore(",").trim().ifBlank { sample.artist }
                val mins = (grp.sumOf { it.durationPlayedMs } / 60_000.0).toInt()
                RankedStatItem(
                    title = display,
                    artworkUrl = grp.firstNotNullOfOrNull { it.coverUrl.takeIf(String::isNotBlank) }.orEmpty(),
                    count = grp.size,
                    secondaryLabel = "${mins} min"
                )
            }
            .sortedByDescending { it.count }
            .take(10)

        val topDlArtists = downloadsInWindow
            .groupBy { SongIdentity.primaryArtistToken(it.artist).ifBlank { it.artist.lowercase() } }
            .values
            .map { grp ->
                val sample = grp.first()
                val display = sample.artist.substringBefore(",").trim().ifBlank { sample.artist }
                val mb = grp.sumOf { it.fileSizeBytes } / (1024.0 * 1024.0)
                RankedStatItem(
                    title = display,
                    artworkUrl = grp.firstNotNullOfOrNull { it.coverUrl.takeIf(String::isNotBlank) }.orEmpty(),
                    count = grp.size,
                    secondaryLabel = "%.1f Mo".format(mb)
                )
            }
            .sortedByDescending { it.count }
            .take(10)

        return AccountStatsReport(
            periodDays = cleanPeriod,
            bucketUnit = unit,
            totalPlays = playsInWindow.size,
            totalMinutesPlayed = (playsInWindow.sumOf { it.durationPlayedMs } / 60_000L).toInt(),
            downloadedTracksInPeriod = downloadsInWindow.size,
            downloadedBytesInPeriod = downloadsInWindow.sumOf { it.fileSizeBytes },
            buckets = buckets,
            topSongs = topSongs,
            topPlayedArtists = topArtists,
            topDownloadedArtists = topDlArtists
        )
    }

    private fun buildBuckets(
        startDate: LocalDate,
        endDate: LocalDate,
        unit: String,
        plays: List<PlayEventInput>,
        downloads: List<DownloadEventInput>,
        zoneId: ZoneId
    ): List<StatsBucket> {
        val out = mutableListOf<StatsBucket>()
        when (unit) {
            "jour" -> {
                var cur = startDate
                while (!cur.isAfter(endDate)) {
                    val dayPlays = plays.filter { Instant.ofEpochMilli(it.playedAtMs).atZone(zoneId).toLocalDate() == cur }
                    val dayDls = downloads.count { Instant.ofEpochMilli(it.addedAtMs).atZone(zoneId).toLocalDate() == cur }
                    out += StatsBucket(
                        label = cur.format(DAY_FMT),
                        playCount = dayPlays.size,
                        minutesPlayed = dayPlays.sumOf { it.durationPlayedMs } / 60_000.0,
                        downloadsCount = dayDls
                    )
                    cur = cur.plusDays(1)
                }
            }
            "semaine" -> {
                var cur = startDate
                while (!cur.isAfter(endDate)) {
                    val weekEnd = minOf(cur.plusDays(6), endDate)
                    val wkPlays = plays.filter {
                        val d = Instant.ofEpochMilli(it.playedAtMs).atZone(zoneId).toLocalDate()
                        !d.isBefore(cur) && !d.isAfter(weekEnd)
                    }
                    val wkDls = downloads.count {
                        val d = Instant.ofEpochMilli(it.addedAtMs).atZone(zoneId).toLocalDate()
                        !d.isBefore(cur) && !d.isAfter(weekEnd)
                    }
                    out += StatsBucket(
                        label = cur.format(DAY_FMT),
                        playCount = wkPlays.size,
                        minutesPlayed = wkPlays.sumOf { it.durationPlayedMs } / 60_000.0,
                        downloadsCount = wkDls
                    )
                    cur = cur.plusDays(7)
                }
            }
            else -> {
                var cur = startDate.withDayOfMonth(1)
                val endMonth = endDate.withDayOfMonth(1)
                while (!cur.isAfter(endMonth)) {
                    val mPlays = plays.filter {
                        val d = Instant.ofEpochMilli(it.playedAtMs).atZone(zoneId).toLocalDate()
                        d.year == cur.year && d.monthValue == cur.monthValue
                    }
                    val mDls = downloads.count {
                        val d = Instant.ofEpochMilli(it.addedAtMs).atZone(zoneId).toLocalDate()
                        d.year == cur.year && d.monthValue == cur.monthValue
                    }
                    out += StatsBucket(
                        label = cur.format(MONTH_FMT),
                        playCount = mPlays.size,
                        minutesPlayed = mPlays.sumOf { it.durationPlayedMs } / 60_000.0,
                        downloadsCount = mDls
                    )
                    cur = cur.plusMonths(1)
                }
            }
        }
        return out
    }
}
