package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.ResolvedLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * Direct Kotlin port of Downtify v3.14.0's `downtify/spotify.py`:
 * Zero-account Spotify resolver using:
 * 1. Embed `__NEXT_DATA__` extraction (`open.spotify.com/embed/{kind}/{id}`)
 * 2. Anonymous WebPlayer Bearer token (`state.settings.session.accessToken`)
 * 3. Partner Pathfinder GraphQL (`api-partner.spotify.com/pathfinder/v1/query`):
 *    - `fetchPlaylist` (unlimited 100-item concurrent pages + per-track album & 640px cover)
 *    - `queryArtistOverview` (top tracks with album & cover + related artists)
 *    - `queryArtistDiscographyAll` (complete Albums / EPs / Singles / Compilations)
 * 4. Public `<meta name="music:album">` / `music:release_date` & embed fallback chain.
 */
object SpotifyClient {

    private const val PARTNER_GQL_URL = "https://api-partner.spotify.com/pathfinder/v1/query"
    private const val HASH_FETCH_PLAYLIST = "a65e12194ed5fc443a1cdebed5fabe33ca5b07b987185d63c72483867ad13cb4"
    private const val HASH_ARTIST_OVERVIEW = "9f8134ef565e78621f1e1793555bd6633c5ac144ae0f89604ed3ae3f80b3c8e6"
    private const val HASH_ARTIST_DISCOGRAPHY = "5e07d323febb57b4a56a42abbf781490e58764aa45feb6e3dc0591564fc56599"
    private const val PLAYLIST_PAGE_SIZE = 100

    private val SPOTIFY_URL_REGEX = Regex(
        """open\.spotify\.com/(?:intl-[a-z-]+/)?(?:embed/)?(track|album|playlist|artist|show|episode)/([A-Za-z0-9]{22})""",
        RegexOption.IGNORE_CASE
    )
    private val SPOTIFY_URI_REGEX = Regex(
        """^spotify:(track|album|playlist|artist|show|episode):([A-Za-z0-9]{22})$""",
        RegexOption.IGNORE_CASE
    )
    private val NEXT_DATA_REGEX = Regex(
        """<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val META_ALBUM_REGEX = Regex(
        """<meta\s+(?:name|property)=["']music:album["']\s+content=["']https://open\.spotify\.com/album/([A-Za-z0-9]{22})["']""",
        RegexOption.IGNORE_CASE
    )
    private val META_TRACK_NUM_REGEX = Regex(
        """<meta\s+(?:name|property)=["']music:album:track["']\s+content=["'](\d+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val META_RELEASE_DATE_REGEX = Regex(
        """<meta\s+(?:name|property)=["']music:release_date["']\s+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_TITLE_REGEX = Regex(
        """<meta\s+property=["']og:title["']\s+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )

    @Volatile
    private var cachedToken: String = ""

    @Volatile
    private var cachedTokenExpiryMs: Long = 0L

    data class ParsedSpotifyRef(val kind: String, val id: String)

    private data class EmbedBundle(
        val entity: JsonObject,
        val accessToken: String
    )

    suspend fun parseSpotifyUrl(rawInput: String): ParsedSpotifyRef? {
        var cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return null

        SPOTIFY_URI_REGEX.find(cleaned)?.let { m ->
            return ParsedSpotifyRef(m.groupValues[1].lowercase(), m.groupValues[2])
        }

        if (cleaned.contains("spotify.link/", ignoreCase = true) ||
            cleaned.contains("spoti.fi/", ignoreCase = true)
        ) {
            cleaned = HttpClients.resolveRedirectUrl(cleaned)
        }

        val m = SPOTIFY_URL_REGEX.find(cleaned) ?: return null
        return ParsedSpotifyRef(m.groupValues[1].lowercase(), m.groupValues[2])
    }

    fun isSpotifyUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.contains("open.spotify.com/") ||
            lower.contains("spotify.link/") ||
            lower.contains("spoti.fi/") ||
            lower.startsWith("spotify:")
    }

    suspend fun resolve(rawUrl: String): ResolvedLink? = withContext(Dispatchers.IO) {
        val ref = parseSpotifyUrl(rawUrl) ?: return@withContext null
        when (ref.kind) {
            "track" -> resolveTrackLink(ref.id)
            "album" -> resolveAlbumLink(ref.id)
            "playlist" -> resolvePlaylistLink(ref.id)
            "artist" -> resolveArtistLink(ref.id)
            else -> null
        }
    }

    suspend fun resolveTrackById(trackId: String): CatalogSong? = withContext(Dispatchers.IO) {
        val bundle = fetchEmbed("track", trackId) ?: return@withContext null
        val entity = bundle.entity
        val title = entity.str("title").ifBlank { entity.str("name") }
        if (title.isBlank()) return@withContext null

        val artists = parseEmbedArtists(entity)
        val durationSec = ((entity.long("duration")) / 1000.0).roundToInt().coerceAtLeast(0)
        val previewUrl = entity.obj("audioPreview")?.str("url").orEmpty()
        var coverUrl = pickBestImageUrl(entity.obj("visualIdentity")?.arr("image"))
        var albumName = ""
        var albumId = ""
        var albumArtist = artists.firstOrNull().orEmpty()
        var trackNum = 0
        var releaseDate = entity.obj("releaseDate")?.str("isoString")?.take(10).orEmpty()

        // Scrape public track meta for exact parent album ID, track number & release date
        val publicHtml = HttpClients.getText(
            url = "https://open.spotify.com/track/$trackId",
            userAgent = "Mozilla/5.0"
        ).orEmpty()
        META_ALBUM_REGEX.find(publicHtml)?.groupValues?.get(1)?.let { albumId = it }
        META_TRACK_NUM_REGEX.find(publicHtml)?.groupValues?.get(1)?.toIntOrNull()?.let { trackNum = it }
        if (releaseDate.isBlank()) {
            META_RELEASE_DATE_REGEX.find(publicHtml)?.groupValues?.get(1)?.take(10)?.let { releaseDate = it }
        }

        if (albumId.isNotBlank()) {
            fetchEmbed("album", albumId)?.entity?.let { albumEntity ->
                albumName = albumEntity.str("title").ifBlank { albumEntity.str("name") }
                val albSubtitle = albumEntity.str("subtitle")
                if (albSubtitle.isNotBlank()) albumArtist = albSubtitle
                val albCover = pickBestImageUrl(albumEntity.obj("visualIdentity")?.arr("image"))
                if (albCover.isNotBlank()) coverUrl = albCover
            }
        }

        val year = releaseDate.take(4).takeIf { it.length == 4 }.orEmpty()
        CatalogSong(
            id = trackId,
            spotifyId = trackId,
            title = title,
            artists = artists,
            albumName = albumName,
            albumId = albumId,
            albumArtist = albumArtist,
            coverUrl = ArtworkUrls.upgradeToHighRes(coverUrl, 640),
            durationSec = durationSec,
            trackNumber = trackNum,
            releaseYear = year,
            releaseDate = releaseDate,
            explicit = entity.bool("isExplicit"),
            sourceUrl = "https://open.spotify.com/track/$trackId",
            previewUrl = previewUrl,
            releaseKind = ReleaseKind.fromCode(null, albumTitle = albumName, trackTitle = title)
        )
    }

    private suspend fun resolveTrackLink(trackId: String): ResolvedLink? {
        val song = resolveTrackById(trackId) ?: return null
        return ResolvedLink(
            kind = LinkKind.TRACK,
            provider = "spotify",
            id = trackId,
            title = song.title,
            subtitle = song.artistLine,
            coverUrl = song.coverUrl,
            sourceUrl = song.sourceUrl,
            releaseYear = song.releaseYear,
            releaseKind = song.releaseKind,
            tracks = listOf(song)
        )
    }

    suspend fun resolveAlbumLink(albumId: String): ResolvedLink? = withContext(Dispatchers.IO) {
        val bundle = fetchEmbed("album", albumId) ?: return@withContext null
        val entity = bundle.entity
        val albumName = entity.str("title").ifBlank { entity.str("name") }.ifBlank { "Spotify Album" }
        val albumArtist = entity.str("subtitle").trim()
        val coverUrl = ArtworkUrls.upgradeToHighRes(
            pickBestImageUrl(entity.obj("visualIdentity")?.arr("image")),
            640
        )

        val publicHtml = HttpClients.getText(
            url = "https://open.spotify.com/album/$albumId",
            userAgent = "Mozilla/5.0"
        ).orEmpty()
        val releaseDate = META_RELEASE_DATE_REGEX.find(publicHtml)?.groupValues?.get(1)?.take(10)
            ?: entity.obj("releaseDate")?.str("isoString")?.take(10).orEmpty()
        val year = releaseDate.take(4).takeIf { it.length == 4 }.orEmpty()

        val trackListArr = entity.arr("trackList") ?: JsonArray(emptyList())
        val kind = ReleaseKind.fromCode(
            raw = entity.str("type").takeIf { it != "album" },
            trackCount = trackListArr.size,
            albumTitle = albumName,
            trackTitle = trackListArr.firstOrNull()?.jsonObject?.str("title").orEmpty()
        )

        val songs = trackListArr.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val uri = obj.str("uri")
            val tid = uri.substringAfterLast(':').takeIf { it.length == 22 }.orEmpty()
            val title = obj.str("title")
            if (title.isBlank()) return@mapIndexedNotNull null
            val subtitleRaw = obj.str("subtitle").replace('\u00a0', ' ')
            val artists = parseSubtitleArtists(subtitleRaw, fallback = albumArtist)
            val durSec = ((obj.long("duration")) / 1000.0).roundToInt().coerceAtLeast(0)
            val preview = obj.obj("audioPreview")?.str("url").orEmpty()
            CatalogSong(
                id = tid.ifBlank { "sp_alb_${albumId}_$idx" },
                spotifyId = tid,
                title = title,
                artists = artists,
                albumName = albumName,
                albumId = albumId,
                albumArtist = albumArtist.ifBlank { artists.firstOrNull().orEmpty() },
                coverUrl = coverUrl,
                durationSec = durSec,
                trackNumber = idx + 1,
                releaseYear = year,
                releaseDate = releaseDate,
                explicit = obj.bool("isExplicit"),
                sourceUrl = if (tid.isNotBlank()) "https://open.spotify.com/track/$tid" else "https://open.spotify.com/album/$albumId",
                previewUrl = preview,
                releaseKind = kind
            )
        }

        if (songs.isEmpty()) return@withContext null

        ResolvedLink(
            kind = LinkKind.ALBUM,
            provider = "spotify",
            id = albumId,
            title = albumName,
            subtitle = albumArtist,
            coverUrl = coverUrl,
            sourceUrl = "https://open.spotify.com/album/$albumId",
            releaseYear = year,
            releaseKind = kind,
            tracks = songs
        )
    }

    suspend fun resolvePlaylistLink(playlistId: String): ResolvedLink? = withContext(Dispatchers.IO) {
        val bundle = fetchEmbed("playlist", playlistId) ?: return@withContext null
        val entity = bundle.entity
        var name = entity.str("title").ifBlank { entity.str("name") }.ifBlank { "Spotify Playlist" }
        val owner = entity.str("subtitle").trim()
        val rawPlaylistCover = pickBestImageUrl(entity.obj("visualIdentity")?.arr("image"))

        // Map 30s audio previews from the embed trackList so GraphQL tracks keep them
        val previewBySpotifyId = mutableMapOf<String, String>()
        entity.arr("trackList")?.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val tid = obj.str("uri").substringAfterLast(':')
            val prev = obj.obj("audioPreview")?.str("url").orEmpty()
            if (tid.length == 22 && prev.isNotBlank()) {
                previewBySpotifyId[tid] = prev
            }
        }

        // Primary Downtify v3.14.0 path: Partner Pathfinder GraphQL `fetchPlaylist`
        val gqlResult = fetchFullPlaylistViaPartnerGraphQl(playlistId, bundle.accessToken, previewBySpotifyId)
        val tracks: List<CatalogSong> = if (gqlResult != null && gqlResult.second.isNotEmpty()) {
            if (gqlResult.first.isNotBlank()) name = gqlResult.first
            gqlResult.second
        } else {
            // Resilient fallback if Partner GraphQL hash changes: parse embed rows + per-track enrichment
            val embedSongs = parseEmbedPlaylistRows(entity)
            enrichFallbackPlaylistSongs(embedSongs)
        }

        if (tracks.isEmpty()) return@withContext null

        ResolvedLink(
            kind = LinkKind.PLAYLIST,
            provider = "spotify",
            id = playlistId,
            title = name,
            subtitle = owner,
            coverUrl = rawPlaylistCover, // Empty on 'Moi' -> triggers 4-cover mosaic hero!
            sourceUrl = "https://open.spotify.com/playlist/$playlistId",
            tracks = tracks
        )
    }

    suspend fun resolveArtistLink(artistId: String): ResolvedLink? = coroutineScope {
        val bundle = fetchEmbed("artist", artistId) ?: return@coroutineScope null
        val entity = bundle.entity
        var artistName = entity.str("title").ifBlank { entity.str("name") }
        if (artistName.isBlank()) {
            val html = HttpClients.getText("https://open.spotify.com/artist/$artistId", userAgent = "Mozilla/5.0").orEmpty()
            artistName = OG_TITLE_REGEX.find(html)?.groupValues?.get(1)
                ?.substringBefore("|")?.trim().orEmpty()
        }
        if (artistName.isBlank()) artistName = "Spotify Artist"

        val avatarUrl = pickBestImageUrl(entity.obj("visualIdentity")?.arr("image"))
        val token = bundle.accessToken.ifBlank { ensureAccessToken() }

        val overviewDeferred = async(Dispatchers.IO) {
            if (token.isNotBlank()) fetchArtistOverviewGraphQl(artistId, artistName, token) else null
        }
        val discogDeferred = async(Dispatchers.IO) {
            if (token.isNotBlank()) fetchArtistDiscographyGraphQl(artistId, artistName, token) else emptyList()
        }

        val overview = overviewDeferred.await()
        val releases = discogDeferred.await()

        val topSongs = overview?.first?.takeIf { it.isNotEmpty() }
            ?: parseEmbedPlaylistRows(entity)
        val related = overview?.second.orEmpty()
        val banner = overview?.third?.ifBlank { avatarUrl } ?: avatarUrl

        ResolvedLink(
            kind = LinkKind.ARTIST,
            provider = "spotify",
            id = artistId,
            title = artistName,
            subtitle = "${releases.size} sorties · ${topSongs.size} titres populaires",
            coverUrl = banner,
            sourceUrl = "https://open.spotify.com/artist/$artistId",
            tracks = topSongs,
            albums = releases,
            relatedArtists = related
        )
    }

    private suspend fun fetchFullPlaylistViaPartnerGraphQl(
        playlistId: String,
        initialToken: String,
        previewBySpotifyId: Map<String, String>
    ): Pair<String, List<CatalogSong>>? = coroutineScope {
        val token = initialToken.ifBlank { ensureAccessToken() }
        if (token.isBlank()) return@coroutineScope null

        val firstPage = queryPartnerGraphQl(
            token = token,
            operationName = "fetchPlaylist",
            sha256Hash = HASH_FETCH_PLAYLIST,
            variables = buildJsonObject {
                put("uri", "spotify:playlist:$playlistId")
                put("offset", 0)
                put("limit", PLAYLIST_PAGE_SIZE)
                put("enableWatchFeedEntrypoint", false)
            }
        ) ?: return@coroutineScope null

        val playlistV2 = firstPage.obj("data")?.obj("playlistV2") ?: return@coroutineScope null
        val playlistName = playlistV2.str("name")
        val content = playlistV2.obj("content") ?: return@coroutineScope null
        val totalCount = content.int("totalCount")
        val firstItems = content.arr("items") ?: JsonArray(emptyList())

        val allSongs = mutableListOf<CatalogSong>()
        firstItems.forEach { el ->
            parseGraphQlPlaylistItem(el, previewBySpotifyId)?.let { allSongs += it }
        }

        if (totalCount > firstItems.size && firstItems.isNotEmpty()) {
            val offsets = (firstItems.size until totalCount step PLAYLIST_PAGE_SIZE).toList()
            val sem = Semaphore(4)
            val pages = offsets.map { offset ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val pageResp = queryPartnerGraphQl(
                            token = token,
                            operationName = "fetchPlaylist",
                            sha256Hash = HASH_FETCH_PLAYLIST,
                            variables = buildJsonObject {
                                put("uri", "spotify:playlist:$playlistId")
                                put("offset", offset)
                                put("limit", PLAYLIST_PAGE_SIZE)
                                put("enableWatchFeedEntrypoint", false)
                            }
                        )
                        val items = pageResp?.obj("data")?.obj("playlistV2")?.obj("content")?.arr("items")
                            ?: JsonArray(emptyList())
                        items.mapNotNull { parseGraphQlPlaylistItem(it, previewBySpotifyId) }
                    }
                }
            }.awaitAll()
            pages.forEach { allSongs.addAll(it) }
        }

        playlistName to allSongs
    }

    private fun parseGraphQlPlaylistItem(
        element: JsonElement,
        previewBySpotifyId: Map<String, String>
    ): CatalogSong? {
        val row = element as? JsonObject ?: return null
        val wrapper = row.obj("itemV2") ?: row.obj("item") ?: return null
        val data = wrapper.obj("data") ?: return null
        val typename = data.str("__typename")
        if (typename.isNotBlank() && typename != "Track") return null

        val name = data.str("name").trim()
        if (name.isBlank()) return null

        val uri = data.str("uri")
        val songId = uri.substringAfterLast(':').takeIf { it.length == 22 }.orEmpty()

        val artists = data.obj("artists")?.arr("items")
            ?.mapNotNull { (it as? JsonObject)?.obj("profile")?.str("name")?.takeIf(String::isNotBlank) }
            .orEmpty()

        val albumObj = data.obj("albumOfTrack")
        val albumName = albumObj?.str("name").orEmpty()
        val albumUri = albumObj?.str("uri").orEmpty()
        val albumId = albumUri.substringAfterLast(':').takeIf { it.length == 22 }.orEmpty()
        val albumArtists = albumObj?.obj("artists")?.arr("items")
            ?.mapNotNull { (it as? JsonObject)?.obj("profile")?.str("name")?.takeIf(String::isNotBlank) }
            .orEmpty()
        val coverUrl = ArtworkUrls.upgradeToHighRes(
            pickBestImageUrl(albumObj?.obj("coverArt")?.arr("sources")),
            640
        )

        val durationMs = data.obj("trackDuration")?.long("totalMilliseconds")
            ?: data.obj("duration")?.long("totalMilliseconds")
            ?: 0L
        val durationSec = (durationMs / 1000.0).roundToInt().coerceAtLeast(0)
        val trackNumber = data.int("trackNumber")
        val discNumber = data.int("discNumber").coerceAtLeast(1)
        val releaseIso = albumObj?.obj("date")?.str("isoString")?.take(10)
            ?: albumObj?.obj("date")?.int("year")?.takeIf { it > 0 }?.toString().orEmpty()
        val year = releaseIso.take(4).takeIf { it.length == 4 }.orEmpty()

        val ratingLabel = data.obj("contentRating")?.str("label").orEmpty()
        val explicit = ratingLabel.equals("EXPLICIT", ignoreCase = true)

        return CatalogSong(
            id = songId.ifBlank { "${artists.firstOrNull().orEmpty()}_$name" },
            spotifyId = songId,
            title = name,
            artists = artists,
            albumName = albumName,
            albumId = albumId,
            albumArtist = albumArtists.firstOrNull().orEmpty().ifBlank { artists.firstOrNull().orEmpty() },
            coverUrl = coverUrl,
            durationSec = durationSec,
            trackNumber = trackNumber,
            discNumber = discNumber,
            releaseYear = year,
            releaseDate = releaseIso,
            explicit = explicit,
            sourceUrl = if (songId.isNotBlank()) "https://open.spotify.com/track/$songId" else "",
            previewUrl = previewBySpotifyId[songId].orEmpty(),
            releaseKind = ReleaseKind.fromCode(albumObj?.str("type"), albumTitle = albumName, trackTitle = name)
        )
    }

    private suspend fun fetchArtistOverviewGraphQl(
        artistId: String,
        artistName: String,
        token: String
    ): Triple<List<CatalogSong>, List<CatalogArtist>, String>? {
        val resp = queryPartnerGraphQl(
            token = token,
            operationName = "queryArtistOverview",
            sha256Hash = HASH_ARTIST_OVERVIEW,
            variables = buildJsonObject {
                put("uri", "spotify:artist:$artistId")
                put("locale", "")
            }
        ) ?: return null

        val union = resp.obj("data")?.obj("artistUnion") ?: return null
        val banner = pickBestImageUrl(
            union.obj("visuals")?.obj("headerImage")?.arr("sources")
                ?: union.obj("visuals")?.obj("avatarImage")?.arr("sources")
        )

        val topSongs = union.obj("discography")?.obj("topTracks")?.arr("items")?.mapNotNull { item ->
            val track = (item as? JsonObject)?.obj("track") ?: return@mapNotNull null
            val tid = track.str("uri").substringAfterLast(':').takeIf { it.length == 22 }
                ?: track.str("id").takeIf { it.length == 22 }.orEmpty()
            val title = track.str("name")
            if (title.isBlank()) return@mapNotNull null
            val artists = track.obj("artists")?.arr("items")
                ?.mapNotNull { (it as? JsonObject)?.obj("profile")?.str("name")?.takeIf(String::isNotBlank) }
                ?.ifEmpty { listOf(artistName) }
                ?: listOf(artistName)
            val alb = track.obj("albumOfTrack")
            val albName = alb?.str("name").orEmpty()
            val albId = alb?.str("uri")?.substringAfterLast(':')?.takeIf { it.length == 22 }.orEmpty()
            val cover = ArtworkUrls.upgradeToHighRes(pickBestImageUrl(alb?.obj("coverArt")?.arr("sources")), 640)
            val durSec = ((track.obj("duration")?.long("totalMilliseconds") ?: 0L) / 1000.0).roundToInt()
            val explicit = track.obj("contentRating")?.str("label").equals("EXPLICIT", ignoreCase = true)
            CatalogSong(
                id = tid.ifBlank { "${artistName}_$title" },
                spotifyId = tid,
                title = title,
                artists = artists,
                albumName = albName,
                albumId = albId,
                albumArtist = artistName,
                coverUrl = cover,
                durationSec = durSec,
                discNumber = track.int("discNumber").coerceAtLeast(1),
                explicit = explicit,
                sourceUrl = if (tid.isNotBlank()) "https://open.spotify.com/track/$tid" else ""
            )
        }.orEmpty()

        val related = union.obj("relatedContent")?.obj("relatedArtists")?.arr("items")?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val rid = obj.str("uri").substringAfterLast(':').takeIf { it.length == 22 }
                ?: obj.str("id").takeIf { it.length == 22 }.orEmpty()
            val rName = obj.obj("profile")?.str("name").orEmpty()
            if (rid.isBlank() || rName.isBlank()) return@mapNotNull null
            val photo = pickBestImageUrl(obj.obj("visuals")?.obj("avatarImage")?.arr("sources"))
            CatalogArtist(
                id = rid,
                name = rName,
                photoUrl = photo,
                sourceUrl = "https://open.spotify.com/artist/$rid",
                provider = "spotify"
            )
        }.orEmpty()

        return Triple(topSongs, related, banner)
    }

    private suspend fun fetchArtistDiscographyGraphQl(
        artistId: String,
        artistName: String,
        token: String
    ): List<CatalogAlbum> {
        val resp = queryPartnerGraphQl(
            token = token,
            operationName = "queryArtistDiscographyAll",
            sha256Hash = HASH_ARTIST_DISCOGRAPHY,
            variables = buildJsonObject {
                put("uri", "spotify:artist:$artistId")
                put("offset", 0)
                put("limit", 100)
            }
        ) ?: return emptyList()

        val items = resp.obj("data")?.obj("artistUnion")?.obj("discography")?.obj("all")?.arr("items")
            ?: return emptyList()

        val seenIds = HashSet<String>()
        val out = mutableListOf<CatalogAlbum>()
        for (el in items) {
            val releasesArr = (el as? JsonObject)?.obj("releases")?.arr("items") ?: continue
            for (relEl in releasesArr) {
                val rel = relEl as? JsonObject ?: continue
                val albId = rel.str("id").ifBlank { rel.str("uri").substringAfterLast(':') }
                val name = rel.str("name")
                if (albId.length != 22 || name.isBlank() || !seenIds.add(albId)) continue
                val rawType = rel.str("type")
                val trackCount = rel.obj("tracks")?.int("totalCount") ?: 0
                val year = rel.obj("date")?.int("year")?.takeIf { it > 0 }?.toString().orEmpty()
                val cover = ArtworkUrls.upgradeToHighRes(
                    pickBestImageUrl(rel.obj("coverArt")?.arr("sources")),
                    640
                )
                out += CatalogAlbum(
                    id = albId,
                    name = name,
                    artist = artistName,
                    artists = listOf(artistName),
                    coverUrl = cover,
                    year = year,
                    releaseKind = ReleaseKind.fromCode(rawType, trackCount = trackCount, albumTitle = name),
                    trackCount = trackCount,
                    sourceUrl = "https://open.spotify.com/album/$albId",
                    provider = "spotify"
                )
            }
        }
        return out
    }

    private fun parseEmbedPlaylistRows(entity: JsonObject): List<CatalogSong> {
        val arr = entity.arr("trackList") ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val title = obj.str("title").trim()
            if (title.isBlank()) return@mapNotNull null
            val tid = obj.str("uri").substringAfterLast(':').takeIf { it.length == 22 }.orEmpty()
            val subtitleRaw = obj.str("subtitle").replace('\u00a0', ' ')
            val artists = parseSubtitleArtists(subtitleRaw, fallback = "")
            val durSec = ((obj.long("duration")) / 1000.0).roundToInt().coerceAtLeast(0)
            val preview = obj.obj("audioPreview")?.str("url").orEmpty()
            CatalogSong(
                id = tid.ifBlank { "${artists.firstOrNull().orEmpty()}_$title" },
                spotifyId = tid,
                title = title,
                artists = artists,
                durationSec = durSec,
                explicit = obj.bool("isExplicit"),
                sourceUrl = if (tid.isNotBlank()) "https://open.spotify.com/track/$tid" else "",
                previewUrl = preview
            )
        }
    }

    private suspend fun enrichFallbackPlaylistSongs(songs: List<CatalogSong>): List<CatalogSong> = coroutineScope {
        val sem = Semaphore(6)
        songs.map { song ->
            async(Dispatchers.IO) {
                if (song.spotifyId.length == 22 && (song.coverUrl.isBlank() || song.albumName.isBlank())) {
                    sem.withPermit {
                        resolveTrackById(song.spotifyId)?.let { resolved ->
                            resolved.copy(previewUrl = song.previewUrl.ifBlank { resolved.previewUrl })
                        } ?: song
                    }
                } else {
                    song
                }
            }
        }.awaitAll()
    }

    private suspend fun ensureAccessToken(): String {
        val now = System.currentTimeMillis()
        if (cachedToken.isNotBlank() && now < cachedTokenExpiryMs - 30_000L) {
            return cachedToken
        }
        // Any valid Spotify embed page yields an anonymous WebPlayer Partner Bearer token
        fetchEmbed("track", "4PTG3Z6ehGkBFwjybzWkR8")
        return cachedToken
    }

    private suspend fun fetchEmbed(kind: String, id: String): EmbedBundle? {
        val html = HttpClients.getText("https://open.spotify.com/embed/$kind/$id") ?: return null
        val scriptJson = NEXT_DATA_REGEX.find(html)?.groupValues?.get(1) ?: return null
        return runCatching {
            val root = HttpClients.json.parseToJsonElement(scriptJson).jsonObject
            val state = root.obj("props")?.obj("pageProps")?.obj("state") ?: return@runCatching null
            val session = state.obj("settings")?.obj("session")
            val token = session?.str("accessToken").orEmpty()
            val expiry = session?.long("accessTokenExpirationTimestampMs") ?: 0L
            if (token.isNotBlank()) {
                cachedToken = token
                cachedTokenExpiryMs = if (expiry > 0L) expiry else System.currentTimeMillis() + 1_800_000L
            }
            val entity = state.obj("data")?.obj("entity") ?: return@runCatching null
            EmbedBundle(entity = entity, accessToken = token)
        }.getOrNull()
    }

    private suspend fun queryPartnerGraphQl(
        token: String,
        operationName: String,
        sha256Hash: String,
        variables: JsonObject
    ): JsonObject? {
        val activeHash = SpotifyHashStore.currentHash(operationName, sha256Hash)
        val result = executePartnerGraphQlOnce(token, operationName, activeHash, variables) ?: return null

        // Auto-repair stale PersistedQueryNotFound hash on the fly (`downtify/spotify_hashes.py`, PR #735)
        if (SpotifyHashStore.isPersistedQueryStale(result)) {
            val repaired = SpotifyHashStore.repairStaleHash(
                operation = operationName,
                staleHash = activeHash,
                builtinHash = sha256Hash
            )
            if (repaired != null && repaired != activeHash) {
                val retried = executePartnerGraphQlOnce(token, operationName, repaired, variables) ?: return null
                return if (retried.containsKey("errors") && retried.obj("data") == null) null else retried
            }
            return null
        }

        return if (result.containsKey("errors") && result.obj("data") == null) null else result
    }

    private suspend fun executePartnerGraphQlOnce(
        token: String,
        operationName: String,
        sha256Hash: String,
        variables: JsonObject
    ): JsonObject? {
        val extensions = buildJsonObject {
            putJsonObject("persistedQuery") {
                put("version", 1)
                put("sha256Hash", sha256Hash)
            }
        }
        val encVars = URLEncoder.encode(variables.toString(), "UTF-8")
        val encExt = URLEncoder.encode(extensions.toString(), "UTF-8")
        val url = "$PARTNER_GQL_URL?operationName=$operationName&variables=$encVars&extensions=$encExt"
        val headers = mapOf(
            "Authorization" to "Bearer $token",
            "app-platform" to "WebPlayer",
            "Accept" to "application/json"
        )

        return runCatching {
            SpotifyThrottleGate.awaitTurn()
            var resp = HttpClients.getResponse(url = url, headers = headers) ?: return@runCatching null
            if (resp.statusCode == 429) {
                SpotifyThrottleGate.onRateLimited(resp.retryAfterHeader)
                resp = HttpClients.getResponse(url = url, headers = headers) ?: return@runCatching null
            }
            if (!resp.isSuccessful || resp.body.isNullOrBlank()) return@runCatching null
            HttpClients.json.parseToJsonElement(resp.body).jsonObject
        }.getOrNull()
    }

    private fun parseEmbedArtists(entity: JsonObject): List<String> {
        val arr = entity.arr("artists")
        if (arr != null && arr.isNotEmpty()) {
            val names = arr.mapNotNull { (it as? JsonObject)?.str("name")?.takeIf(String::isNotBlank) }
            if (names.isNotEmpty()) return names
        }
        val subtitle = entity.str("subtitle").replace('\u00a0', ' ')
        return parseSubtitleArtists(subtitle, fallback = "")
    }

    private fun parseSubtitleArtists(subtitle: String, fallback: String): List<String> {
        val parts = subtitle.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (parts.isNotEmpty()) return parts
        return if (fallback.isNotBlank()) listOf(fallback.trim()) else emptyList()
    }

    private fun pickBestImageUrl(arr: JsonArray?): String {
        if (arr == null || arr.isEmpty()) return ""
        var bestUrl = ""
        var bestSide = -1
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val url = obj.str("url")
            if (url.isBlank()) continue
            val side = maxOf(obj.int("maxWidth"), obj.int("width"), obj.int("maxHeight"), obj.int("height"))
            if (side >= bestSide) {
                bestSide = side
                bestUrl = url
            }
        }
        return ArtworkUrls.upgradeToHighRes(bestUrl, 640)
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()
    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonObject.long(key: String): Long =
        (this[key] as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.bool(key: String): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
}
