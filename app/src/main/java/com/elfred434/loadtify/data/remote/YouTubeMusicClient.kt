package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

/**
 * Direct Kotlin port of Downtify v3.14.0's `downtify/providers.py` (YouTube Music InnerTube `WEB_REMIX`):
 * - Catalog search for Songs (`1200x1200` artwork, `videoId`, `MPREb_...` album browseId), Albums, and Artists
 * - Full Album browse (`MPREb_...` -> exact track_number, release year, 1200px square cover)
 * - Playlist browse (`VL...` / `PL...`)
 * - High-precision `findBestAudioMatch` studio audio matcher (~200ms, zero subprocess overhead)
 */
object YouTubeMusicClient {

    private const val BASE_URL = "https://music.youtube.com/youtubei/v1"
    private const val PARAMS_SONGS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
    private const val PARAMS_VIDEOS = "EgWKAQIQAWoKEAkQBRAKEAMQBA%3D%3D"
    private const val PARAMS_ALBUMS = "EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D"
    private const val PARAMS_ARTISTS = "EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D"

    private val DURATION_TOKEN_REGEX = Regex("""^(?:\d+:)?\d{1,2}:\d{2}$""")
    private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val UNWANTED_VARIANT_WORDS = listOf("karaoke", "tribute", "8d audio", "nightcore", "ringtone", "instrumental")
    private val RECORDING_VARIANT_WORDS = listOf("slowed", "sped up", "remix", "live", "acoustic")

    data class AudioMatch(
        val videoId: String,
        val title: String,
        val artists: List<String>,
        val albumName: String,
        val albumBrowseId: String,
        val coverUrl: String,
        val durationSec: Int,
        val score: Int
    )

    suspend fun searchSongs(query: String, limit: Int = 20): List<CatalogSong> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val root = postInnerTube("search", buildSearchPayload(query.trim(), PARAMS_SONGS)) ?: return@withContext emptyList()
        parseMusicResponsiveItems(root)
            .mapNotNull { parseSongRow(it) }
            .take(limit)
    }

    suspend fun searchVideos(query: String, limit: Int = 12): List<CatalogSong> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val root = postInnerTube("search", buildSearchPayload(query.trim(), PARAMS_VIDEOS)) ?: return@withContext emptyList()
        parseMusicResponsiveItems(root)
            .mapNotNull { parseSongRow(it) }
            .take(limit)
    }

    suspend fun searchAlbums(query: String, limit: Int = 15): List<CatalogAlbum> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val root = postInnerTube("search", buildSearchPayload(query.trim(), PARAMS_ALBUMS)) ?: return@withContext emptyList()
        parseMusicResponsiveItems(root)
            .mapNotNull { parseAlbumRow(it) }
            .take(limit)
    }

    suspend fun searchArtists(query: String, limit: Int = 12): List<CatalogArtist> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val root = postInnerTube("search", buildSearchPayload(query.trim(), PARAMS_ARTISTS)) ?: return@withContext emptyList()
        parseMusicResponsiveItems(root)
            .mapNotNull { parseArtistRow(it) }
            .take(limit)
    }

    suspend fun getAlbum(browseId: String): CatalogAlbum? = withContext(Dispatchers.IO) {
        val cleanId = browseId.trim()
        if (cleanId.isEmpty()) return@withContext null
        val root = postInnerTube("browse", buildBrowsePayload(cleanId)) ?: return@withContext null

        val header = findFirstObjectWithKey(root, "musicResponsiveHeaderRenderer")
            ?.obj("musicResponsiveHeaderRenderer")
            ?: findFirstObjectWithKey(root, "musicDetailHeaderRenderer")
                ?.obj("musicDetailHeaderRenderer")

        val albumTitle = runsText(header?.obj("title")).ifBlank { "Album" }
        val straplineArtist = runsText(header?.obj("straplineTextOne"))
        val subtitleText = runsText(header?.obj("subtitle"))
        val headerArtist = straplineArtist.ifBlank {
            subtitleText.split("•").getOrNull(1)?.trim().orEmpty()
        }
        val year = YEAR_REGEX.find(subtitleText)?.groupValues?.get(1).orEmpty()
        val rawCover = extractBestThumbnail(header ?: root)
        val highResCover = ArtworkUrls.upgradeToHighRes(rawCover, 1200)

        val rawTypeToken = subtitleText.substringBefore("•").trim()
        val rows = parseMusicResponsiveItems(root)
        val kind = ReleaseKind.fromCode(
            raw = rawTypeToken,
            trackCount = rows.size,
            albumTitle = albumTitle
        )

        val tracks = rows.mapIndexedNotNull { idx, item ->
            val base = parseSongRow(item) ?: return@mapIndexedNotNull null
            val explicitIdx = runsText(item.obj("index")).toIntOrNull() ?: (idx + 1)
            base.copy(
                albumName = albumTitle,
                albumId = cleanId,
                albumArtist = headerArtist.ifBlank { base.primaryArtist },
                artists = base.artists.ifEmpty { listOfNotNull(headerArtist.takeIf { it.isNotBlank() }) },
                coverUrl = highResCover.ifBlank { base.coverUrl },
                trackNumber = explicitIdx,
                releaseYear = year,
                releaseKind = kind
            )
        }

        if (tracks.isEmpty() && albumTitle == "Album") return@withContext null

        CatalogAlbum(
            id = cleanId,
            name = albumTitle,
            artist = headerArtist.ifBlank { tracks.firstOrNull()?.primaryArtist.orEmpty() },
            artists = listOfNotNull(headerArtist.takeIf { it.isNotBlank() }),
            coverUrl = highResCover,
            year = year,
            releaseKind = kind,
            trackCount = tracks.size,
            sourceUrl = "https://music.youtube.com/browse/$cleanId",
            provider = "ytmusic",
            tracks = tracks
        )
    }

    suspend fun getPlaylist(rawPlaylistId: String): Pair<String, List<CatalogSong>>? = withContext(Dispatchers.IO) {
        val clean = rawPlaylistId.trim().removePrefix("VL")
        if (clean.isEmpty()) return@withContext null
        val browseId = if (clean.startsWith("MPREb_")) clean else "VL$clean"
        val root = postInnerTube("browse", buildBrowsePayload(browseId)) ?: return@withContext null

        val header = findFirstObjectWithKey(root, "musicResponsiveHeaderRenderer")?.obj("musicResponsiveHeaderRenderer")
            ?: findFirstObjectWithKey(root, "musicEditablePlaylistDetailHeaderRenderer")
                ?.obj("musicEditablePlaylistDetailHeaderRenderer")
                ?.obj("header")
                ?.obj("musicResponsiveHeaderRenderer")
            ?: findFirstObjectWithKey(root, "musicDetailHeaderRenderer")?.obj("musicDetailHeaderRenderer")

        val title = runsText(header?.obj("title")).ifBlank { "YouTube Playlist" }
        val songs = parseMusicResponsiveItems(root).mapNotNull { parseSongRow(it) }
        if (songs.isEmpty()) return@withContext null
        title to songs
    }

    suspend fun getArtist(browseId: String): CatalogArtist? = withContext(Dispatchers.IO) {
        val cleanId = browseId.trim()
        if (cleanId.isEmpty()) return@withContext null
        val root = postInnerTube("browse", buildBrowsePayload(cleanId)) ?: return@withContext null

        val header = findFirstObjectWithKey(root, "musicImmersiveHeaderRenderer")?.obj("musicImmersiveHeaderRenderer")
            ?: findFirstObjectWithKey(root, "musicVisualHeaderRenderer")?.obj("musicVisualHeaderRenderer")

        val name = runsText(header?.obj("title")).ifBlank { "Artiste" }
        val bio = runsText(header?.obj("description"))
        val banner = ArtworkUrls.upgradeToHighRes(extractBestThumbnail(header ?: root), 1200)

        val topSongs = parseMusicResponsiveItems(root)
            .mapNotNull { parseSongRow(it) }
            .distinctBy { it.youtubeVideoId.ifBlank { it.title } }
            .take(15)

        val albums = mutableListOf<CatalogAlbum>()
        val related = mutableListOf<CatalogArtist>()
        collectTwoRowItems(root).forEach { twoRow ->
            val navBrowseId = twoRow.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId").orEmpty()
            val itemTitle = runsText(twoRow.obj("title"))
            val itemSubtitle = runsText(twoRow.obj("subtitle"))
            val thumb = ArtworkUrls.upgradeToHighRes(extractBestThumbnail(twoRow), 1200)
            if (navBrowseId.startsWith("MPREb_") && itemTitle.isNotBlank()) {
                val yr = YEAR_REGEX.find(itemSubtitle)?.groupValues?.get(1).orEmpty()
                albums += CatalogAlbum(
                    id = navBrowseId,
                    name = itemTitle,
                    artist = name,
                    coverUrl = thumb,
                    year = yr,
                    releaseKind = ReleaseKind.fromCode(itemSubtitle.substringBefore("•").trim(), albumTitle = itemTitle),
                    sourceUrl = "https://music.youtube.com/browse/$navBrowseId",
                    provider = "ytmusic"
                )
            } else if (navBrowseId.startsWith("UC") && navBrowseId != cleanId && itemTitle.isNotBlank()) {
                related += CatalogArtist(
                    id = navBrowseId,
                    name = itemTitle,
                    photoUrl = thumb,
                    sourceUrl = "https://music.youtube.com/channel/$navBrowseId",
                    provider = "ytmusic"
                )
            }
        }

        CatalogArtist(
            id = cleanId,
            name = name,
            photoUrl = banner,
            headerUrl = banner,
            bio = bio,
            sourceUrl = "https://music.youtube.com/channel/$cleanId",
            provider = "ytmusic",
            topSongs = topSongs,
            releases = albums.distinctBy { it.id },
            relatedArtists = related.distinctBy { it.id }
        )
    }

    /**
     * Port of Downtify's `providers.find_match`:
     * Finds the clean official audio recording on YouTube Music (with video fallback),
     * respecting variant markers (`Slowed`, `Remix`, `Live`) and `maxDurationSec`.
     */
    suspend fun findBestAudioMatch(
        song: CatalogSong,
        maxDurationSec: Int = 600
    ): AudioMatch? = withContext(Dispatchers.IO) {
        if (song.youtubeVideoId.length == 11) {
            return@withContext AudioMatch(
                videoId = song.youtubeVideoId,
                title = song.title,
                artists = song.artists,
                albumName = song.albumName,
                albumBrowseId = song.albumId,
                coverUrl = ArtworkUrls.upgradeToHighRes(song.coverUrl, 1200),
                durationSec = song.durationSec,
                score = 100
            )
        }

        val query = "${song.primaryArtist} ${song.title}".trim()
        val songCandidates = searchSongs(query, limit = 10)
        val bestFromSongs = rankCandidates(song, songCandidates, isOfficialSongShelf = true, maxDurationSec = maxDurationSec)
        if (bestFromSongs != null && bestFromSongs.score >= 45) {
            return@withContext bestFromSongs
        }

        val videoCandidates = searchVideos(query, limit = 8)
        val bestFromVideos = rankCandidates(song, videoCandidates, isOfficialSongShelf = false, maxDurationSec = maxDurationSec)
        listOfNotNull(bestFromSongs, bestFromVideos).maxByOrNull { it.score }
    }

    private fun rankCandidates(
        wanted: CatalogSong,
        candidates: List<CatalogSong>,
        isOfficialSongShelf: Boolean,
        maxDurationSec: Int
    ): AudioMatch? {
        val wantedTitleNorm = SongIdentity.titleKey(wanted.title)
        val wantedFullNorm = SongIdentity.normalizeToken("${wanted.artistLine} ${wanted.title}")
        val wantedLeadArtist = SongIdentity.primaryArtistToken(wanted.primaryArtist)
        val wantedLowerTitle = wanted.title.lowercase()

        var best: AudioMatch? = null
        for (cand in candidates) {
            val vid = cand.youtubeVideoId
            if (vid.length != 11) continue
            if (maxDurationSec > 0 && cand.durationSec > maxDurationSec) continue

            val candLower = "${cand.title} ${cand.artistLine}".lowercase()
            if (UNWANTED_VARIANT_WORDS.any { w -> candLower.contains(w) && !wantedLowerTitle.contains(w) }) {
                continue
            }

            var score = if (isOfficialSongShelf) 30 else 10
            val candTitleNorm = SongIdentity.titleKey(cand.title)
            if (candTitleNorm == wantedTitleNorm && wantedTitleNorm.isNotBlank()) {
                score += 40
            } else if (candTitleNorm.contains(wantedTitleNorm) || wantedTitleNorm.contains(candTitleNorm)) {
                score += 22
            }

            val candArtistsNorm = cand.artists.map { SongIdentity.normalizeToken(it) }
            if (wantedLeadArtist.isNotBlank() && candArtistsNorm.any { it == wantedLeadArtist || it.contains(wantedLeadArtist) }) {
                score += 32
            } else if (wantedLeadArtist.isNotBlank() && wantedFullNorm.contains(candArtistsNorm.firstOrNull().orEmpty())) {
                score += 12
            }

            // Variant parity: never swap "Raya - Slowed" with normal "Raya" or vice versa!
            for (variant in RECORDING_VARIANT_WORDS) {
                val wantedHas = wantedLowerTitle.contains(variant)
                val candHas = cand.title.lowercase().contains(variant)
                if (wantedHas != candHas) {
                    score -= 35
                } else if (wantedHas) {
                    score += 18
                }
            }

            if (wanted.durationSec > 0 && cand.durationSec > 0) {
                val diff = abs(wanted.durationSec - cand.durationSec)
                score += when {
                    diff <= 2 -> 25
                    diff <= 5 -> 18
                    diff <= 12 -> 6
                    diff <= 30 -> -10
                    else -> -40
                }
            }

            if (score > (best?.score ?: 15)) {
                best = AudioMatch(
                    videoId = vid,
                    title = cand.title,
                    artists = cand.artists,
                    albumName = cand.albumName,
                    albumBrowseId = cand.albumId,
                    coverUrl = ArtworkUrls.upgradeToHighRes(cand.coverUrl, 1200),
                    durationSec = cand.durationSec,
                    score = score
                )
            }
        }
        return best
    }

    private fun parseSongRow(renderer: JsonObject): CatalogSong? {
        val videoId = renderer.obj("playlistItemData")?.str("videoId")?.takeIf { it.length == 11 }
            ?: findFirstVideoId(renderer)
        val flexCols = renderer.arr("flexColumns") ?: return null
        val titleCol = (flexCols.getOrNull(0) as? JsonObject)
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
        val title = runsText(titleCol).trim()
        if (title.isBlank() || videoId.isBlank()) return null

        val metaRuns = (flexCols.getOrNull(1) as? JsonObject)
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.arr("runs")
            ?: JsonArray(emptyList())

        val artists = mutableListOf<String>()
        var albumName = ""
        var albumBrowseId = ""
        var durationSec = 0

        for (runEl in metaRuns) {
            val runObj = runEl as? JsonObject ?: continue
            val text = runObj.str("text").trim()
            if (text.isEmpty() || text == "•" || text == "," || text == "&") continue
            val browseId = runObj.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId").orEmpty()
            val pageType = runObj.obj("navigationEndpoint")
                ?.obj("browseEndpoint")
                ?.obj("browseEndpointContextSupportedConfigs")
                ?.obj("browseEndpointContextMusicConfig")
                ?.str("pageType")
                .orEmpty()

            when {
                DURATION_TOKEN_REGEX.matches(text) -> durationSec = parseDurationSec(text)
                browseId.startsWith("MPREb_") || pageType.contains("ALBUM") -> {
                    albumName = text
                    albumBrowseId = browseId
                }
                browseId.startsWith("UC") || pageType.contains("ARTIST") -> {
                    artists += text
                }
                artists.isEmpty() && text !in setOf("Song", "Titre", "Chanson", "Video", "Vidéo") -> {
                    artists += text
                }
            }
        }

        // Fixed columns sometimes hold the duration on album browse pages
        if (durationSec <= 0) {
            renderer.arr("fixedColumns")?.firstOrNull()?.let { fixedEl ->
                val fixedTxt = runsText(
                    (fixedEl as? JsonObject)?.obj("musicResponsiveListItemFixedColumnRenderer")?.obj("text")
                )
                if (DURATION_TOKEN_REGEX.matches(fixedTxt)) {
                    durationSec = parseDurationSec(fixedTxt)
                }
            }
        }

        val explicit = renderer.arr("badges")?.toString()?.contains("MUSIC_EXPLICIT_BADGE") == true
        val coverUrl = ArtworkUrls.upgradeToHighRes(extractBestThumbnail(renderer), 1200)

        return CatalogSong(
            id = "ytm:$videoId",
            title = title,
            artists = artists.distinct(),
            albumName = albumName,
            albumId = albumBrowseId,
            albumArtist = artists.firstOrNull().orEmpty(),
            coverUrl = coverUrl,
            durationSec = durationSec,
            explicit = explicit,
            sourceUrl = "https://music.youtube.com/watch?v=$videoId",
            youtubeVideoId = videoId,
            releaseKind = if (albumName.isNotBlank()) ReleaseKind.ALBUM else ReleaseKind.SINGLE
        )
    }

    private fun parseAlbumRow(renderer: JsonObject): CatalogAlbum? {
        val browseId = renderer.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
            ?.takeIf { it.startsWith("MPREb_") }
            ?: findFirstBrowseId(renderer, "MPREb_")
        if (browseId.isBlank()) return null

        val flexCols = renderer.arr("flexColumns") ?: return null
        val name = runsText(
            (flexCols.getOrNull(0) as? JsonObject)
                ?.obj("musicResponsiveListItemFlexColumnRenderer")
                ?.obj("text")
        ).trim()
        if (name.isBlank()) return null

        val metaText = runsText(
            (flexCols.getOrNull(1) as? JsonObject)
                ?.obj("musicResponsiveListItemFlexColumnRenderer")
                ?.obj("text")
        )
        val parts = metaText.split("•").map { it.trim() }.filter { it.isNotBlank() }
        val kindToken = parts.firstOrNull().orEmpty()
        val year = YEAR_REGEX.find(metaText)?.groupValues?.get(1).orEmpty()
        val artist = parts.firstOrNull { p ->
            !p.equals("Album", true) && !p.equals("EP", true) && !p.equals("Single", true) && !YEAR_REGEX.matches(p)
        }.orEmpty()

        return CatalogAlbum(
            id = browseId,
            name = name,
            artist = artist,
            coverUrl = ArtworkUrls.upgradeToHighRes(extractBestThumbnail(renderer), 1200),
            year = year,
            releaseKind = ReleaseKind.fromCode(kindToken, albumTitle = name),
            sourceUrl = "https://music.youtube.com/browse/$browseId",
            provider = "ytmusic"
        )
    }

    private fun parseArtistRow(renderer: JsonObject): CatalogArtist? {
        val browseId = renderer.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
            ?.takeIf { it.startsWith("UC") }
            ?: findFirstBrowseId(renderer, "UC")
        if (browseId.isBlank()) return null

        val flexCols = renderer.arr("flexColumns") ?: return null
        val name = runsText(
            (flexCols.getOrNull(0) as? JsonObject)
                ?.obj("musicResponsiveListItemFlexColumnRenderer")
                ?.obj("text")
        ).trim()
        if (name.isBlank()) return null

        return CatalogArtist(
            id = browseId,
            name = name,
            photoUrl = ArtworkUrls.upgradeToHighRes(extractBestThumbnail(renderer), 800),
            sourceUrl = "https://music.youtube.com/channel/$browseId",
            provider = "ytmusic"
        )
    }

    private suspend fun postInnerTube(endpoint: String, payload: JsonObject): JsonObject? {
        val raw = HttpClients.postJson(
            url = "$BASE_URL/$endpoint?prettyPrint=false",
            bodyJson = payload.toString(),
            headers = mapOf(
                "Origin" to "https://music.youtube.com",
                "Referer" to "https://music.youtube.com/",
                "X-YouTube-Client-Name" to "67",
                "X-YouTube-Client-Version" to "1.20250115.01.00"
            )
        ) ?: return null
        return runCatching { HttpClients.json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    private fun buildSearchPayload(query: String, params: String): JsonObject = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", "1.20250115.01.00")
                put("hl", "fr")
                put("gl", "FR")
            }
        }
        put("query", query)
        if (params.isNotBlank()) {
            // Decode URL-encoded %3D back to raw protobuf base64
            put("params", params.replace("%3D", "="))
        }
    }

    private fun buildBrowsePayload(browseId: String): JsonObject = buildJsonObject {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", "1.20250115.01.00")
                put("hl", "fr")
                put("gl", "FR")
            }
        }
        put("browseId", browseId)
    }

    private fun parseMusicResponsiveItems(element: JsonElement): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        fun walk(el: JsonElement) {
            when (el) {
                is JsonObject -> {
                    el.obj("musicResponsiveListItemRenderer")?.let { out += it }
                    el.values.forEach { walk(it) }
                }
                is JsonArray -> el.forEach { walk(it) }
                else -> {}
            }
        }
        walk(element)
        return out
    }

    private fun collectTwoRowItems(element: JsonElement): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        fun walk(el: JsonElement) {
            when (el) {
                is JsonObject -> {
                    el.obj("musicTwoRowItemRenderer")?.let { out += it }
                    el.values.forEach { walk(it) }
                }
                is JsonArray -> el.forEach { walk(it) }
                else -> {}
            }
        }
        walk(element)
        return out
    }

    private fun findFirstObjectWithKey(element: JsonElement, key: String): JsonObject? {
        when (element) {
            is JsonObject -> {
                if (element.containsKey(key)) return element
                for (v in element.values) {
                    findFirstObjectWithKey(v, key)?.let { return it }
                }
            }
            is JsonArray -> {
                for (v in element) {
                    findFirstObjectWithKey(v, key)?.let { return it }
                }
            }
            else -> {}
        }
        return null
    }

    private fun findFirstVideoId(element: JsonElement): String {
        when (element) {
            is JsonObject -> {
                element.obj("watchEndpoint")?.str("videoId")?.takeIf { it.length == 11 }?.let { return it }
                for (v in element.values) {
                    val found = findFirstVideoId(v)
                    if (found.isNotBlank()) return found
                }
            }
            is JsonArray -> {
                for (v in element) {
                    val found = findFirstVideoId(v)
                    if (found.isNotBlank()) return found
                }
            }
            else -> {}
        }
        return ""
    }

    private fun findFirstBrowseId(element: JsonElement, prefix: String): String {
        when (element) {
            is JsonObject -> {
                element.obj("browseEndpoint")?.str("browseId")?.takeIf { it.startsWith(prefix) }?.let { return it }
                for (v in element.values) {
                    val found = findFirstBrowseId(v, prefix)
                    if (found.isNotBlank()) return found
                }
            }
            is JsonArray -> {
                for (v in element) {
                    val found = findFirstBrowseId(v, prefix)
                    if (found.isNotBlank()) return found
                }
            }
            else -> {}
        }
        return ""
    }

    private fun extractBestThumbnail(element: JsonElement): String {
        var best = ""
        fun walk(el: JsonElement) {
            when (el) {
                is JsonObject -> {
                    el.arr("thumbnails")?.forEach { t ->
                        val url = (t as? JsonObject)?.str("url").orEmpty()
                        if (url.startsWith("http")) best = url
                    }
                    el.values.forEach { walk(it) }
                }
                is JsonArray -> el.forEach { walk(it) }
                else -> {}
            }
        }
        walk(element)
        return best
    }

    private fun runsText(obj: JsonObject?): String {
        if (obj == null) return ""
        val runs = obj.arr("runs") ?: return obj.str("simpleText")
        return buildString {
            runs.forEach { el ->
                append((el as? JsonObject)?.str("text").orEmpty())
            }
        }
    }

    private fun parseDurationSec(raw: String): Int {
        val parts = raw.trim().split(":").map { it.toIntOrNull() ?: 0 }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            else -> 0
        }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()
}
