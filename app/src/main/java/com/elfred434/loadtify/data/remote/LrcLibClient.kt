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
import kotlin.math.abs

data class LyricsPayload(
    val synced: String = "",
    val plain: String = ""
) {
    val hasAny: Boolean get() = synced.isNotBlank() || plain.isNotBlank()
}

/**
 * Fetches time-synced (.lrc) and plain lyrics from LRCLIB (https://lrclib.net),
 * matching Downtify's `downtify/lyrics.py` keyless pipeline.
 */
object LrcLibClient {

    private const val BASE_URL = "https://lrclib.net/api"
    private const val USER_AGENT = "Loadtify/1.0 (https://github.com/elfred434/loadtify_mob)"

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationSec: Int = 0
    ): LyricsPayload = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val primaryArtist = artist.substringBefore(",").trim()
        if (cleanTitle.isBlank() || primaryArtist.isBlank()) return@withContext LyricsPayload()

        // 1. Direct lookup with duration when available
        if (durationSec > 0) {
            runCatching {
                val url = buildString {
                    append("$BASE_URL/get?track_name=${enc(cleanTitle)}")
                    append("&artist_name=${enc(primaryArtist)}")
                    if (album.isNotBlank()) append("&album_name=${enc(album)}")
                    append("&duration=$durationSec")
                }
                val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val parsed = extractLyrics(obj)
                        if (parsed.hasAny) return@withContext parsed
                    }
                }
            }
        }

        // 2. Fallback search ranked by synced availability & duration proximity
        runCatching {
            val q = enc("$primaryArtist $cleanTitle")
            val req = Request.Builder()
                .url("$BASE_URL/search?q=$q")
                .header("User-Agent", USER_AGENT)
                .build()
            HttpClients.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val arr = HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonArray
                    ?: return@use
                val candidates = arr.mapNotNull { it as? JsonObject }
                val best = candidates
                    .filter { extractLyrics(it).hasAny }
                    .minByOrNull { cand ->
                        val syncedBonus = if (cand.str("syncedLyrics").isNotBlank()) 0 else 500
                        val candDur = cand.int("duration") ?: durationSec
                        val diff = if (durationSec > 0 && candDur > 0) abs(candDur - durationSec) else 0
                        syncedBonus + diff
                    }
                if (best != null) {
                    return@withContext extractLyrics(best)
                }
            }
        }

        LyricsPayload()
    }

    private fun extractLyrics(obj: JsonObject): LyricsPayload = LyricsPayload(
        synced = obj.str("syncedLyrics").trim(),
        plain = obj.str("plainLyrics").trim()
    )

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
}
