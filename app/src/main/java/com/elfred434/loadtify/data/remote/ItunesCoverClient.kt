package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ReleaseClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder
import java.text.Normalizer

data class ReleaseArtworkMatch(
    val coverUrl: String,
    val albumName: String,
    val albumArtist: String,
    val trackNumber: Int,
    val releaseYear: String,
    val isGenuineAlbum: Boolean = false,
    val totalTracks: Int = 0
)

/**
 * Ported & enhanced from Downtify's `downtify/itunes.py` & `downtify/cover_sources.py`.
 * Finds both:
 * 1. The song's **true parent multi-track Album / EP** (`isGenuineAlbum = true`, e.g. `HAUNTED` -> `THE CASTLE NEVER FALLS` Track #11/14),
 *    looking past `- Single` pre-releases and rejecting multi-artist compilations / DJ mixes.
 * 2. High-resolution (1000x1000) genuine release artwork (`bestSingleMatch` fallback when the song is a standalone single).
 */
object ItunesCoverClient {

    private val PAREN_NOISE_REGEX = Regex(
        """\s*[\(\[](?:official|audio|video|lyric|lyrics|visualizer|hd|hq|remaster|remastered|deluxe|explicit|clean|version|edit|radio edit|feat\.?|ft\.?)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
    private val VARIANT_MARKERS = listOf(
        "remix", "live", "karaoke", "instrumental", "acoustic", "sped up", "slowed", "nightcore", "8d", "cover", "mashup"
    )
    private val COMPILATION_ARTIST_NAMES = setOf(
        "various artists", "various", "multi interpretes", "multi artistes", "compilation", "varios artistas", "soundtrack"
    )
    private val COMPILATION_TITLE_NOISE = listOf(
        "now that s what i call", "nrj ", "fun radio", "skyrock", "dj mix", "workout",
        "party hits", "summer hits", "top 50", "hits 20", "karaoke", "tribute to", "lullaby", "8 bit"
    )

    /**
     * Strict validator ensuring playlist banners, artist avatars, mosaics, and 16:9
     * video frames are NEVER accepted as a song's album cover.
     */
    fun isPlaylistOrNonAlbumCoverUrl(url: String): Boolean {
        if (url.isBlank()) return true
        val lower = url.lowercase()

        if (lower.contains("mosaic.scdn.co") ||
            lower.contains("pickasso") ||
            lower.contains("charts-images") ||
            lower.contains("seeded-session") ||
            lower.contains("daily-mix") ||
            lower.contains("lineup-images") ||
            lower.contains("newjams") ||
            lower.contains("thisis-images")
        ) {
            return true
        }

        if (lower.contains("scdn.co") || lower.contains("spotifycdn.com")) {
            return !lower.contains("ab67616d")
        }

        if (lower.contains("dzcdn.net")) {
            return !lower.contains("/images/cover/")
        }

        if (lower.contains("ytimg.com") || lower.contains("img.youtube.com")) {
            return true
        }

        return false
    }

    fun normalizeKey(raw: String): String {
        val stripped = Normalizer.normalize(raw, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
        return NON_ALNUM_REGEX.replace(stripped, " ").trim()
    }

    fun cleanTitleKey(raw: String): String {
        val noParens = PAREN_NOISE_REGEX.replace(raw, "")
        val beforeFeat = noParens.replace(
            Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE),
            ""
        )
        return normalizeKey(beforeFeat)
    }

    fun samePrimaryArtist(wantedArtist: String, candidateArtist: String): Boolean {
        val wa = normalizeKey(wantedArtist.split(",", "&", "/", ";").firstOrNull().orEmpty())
        val ca = normalizeKey(candidateArtist)
        if (wa.isBlank() || ca.isBlank()) return false
        if (ca in COMPILATION_ARTIST_NAMES) return false
        return ca == wa || ca.contains(wa) || wa.contains(ca)
    }

    fun isCompilationLikeTitle(albumTitle: String): Boolean {
        val norm = normalizeKey(albumTitle)
        if (norm.isBlank()) return true
        return COMPILATION_TITLE_NOISE.any { norm.contains(it.trim()) }
    }

    fun cleanCanonicalAlbumTitle(rawCollectionName: String): String =
        rawCollectionName
            .replace(Regex("""\s*-\s*(?:Single|EP)$""", RegexOption.IGNORE_CASE), "")
            .trim()

    fun scoreGenuineAlbumCandidate(
        rawCollectionName: String,
        trackCount: Int,
        wantedSongTitle: String
    ): Int {
        val lower = rawCollectionName.lowercase()
        var score = 100
        when {
            lower.contains("live") || lower.contains("concert") -> score -= 55
            lower.contains("greatest hits") || lower.contains("best of") || lower.contains("the highlights") -> score -= 45
            lower.endsWith("- ep") || trackCount in 3..6 -> score -= 10
            lower.contains("deluxe") || lower.contains("réédition") || lower.contains("reedition") ||
                lower.contains("expanded") || lower.contains("bonus") -> score += 10
            else -> score += 25 // Original standard studio album gets top rank!
        }
        // Slight preference for full-length albums (7..24 tracks) over massive box sets
        if (trackCount in 7..24) score += 8
        // Ensure self-titled 1-2 track releases never score as albums
        if (trackCount <= 2 && ReleaseClassifier.baseSongKey(rawCollectionName) == ReleaseClassifier.baseSongKey(wantedSongTitle)) {
            return -100
        }
        return score
    }

    fun sameSong(
        wantedArtist: String,
        wantedTitle: String,
        candidateArtists: List<String>,
        candidateTitle: String
    ): Boolean {
        val wt = cleanTitleKey(wantedTitle)
        val ct = cleanTitleKey(candidateTitle)
        if (wt.isBlank() || ct.isBlank()) return false

        val wantedLower = normalizeKey(wantedTitle)
        val candLower = normalizeKey(candidateTitle)
        for (marker in VARIANT_MARKERS) {
            val wantedHas = wantedLower.contains(marker)
            val candHas = candLower.contains(marker)
            if (!wantedHas && candHas) return false
        }

        if (ct != wt) return false

        val wa = normalizeKey(wantedArtist.split(",", "&", "/").firstOrNull().orEmpty())
        if (wa.isBlank()) return true

        return candidateArtists.any { ca ->
            val na = normalizeKey(ca)
            na.isNotBlank() && (na == wa || na.contains(wa) || wa.contains(na))
        }
    }

    suspend fun findTrackRelease(artist: String, title: String): ReleaseArtworkMatch? =
        withContext(Dispatchers.IO) {
            val usMatch = searchStore(artist, title, country = null, limit = 25)
            if (usMatch != null && usMatch.isGenuineAlbum) return@withContext usMatch

            val frMatch = searchStore(artist, title, country = "FR", limit = 20)
            when {
                frMatch != null && frMatch.isGenuineAlbum -> frMatch
                usMatch != null -> usMatch
                else -> frMatch
            }
        }

    private fun searchStore(
        artist: String,
        title: String,
        country: String?,
        limit: Int
    ): ReleaseArtworkMatch? = runCatching {
        val primaryArtist = artist.split(",", "&").firstOrNull()?.trim().orEmpty()
        val cleanTitle = PAREN_NOISE_REGEX.replace(title, "").trim()
        val query = URLEncoder.encode("$primaryArtist $cleanTitle".trim(), "UTF-8")
        val countryParam = if (!country.isNullOrBlank()) "country=$country&" else ""
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?${countryParam}media=music&entity=song&limit=$limit&term=$query")
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        val root = HttpClients.json.parseToJsonElement(body).jsonObject
        val results = root["results"] as? JsonArray ?: return null

        var bestAlbumScore = Int.MIN_VALUE
        var bestAlbumMatch: ReleaseArtworkMatch? = null
        var bestSingleMatch: ReleaseArtworkMatch? = null

        for (el in results) {
            val obj = el as? JsonObject ?: continue
            val trackName = obj.str("trackName")
            val artistName = obj.str("artistName")
            val rawCollectionArtist = obj.str("collectionArtistName")
            val collectionArtist = rawCollectionArtist.ifBlank { artistName }

            if (!sameSong(primaryArtist, cleanTitle, listOf(artistName), trackName)) {
                continue
            }

            // Reject multi-artist compilations / DJ mixes owned by a different artist
            if (rawCollectionArtist.isNotBlank() && !samePrimaryArtist(primaryArtist, rawCollectionArtist)) {
                continue
            }
            if (normalizeKey(collectionArtist) in COMPILATION_ARTIST_NAMES) {
                continue
            }

            val art100 = obj.str("artworkUrl100")
            val hiResCover = if (art100.isNotBlank()) {
                art100.replace(Regex("""/\d+x\d+bb\."""), "/1000x1000bb.")
            } else ""
            if (hiResCover.isBlank()) continue

            val rawCollectionName = obj.str("collectionName").trim()
            if (rawCollectionName.isBlank() || isCompilationLikeTitle(rawCollectionName)) continue

            val trackCount = obj.int("trackCount") ?: 0
            val trackNum = obj.int("trackNumber") ?: 0
            val year = obj.str("releaseDate").take(4)

            val isExplicitSingle = rawCollectionName.endsWith("- Single", ignoreCase = true) ||
                ReleaseClassifier.isSingleTitleMarker(rawCollectionName) ||
                trackCount in 1..2

            if (!isExplicitSingle && trackCount >= 3) {
                val score = scoreGenuineAlbumCandidate(rawCollectionName, trackCount, cleanTitle)
                if (score > bestAlbumScore) {
                    bestAlbumScore = score
                    bestAlbumMatch = ReleaseArtworkMatch(
                        coverUrl = hiResCover,
                        albumName = cleanCanonicalAlbumTitle(rawCollectionName),
                        albumArtist = primaryArtist.ifBlank { collectionArtist },
                        trackNumber = trackNum,
                        releaseYear = year,
                        isGenuineAlbum = true,
                        totalTracks = trackCount
                    )
                }
            } else if (bestSingleMatch == null) {
                bestSingleMatch = ReleaseArtworkMatch(
                    coverUrl = hiResCover,
                    albumName = "",
                    albumArtist = primaryArtist.ifBlank { artistName },
                    trackNumber = 1,
                    releaseYear = year,
                    isGenuineAlbum = false,
                    totalTracks = trackCount.coerceAtLeast(1)
                )
            }
        }

        bestAlbumMatch ?: bestSingleMatch
    }.getOrNull()

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
}
