package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LyricsPayload
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder
import java.util.Base64
import kotlin.math.abs

/**
 * Direct Kotlin port of Downtify v3.14.0's `downtify/lyrics.py` + Lyrics Finder:
 * 1. LRCLIB (`/api/get` exact duration match + `/api/search` ranked match) for synced `.lrc`
 * 2. NetEase Cloud Music (`music.163.com`) fallback for synced `.lrc`
 * 3. Lyrics-to-Song search (`searchSongsByLyrics`) via LRCLIB + Genius API (using masked build-time token or user token)
 */
object LyricsEngine {

    private const val LRCLIB_BASE = "https://lrclib.net/api"

    suspend fun fetchLyricsForSong(
        title: String,
        artist: String,
        album: String = "",
        durationSec: Int = 0
    ): LyricsPayload = withContext(Dispatchers.IO) {
        fetchFromLrcLib(title, artist, album, durationSec)?.let { if (!it.isEmpty) return@withContext it }
        fetchFromNetEase(title, artist)?.let { if (!it.isEmpty) return@withContext it }
        LyricsPayload()
    }

    suspend fun searchLyricsCandidates(
        title: String,
        artist: String
    ): List<LyricsPayload> = withContext(Dispatchers.IO) {
        val q = "$artist $title".trim()
        if (q.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(q, "UTF-8")
        val raw = HttpClients.getText("$LRCLIB_BASE/search?q=$enc") ?: return@withContext emptyList()
        val arr = runCatching { HttpClients.json.parseToJsonElement(raw) as? JsonArray }.getOrNull()
            ?: return@withContext emptyList()

        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val synced = obj.str("syncedLyrics").trim()
            val plain = obj.str("plainLyrics").trim()
            if (synced.isBlank() && plain.isBlank()) return@mapNotNull null
            LyricsPayload(
                syncedLrc = synced,
                plainLyrics = plain,
                provider = "LRCLIB",
                trackTitle = obj.str("trackName").ifBlank { obj.str("name") },
                artistName = obj.str("artistName")
            )
        }.take(12)
    }

    /**
     * Port of Downtify's `/api/finder/search`: find songs by typing remembered lyrics lines.
     */
    suspend fun searchSongsByLyrics(
        lyricsQuery: String,
        customGeniusToken: String = ""
    ): List<CatalogSong> = withContext(Dispatchers.IO) {
        val cleaned = lyricsQuery.trim()
        if (cleaned.isBlank()) return@withContext emptyList()

        val foundPairs = mutableListOf<Pair<String, String>>()

        // 1. Genius API if token available (masked build-time secret or custom user token)
        val geniusToken = customGeniusToken.trim().ifBlank { decodeBuildTimeGeniusToken() }
        if (geniusToken.isNotBlank()) {
            val enc = URLEncoder.encode(cleaned, "UTF-8")
            val body = HttpClients.getText(
                url = "https://api.genius.com/search?q=$enc",
                headers = mapOf("Authorization" to "Bearer $geniusToken")
            )
            if (body != null) {
                runCatching {
                    val hits = HttpClients.json.parseToJsonElement(body).jsonObject
                        .obj("response")?.arr("hits")
                    hits?.forEach { hitEl ->
                        val res = (hitEl as? JsonObject)?.obj("result") ?: return@forEach
                        val songTitle = res.str("title")
                        val artistName = res.obj("primary_artist")?.str("name").orEmpty()
                        if (songTitle.isNotBlank() && artistName.isNotBlank()) {
                            foundPairs += artistName to songTitle
                        }
                    }
                }
            }
        }

        // 2. LRCLIB full-text lyrics search (zero-key, fast, accurate)
        val encLrc = URLEncoder.encode(cleaned, "UTF-8")
        val lrcRaw = HttpClients.getText("$LRCLIB_BASE/search?q=$encLrc")
        if (lrcRaw != null) {
            runCatching {
                val arr = HttpClients.json.parseToJsonElement(lrcRaw) as? JsonArray
                arr?.take(10)?.forEach { el ->
                    val obj = el as? JsonObject ?: return@forEach
                    val songTitle = obj.str("trackName").ifBlank { obj.str("name") }
                    val artistName = obj.str("artistName")
                    if (songTitle.isNotBlank() && artistName.isNotBlank()) {
                        foundPairs += artistName to songTitle
                    }
                }
            }
        }

        // Deduplicate & enrich top hits with YouTube Music 1200px catalog metadata
        val uniqueQueries = foundPairs
            .distinctBy { (a, t) -> SongIdentity.buildKey(a, t) }
            .take(8)

        val out = mutableListOf<CatalogSong>()
        for ((artistName, songTitle) in uniqueQueries) {
            val ytm = YouTubeMusicClient.searchSongs("$artistName $songTitle", limit = 2).firstOrNull()
            if (ytm != null) {
                out += ytm
            } else {
                out += CatalogSong(
                    id = "lyrics:${SongIdentity.buildKey(artistName, songTitle)}",
                    title = songTitle,
                    artists = listOf(artistName)
                )
            }
        }
        out.distinctBy { it.songKey.ifBlank { it.id } }
    }

    private suspend fun fetchFromLrcLib(
        title: String,
        artist: String,
        album: String,
        durationSec: Int
    ): LyricsPayload? {
        if (title.isBlank()) return null

        if (artist.isNotBlank() && durationSec > 0) {
            val url = buildString {
                append("$LRCLIB_BASE/get?track_name=")
                append(URLEncoder.encode(title, "UTF-8"))
                append("&artist_name=")
                append(URLEncoder.encode(artist, "UTF-8"))
                if (album.isNotBlank()) {
                    append("&album_name=")
                    append(URLEncoder.encode(album, "UTF-8"))
                }
                append("&duration=$durationSec")
            }
            val direct = HttpClients.getText(url)
            if (direct != null) {
                parseLrcLibObj(direct)?.let { if (!it.isEmpty) return it }
            }
        }

        val encQ = URLEncoder.encode("$artist $title".trim(), "UTF-8")
        val searchRaw = HttpClients.getText("$LRCLIB_BASE/search?q=$encQ") ?: return null
        val arr = runCatching { HttpClients.json.parseToJsonElement(searchRaw) as? JsonArray }.getOrNull()
            ?: return null

        val wantedTitle = SongIdentity.titleKey(title)
        val wantedArtist = SongIdentity.primaryArtistToken(artist)

        val best = arr.mapNotNull { it as? JsonObject }
            .filter { obj -> obj.str("syncedLyrics").isNotBlank() || obj.str("plainLyrics").isNotBlank() }
            .maxByOrNull { obj ->
                var score = 0
                if (obj.str("syncedLyrics").isNotBlank()) score += 40
                if (SongIdentity.titleKey(obj.str("trackName")) == wantedTitle) score += 35
                if (wantedArtist.isNotBlank() &&
                    SongIdentity.normalizeToken(obj.str("artistName")).contains(wantedArtist)
                ) {
                    score += 30
                }
                val dur = obj.int("duration")
                if (durationSec > 0 && dur > 0 && abs(durationSec - dur) <= 4) score += 20
                score
            } ?: return null

        return LyricsPayload(
            syncedLrc = best.str("syncedLyrics").trim(),
            plainLyrics = best.str("plainLyrics").trim(),
            provider = "LRCLIB",
            trackTitle = best.str("trackName"),
            artistName = best.str("artistName")
        )
    }

    private suspend fun fetchFromNetEase(title: String, artist: String): LyricsPayload? {
        val q = "$artist $title".trim()
        if (q.isBlank()) return null
        val enc = URLEncoder.encode(q, "UTF-8")
        val searchRaw = HttpClients.getText(
            url = "https://music.163.com/api/search/get?s=$enc&type=1&limit=5",
            headers = mapOf("Referer" to "https://music.163.com/")
        ) ?: return null

        val songs = runCatching {
            HttpClients.json.parseToJsonElement(searchRaw).jsonObject
                .obj("result")?.arr("songs")
        }.getOrNull() ?: return null

        val wantedTitle = SongIdentity.titleKey(title)
        val matchedSong = songs.mapNotNull { it as? JsonObject }.firstOrNull { s ->
            SongIdentity.titleKey(s.str("name")) == wantedTitle
        } ?: (songs.firstOrNull() as? JsonObject) ?: return null

        val neteaseId = matchedSong.str("id")
        if (neteaseId.isBlank()) return null

        val lyricRaw = HttpClients.getText(
            url = "https://music.163.com/api/song/lyric?id=$neteaseId&lv=1&kv=1&tv=-1",
            headers = mapOf("Referer" to "https://music.163.com/")
        ) ?: return null

        val lrcText = runCatching {
            HttpClients.json.parseToJsonElement(lyricRaw).jsonObject
                .obj("lrc")?.str("lyric")?.trim().orEmpty()
        }.getOrDefault("")

        if (lrcText.isBlank()) return null
        return if (lrcText.contains("[0")) {
            LyricsPayload(syncedLrc = lrcText, provider = "NetEase", trackTitle = title, artistName = artist)
        } else {
            LyricsPayload(plainLyrics = lrcText, provider = "NetEase", trackTitle = title, artistName = artist)
        }
    }

    private fun parseLrcLibObj(rawJson: String): LyricsPayload? = runCatching {
        val obj = HttpClients.json.parseToJsonElement(rawJson).jsonObject
        val synced = obj.str("syncedLyrics").trim()
        val plain = obj.str("plainLyrics").trim()
        if (synced.isBlank() && plain.isBlank()) null
        else LyricsPayload(
            syncedLrc = synced,
            plainLyrics = plain,
            provider = "LRCLIB",
            trackTitle = obj.str("trackName"),
            artistName = obj.str("artistName")
        )
    }.getOrNull()

    private fun decodeBuildTimeGeniusToken(): String = runCatching {
        val maskedB64 = BuildConfig.GENIUS_TOKEN_MASKED
        val keyB64 = BuildConfig.GENIUS_TOKEN_KEY
        if (maskedB64.isBlank() || keyB64.isBlank()) return ""
        val masked = Base64.getDecoder().decode(maskedB64)
        val key = Base64.getDecoder().decode(keyB64)
        if (masked.size != key.size || masked.isEmpty()) return ""
        val plain = ByteArray(masked.size) { i -> (masked[i].toInt() xor key[i].toInt()).toByte() }
        String(plain, Charsets.UTF_8).trim()
    }.getOrDefault("")

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()
    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: 0
}
