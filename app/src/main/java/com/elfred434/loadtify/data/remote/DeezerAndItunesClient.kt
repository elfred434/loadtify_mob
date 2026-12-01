package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URLEncoder

/**
 * Port of Downtify's `downtify/deezer.py` + `downtify/itunes.py` + `downtify/discover.py`.
 */
object DeezerClient {

    private const val API = "https://api.deezer.com"
    private val DEEZER_URL_REGEX = Regex(
        """deezer\.com/(?:[a-z]{2}/)?(track|album|playlist|artist)/(\d+)""",
        RegexOption.IGNORE_CASE
    )

    fun isDeezerUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("deezer.com/") || lower.contains("deezer.page.link/")
    }

    suspend fun resolve(rawUrl: String): ResolvedLink? = withContext(Dispatchers.IO) {
        var cleaned = rawUrl.trim()
        if (cleaned.contains("deezer.page.link/", ignoreCase = true)) {
            cleaned = HttpClients.resolveRedirectUrl(cleaned)
        }
        val m = DEEZER_URL_REGEX.find(cleaned) ?: return@withContext null
        val kind = m.groupValues[1].lowercase()
        val id = m.groupValues[2]
        when (kind) {
            "track" -> getTrack(id)?.let { song ->
                ResolvedLink(
                    kind = LinkKind.TRACK,
                    provider = "deezer",
                    id = id,
                    title = song.title,
                    subtitle = song.artistLine,
                    coverUrl = song.coverUrl,
                    sourceUrl = song.sourceUrl,
                    releaseYear = song.releaseYear,
                    releaseKind = song.releaseKind,
                    tracks = listOf(song)
                )
            }
            "album" -> getAlbum(id)?.let { alb ->
                ResolvedLink(
                    kind = LinkKind.ALBUM,
                    provider = "deezer",
                    id = id,
                    title = alb.name,
                    subtitle = alb.artist,
                    coverUrl = alb.coverUrl,
                    sourceUrl = alb.sourceUrl,
                    releaseYear = alb.year,
                    releaseKind = alb.releaseKind,
                    tracks = alb.tracks
                )
            }
            "playlist" -> getPlaylist(id)
            "artist" -> getArtist(id)?.let { art ->
                ResolvedLink(
                    kind = LinkKind.ARTIST,
                    provider = "deezer",
                    id = id,
                    title = art.name,
                    subtitle = "${art.releases.size} sorties · ${art.topSongs.size} titres populaires",
                    coverUrl = art.photoUrl,
                    sourceUrl = art.sourceUrl,
                    tracks = art.topSongs,
                    albums = art.releases,
                    relatedArtists = art.relatedArtists
                )
            }
            else -> null
        }
    }

    suspend fun searchSongs(query: String, limit: Int = 15): List<CatalogSong> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(query.trim(), "UTF-8")
        val root = fetchJson("$API/search/track?q=$enc&limit=$limit") ?: return@withContext emptyList()
        root.arr("data")?.mapNotNull { (it as? JsonObject)?.let(::parseTrackObj) }.orEmpty()
    }

    suspend fun searchAlbums(query: String, limit: Int = 12): List<CatalogAlbum> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(query.trim(), "UTF-8")
        val root = fetchJson("$API/search/album?q=$enc&limit=$limit") ?: return@withContext emptyList()
        root.arr("data")?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id")
            val title = obj.str("title")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            val artist = obj.obj("artist")?.str("name").orEmpty()
            val nbTracks = obj.int("nb_tracks")
            val recordType = obj.str("record_type")
            val cover = ArtworkUrls.upgradeToHighRes(
                obj.str("cover_xl").ifBlank { obj.str("cover_big") },
                1000
            )
            CatalogAlbum(
                id = "dz:$id",
                name = title,
                artist = artist,
                coverUrl = cover,
                releaseKind = ReleaseKind.fromCode(recordType, trackCount = nbTracks, albumTitle = title),
                trackCount = nbTracks,
                sourceUrl = "https://www.deezer.com/album/$id",
                provider = "deezer"
            )
        }.orEmpty()
    }

    suspend fun getTrack(trackId: String): CatalogSong? = withContext(Dispatchers.IO) {
        val clean = trackId.removePrefix("dz:")
        val obj = fetchJson("$API/track/$clean") ?: return@withContext null
        parseTrackObj(obj)
    }

    suspend fun getAlbum(albumId: String): CatalogAlbum? = withContext(Dispatchers.IO) {
        val clean = albumId.removePrefix("dz:")
        val obj = fetchJson("$API/album/$clean") ?: return@withContext null
        val title = obj.str("title")
        if (title.isBlank()) return@withContext null
        val artist = obj.obj("artist")?.str("name").orEmpty()
        val releaseDate = obj.str("release_date")
        val year = releaseDate.take(4).takeIf { it.length == 4 }.orEmpty()
        val cover = ArtworkUrls.upgradeToHighRes(obj.str("cover_xl").ifBlank { obj.str("cover_big") }, 1000)
        val recordType = obj.str("record_type")
        val rawTracks = obj.obj("tracks")?.arr("data") ?: JsonArray(emptyList())
        val kind = ReleaseKind.fromCode(recordType, trackCount = rawTracks.size, albumTitle = title)

        val songs = rawTracks.mapIndexedNotNull { idx, el ->
            val tr = el as? JsonObject ?: return@mapIndexedNotNull null
            parseTrackObj(tr)?.copy(
                albumName = title,
                albumId = "dz:$clean",
                albumArtist = artist,
                coverUrl = cover,
                trackNumber = tr.int("track_position").takeIf { it > 0 } ?: (idx + 1),
                discNumber = tr.int("disk_number").coerceAtLeast(1),
                releaseYear = year,
                releaseDate = releaseDate,
                releaseKind = kind
            )
        }

        CatalogAlbum(
            id = "dz:$clean",
            name = title,
            artist = artist,
            coverUrl = cover,
            year = year,
            releaseKind = kind,
            trackCount = songs.size,
            sourceUrl = "https://www.deezer.com/album/$clean",
            provider = "deezer",
            tracks = songs
        )
    }

    suspend fun getPlaylist(playlistId: String): ResolvedLink? = withContext(Dispatchers.IO) {
        val clean = playlistId.removePrefix("dz:")
        val obj = fetchJson("$API/playlist/$clean") ?: return@withContext null
        val title = obj.str("title").ifBlank { "Deezer Playlist" }
        val creator = obj.obj("creator")?.str("name").orEmpty()
        val plCover = obj.str("picture_xl").ifBlank { obj.str("picture_big") }
        val songs = obj.obj("tracks")?.arr("data")
            ?.mapNotNull { (it as? JsonObject)?.let(::parseTrackObj) }
            .orEmpty()
        if (songs.isEmpty()) return@withContext null

        ResolvedLink(
            kind = LinkKind.PLAYLIST,
            provider = "deezer",
            id = clean,
            title = title,
            subtitle = creator,
            coverUrl = plCover,
            sourceUrl = "https://www.deezer.com/playlist/$clean",
            tracks = songs
        )
    }

    suspend fun getArtist(artistId: String): CatalogArtist? = withContext(Dispatchers.IO) {
        val clean = artistId.removePrefix("dz:")
        val obj = fetchJson("$API/artist/$clean") ?: return@withContext null
        val name = obj.str("name")
        if (name.isBlank()) return@withContext null
        val photo = obj.str("picture_xl").ifBlank { obj.str("picture_big") }

        val topSongs = fetchJson("$API/artist/$clean/top?limit=20")
            ?.arr("data")
            ?.mapNotNull { (it as? JsonObject)?.let(::parseTrackObj) }
            .orEmpty()

        val albums = fetchJson("$API/artist/$clean/albums?limit=50")
            ?.arr("data")
            ?.mapNotNull { el ->
                val a = el as? JsonObject ?: return@mapNotNull null
                val aid = a.str("id")
                val aTitle = a.str("title")
                if (aid.isBlank() || aTitle.isBlank()) return@mapNotNull null
                val yr = a.str("release_date").take(4).takeIf { it.length == 4 }.orEmpty()
                CatalogAlbum(
                    id = "dz:$aid",
                    name = aTitle,
                    artist = name,
                    coverUrl = ArtworkUrls.upgradeToHighRes(a.str("cover_xl").ifBlank { a.str("cover_big") }, 1000),
                    year = yr,
                    releaseKind = ReleaseKind.fromCode(a.str("record_type"), albumTitle = aTitle),
                    sourceUrl = "https://www.deezer.com/album/$aid",
                    provider = "deezer"
                )
            }
            .orEmpty()

        val related = fetchJson("$API/artist/$clean/related?limit=12")
            ?.arr("data")
            ?.mapNotNull { el ->
                val r = el as? JsonObject ?: return@mapNotNull null
                val rid = r.str("id")
                val rName = r.str("name")
                if (rid.isBlank() || rName.isBlank()) return@mapNotNull null
                CatalogArtist(
                    id = "dz:$rid",
                    name = rName,
                    photoUrl = r.str("picture_big").ifBlank { r.str("picture_medium") },
                    sourceUrl = "https://www.deezer.com/artist/$rid",
                    provider = "deezer"
                )
            }
            .orEmpty()

        CatalogArtist(
            id = "dz:$clean",
            name = name,
            photoUrl = photo,
            headerUrl = photo,
            sourceUrl = "https://www.deezer.com/artist/$clean",
            provider = "deezer",
            topSongs = topSongs,
            releases = albums,
            relatedArtists = related
        )
    }

    suspend fun getGlobalChart(): Pair<List<CatalogSong>, List<CatalogAlbum>> = withContext(Dispatchers.IO) {
        val root = fetchJson("$API/chart/0?limit=30") ?: return@withContext (emptyList<CatalogSong>() to emptyList())
        val songs = root.obj("tracks")?.arr("data")
            ?.mapNotNull { (it as? JsonObject)?.let(::parseTrackObj) }
            .orEmpty()
        val albums = root.obj("albums")?.arr("data")?.mapNotNull { el ->
            val a = el as? JsonObject ?: return@mapNotNull null
            val aid = a.str("id")
            val title = a.str("title")
            if (aid.isBlank() || title.isBlank()) return@mapNotNull null
            CatalogAlbum(
                id = "dz:$aid",
                name = title,
                artist = a.obj("artist")?.str("name").orEmpty(),
                coverUrl = ArtworkUrls.upgradeToHighRes(a.str("cover_xl").ifBlank { a.str("cover_big") }, 1000),
                releaseKind = ReleaseKind.fromCode(a.str("record_type"), albumTitle = title),
                sourceUrl = "https://www.deezer.com/album/$aid",
                provider = "deezer"
            )
        }.orEmpty()
        songs to albums
    }

    suspend fun findSimilarForArtistName(artistName: String): Pair<List<CatalogArtist>, List<CatalogSong>> =
        withContext(Dispatchers.IO) {
            if (artistName.isBlank()) return@withContext (emptyList<CatalogArtist>() to emptyList())
            val enc = URLEncoder.encode(artistName.trim(), "UTF-8")
            val firstArtist = fetchJson("$API/search/artist?q=$enc&limit=3")
                ?.arr("data")
                ?.firstOrNull() as? JsonObject
                ?: return@withContext (emptyList<CatalogArtist>() to emptyList())

            val artistId = firstArtist.str("id")
            val full = getArtist(artistId) ?: return@withContext (emptyList<CatalogArtist>() to emptyList())
            val radioSongs = fetchJson("$API/artist/$artistId/radio?limit=25")
                ?.arr("data")
                ?.mapNotNull { (it as? JsonObject)?.let(::parseTrackObj) }
                .orEmpty()
            full.relatedArtists to radioSongs.ifEmpty { full.topSongs }
        }

    private fun parseTrackObj(obj: JsonObject): CatalogSong? {
        val id = obj.str("id")
        val title = obj.str("title")
        if (id.isBlank() || title.isBlank()) return null

        val contributors = obj.arr("contributors")
            ?.mapNotNull { (it as? JsonObject)?.str("name")?.takeIf(String::isNotBlank) }
            .orEmpty()
        val leadArtist = obj.obj("artist")?.str("name").orEmpty()
        val artists = contributors.ifEmpty { listOfNotNull(leadArtist.takeIf { it.isNotBlank() }) }

        val albumObj = obj.obj("album")
        val albumName = albumObj?.str("title").orEmpty()
        val albumId = albumObj?.str("id")?.let { "dz:$it" }.orEmpty()
        val rawCover = albumObj?.str("cover_xl")
            ?.ifBlank { albumObj.str("cover_big") }
            ?.ifBlank { albumObj.str("cover_medium") }
            .orEmpty()
        val coverUrl = ArtworkUrls.upgradeToHighRes(rawCover, 1000)

        val releaseDate = obj.str("release_date").ifBlank { albumObj?.str("release_date").orEmpty() }
        val year = releaseDate.take(4).takeIf { it.length == 4 }.orEmpty()

        return CatalogSong(
            id = "dz:$id",
            title = title,
            artists = artists,
            albumName = albumName,
            albumId = albumId,
            albumArtist = leadArtist.ifBlank { artists.firstOrNull().orEmpty() },
            coverUrl = coverUrl,
            durationSec = obj.int("duration"),
            trackNumber = obj.int("track_position"),
            discNumber = obj.int("disk_number").coerceAtLeast(1),
            releaseYear = year,
            releaseDate = releaseDate,
            isrc = SongIdentity.normalizeIsrc(obj.str("isrc")),
            explicit = obj.bool("explicit_lyrics"),
            sourceUrl = "https://www.deezer.com/track/$id",
            previewUrl = obj.str("preview"),
            releaseKind = ReleaseKind.fromCode(albumObj?.str("record_type"), albumTitle = albumName, trackTitle = title)
        )
    }

    private suspend fun fetchJson(url: String): JsonObject? {
        val text = HttpClients.getText(url) ?: return null
        return runCatching {
            val parsed = HttpClients.json.parseToJsonElement(text).jsonObject
            if (parsed.containsKey("error")) null else parsed
        }.getOrNull()
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()
    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonObject.bool(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
}

object ItunesClient {

    data class ItunesTrackMeta(
        val artworkUrl: String,
        val albumName: String,
        val albumArtist: String,
        val trackNumber: Int,
        val discNumber: Int,
        val trackCount: Int,
        val releaseYear: String,
        val releaseKind: ReleaseKind
    )

    suspend fun lookupTrack(song: CatalogSong, sizePx: Int = 1200): ItunesTrackMeta? = withContext(Dispatchers.IO) {
        val query = "${song.primaryArtist} ${song.title}".trim()
        if (query.isBlank()) return@withContext null
        val enc = URLEncoder.encode(query, "UTF-8")
        val text = HttpClients.getText("https://itunes.apple.com/search?term=$enc&entity=song&limit=8")
            ?: return@withContext null

        val results = runCatching {
            HttpClients.json.parseToJsonElement(text).jsonObject["results"] as? JsonArray
        }.getOrNull() ?: return@withContext null

        val wantedTitle = SongIdentity.titleKey(song.title)
        val wantedArtist = SongIdentity.primaryArtistToken(song.primaryArtist)

        val matched = results.mapNotNull { it as? JsonObject }.firstOrNull { item ->
            val tName = SongIdentity.titleKey(item.str("trackName"))
            val aName = SongIdentity.normalizeToken(item.str("artistName"))
            tName == wantedTitle && (wantedArtist.isBlank() || aName.contains(wantedArtist) || wantedArtist.contains(aName))
        } ?: return@withContext null

        val rawArt = matched.str("artworkUrl100")
        val art = ArtworkUrls.upgradeToHighRes(rawArt, sizePx)
        val colName = matched.str("collectionName")
        val trackCount = matched.int("trackCount")
        val year = matched.str("releaseDate").take(4).takeIf { it.length == 4 }.orEmpty()

        ItunesTrackMeta(
            artworkUrl = art,
            albumName = colName,
            albumArtist = matched.str("collectionArtistName").ifBlank { matched.str("artistName") },
            trackNumber = matched.int("trackNumber"),
            discNumber = matched.int("discNumber").coerceAtLeast(1),
            trackCount = trackCount,
            releaseYear = year,
            releaseKind = ReleaseKind.fromCode(null, trackCount = trackCount, albumTitle = colName, trackTitle = song.title)
        )
    }

    suspend fun getCountryTopSongs(countryCode: String = "FR", limit: Int = 25): List<CatalogSong> =
        withContext(Dispatchers.IO) {
            val cc = countryCode.lowercase().trim().ifBlank { "fr" }
            val url = "https://rss.applemarketingtools.com/api/v2/$cc/music/most-played/$limit/songs.json"
            val text = HttpClients.getText(url) ?: return@withContext emptyList()
            val results = runCatching {
                (HttpClients.json.parseToJsonElement(text).jsonObject["feed"] as? JsonObject)
                    ?.get("results") as? JsonArray
            }.getOrNull() ?: return@withContext emptyList()

            results.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id")
                val name = obj.str("name")
                val artist = obj.str("artistName")
                if (name.isBlank() || artist.isBlank()) return@mapNotNull null
                val art = ArtworkUrls.upgradeToHighRes(obj.str("artworkUrl100"), 1200)
                val yr = obj.str("releaseDate").take(4).takeIf { it.length == 4 }.orEmpty()
                CatalogSong(
                    id = "apple:$id",
                    title = name,
                    artists = listOf(artist),
                    coverUrl = art,
                    releaseYear = yr,
                    sourceUrl = obj.str("url")
                )
            }
        }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()
    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: 0
}
