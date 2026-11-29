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
 * metadata for an individual track, verifying `sameSong` so another song's or
 * playlist's cover is never used.
 */
object ItunesCoverClient {

    private val PAREN_NOISE_REGEX = Regex(
        """\s*[\(\[](?:official|audio|video|lyric|lyrics|visualizer|hd|hq|remaster|deluxe|explicit|clean|feat\.?|ft\.?)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")

    fun normalizeKey(raw: String): String {
        val stripped = Normalizer.normalize(raw, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
        return NON_ALNUM_REGEX.replace(stripped, " ").trim()
    }

    fun cleanTitleKey(raw: String): String {
        val noParens = PAREN_NOISE_REGEX.replace(raw, "")
        val beforeFeat = noParens.replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
        return normalizeKey(beforeFeat)
    }

    fun sameSong(
        wantedArtist: String,
        wantedTitle: String,
        candidateArtists: List<String>,
        candidateTitle: String
    ): Boolean {
        val wt = cleanTitleKey(wantedTitle)
        val wa = normalizeKey(wantedArtist.split(",", "&", "/").firstOrNull().orEmpty())
        val ct = cleanTitleKey(candidateTitle)
        if (wt.isBlank() || ct.isBlank()) return false
        val titleMatches = ct == wt || ct.startsWith("$wt ") || wt.startsWith("$ct ")
        if (!titleMatches) return false
        if (wa.isBlank()) return true
        return candidateArtists.any { ca ->
            val na = normalizeKey(ca)
            na == wa || na.contains(wa) || wa.contains(na)
        }
    }

    suspend fun findTrackRelease(artist: String, title: String): ReleaseArtworkMatch? =
        withContext(Dispatchers.IO) {
            runCatching {
                val primaryArtist = artist.split(",", "&").firstOrNull()?.trim().orEmpty()
                val cleanTitle = PAREN_NOISE_REGEX.replace(title, "").trim()
                val query = URLEncoder.encode("$primaryArtist $cleanTitle".trim(), "UTF-8")
                val req = Request.Builder()
                    .url("https://itunes.apple.com/search?media=music&entity=song&limit=10&term=$query")
                    .header("User-Agent", HttpClients.BROWSER_UA)
                    .build()
                val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    resp.body?.string().orEmpty()
                }
                val root = HttpClients.json.parseToJsonElement(body).jsonObject
                val results = root["results"] as? JsonArray ?: return@withContext null

                for (el in results) {
                    val obj = el as? JsonObject ?: continue
                    val trackName = obj.str("trackName")
                    val artistName = obj.str("artistName")
                    val collectionArtist = obj.str("collectionArtistName").ifBlank { artistName }
                    if (!sameSong(primaryArtist, cleanTitle, listOf(artistName, collectionArtist), trackName)) {
                        continue
                    }
                    val art100 = obj.str("artworkUrl100")
                    val hiResCover = if (art100.isNotBlank()) {
                        art100.replace(Regex("""/\d+x\d+bb\."""), "/1000x1000bb.")
                    } else ""
                    if (hiResCover.isBlank()) continue

                    val albumName = obj.str("collectionName")
                        .replace(Regex("""\s*-\s*Single$""", RegexOption.IGNORE_CASE), "")
                        .trim()
                    val trackNum = obj.int("trackNumber") ?: 0
                    val year = obj.str("releaseDate").take(4)

                    return@withContext ReleaseArtworkMatch(
                        coverUrl = hiResCover,
                        albumName = albumName,
                        albumArtist = collectionArtist,
                        trackNumber = trackNum,
                        releaseYear = year
                    )
                }
                null
            }.getOrNull()
        }

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
}
