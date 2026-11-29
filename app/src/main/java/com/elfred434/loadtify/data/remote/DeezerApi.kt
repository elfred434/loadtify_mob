package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder

/**
 * Keyless Deezer API client for instant track search, trending charts,
 * 30s audio previews and Deezer track/album/playlist/artist link resolution.
 */
object DeezerApi {

    private val DEEZER_URL_REGEX = Regex(
        """(?:https?://)?(?:www\.)?deezer\.com/(?:[a-z]{2}/)?(track|album|playlist|artist)/(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val DEEZER_SHORT_REGEX = Regex(
        """https?://(?:deezer\.page\.link|dzr\.page\.link)/[A-Za-z0-9_-]+""",
        RegexOption.IGNORE_CASE
    )

    fun isDeezerUrl(input: String): Boolean {
        val t = input.trim()
        return DEEZER_URL_REGEX.containsMatchIn(t) || DEEZER_SHORT_REGEX.containsMatchIn(t)
    }

    suspend fun fetchTrendingTracks(limit: Int = 25): List<ResolvedTrack> =
        withContext(Dispatchers.IO) {
            val root = getJson("https://api.deezer.com/chart/0/tracks?limit=$limit")
            val data = root["data"] as? JsonArray ?: return@withContext emptyList()
            data.mapNotNull { (it as? JsonObject)?.let(::parseTrackRow) }
        }

    suspend fun searchTracks(query: String, limit: Int = 30): List<ResolvedTrack> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val root = getJson("https://api.deezer.com/search/track?q=$encoded&limit=$limit")
            val data = root["data"] as? JsonArray ?: return@withContext emptyList()
            data.mapNotNull { (it as? JsonObject)?.let(::parseTrackRow) }
        }

    suspend fun resolveUrl(rawUrl: String): ResolvedCollection = withContext(Dispatchers.IO) {
        val expanded = if (DEEZER_SHORT_REGEX.containsMatchIn(rawUrl)) {
            expandShortUrl(rawUrl)
        } else {
            rawUrl
        }
        val match = DEEZER_URL_REGEX.find(expanded)
            ?: throw IllegalArgumentException("Lien Deezer non reconnu")
        val kind = match.groupValues[1].lowercase()
        val id = match.groupValues[2]

        when (kind) {
            "track" -> {
                val obj = getJson("https://api.deezer.com/track/$id")
                val track = parseTrackRow(obj)
                    ?: throw IllegalStateException("Titre Deezer introuvable")
                ResolvedCollection(
                    kind = "track",
                    title = track.title,
                    subtitle = track.artist,
                    coverUrl = track.coverUrl,
                    source = "Deezer",
                    releaseYear = track.releaseYear,
                    tracks = listOf(track)
                )
            }

            "album" -> {
                val obj = getJson("https://api.deezer.com/album/$id")
                val title = obj.str("title").ifBlank { "Album Deezer" }
                val cover = obj.str("cover_xl").ifBlank { obj.str("cover_big") }
                val albumArtist = (obj["artist"] as? JsonObject)?.str("name").orEmpty()
                val year = obj.str("release_date").take(4)
                val data = (obj["tracks"] as? JsonObject)?.get("data") as? JsonArray
                    ?: JsonArray(emptyList())
                val tracks = data.mapIndexedNotNull { idx, item ->
                    val row = item as? JsonObject ?: return@mapIndexedNotNull null
                    parseTrackRow(
                        row,
                        fallbackAlbum = title,
                        fallbackAlbumArtist = albumArtist,
                        fallbackCover = cover,
                        fallbackYear = year,
                        fallbackTrackNum = idx + 1
                    )
                }
                ResolvedCollection(
                    kind = "album",
                    title = title,
                    subtitle = albumArtist,
                    coverUrl = cover,
                    source = "Deezer",
                    releaseYear = year,
                    tracks = tracks
                )
            }

            "playlist" -> {
                val obj = getJson("https://api.deezer.com/playlist/$id")
                val title = obj.str("title").ifBlank { "Playlist Deezer" }
                val cover = obj.str("picture_xl").ifBlank { obj.str("picture_big") }
                val creator = (obj["creator"] as? JsonObject)?.str("name").orEmpty()
                val data = (obj["tracks"] as? JsonObject)?.get("data") as? JsonArray
                    ?: JsonArray(emptyList())
                val tracks = data.mapNotNull { item ->
                    (item as? JsonObject)?.let { parseTrackRow(it, fallbackCover = cover) }
                }
                ResolvedCollection(
                    kind = "playlist",
                    title = title,
                    subtitle = creator.ifBlank { "${tracks.size} titres" },
                    coverUrl = cover,
                    source = "Deezer",
                    tracks = tracks
                )
            }

            "artist" -> {
                val info = getJson("https://api.deezer.com/artist/$id")
                val name = info.str("name").ifBlank { "Artiste Deezer" }
                val cover = info.str("picture_xl").ifBlank { info.str("picture_big") }
                val top = getJson("https://api.deezer.com/artist/$id/top?limit=25")
                val data = top["data"] as? JsonArray ?: JsonArray(emptyList())
                val tracks = data.mapNotNull { item ->
                    (item as? JsonObject)?.let { parseTrackRow(it, fallbackCover = cover) }
                }
                ResolvedCollection(
                    kind = "artist",
                    title = name,
                    subtitle = "Top titres",
                    coverUrl = cover,
                    source = "Deezer",
                    tracks = tracks
                )
            }

            else -> throw IllegalArgumentException("Type Deezer non supporté : $kind")
        }
    }

    private fun parseTrackRow(
        obj: JsonObject,
        fallbackAlbum: String = "",
        fallbackAlbumArtist: String = "",
        fallbackCover: String = "",
        fallbackYear: String = "",
        fallbackTrackNum: Int = 0
    ): ResolvedTrack? {
        val id = obj.str("id")
        val title = obj.str("title")
        if (title.isBlank()) return null

        val artistObj = obj["artist"] as? JsonObject
        val primaryArtist = artistObj?.str("name").orEmpty().ifBlank { "Artiste inconnu" }
        val contributors = (obj["contributors"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.str("name")?.takeIf(String::isNotBlank) }
            .orEmpty()
        val artists = if (contributors.isNotEmpty()) contributors else listOf(primaryArtist)

        val albumObj = obj["album"] as? JsonObject
        val albumTitle = albumObj?.str("title").orEmpty().ifBlank { fallbackAlbum }
        val cover = albumObj?.str("cover_xl").orEmpty()
            .ifBlank { albumObj?.str("cover_big").orEmpty() }
            .ifBlank { albumObj?.str("cover_medium").orEmpty() }
            .ifBlank { fallbackCover }

        val year = obj.str("release_date").take(4)
            .ifBlank { albumObj?.str("release_date").orEmpty().take(4) }
            .ifBlank { fallbackYear }

        val trackNum = obj.int("track_position") ?: fallbackTrackNum
        val dur = obj.int("duration") ?: 0
        val explicit = obj.bool("explicit_lyrics")
        val preview = obj.str("preview")

        return ResolvedTrack(
            id = "deezer:${id.ifBlank { title.hashCode().toString() }}",
            source = "deezer",
            title = title,
            artist = artists.joinToString(", "),
            artists = artists,
            album = albumTitle.ifBlank { title },
            albumArtist = fallbackAlbumArtist.ifBlank { primaryArtist },
            durationSec = dur,
            trackNumber = trackNum,
            releaseYear = year,
            coverUrl = cover,
            explicit = explicit,
            previewUrl = preview,
            sourceUrl = obj.str("link").ifBlank { "https://www.deezer.com/track/$id" }
        )
    }

    private fun expandShortUrl(shortUrl: String): String {
        val match = DEEZER_SHORT_REGEX.find(shortUrl)?.value ?: return shortUrl
        val req = Request.Builder()
            .url(match)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        return runCatching {
            HttpClients.okHttp.newCall(req).execute().use { it.request.url.toString() }
        }.getOrDefault(shortUrl)
    }

    private fun getJson(url: String): JsonObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Deezer HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        return HttpClients.json.parseToJsonElement(body).jsonObject
    }

    private fun JsonObject.str(key: String): String =
        runCatching {
            val el: JsonElement = this[key] ?: return ""
            el.jsonPrimitive.content.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull ?: false }.getOrDefault(false)
}
