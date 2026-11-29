package com.elfred434.loadtify.data.remote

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
    val releaseYear: String
)

/**
 * Ported from Downtify's `downtify/itunes.py` & `downtify/cover_sources.py`.
 * Finds high-resolution (1000x1000) genuine single/album artwork and release
 * metadata for an individual track, strictly verifying `sameSong` and rejecting
 * playlist / compilation / remix covers.
 */
object ItunesCoverClient {

    private val PAREN_NOISE_REGEX = Regex(
        """\s*[\(\[](?:official|audio|video|lyric|lyrics|visualizer|hd|hq|remaster|remastered|deluxe|explicit|clean|version|edit|radio edit|feat\.?|ft\.?)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
    private val VARIANT_MARKERS = listOf(
        "remix", "live", "karaoke", "instrumental", "acoustic", "sped up", "slowed", "cover"
    )
    private val COMPILATION_ARTIST_NAMES = setOf(
        "various artists", "multi interpretes", "multi artistes", "compilation", "varios artistas"
    )

    /**
     * Strict validator ensuring playlist banners, artist avatars, mosaics, and 16:9
     * video frames are NEVER accepted as a song's album cover.
     */
    fun isPlaylistOrNonAlbumCoverUrl(url: String): Boolean {
        if (url.isBlank()) return true
        val lower = url.lowercase()

        // Explicit playlist/mosaic/editorial/radio Spotify hosts (note: mosaic.scdn.co embeds `ab67616d` tile IDs!)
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

        // On Spotify CDNs, ONLY `ab67616d` is a genuine album/single release cover!
        if (lower.contains("scdn.co") || lower.contains("spotifycdn.com")) {
            return !lower.contains("ab67616d")
        }

        // On Deezer CDNs, ONLY `/images/cover/` is a genuine album/single release cover!
        if (lower.contains("dzcdn.net")) {
            return !lower.contains("/images/cover/")
        }

        // YouTube 16:9 video frames are NOT square album covers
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

    fun sameSong(
        wantedArtist: String,
        wantedTitle: String,
        candidateArtists: List<String>,
        candidateTitle: String
    ): Boolean {
        val wt = cleanTitleKey(wantedTitle)
        val ct = cleanTitleKey(candidateTitle)
        if (wt.isBlank() || ct.isBlank()) return false

        // Reject unwanted remixes / live / karaoke / sped-up variants
        val wantedLower = normalizeKey(wantedTitle)
        val candLower = normalizeKey(candidateTitle)
        for (marker in VARIANT_MARKERS) {
            val wantedHas = wantedLower.contains(marker)
            val candHas = candLower.contains(marker)
            if (!wantedHas && candHas) return false
        }

        val titleMatches = ct == wt
        if (!titleMatches) return false

        val wa = normalizeKey(wantedArtist.split(",", "&", "/").firstOrNull().orEmpty())
        if (wa.isBlank()) return true

        return candidateArtists.any { ca ->
            val na = normalizeKey(ca)
            na.isNotBlank() && (na == wa || na.contains(wa) || wa.contains(na))
        }
    }

    suspend fun findTrackRelease(artist: String, title: String): ReleaseArtworkMatch? =
        withContext(Dispatchers.IO) {
            runCatching {
                val primaryArtist = artist.split(",", "&").firstOrNull()?.trim().orEmpty()
                val cleanTitle = PAREN_NOISE_REGEX.replace(title, "").trim()
                val query = URLEncoder.encode("$primaryArtist $cleanTitle".trim(), "UTF-8")
                val req = Request.Builder()
                    .url("https://itunes.apple.com/search?media=music&entity=song&limit=12&term=$query")
                    .header("User-Agent", HttpClients.BROWSER_UA)
                    .build()
                val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    resp.body?.string().orEmpty()
                }
                val root = HttpClients.json.parseToJsonElement(body).jsonObject
                val results = root["results"] as? JsonArray ?: return@withContext null

                var compilationFallback: ReleaseArtworkMatch? = null

                for (el in results) {
                    val obj = el as? JsonObject ?: continue
                    val trackName = obj.str("trackName")
                    val artistName = obj.str("artistName")
                    val rawCollectionArtist = obj.str("collectionArtistName")
                    val collectionArtist = rawCollectionArtist.ifBlank { artistName }

                    if (!sameSong(primaryArtist, cleanTitle, listOf(artistName), trackName)) {
                        continue
                    }

                    val art100 = obj.str("artworkUrl100")
                    val hiResCover = if (art100.isNotBlank()) {
                        art100.replace(Regex("""/\d+x\d+bb\."""), "/1000x1000bb.")
                    } else ""
                    if (hiResCover.isBlank()) continue

                    val rawCollectionName = obj.str("collectionName")
                    val albumName = rawCollectionName
                        .replace(Regex("""\s*-\s*(?:Single|EP)$""", RegexOption.IGNORE_CASE), "")
                        .trim()
                    val trackNum = obj.int("trackNumber") ?: 0
                    val year = obj.str("releaseDate").take(4)

                    val isCompilation = normalizeKey(collectionArtist) in COMPILATION_ARTIST_NAMES ||
                        rawCollectionName.contains("Hits ", ignoreCase = true) ||
                        rawCollectionName.contains("Now That's What", ignoreCase = true)

                    val match = ReleaseArtworkMatch(
                        coverUrl = hiResCover,
                        albumName = albumName,
                        albumArtist = if (isCompilation) artistName else collectionArtist,
                        trackNumber = trackNum,
                        releaseYear = year
                    )

                    if (!isCompilation) {
                        return@withContext match
                    } else if (compilationFallback == null) {
                        compilationFallback = match
                    }
                }
                compilationFallback
            }.getOrNull()
        }

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
}
