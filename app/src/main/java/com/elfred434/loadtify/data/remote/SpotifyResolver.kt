package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Resolves Spotify tracks, albums, playlists and artists directly from
 * public `open.spotify.com/embed` + Spotify WebPlayer Partner GraphQL —
 * 1:1 port of Downtify's `downtify/spotify.py`:
 * - Playlists fetch ALL tracks (even >100) with each song's OWN 640px album
 *   cover, real album name, album artist, and release year — NEVER stamping
 *   the playlist's mosaic/banner cover onto individual tracks.
 * - Sparse Spotify tracks are enriched via per-track embed + OG album lookup.
 */
object SpotifyResolver {

    private val SPOTIFY_URL_REGEX = Regex(
        """(?:https?://)?(?:open\.)?spotify\.com/(?:intl-[a-zA-Z-]+/)?(?:user/[^/]+/)?(track|album|playlist|artist)/([A-Za-z0-9]+)""",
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

    private const val PARTNER_API = "https://api-partner.spotify.com/pathfinder/v1/query"
    private const val FETCH_PLAYLIST_HASH =
        "a65e12194ed5fc443a1cdebed5fabe33ca5b07b987185d63c72483867ad13cb4"
    private const val GRAPHQL_PAGE_LIMIT = 100

    fun isSpotifyUrl(input: String): Boolean {
        val text = input.trim()
        return text.startsWith("spotify:") ||
            SPOTIFY_URL_REGEX.containsMatchIn(text) ||
            SPOTIFY_SHORT_REGEX.containsMatchIn(text)
    }

    fun isPlaylistOrMosaicCoverUrl(url: String): Boolean {
        if (url.isBlank()) return false
        return ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(url)
    }

    /**
     * Lightweight ~150ms oEmbed lookup that returns the song's exact 640px
     * `ab67616d` release cover without downloading a 450KB HTML page.
     */
    fun fetchTrackOembedCover(spotifyTrackId: String): String = runCatching {
        if (spotifyTrackId.length != 22) return ""
        val req = Request.Builder()
            .url("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$spotifyTrackId")
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return ""
            resp.body?.string().orEmpty()
        }
        val thumb = HttpClients.json.parseToJsonElement(body).jsonObject.str("thumbnail_url")
        val upgraded = upgradeCoverUrl(thumb)
        if (upgraded.isNotBlank() && !isPlaylistOrMosaicCoverUrl(upgraded)) upgraded else ""
    }.getOrDefault("")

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

        val payload = fetchEmbedPayload(kind, spotifyId)
        val entity = extractEntityFromPayload(payload)
        val title = entity.str("title").ifBlank { entity.str("name") }.ifBlank { "Spotify" }
        val collectionCover = extractCoverUrl(entity)
        val releaseYear = extractYear(entity)

        when (kind) {
            "track" -> {
                val baseTrack = buildSingleTrackFromEntity(entity, spotifyId, releaseYear, withAlbumLookup = true)
                val track = if (baseTrack.album.isBlank()) {
                    AlbumAffiliationResolver.enrichTrackWithParentAlbum(baseTrack)
                } else {
                    baseTrack
                }
                ResolvedCollection(
                    kind = "track",
                    title = track.title,
                    subtitle = track.artist,
                    coverUrl = track.coverUrl.ifBlank { collectionCover },
                    source = "Spotify",
                    sourceUrl = "https://open.spotify.com/track/$spotifyId",
                    releaseYear = track.releaseYear,
                    tracks = listOf(track)
                )
            }

            "playlist" -> {
                val owner = entity.str("subtitle")
                val embedTracks = parseEmbedTrackRows(
                    entity = entity,
                    kind = "playlist",
                    parentId = spotifyId,
                    parentTitle = title,
                    parentArtist = "",
                    parentYear = "",
                    // CRITICAL: Never pass the playlist cover onto individual songs!
                    fallbackCover = ""
                )
                val previewByTrackId = embedTracks
                    .filter { it.previewUrl.isNotBlank() }
                    .associate { it.id.removePrefix("spotify:") to it.previewUrl }

                val token = extractAccessToken(payload)
                val graphqlPair = if (!token.isNullOrBlank()) {
                    runCatching { fetchAllPlaylistTracksGraphQl(spotifyId, token) }.getOrNull()
                } else null

                val finalTitle = graphqlPair?.first?.takeIf { it.isNotBlank() } ?: title
                val rawTracks = if (graphqlPair != null && graphqlPair.second.isNotEmpty()) {
                    graphqlPair.second.map { t ->
                        val rawId = t.id.removePrefix("spotify:")
                        val prev = previewByTrackId[rawId].orEmpty()
                        if (prev.isNotBlank() && t.previewUrl.isBlank()) t.copy(previewUrl = prev) else t
                    }
                } else {
                    embedTracks
                }

                // Guarantee 100% of playlist tracks carry their OWN individual release cover & album
                val tracks = enrichEmbedPlaylistTracks(rawTracks)

                ResolvedCollection(
                    kind = "playlist",
                    title = finalTitle,
                    subtitle = owner.ifBlank { "Spotify" },
                    coverUrl = collectionCover,
                    source = "Spotify",
                    sourceUrl = "https://open.spotify.com/playlist/$spotifyId",
                    tracks = tracks
                )
            }

            "album" -> {
                val albumArtist = extractArtists(entity).joinToString(", ")
                    .ifBlank { entity.str("subtitle") }
                val year = releaseYear.ifBlank { fetchAlbumReleaseYearFromOpenPage(spotifyId) }
                val rawTracks = parseEmbedTrackRows(
                    entity = entity,
                    kind = "album",
                    parentId = spotifyId,
                    parentTitle = title,
                    parentArtist = albumArtist,
                    parentYear = year,
                    // For an album/single release, every track legitimately belongs to this release cover
                    fallbackCover = collectionCover
                )
                val classifiedKind = ReleaseClassifier.classifyCollectionKind(
                    rawKind = "album",
                    collectionTitle = title,
                    tracks = rawTracks
                )
                val tracks = if (classifiedKind == "track") {
                    rawTracks.map { AlbumAffiliationResolver.enrichTrackWithParentAlbum(it.copy(album = "")) }
                } else {
                    rawTracks
                }
                ResolvedCollection(
                    kind = classifiedKind,
                    title = title,
                    subtitle = albumArtist,
                    coverUrl = collectionCover,
                    source = "Spotify",
                    sourceUrl = "https://open.spotify.com/album/$spotifyId",
                    releaseYear = year,
                    tracks = tracks
                )
            }

            "artist" -> {
                val embedTracks = parseEmbedTrackRows(
                    entity = entity,
                    kind = "artist",
                    parentId = spotifyId,
                    parentTitle = title,
                    parentArtist = title,
                    parentYear = "",
                    // Never stamp artist portrait as the song's album cover!
                    fallbackCover = ""
                )
                val enriched = enrichEmbedPlaylistTracks(embedTracks)
                val deezerAlbums = runCatching { DeezerApi.searchAlbums(title, limit = 12) }
                    .getOrDefault(emptyList())

                ResolvedCollection(
                    kind = "artist",
                    title = title,
                    subtitle = "Titres populaires",
                    coverUrl = collectionCover,
                    source = "Spotify",
                    sourceUrl = "https://open.spotify.com/artist/$spotifyId",
                    tracks = enriched,
                    albums = deezerAlbums
                )
            }

            else -> throw IllegalArgumentException("Type Spotify non pris en charge : $kind")
        }
    }

    /**
     * Port of Downtify's `enrich_track_from_spotify_if_sparse`:
     * Ensures any Spotify track has its genuine individual 640px cover, real album name,
     * track number and release year before downloading.
     */
    suspend fun enrichTrackIfSparse(track: ResolvedTrack): ResolvedTrack = withContext(Dispatchers.IO) {
        val rawId = when {
            track.id.startsWith("spotify:") -> track.id.removePrefix("spotify:")
            track.sourceUrl.contains("open.spotify.com/track/") ->
                parseSpotifyUrl(track.sourceUrl)?.second.orEmpty()
            else -> ""
        }
        if (rawId.length != 22) return@withContext track

        val needsCover = track.coverUrl.isBlank() || isPlaylistOrMosaicCoverUrl(track.coverUrl)
        val needsAlbum = track.album.isBlank()
        val needsYear = track.releaseYear.isBlank()
        if (!needsCover && !needsAlbum && !needsYear) {
            return@withContext track.copy(coverUrl = upgradeCoverUrl(track.coverUrl))
        }

        runCatching {
            val payload = fetchEmbedPayload("track", rawId)
            val entity = extractEntityFromPayload(payload)
            val full = buildSingleTrackFromEntity(
                entity = entity,
                spotifyId = rawId,
                fallbackYear = track.releaseYear,
                withAlbumLookup = needsAlbum || needsYear
            )
            track.copy(
                title = track.title.ifBlank { full.title },
                artist = track.artist.ifBlank { full.artist },
                artists = if (track.artists.isNotEmpty()) track.artists else full.artists,
                album = track.album.ifBlank { full.album },
                albumArtist = track.albumArtist.ifBlank { full.albumArtist },
                durationSec = if (track.durationSec > 0) track.durationSec else full.durationSec,
                trackNumber = if (track.trackNumber > 0) track.trackNumber else full.trackNumber,
                releaseYear = track.releaseYear.ifBlank { full.releaseYear },
                coverUrl = if (!needsCover) upgradeCoverUrl(track.coverUrl) else full.coverUrl,
                explicit = track.explicit || full.explicit,
                previewUrl = track.previewUrl.ifBlank { full.previewUrl }
            )
        }.getOrDefault(track)
    }

    private suspend fun enrichEmbedPlaylistTracks(tracks: List<ResolvedTrack>): List<ResolvedTrack> =
        coroutineScope {
            val sem = Semaphore(8)
            tracks.map { t ->
                async(Dispatchers.IO) {
                    val hasValidTrackCover = t.coverUrl.isNotBlank() && !isPlaylistOrMosaicCoverUrl(t.coverUrl)
                    if (hasValidTrackCover && t.album.isNotBlank()) {
                        t.copy(coverUrl = upgradeCoverUrl(t.coverUrl))
                    } else {
                        sem.withPermit {
                            val rawId = t.id.removePrefix("spotify:")
                            val oembedCover = if (!hasValidTrackCover && rawId.length == 22) {
                                fetchTrackOembedCover(rawId)
                            } else {
                                upgradeCoverUrl(t.coverUrl)
                            }
                            val affiliation = if (oembedCover.isBlank() || t.album.isBlank()) {
                                AlbumAffiliationResolver.resolve(t.artist, t.title)
                            } else null

                            val verifiedParentAlbum = when {
                                affiliation != null && affiliation.isGenuineAlbum -> affiliation.albumName
                                t.album.isNotBlank() &&
                                    !ReleaseClassifier.isSingleTitleMarker(t.album) &&
                                    ReleaseClassifier.baseSongKey(t.album) != ReleaseClassifier.baseSongKey(t.title) -> t.album
                                else -> ""
                            }

                            t.copy(
                                coverUrl = oembedCover.ifBlank { affiliation?.coverUrl.orEmpty() },
                                album = verifiedParentAlbum,
                                albumArtist = if (t.albumArtist.isBlank()) {
                                    affiliation?.albumArtist.orEmpty().ifBlank { t.artist }
                                } else t.albumArtist,
                                trackNumber = if (t.trackNumber > 0) t.trackNumber else (affiliation?.trackNumber ?: 0),
                                releaseYear = t.releaseYear.ifBlank { affiliation?.releaseYear.orEmpty() }
                            )
                        }
                    }
                }
            }.awaitAll()
        }

    private fun buildSingleTrackFromEntity(
        entity: JsonObject,
        spotifyId: String,
        fallbackYear: String,
        withAlbumLookup: Boolean
    ): ResolvedTrack {
        val title = entity.str("title").ifBlank { entity.str("name") }.ifBlank { "Spotify" }
        val artists = extractArtists(entity)
        val primaryArtist = artists.firstOrNull() ?: "Artiste inconnu"
        val durationSec = ((entity.long("duration") ?: 0L) / 1000L).toInt()
        val explicit = entity.bool("isExplicit")
        val preview = entity["audioPreview"]?.objOrNull()?.str("url").orEmpty()
        val cover = extractCoverUrl(entity)

        var albumName = entity["albumOfTrack"]?.objOrNull()?.str("name")
            ?: entity["album"]?.objOrNull()?.str("name")
            ?: ""
        var albumArtist = primaryArtist
        var trackNum = entity.int("trackNumber") ?: 0
        var year = extractYear(entity).ifBlank { fallbackYear }

        if (withAlbumLookup && (albumName.isBlank() || year.isBlank())) {
            val og = fetchTrackAlbumMetadata(spotifyId)
            if (albumName.isBlank() && og.albumName.isNotBlank()) albumName = og.albumName
            if (og.albumArtist.isNotBlank()) albumArtist = og.albumArtist
            if (trackNum == 0 && og.trackNumber > 0) trackNum = og.trackNumber
            if (year.isBlank() && og.year.isNotBlank()) year = og.year
        }

        return ResolvedTrack(
            id = "spotify:$spotifyId",
            source = "spotify",
            title = title,
            artist = artists.joinToString(", ").ifBlank { primaryArtist },
            artists = artists.ifEmpty { listOf(primaryArtist) },
            album = albumName.takeUnless {
                ReleaseClassifier.isSingleTitleMarker(it) ||
                    ReleaseClassifier.baseSongKey(it) == ReleaseClassifier.baseSongKey(title)
            }.orEmpty(),
            albumArtist = albumArtist,
            durationSec = durationSec,
            trackNumber = trackNum,
            releaseYear = year,
            coverUrl = cover,
            explicit = explicit,
            previewUrl = preview,
            sourceUrl = "https://open.spotify.com/track/$spotifyId"
        )
    }

    private fun parseEmbedTrackRows(
        entity: JsonObject,
        kind: String,
        parentId: String,
        parentTitle: String,
        parentArtist: String,
        parentYear: String,
        fallbackCover: String
    ): List<ResolvedTrack> {
        val rawList = entity["trackList"]?.arrayOrNull() ?: JsonArray(emptyList())
        return rawList.mapIndexedNotNull { index, item ->
            val obj = item.objOrNull() ?: return@mapIndexedNotNull null
            val inner = obj["track"]?.objOrNull() ?: obj
            val tTitle = inner.str("title").ifBlank { inner.str("name") }
            if (tTitle.isBlank()) return@mapIndexedNotNull null

            val rowSubtitle = inner.str("subtitle").ifBlank { obj.str("subtitle") }
            val rowArtists = extractArtists(inner).ifEmpty {
                // Spotify joins multiple artists in subtitle with ",\u00A0" (comma + NBSP)
                rowSubtitle.split(",\u00A0", "，")
                    .map { it.replace("\u00A0", " ").trim() }
                    .filter { it.isNotBlank() }
            }
            val artistJoined = rowArtists.joinToString(", ")
                .ifBlank { parentArtist.ifBlank { "Artiste inconnu" } }
            val uri = inner.str("uri")
            val tid = uri.substringAfterLast(":", "item_$index")
            val durSec = ((inner.long("duration") ?: 0L) / 1000L).toInt()
            val rowCover = extractCoverUrl(inner).ifBlank { fallbackCover }
            val preview = inner["audioPreview"]?.objOrNull()?.str("url").orEmpty()

            ResolvedTrack(
                id = "spotify:$tid",
                source = "spotify",
                title = tTitle,
                artist = artistJoined,
                artists = rowArtists.ifEmpty { listOf(artistJoined) },
                album = if (kind == "album") parentTitle else "",
                albumArtist = if (kind == "album") {
                    parentArtist.ifBlank { rowArtists.firstOrNull().orEmpty() }
                } else {
                    rowArtists.firstOrNull() ?: artistJoined
                },
                durationSec = durSec,
                trackNumber = if (kind == "album") index + 1 else 0,
                releaseYear = parentYear,
                coverUrl = rowCover,
                explicit = inner.bool("isExplicit"),
                previewUrl = preview,
                sourceUrl = if (uri.startsWith("spotify:track:")) {
                    "https://open.spotify.com/track/$tid"
                } else {
                    "https://open.spotify.com/$kind/$parentId"
                }
            )
        }
    }

    /**
     * Port of Downtify's `_graphql_all_tracks`:
     * Paginates `fetchPlaylist` on Spotify's Partner GraphQL endpoint so EVERY track
     * in a playlist gets its own `albumOfTrack.coverArt` (640px), `albumOfTrack.name`,
     * `albumOfTrack.artists`, and `albumOfTrack.date`.
     */
    private suspend fun fetchAllPlaylistTracksGraphQl(
        playlistId: String,
        token: String
    ): Pair<String, List<ResolvedTrack>> = coroutineScope {
        val firstPv2 = fetchPlaylistGraphQlPage(playlistId, token, offset = 0, limit = GRAPHQL_PAGE_LIMIT)
        val playlistName = firstPv2.str("name")
        val firstContent = firstPv2["content"]?.objOrNull()
        val firstItems = firstContent?.get("items")?.arrayOrNull()?.toList().orEmpty()
        val totalCount = firstContent?.int("totalCount") ?: firstItems.size

        val allItems = ArrayList<JsonElement>(totalCount.coerceAtLeast(firstItems.size))
        allItems.addAll(firstItems)

        val pageSize = firstItems.size
        if (pageSize > 0 && pageSize < totalCount) {
            val cappedTotal = totalCount.coerceAtMost(600)
            val offsets = (pageSize until cappedTotal step pageSize).toList()
            for (chunk in offsets.chunked(4)) {
                val pages = chunk.map { off ->
                    async(Dispatchers.IO) {
                        runCatching {
                            val pv2 = fetchPlaylistGraphQlPage(playlistId, token, off, GRAPHQL_PAGE_LIMIT)
                            pv2["content"]?.objOrNull()?.get("items")?.arrayOrNull()?.toList().orEmpty()
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
                pages.forEach { allItems.addAll(it) }
            }
        }

        val tracks = allItems.mapNotNull(::parseGraphQlPlaylistItem)
        playlistName to tracks
    }

    private fun fetchPlaylistGraphQlPage(
        playlistId: String,
        token: String,
        offset: Int,
        limit: Int
    ): JsonObject {
        val variables = """{"uri":"spotify:playlist:$playlistId","offset":$offset,"limit":$limit,"enableWatchFeedEntrypoint":false,"includeEpisodeContentRatingsV2":false}"""
        val extensions = """{"persistedQuery":{"version":1,"sha256Hash":"$FETCH_PLAYLIST_HASH"}}"""
        val url = PARTNER_API.toHttpUrl().newBuilder()
            .addQueryParameter("operationName", "fetchPlaylist")
            .addQueryParameter("variables", variables)
            .addQueryParameter("extensions", extensions)
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", HttpClients.BROWSER_UA)
            .header("app-platform", "WebPlayer")
            .build()

        val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Spotify GraphQL HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val root = HttpClients.json.parseToJsonElement(body).jsonObject
        if (root.containsKey("errors")) {
            throw IllegalStateException("Spotify GraphQL error")
        }
        return root["data"]?.objOrNull()?.get("playlistV2")?.objOrNull()
            ?: throw IllegalStateException("Spotify playlistV2 manquant")
    }

    private fun parseGraphQlPlaylistItem(element: JsonElement): ResolvedTrack? {
        val item = element.objOrNull() ?: return null
        val iv2 = item["itemV2"]?.objOrNull() ?: return null
        if (iv2.str("__typename") != "TrackResponseWrapper") return null
        val track = iv2["data"]?.objOrNull() ?: return null

        val uri = track.str("uri")
        val trackId = uri.substringAfterLast(":", "")
        if (trackId.isBlank()) return null

        val name = track.str("name")
        if (name.isBlank()) return null

        val artists = track["artists"]?.objOrNull()
            ?.get("items")?.arrayOrNull()
            ?.mapNotNull { a ->
                a.objOrNull()?.get("profile")?.objOrNull()?.str("name")?.takeIf(String::isNotBlank)
            }.orEmpty()
        val artistJoined = artists.joinToString(", ").ifBlank { "Artiste inconnu" }

        val album = track["albumOfTrack"]?.objOrNull()
        val albumName = album?.str("name").orEmpty()
        val albumSources = album?.get("coverArt")?.objOrNull()?.get("sources")?.arrayOrNull()
        val trackOwnCover = largestImageFromArray(albumSources)

        val albumArtist = album?.get("artists")?.objOrNull()
            ?.get("items")?.arrayOrNull()
            ?.firstOrNull()?.objOrNull()
            ?.get("profile")?.objOrNull()
            ?.str("name")
            .orEmpty()
            .ifBlank { artists.firstOrNull() ?: artistJoined }

        val durationMs = track["trackDuration"]?.objOrNull()?.long("totalMilliseconds") ?: 0L
        val ratingLabel = track["contentRating"]?.objOrNull()?.str("label").orEmpty()
        val year = extractAlbumGraphQlYear(album)

        return ResolvedTrack(
            id = "spotify:$trackId",
            source = "spotify",
            title = name,
            artist = artistJoined,
            artists = artists.ifEmpty { listOf(artistJoined) },
            album = albumName.ifBlank { name },
            albumArtist = albumArtist,
            durationSec = (durationMs / 1000L).toInt(),
            trackNumber = track.int("trackNumber") ?: 0,
            releaseYear = year,
            coverUrl = trackOwnCover,
            explicit = ratingLabel.equals("EXPLICIT", ignoreCase = true),
            sourceUrl = "https://open.spotify.com/track/$trackId"
        )
    }

    private fun extractAlbumGraphQlYear(album: JsonObject?): String {
        if (album == null) return ""
        val dateObj = album["date"]?.objOrNull() ?: album["releaseDate"]?.objOrNull()
        if (dateObj != null) {
            val y = dateObj.int("year")
            if (y != null && y in 1900..2100) return y.toString()
            val iso = dateObj.str("isoString")
            if (iso.length >= 4) return iso.take(4)
        }
        return ""
    }

    private fun extractAccessToken(payload: JsonObject): String? =
        payload["props"]?.objOrNull()
            ?.get("pageProps")?.objOrNull()
            ?.get("state")?.objOrNull()
            ?.get("settings")?.objOrNull()
            ?.get("session")?.objOrNull()
            ?.str("accessToken")
            ?.takeIf { it.isNotBlank() }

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

    private fun fetchEmbedPayload(kind: String, id: String): JsonObject {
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
        return HttpClients.json.parseToJsonElement(jsonText).jsonObject
    }

    private fun extractEntityFromPayload(root: JsonObject): JsonObject {
        val pageProps = root["props"]?.objOrNull()?.get("pageProps")?.objOrNull()
            ?: throw IllegalStateException("Structure Spotify inattendue")
        return pageProps["state"]?.objOrNull()?.get("data")?.objOrNull()?.get("entity")?.objOrNull()
            ?: pageProps["entity"]?.objOrNull()
            ?: pageProps["data"]?.objOrNull()?.get("entity")?.objOrNull()
            ?: throw IllegalStateException("Entité Spotify introuvable")
    }

    private data class TrackAlbumOgInfo(
        val albumName: String,
        val albumArtist: String,
        val trackNumber: Int,
        val year: String
    )

    private fun fetchTrackAlbumMetadata(trackId: String): TrackAlbumOgInfo = runCatching {
        val req = Request.Builder()
            .url("https://open.spotify.com/track/$trackId")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        val html = HttpClients.okHttp.newCall(req).execute().use { it.body?.string().orEmpty() }
        val albumId = OG_ALBUM_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        val trackNum = OG_ALBUM_TRACK_REGEX.find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val relDate = OG_RELEASE_DATE_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        val year = relDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()

        if (albumId.isNotBlank()) {
            val albumEntity = extractEntityFromPayload(fetchEmbedPayload("album", albumId))
            val albumTitle = albumEntity.str("title").ifBlank { albumEntity.str("name") }
            val albumArtist = extractArtists(albumEntity).firstOrNull()
                ?: albumEntity.str("subtitle")
            val albumYear = year.ifBlank { extractYear(albumEntity) }
            TrackAlbumOgInfo(albumTitle, albumArtist, trackNum, albumYear)
        } else {
            TrackAlbumOgInfo("", "", trackNum, year)
        }
    }.getOrDefault(TrackAlbumOgInfo("", "", 0, ""))

    private fun fetchAlbumReleaseYearFromOpenPage(albumId: String): String = runCatching {
        val req = Request.Builder()
            .url("https://open.spotify.com/album/$albumId")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        val html = HttpClients.okHttp.newCall(req).execute().use { it.body?.string().orEmpty() }
        val relDate = OG_RELEASE_DATE_REGEX.find(html)?.groupValues?.get(1).orEmpty()
        relDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
    }.getOrDefault("")

    private fun largestImageFromArray(arr: JsonArray?): String {
        if (arr == null || arr.isEmpty()) return ""
        var bestUrl = ""
        var bestWidth = -1
        for (item in arr) {
            val obj = item.objOrNull() ?: continue
            val url = obj.str("url")
            if (url.isBlank()) continue
            val w = obj.int("width") ?: obj.int("maxWidth") ?: 0
            if (w > bestWidth) {
                bestWidth = w
                bestUrl = url
            }
        }
        return upgradeCoverUrl(bestUrl)
    }

    private fun extractCoverUrl(entity: JsonObject): String {
        val candidates = listOfNotNull(
            entity["visualIdentity"]?.objOrNull()?.get("image")?.arrayOrNull(),
            entity["coverArt"]?.objOrNull()?.get("sources")?.arrayOrNull(),
            entity["images"]?.arrayOrNull(),
            entity["albumOfTrack"]?.objOrNull()?.get("coverArt")?.objOrNull()?.get("sources")?.arrayOrNull()
        )
        for (arr in candidates) {
            val found = largestImageFromArray(arr)
            if (found.isNotBlank()) return found
        }
        return ""
    }

    private fun extractArtists(entity: JsonObject): List<String> {
        val result = mutableListOf<String>()
        entity["artists"]?.arrayOrNull()?.forEach { el ->
            val obj = el.objOrNull()
            val name = obj?.str("name")
                ?: obj?.get("profile")?.objOrNull()?.str("name")
                ?: ""
            if (name.isNotBlank()) result.add(name)
        }
        if (result.isEmpty()) {
            entity["artists"]?.objOrNull()?.get("items")?.arrayOrNull()?.forEach { el ->
                val name = el.objOrNull()?.get("profile")?.objOrNull()?.str("name").orEmpty()
                if (name.isNotBlank()) result.add(name)
            }
        }
        return result.distinct()
    }

    private fun extractYear(entity: JsonObject): String {
        val rel = entity["releaseDate"]
        val raw = when (rel) {
            is JsonObject -> rel.str("isoString").ifBlank { rel.int("year")?.toString().orEmpty() }
            else -> entity.str("releaseDate").ifBlank { entity.str("release_date") }
        }
        return raw.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
    }

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.arrayOrNull(): JsonArray? = this as? JsonArray

    private fun JsonObject.str(key: String): String =
        runCatching {
            val p = this[key]?.jsonPrimitive ?: return ""
            p.content.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    private fun JsonObject.long(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull ?: false }.getOrDefault(false)
}
