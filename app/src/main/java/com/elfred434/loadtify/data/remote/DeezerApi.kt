package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedArtistCard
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
 * Keyless Deezer API client for instant track/album/artist search, trending charts,
 * similar tracks (`radio`), 30s audio previews and Deezer link resolution.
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

    suspend fun fetchTrendingTracks(limit: Int = 30): List<ResolvedTrack> =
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

    suspend fun searchAlbums(query: String, limit: Int = 12): List<ResolvedAlbumCard> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query.trim(), "UTF-8")
                val fetchCount = (limit * 2).coerceAtMost(30)
                val root = getJson("https://api.deezer.com/search/album?q=$encoded&limit=$fetchCount")
                val data = root["data"] as? JsonArray ?: return@withContext emptyList()
                data.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id")
                    val title = obj.str("title")
                    if (id.isBlank() || title.isBlank()) return@mapNotNull null
                    val recordType = obj.str("record_type").ifBlank { "album" }
                    val nbTracks = obj.int("nb_tracks") ?: 0
                    // Never classify Singles (e.g. "HAUNTED" by Chris Grey) as Albums!
                    if (recordType.equals("single", ignoreCase = true) ||
                        nbTracks == 1 ||
                        ReleaseClassifier.isSingleTitleMarker(title)
                    ) {
                        return@mapNotNull null
                    }
                    val artist = (obj["artist"] as? JsonObject)?.str("name").orEmpty()
                    val cover = obj.str("cover_xl").ifBlank { obj.str("cover_big") }.ifBlank { obj.str("cover_medium") }
                    ResolvedAlbumCard(
                        id = "deezer:album:$id",
                        title = title,
                        artist = artist,
                        coverUrl = cover,
                        recordType = recordType,
                        sourceUrl = "https://www.deezer.com/album/$id"
                    )
                }.take(limit)
            }.getOrDefault(emptyList())
        }

    suspend fun searchArtists(query: String, limit: Int = 8): List<ResolvedArtistCard> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query.trim(), "UTF-8")
                val root = getJson("https://api.deezer.com/search/artist?q=$encoded&limit=$limit")
                val data = root["data"] as? JsonArray ?: return@withContext emptyList()
                data.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj.str("id")
                    val name = obj.str("name")
                    if (id.isBlank() || name.isBlank()) return@mapNotNull null
                    val pic = obj.str("picture_xl").ifBlank { obj.str("picture_big") }.ifBlank { obj.str("picture_medium") }
                    ResolvedArtistCard(
                        id = "deezer:artist:$id",
                        name = name,
                        pictureUrl = pic,
                        sourceUrl = "https://www.deezer.com/artist/$id"
                    )
                }
            }.getOrDefault(emptyList())
        }

    /**
     * Fast (~300ms) individual track release lookup returning 1000x1000 genuine
     * single/album cover art (`/images/cover/...`) and real album name — never
     * playlist or artist artwork.
     */
    suspend fun findExactTrackRelease(artist: String, title: String): ReleaseArtworkMatch? =
        withContext(Dispatchers.IO) {
            runCatching {
                val primaryArtist = artist.split(",", "&").firstOrNull()?.trim().orEmpty()
                val strictQuery = if (primaryArtist.isNotBlank()) {
                    URLEncoder.encode("""artist:"$primaryArtist" track:"$title"""", "UTF-8")
                } else {
                    URLEncoder.encode(title.trim(), "UTF-8")
                }
                var data = (getJson("https://api.deezer.com/search/track?q=$strictQuery&limit=10")["data"] as? JsonArray)
                    ?.toList().orEmpty()
                if (data.isEmpty()) {
                    val loose = URLEncoder.encode("$primaryArtist $title".trim(), "UTF-8")
                    data = (getJson("https://api.deezer.com/search/track?q=$loose&limit=10")["data"] as? JsonArray)
                        ?.toList().orEmpty()
                }

                var fallback: ReleaseArtworkMatch? = null
                for (el in data) {
                    val obj = el as? JsonObject ?: continue
                    val candTitle = obj.str("title")
                    val candArtist = (obj["artist"] as? JsonObject)?.str("name").orEmpty()
                    if (!ItunesCoverClient.sameSong(primaryArtist, title, listOf(candArtist), candTitle)) {
                        continue
                    }
                    val albumObj = obj["album"] as? JsonObject ?: continue
                    val cover = albumObj.str("cover_xl").ifBlank { albumObj.str("cover_big") }
                    if (cover.isBlank() || ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(cover)) {
                        continue
                    }
                    val albumTitle = albumObj.str("title").trim()
                    val isCompilation = albumTitle.contains("Hits ", ignoreCase = true) ||
                        albumTitle.contains("Compilation", ignoreCase = true) ||
                        albumTitle.contains("NRJ ", ignoreCase = true)

                    val match = ReleaseArtworkMatch(
                        coverUrl = cover,
                        albumName = albumTitle,
                        albumArtist = candArtist,
                        trackNumber = 0,
                        releaseYear = ""
                    )
                    if (!isCompilation) return@withContext match
                    if (fallback == null) fallback = match
                }
                fallback
            }.getOrNull()
        }

    /**
     * Port of Downtify's `Similar` feature: finds artist radio + related tracks via Deezer.
     */
    suspend fun findSimilarTracks(artist: String, title: String, limit: Int = 25): List<ResolvedTrack> =
        withContext(Dispatchers.IO) {
            runCatching {
                val primaryArtist = artist.split(",", "&").firstOrNull()?.trim().orEmpty()
                val q = URLEncoder.encode("$primaryArtist $title".trim(), "UTF-8")
                val search = getJson("https://api.deezer.com/search/track?q=$q&limit=5")
                val firstObj = (search["data"] as? JsonArray)?.firstOrNull() as? JsonObject
                val artistId = (firstObj?.get("artist") as? JsonObject)?.str("id").orEmpty()
                if (artistId.isNotBlank()) {
                    val radio = getJson("https://api.deezer.com/artist/$artistId/radio?limit=$limit")
                    val radioData = radio["data"] as? JsonArray
                    if (radioData != null && radioData.isNotEmpty()) {
                        return@withContext radioData
                            .mapNotNull { (it as? JsonObject)?.let(::parseTrackRow) }
                            .filterNot { it.title.equals(title, ignoreCase = true) }
                    }
                }
                searchTracks(primaryArtist.ifBlank { title }, limit)
                    .filterNot { it.title.equals(title, ignoreCase = true) }
            }.getOrDefault(emptyList())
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
                    sourceUrl = "https://www.deezer.com/track/$id",
                    releaseYear = track.releaseYear,
                    tracks = listOf(track)
                )
            }

            "album" -> {
                val obj = getJson("https://api.deezer.com/album/$id")
                val title = obj.str("title").ifBlank { "Album Deezer" }
                val recordType = obj.str("record_type") // "single", "ep", "album", "compile"
                val cover = obj.str("cover_xl").ifBlank { obj.str("cover_big") }
                val albumArtist = (obj["artist"] as? JsonObject)?.str("name").orEmpty()
                val year = obj.str("release_date").take(4)
                val data = (obj["tracks"] as? JsonObject)?.get("data") as? JsonArray
                    ?: JsonArray(emptyList())
                val rawTracks = data.mapIndexedNotNull { idx, item ->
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
                val classifiedKind = ReleaseClassifier.classifyCollectionKind(
                    rawKind = "album",
                    collectionTitle = title,
                    tracks = rawTracks,
                    explicitRecordType = recordType
                )
                val tracks = if (classifiedKind == "track") {
                    rawTracks.map { it.copy(album = "") }
                } else {
                    rawTracks
                }
                ResolvedCollection(
                    kind = classifiedKind,
                    title = title,
                    subtitle = albumArtist,
                    coverUrl = cover,
                    source = "Deezer",
                    sourceUrl = "https://www.deezer.com/album/$id",
                    releaseYear = year,
                    tracks = tracks
                )
            }

            "playlist" -> {
                val obj = getJson("https://api.deezer.com/playlist/$id")
                val title = obj.str("title").ifBlank { "Playlist Deezer" }
                val cover = obj.str("picture_xl").ifBlank { obj.str("picture_big") }
                val creator = (obj["creator"] as? JsonObject)?.str("name").orEmpty()

                // Fetch full tracklist (up to 400 tracks) so every song has its own album.cover_xl
                val tracksResp = runCatching {
                    getJson("https://api.deezer.com/playlist/$id/tracks?limit=400")
                }.getOrNull()
                val data = (tracksResp?.get("data") as? JsonArray)
                    ?: ((obj["tracks"] as? JsonObject)?.get("data") as? JsonArray)
                    ?: JsonArray(emptyList())

                // CRITICAL: NEVER pass playlist `cover` as fallbackCover to individual tracks!
                val tracks = data.mapNotNull { item ->
                    (item as? JsonObject)?.let { parseTrackRow(it, fallbackCover = "") }
                }
                ResolvedCollection(
                    kind = "playlist",
                    title = title,
                    subtitle = creator.ifBlank { "Deezer" },
                    coverUrl = cover,
                    source = "Deezer",
                    sourceUrl = "https://www.deezer.com/playlist/$id",
                    tracks = tracks
                )
            }

            "artist" -> {
                val info = getJson("https://api.deezer.com/artist/$id")
                val name = info.str("name").ifBlank { "Artiste Deezer" }
                val cover = info.str("picture_xl").ifBlank { info.str("picture_big") }
                val top = getJson("https://api.deezer.com/artist/$id/top?limit=30")
                val data = top["data"] as? JsonArray ?: JsonArray(emptyList())
                val tracks = data.mapNotNull { item ->
                    (item as? JsonObject)?.let { parseTrackRow(it, fallbackCover = "") }
                }
                val albumsResp = runCatching {
                    getJson("https://api.deezer.com/artist/$id/albums?limit=30")
                }.getOrNull()
                val albums = ((albumsResp?.get("data") as? JsonArray) ?: JsonArray(emptyList()))
                    .mapNotNull { el ->
                        val a = el as? JsonObject ?: return@mapNotNull null
                        val aid = a.str("id")
                        val atitle = a.str("title")
                        val rType = a.str("record_type").ifBlank { "album" }
                        val nb = a.int("nb_tracks") ?: 0
                        if (aid.isBlank() || atitle.isBlank()) return@mapNotNull null
                        if (rType.equals("single", ignoreCase = true) ||
                            nb == 1 ||
                            ReleaseClassifier.isSingleTitleMarker(atitle)
                        ) {
                            return@mapNotNull null
                        }
                        ResolvedAlbumCard(
                            id = "deezer:album:$aid",
                            title = atitle,
                            artist = name,
                            coverUrl = a.str("cover_xl").ifBlank { a.str("cover_big") },
                            recordType = rType,
                            sourceUrl = "https://www.deezer.com/album/$aid"
                        )
                    }.take(16)

                ResolvedCollection(
                    kind = "artist",
                    title = name,
                    subtitle = "Titres populaires",
                    coverUrl = cover,
                    source = "Deezer",
                    sourceUrl = "https://www.deezer.com/artist/$id",
                    tracks = tracks,
                    albums = albums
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
            album = albumTitle,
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
