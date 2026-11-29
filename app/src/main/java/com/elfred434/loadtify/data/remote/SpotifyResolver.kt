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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request

/**
 * Resolves Spotify tracks, albums, playlists and artists directly from
 * public `open.spotify.com/embed` endpoints — no API key, no account, no Premium.
 * Ported from Downtify's `downtify/spotify.py`.
 */
object SpotifyResolver {

    private val SPOTIFY_URL_REGEX = Regex(
        """(?:https?://)?(?:open\.)?spotify\.com/(?:intl-[a-zA-Z-]+/)?(track|album|playlist|artist)/([A-Za-z0-9]+)""",
        RegexOption.IGNORE_CASE
    )
    private val SPOTIFY_SHORT_REGEX = Regex(
        """https?://(?:spotify\.link|spoti\.fi)/[A-Za-z0-9_-]+""",
        RegexOption.IGNORE_CASE
    )
    private val NEXT_DATA_REGEX = Regex(
        """<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val OG_ALBUM_REGEX = Regex(
        """<meta\s+name=["']music:album["']\s+content=["']https://open\.spotify\.com/album/([A-Za-z0-9]{22})""",
        RegexOption.IGNORE_CASE
    )
    private val OG_ALBUM_TRACK_REGEX = Regex(
        """<meta\s+name=["']music:album:track["']\s+content=["'](\d+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_RELEASE_DATE_REGEX = Regex(
        """<meta\s+name=["']music:release_date["']\s+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )

    private val SMALL_COVER_PREFIXES = listOf("ab67616d00001e02", "ab67616d00004851")
    private const val LARGEST_COVER_PREFIX = "ab67616d0000b273"

    fun isSpotifyUrl(input: String): Boolean {
        val text = input.trim()
        return text.startsWith("spotify:") ||
            SPOTIFY_URL_REGEX.containsMatchIn(text) ||
            SPOTIFY_SHORT_REGEX.containsMatchIn(text)
    }

    fun parseSpotifyUrl(url: String): Pair<String, String>? {
        val trimmed = url.trim()
        if (trimmed.startsWith("spotify:")) {
            val parts = trimmed.split(":")
            if (parts.size >= 3 && parts[1] in setOf("track", "album", "playlist", "artist")) {
                return parts[1] to parts[2]
            }
        }
        val match = SPOTIFY_URL_REGEX.find(trimmed) ?: return null
        return match.groupValues[1].lowercase() to match.groupValues[2]
    }

    fun upgradeCoverUrl(url: String): String {
        if (url.isBlank()) return ""
        var upgraded = url
        for (small in SMALL_COVER_PREFIXES) {
            if (upgraded.contains(small)) {
                upgraded = upgraded.replace(small, LARGEST_COVER_PREFIX)
            }
        }
        return upgraded
    }

    suspend fun resolve(rawUrl: String): ResolvedCollection = withContext(Dispatchers.IO) {
        val resolvedUrl = if (SPOTIFY_SHORT_REGEX.containsMatchIn(rawUrl)) {
            expandShortUrl(rawUrl)
        } else {
            rawUrl
        }
        val (kind, spotifyId) = parseSpotifyUrl(resolvedUrl)
            ?: throw IllegalArgumentException("Lien Spotify non reconnu")

        val entity = fetchEmbedEntity(kind, spotifyId)
        val title = entity.str("title").ifBlank { entity.str("name") }.ifBlank { "Spotify" }
        val cover = extractCoverUrl(entity)
        val releaseYear = extractYear(entity)

        when (kind) {
            "track" -> {
                val artists = extractArtists(entity)
                val primaryArtist = artists.firstOrNull() ?: "Artiste inconnu"
                val durationSec = ((entity.long("duration") ?: 0L) / 1000L).toInt()
                val explicit = entity.bool("isExplicit")
                val preview = entity["audioPreview"]?.objOrNull()?.str("url").orEmpty()

                // Enrich album title & track number from public track page OG tags if absent
                var albumName = entity["albumOfTrack"]?.objOrNull()?.str("name")
                    ?: entity["album"]?.objOrNull()?.str("name")
                    ?: ""
                var trackNum = entity.int("trackNumber") ?: 0
                var year = releaseYear

                if (albumName.isBlank() || year.isBlank()) {
                    val og = fetchTrackAlbumMetadata(spotifyId)
                    if (albumName.isBlank()) albumName = og.first
                    if (trackNum == 0) trackNum = og.second
                    if (year.isBlank()) year = og.third
                }

                val track = ResolvedTrack(
                    id = "spotify:$spotifyId",
                    source = "spotify",
                    title = title,
                    artist = artists.joinToString(", ").ifBlank { primaryArtist },
                    artists = artists.ifEmpty { listOf(primaryArtist) },
                    album = albumName.ifBlank { title },
                    albumArtist = primaryArtist,
                    durationSec = durationSec,
                    trackNumber = trackNum,
                    releaseYear = year,
                    coverUrl = cover,
                    explicit = explicit,
                    previewUrl = preview,
                    sourceUrl = "https://open.spotify.com/track/$spotifyId"
                )
                ResolvedCollection(
                    kind = "track",
                    title = track.title,
                    subtitle = track.artist,
                    coverUrl = cover,
                    source = "Spotify",
                    releaseYear = year,
                    tracks = listOf(track)
                )
            }

            "album", "playlist", "artist" -> {
                val ownerOrArtist = extractArtists(entity).joinToString(", ")
                    .ifBlank { entity.str("subtitle") }
                val rawList = entity["trackList"]?.arrayOrNull() ?: JsonArray(emptyList())
                val tracks = rawList.mapIndexedNotNull { index, item ->
                    val obj = item.objOrNull() ?: return@mapIndexedNotNull null
                    val inner = obj["track"]?.objOrNull() ?: obj
                    val tTitle = inner.str("title").ifBlank { inner.str("name") }
                    if (tTitle.isBlank()) return@mapIndexedNotNull null

                    val rowSubtitle = inner.str("subtitle").ifBlank { obj.str("subtitle") }
                    val rowArtists = extractArtists(inner).ifEmpty {
                        rowSubtitle.split(",", "&")
                            .map { it.replace("\u00A0", " ").trim() }
                            .filter { it.isNotBlank() }
                    }
                    val artistJoined = rowArtists.joinToString(", ")
                        .ifBlank { ownerOrArtist.ifBlank { "Artiste inconnu" } }
                    val uri = inner.str("uri")
                    val tid = uri.substringAfterLast(":", "item_$index")
                    val durSec = ((inner.long("duration") ?: 0L) / 1000L).toInt()
                    val rowCover = extractCoverUrl(inner).ifBlank { cover }
                    val preview = inner["audioPreview"]?.objOrNull()?.str("url").orEmpty()

                    ResolvedTrack(
                        id = "spotify:$tid",
                        source = "spotify",
                        title = tTitle,
                        artist = artistJoined,
                        artists = rowArtists.ifEmpty { listOf(artistJoined) },
                        album = if (kind == "album") title else "",
                        albumArtist = if (kind == "album") {
                            ownerOrArtist.ifBlank { rowArtists.firstOrNull().orEmpty() }
                        } else {
                            rowArtists.firstOrNull() ?: artistJoined
                        },
                        durationSec = durSec,
                        trackNumber = if (kind == "album") index + 1 else 0,
                        releaseYear = releaseYear,
                        coverUrl = rowCover,
                        explicit = inner.bool("isExplicit"),
                        previewUrl = preview,
                        sourceUrl = if (uri.startsWith("spotify:track:")) {
                            "https://open.spotify.com/track/$tid"
                        } else {
                            "https://open.spotify.com/$kind/$spotifyId"
                        }
                    )
                }

                ResolvedCollection(
                    kind = kind,
                    title = title,
                    subtitle = ownerOrArtist.ifBlank { "${tracks.size} titres" },
                    coverUrl = cover,
                    source = "Spotify",
                    releaseYear = releaseYear,
                    tracks = tracks
                )
            }

            else -> throw IllegalArgumentException("Type Spotify non pris en charge : $kind")
        }
    }

    private fun expandShortUrl(shortUrl: String): String {
        val match = SPOTIFY_SHORT_REGEX.find(shortUrl)?.value ?: return shortUrl
        val req = Request.Builder()
            .url(match)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        return runCatching {
            HttpClients.okHttp.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrDefault(shortUrl)
    }

    private fun fetchEmbedEntity(kind: String, id: String): JsonObject {
        val url = "https://open.spotify.com/embed/$kind/$id"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8")
            .build()
        val html = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Spotify Embed HTTP ${resp.code}")
            }
            resp.body?.string().orEmpty()
        }
        val jsonText = NEXT_DATA_REGEX.find(html)?.groupValues?.get(1)
            ?: throw IllegalStateException("Données Spotify Embed introuvables")
        val root = HttpClients.json.parseToJsonElement(jsonText).jsonObject
        val pageProps = root["props"]?.objOrNull()?.get("pageProps")?.objOrNull()
            ?: throw IllegalStateException("Structure Spotify inattendue")

        return pageProps["state"]?.objOrNull()?.get("data")?.objOrNull()?.get("entity")?.objOrNull()
            ?: pageProps["entity"]?.objOrNull()
            ?: pageProps["data"]?.objOrNull()?.get("entity")?.objOrNull()
            ?: throw IllegalStateException("Entité Spotify introuvable")
    }

    private fun fetchTrackAlbumMetadata(trackId: String): Triple<String, Int, String> = runCatching {
        val req = Request.Builder()
            .url("https://open.spotify.com/track/$trackId")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        val html = HttpClients.okHttp.newCall(req).execute().use { it.body?.string().orEmpty() }
        val albumId = OG_ALBUM_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        val trackNum = OG_ALBUM_TRACK_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val releaseRaw = OG_RELEASE_DATE_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        var albumTitle = ""
        var year = releaseRaw.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()

        if (albumId.isNotBlank()) {
            runCatching {
                val albumEntity = fetchEmbedEntity("album", albumId)
                albumTitle = albumEntity.str("title").ifBlank { albumEntity.str("name") }
                if (year.isBlank()) year = extractYear(albumEntity)
            }
        }
        Triple(albumTitle, trackNum, year)
    }.getOrDefault(Triple("", 0, ""))

    private fun extractCoverUrl(entity: JsonObject): String {
        val candidates = mutableListOf<JsonObject>()
        entity["coverArt"]?.objOrNull()?.get("sources")?.arrayOrNull()?.forEach {
            it.objOrNull()?.let(candidates::add)
        }
        entity["visualIdentity"]?.objOrNull()?.get("image")?.arrayOrNull()?.forEach {
            it.objOrNull()?.let(candidates::add)
        }
        entity["album"]?.objOrNull()?.get("images")?.arrayOrNull()?.forEach {
            it.objOrNull()?.let(candidates::add)
        }
        val best = candidates.maxByOrNull {
            it.int("width") ?: it.int("maxWidth") ?: 0
        }?.str("url").orEmpty()
        return upgradeCoverUrl(best)
    }

    private fun extractArtists(entity: JsonObject): List<String> {
        val list = mutableListOf<String>()
        entity["artists"]?.arrayOrNull()?.forEach { el ->
            val name = el.objOrNull()?.str("name")
                ?: runCatching { el.jsonPrimitive.content }.getOrNull()
            if (!name.isNullOrBlank()) list.add(name.replace("\u00A0", " ").trim())
        }
        if (list.isNotEmpty()) return list
        val subtitle = entity.str("subtitle").replace("\u00A0", " ").trim()
        if (subtitle.isNotBlank()) {
            return subtitle.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }
        return emptyList()
    }

    private fun extractYear(entity: JsonObject): String {
        val rel = entity["releaseDate"]
        val iso = rel?.objOrNull()?.str("isoString")
            ?: runCatching { rel?.jsonPrimitive?.content }.getOrNull().orEmpty()
        val yearFromIso = iso.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
        if (yearFromIso != null) return yearFromIso
        val yearInt = rel?.objOrNull()?.int("year")
        if (yearInt != null && yearInt in 1000..9999) return yearInt.toString()
        return ""
    }

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.arrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.content.orEmpty() }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    private fun JsonObject.long(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull ?: false }.getOrDefault(false)
}
