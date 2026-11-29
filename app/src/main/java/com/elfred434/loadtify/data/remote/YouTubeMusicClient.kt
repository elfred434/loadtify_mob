package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ReleaseClassifier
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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.math.abs

data class YtmAudioMatch(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val squareCoverUrl: String
) {
    val watchUrl: String
        get() = "https://www.youtube.com/watch?v=$videoId"
}

/**
 * Ultra-fast (~250ms) pure OkHttp client for YouTube Music's public `WEB_REMIX`
 * InnerTube JSON API (`search` & `browse`).
 *
 * Replaces slow 15-second cold Python `yt-dlp ytsearch5:` / `--flat-playlist`
 * subprocesses with sub-second HTTP/2 calls, returning official audio (`ATV`)
 * video IDs and 1000x1000 square release covers.
 */
object YouTubeMusicClient {

    private const val YTM_BASE = "https://music.youtube.com/youtubei/v1"
    private const val YTM_SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val YTM_BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    // Standard ytmusicapi `songs` filter protobuf param
    private const val SONGS_FILTER_PARAM = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private const val YTM_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    private val VARIANT_NOISE = listOf(
        "karaoke", "instrumental", "8d audio", "nightcore", "sped up", "slowed", "reverb"
    )

    fun upgradeGoogleThumbToSquareHiRes(url: String, px: Int = 1000): String {
        if (url.isBlank()) return ""
        if (url.contains("googleusercontent.com")) {
            val base = url.substringBefore("=")
            return "$base=w$px-h$px-l90-rj"
        }
        return url
    }

    suspend fun findBestAudioMatch(
        artist: String,
        title: String,
        expectedDurationSec: Int = 0
    ): YtmAudioMatch? = withContext(Dispatchers.IO) {
        val primaryArtist = artist.split(",", "&").firstOrNull()?.trim().orEmpty()
        val query = "$primaryArtist $title".trim()
        if (query.isBlank()) return@withContext null

        // 1. Official Songs shelf (`ATV` studio audio tracks — cleanest audio & square album art)
        val songMatch = runCatching {
            searchInternal(
                query = query,
                params = SONGS_FILTER_PARAM,
                wantedArtist = primaryArtist,
                wantedTitle = title,
                expectedDurationSec = expectedDurationSec
            )
        }.getOrNull()
        if (songMatch != null) return@withContext songMatch

        // 2. Unfiltered Top Result + Videos shelf (catches non-catalog uploads, freestyles, remixes)
        runCatching {
            searchInternal(
                query = query,
                params = null,
                wantedArtist = primaryArtist,
                wantedTitle = title,
                expectedDurationSec = expectedDurationSec
            )
        }.getOrNull()
    }

    private fun searchInternal(
        query: String,
        params: String?,
        wantedArtist: String,
        wantedTitle: String,
        expectedDurationSec: Int
    ): YtmAudioMatch? {
        val escapedQuery = escapeJson(query)
        val paramsField = if (params != null) ""","params":"$params"""" else ""
        val bodyJson = """
            {
              "context": {
                "client": {
                  "clientName": "WEB_REMIX",
                  "clientVersion": "1.20241118.01.00",
                  "hl": "fr",
                  "gl": "FR"
                }
              },
              "query": "$escapedQuery"$paramsField
            }
        """.trimIndent()

        val req = Request.Builder()
            .url(YTM_SEARCH_URL)
            .header("User-Agent", YTM_UA)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .post(bodyJson.toRequestBody(JSON_MEDIA))
            .build()

        val raw = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        val root = HttpClients.json.parseToJsonElement(raw).jsonObject
        val renderers = mutableListOf<JsonObject>()
        collectRenderers(root, "musicResponsiveListItemRenderer", renderers)
        if (renderers.isEmpty()) return null

        val wantsLive = wantedTitle.contains("live", ignoreCase = true)
        val wantsRemix = wantedTitle.contains("remix", ignoreCase = true)
        val wantedVariants = VARIANT_NOISE.filter { wantedTitle.contains(it, ignoreCase = true) }.toSet()

        data class ScoredHit(val score: Int, val match: YtmAudioMatch)
        val candidates = mutableListOf<ScoredHit>()

        for (item in renderers.take(12)) {
            val parsed = parseRendererItem(item) ?: continue
            val lowerCandTitle = parsed.title.lowercase()

            var score = 0
            // Disqualify or heavily penalize unwanted variants
            if (!wantsLive && (lowerCandTitle.contains(" live") || lowerCandTitle.contains("(live"))) {
                score += 120
            }
            if (!wantsRemix && lowerCandTitle.contains("remix")) {
                score += 110
            }
            for (v in VARIANT_NOISE) {
                if (v !in wantedVariants && lowerCandTitle.contains(v)) {
                    score += 200
                }
            }

            // Title & artist similarity bonus
            if (ItunesCoverClient.sameSong(
                    wantedArtist = wantedArtist,
                    wantedTitle = wantedTitle,
                    candidateArtists = listOf(parsed.artist),
                    candidateTitle = parsed.title
                )
            ) {
                score -= 45
            }

            // Prefer official square album art (`googleusercontent.com` = ATV catalog audio!)
            if (parsed.squareCoverUrl.contains("googleusercontent.com")) {
                score -= 25
            }

            // Duration closeness
            if (expectedDurationSec > 0 && parsed.durationSec > 0) {
                val diff = abs(parsed.durationSec - expectedDurationSec)
                if (diff > 60) score += 140 else score += diff
            }

            candidates.add(ScoredHit(score, parsed))
        }

        return candidates.minByOrNull { it.score }?.takeIf { it.score < 160 }?.match
    }

    /**
     * Resolves a YouTube / YouTube Music playlist in ~300ms via InnerTube `browse`,
     * and enriches tracks so each song carries its own individual release cover & album!
     */
    suspend fun resolvePlaylistFast(listId: String, sourceUrl: String): ResolvedCollection? =
        withContext(Dispatchers.IO) {
            val trimmedId = listId.trim()
            if (trimmedId.isBlank()) return@withContext null
            val isMpreb = trimmedId.startsWith("MPREb_")
            val cleanListId = if (isMpreb) trimmedId else trimmedId.removePrefix("VL")
            val browseId = if (isMpreb) cleanListId else "VL$cleanListId"

            val bodyJson = """
                {
                  "context": {
                    "client": {
                      "clientName": "WEB_REMIX",
                      "clientVersion": "1.20241118.01.00",
                      "hl": "fr",
                      "gl": "FR"
                    }
                  },
                  "browseId": "${escapeJson(browseId)}"
                }
            """.trimIndent()

            val req = Request.Builder()
                .url(YTM_BROWSE_URL)
                .header("User-Agent", YTM_UA)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .post(bodyJson.toRequestBody(JSON_MEDIA))
                .build()

            val raw = runCatching {
                HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    resp.body?.string().orEmpty()
                }
            }.getOrNull() ?: return@withContext null

            val root = runCatching { HttpClients.json.parseToJsonElement(raw).jsonObject }.getOrNull()
                ?: return@withContext null

            val renderers = mutableListOf<JsonObject>()
            collectRenderers(root, "musicResponsiveListItemRenderer", renderers)
            if (renderers.isEmpty()) return@withContext null

            // Extract header title, subtitle ("Single", "Album", "EP") & cover
            val headers = mutableListOf<JsonObject>()
            collectRenderers(root, "musicResponsiveHeaderRenderer", headers)
            collectRenderers(root, "musicDetailHeaderRenderer", headers)
            val headerObj = headers.firstOrNull()
            val headerSubtitle = headerObj?.let { extractFirstRunText(it["subtitle"]) }.orEmpty()
            val explicitType = when {
                headerSubtitle.equals("Single", ignoreCase = true) -> "single"
                headerSubtitle.equals("Album", ignoreCase = true) ||
                    headerSubtitle.equals("EP", ignoreCase = true) -> "album"
                else -> ""
            }
            val headerTitle = headerObj?.let { extractFirstRunText(it["title"]) }.orEmpty()
            val playlistCover = headerObj?.let { extractLargestThumb(it) }.orEmpty()

            val rawTracks = renderers.mapIndexedNotNull { idx, item ->
                val parsed = parseRendererItem(item) ?: return@mapIndexedNotNull null
                // Keep square catalog cover (`googleusercontent.com`), NEVER use playlist cover!
                // If thumb is a 16:9 `ytimg.com` video frame, leave empty for Deezer/iTunes enrichment below.
                val ownSquareCover = parsed.squareCoverUrl
                    .takeIf { it.contains("googleusercontent.com") }
                    .orEmpty()

                ResolvedTrack(
                    id = "yt:${parsed.videoId.ifBlank { idx.toString() }}",
                    source = "youtube",
                    title = parsed.title,
                    artist = parsed.artist,
                    album = parsed.album,
                    albumArtist = parsed.artist,
                    durationSec = parsed.durationSec,
                    coverUrl = ownSquareCover,
                    directMediaUrl = "https://music.youtube.com/watch?v=${parsed.videoId}",
                    sourceUrl = "https://music.youtube.com/watch?v=${parsed.videoId}"
                )
            }

            if (rawTracks.isEmpty()) return@withContext null

            // Enrich tracks missing a square album cover or parent album in parallel via AlbumAffiliationResolver
            val sem = Semaphore(6)
            val enrichedTracks = coroutineScope {
                rawTracks.map { t ->
                    async(Dispatchers.IO) {
                        val hasGenuineAlbum = t.album.isNotBlank() &&
                            !ReleaseClassifier.isSingleTitleMarker(t.album) &&
                            ReleaseClassifier.baseSongKey(t.album) != ReleaseClassifier.baseSongKey(t.title)
                        if (t.coverUrl.isNotBlank() && hasGenuineAlbum) {
                            t
                        } else {
                            sem.withPermit {
                                val aff = AlbumAffiliationResolver.resolve(t.artist, t.title)
                                if (aff != null) {
                                    t.copy(
                                        coverUrl = t.coverUrl.ifBlank { aff.coverUrl },
                                        album = if (aff.isGenuineAlbum) aff.albumName else if (hasGenuineAlbum) t.album else "",
                                        albumArtist = aff.albumArtist.ifBlank { t.albumArtist },
                                        trackNumber = if (t.trackNumber > 0) t.trackNumber else aff.trackNumber,
                                        releaseYear = t.releaseYear.ifBlank { aff.releaseYear }
                                    )
                                } else {
                                    t.copy(
                                        album = if (hasGenuineAlbum) t.album else "",
                                        coverUrl = t.coverUrl.ifBlank {
                                            val vid = t.id.removePrefix("yt:")
                                            "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            val fallbackTitle = enrichedTracks.firstOrNull()?.album?.takeIf {
                it.isNotBlank() && (cleanListId.startsWith("OLAK5uy_") || isMpreb)
            } ?: if (cleanListId.startsWith("OLAK5uy_") || isMpreb) {
                enrichedTracks.firstOrNull()?.title.orEmpty()
            } else {
                "Playlist YouTube Music"
            }
            val finalTitle = headerTitle.ifBlank { fallbackTitle }.ifBlank { "Playlist YouTube Music" }

            val classifiedKind = ReleaseClassifier.classifyCollectionKind(
                rawKind = "playlist",
                collectionTitle = finalTitle,
                tracks = enrichedTracks,
                explicitRecordType = explicitType,
                listId = cleanListId
            )

            val finalTracks = when (classifiedKind) {
                "track" -> enrichedTracks.map { AlbumAffiliationResolver.enrichTrackWithParentAlbum(it.copy(album = "")) }
                "album" -> enrichedTracks.mapIndexed { idx, t ->
                    t.copy(
                        album = t.album.ifBlank { finalTitle },
                        trackNumber = if (t.trackNumber > 0) t.trackNumber else idx + 1
                    )
                }
                else -> enrichedTracks
            }
            val finalSubtitle = if (classifiedKind == "playlist") {
                "YouTube Music"
            } else {
                finalTracks.firstOrNull()?.artist?.ifBlank { "YouTube Music" } ?: "YouTube Music"
            }

            ResolvedCollection(
                kind = classifiedKind,
                title = finalTitle,
                subtitle = finalSubtitle,
                coverUrl = playlistCover.ifBlank { finalTracks.firstOrNull()?.coverUrl.orEmpty() },
                source = "YouTube",
                sourceUrl = sourceUrl,
                tracks = finalTracks
            )
        }

    /**
     * 1:1 port of Downtify's `GET /api/similar/tracks` (`providers.py`):
     * Fetches the YouTube Music `RDAMVM<videoId>` radio mix via `/youtubei/v1/next`
     * with real square 1000x1000 covers, and falls back to `DeezerApi.findSimilarTracks`
     * if InnerTube returns empty.
     */
    suspend fun fetchRadioMix(
        artist: String,
        title: String,
        limit: Int = 25,
        excludeKeys: Set<String> = emptySet()
    ): List<ResolvedTrack> = withContext(Dispatchers.IO) {
        val radioTracks = runCatching {
            val seed = findBestAudioMatch(artist = artist, title = title) ?: return@runCatching emptyList()
            val bodyJson = """
                {
                  "context": {
                    "client": {
                      "clientName": "WEB_REMIX",
                      "clientVersion": "1.20260101.01.00",
                      "hl": "fr",
                      "gl": "FR"
                    }
                  },
                  "videoId": "${escapeJson(seed.videoId)}",
                  "playlistId": "RDAMVM${escapeJson(seed.videoId)}",
                  "isAudioOnly": true
                }
            """.trimIndent()

            val req = Request.Builder()
                .url("$YTM_BASE/next?prettyPrint=false")
                .header("User-Agent", HttpClients.BROWSER_UA)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .post(bodyJson.toRequestBody(JSON_MEDIA))
                .build()

            val raw = HttpClients.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            val root = HttpClients.json.parseToJsonElement(raw).jsonObject
            val panels = mutableListOf<JsonObject>()
            collectRenderers(root, "playlistPanelVideoRenderer", panels)

            val seedKey = "${artist.trim().lowercase()}|${title.trim().lowercase()}"
            panels.mapNotNull { panel ->
                val vid = panel["videoId"]?.jsonPrimitive?.content.orEmpty()
                if (vid.isBlank() || vid == seed.videoId) return@mapNotNull null
                val pTitle = extractFirstRunText(panel["title"])
                if (pTitle.isBlank()) return@mapNotNull null

                val bylineRuns = extractRuns((panel["longBylineText"] as? JsonObject) ?: JsonObject(emptyMap()))
                val pArtists = mutableListOf<String>()
                var pAlbum = ""
                for ((txt, pt) in bylineRuns) {
                    val clean = txt.trim()
                    if (clean.isBlank() || clean == "•" || clean == "&" || clean == ",") continue
                    when (pt) {
                        "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL" ->
                            pArtists.add(clean.removeSuffix(" - Topic"))
                        "MUSIC_PAGE_TYPE_ALBUM" ->
                            pAlbum = clean
                    }
                }
                val finalArtist = pArtists.distinct().joinToString(", ").ifBlank {
                    bylineRuns.firstOrNull { (txt, _) -> txt.trim() != "•" }
                        ?.first?.removeSuffix(" - Topic")?.trim().orEmpty()
                }.ifBlank { "Artiste" }

                val durText = extractFirstRunText(panel["lengthText"])
                val durSec = parseDurationText(durText)
                val rawThumb = extractLargestThumb(panel)
                val cover = upgradeGoogleThumbToSquareHiRes(rawThumb, 1000)

                val candidate = ResolvedTrack(
                    id = "yt:$vid",
                    source = "youtube",
                    title = pTitle,
                    artist = finalArtist,
                    album = pAlbum,
                    albumArtist = finalArtist,
                    durationSec = durSec,
                    coverUrl = cover,
                    directMediaUrl = "https://music.youtube.com/watch?v=$vid",
                    sourceUrl = "https://music.youtube.com/watch?v=$vid"
                )
                if (candidate.contentKey == seedKey || candidate.contentKey in excludeKeys) null else candidate
            }.distinctBy { it.contentKey }.take(limit)
        }.getOrDefault(emptyList())

        if (radioTracks.isNotEmpty()) {
            radioTracks
        } else {
            DeezerApi.findSimilarTracks(artist = artist, title = title, limit = limit)
                .filterNot { it.contentKey in excludeKeys }
        }
    }

    /**
     * Resolves a YouTube Music artist channel URL (`/channel/UC...`) into a `ResolvedCollection(kind = "artist")`.
     */
    suspend fun resolveArtistChannelFast(channelId: String, sourceUrl: String): ResolvedCollection? =
        withContext(Dispatchers.IO) {
            val cleanId = channelId.trim()
            if (!cleanId.startsWith("UC")) return@withContext null
            val bodyJson = """
                {
                  "context": {
                    "client": {
                      "clientName": "WEB_REMIX",
                      "clientVersion": "1.20260101.01.00",
                      "hl": "fr",
                      "gl": "FR"
                    }
                  },
                  "browseId": "${escapeJson(cleanId)}"
                }
            """.trimIndent()
            val req = Request.Builder()
                .url("$YTM_BASE/browse?prettyPrint=false")
                .header("User-Agent", HttpClients.BROWSER_UA)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .post(bodyJson.toRequestBody(JSON_MEDIA))
                .build()
            val raw = runCatching {
                HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    resp.body?.string().orEmpty()
                }
            }.getOrNull() ?: return@withContext null

            val root = runCatching { HttpClients.json.parseToJsonElement(raw).jsonObject }
                .getOrNull() ?: return@withContext null

            val headerObj = (root["header"] as? JsonObject)?.let { hdr ->
                (hdr["musicImmersiveHeaderRenderer"] as? JsonObject)
                    ?: (hdr["musicVisualHeaderRenderer"] as? JsonObject)
            }
            val artistName = headerObj?.let { extractFirstRunText(it["title"]) }.orEmpty()
                .removeSuffix(" - Topic")
                .ifBlank { "Artiste YouTube Music" }
            val avatar = headerObj?.let { extractLargestThumb(it) }.orEmpty()

            val renderers = mutableListOf<JsonObject>()
            collectRenderers(root, "musicResponsiveListItemRenderer", renderers)
            val tracks = renderers.mapIndexedNotNull { idx, item ->
                val parsed = parseRendererItem(item) ?: return@mapIndexedNotNull null
                ResolvedTrack(
                    id = "yt:${parsed.videoId.ifBlank { idx.toString() }}",
                    source = "youtube",
                    title = parsed.title,
                    artist = parsed.artist.ifBlank { artistName },
                    album = parsed.album,
                    albumArtist = artistName,
                    durationSec = parsed.durationSec,
                    coverUrl = parsed.squareCoverUrl,
                    directMediaUrl = "https://music.youtube.com/watch?v=${parsed.videoId}",
                    sourceUrl = "https://music.youtube.com/watch?v=${parsed.videoId}"
                )
            }.distinctBy { it.contentKey }.take(25)

            // Enrich with Deezer albums for this artist so the Albums shelf is also populated!
            val deezerArtist = runCatching {
                val found = DeezerApi.searchArtists(artistName, 1).firstOrNull()
                if (found != null) DeezerApi.resolveUrl(found.sourceUrl) else null
            }.getOrNull()

            ResolvedCollection(
                kind = "artist",
                title = artistName,
                subtitle = "Titres populaires",
                coverUrl = avatar.ifBlank { deezerArtist?.coverUrl.orEmpty() },
                source = "YouTube",
                sourceUrl = sourceUrl,
                tracks = tracks.ifEmpty { deezerArtist?.tracks.orEmpty() },
                albums = deezerArtist?.albums.orEmpty()
            )
        }

    private fun parseRendererItem(item: JsonObject): YtmAudioMatch? {
        val videoId = findFirstStringByKey(item, "videoId").orEmpty()
        if (videoId.isBlank()) return null

        val flexCols = item["flexColumns"] as? JsonArray ?: return null
        val col0Runs = (flexCols.getOrNull(0) as? JsonObject)?.let(::extractRuns).orEmpty()
        val rawTitle = col0Runs.firstOrNull()?.first.orEmpty().trim()
        if (rawTitle.isBlank()) return null

        val metaRuns = flexCols.drop(1)
            .mapNotNull { it as? JsonObject }
            .flatMap(::extractRuns)

        val artists = mutableListOf<String>()
        var album = ""
        var durationSec = 0

        for ((text, pageType) in metaRuns) {
            val clean = text.trim()
            if (clean.isBlank() || clean == "•" || clean == "&" || clean == "et" || clean == ",") continue
            when {
                pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL" ->
                    artists.add(clean.removeSuffix(" - Topic"))
                pageType == "MUSIC_PAGE_TYPE_ALBUM" ->
                    album = clean
                DURATION_REGEX.matches(clean) ->
                    durationSec = parseDurationText(clean)
            }
        }

        // Fixed columns sometimes hold duration on playlist rows
        if (durationSec == 0) {
            val fixedCols = item["fixedColumns"] as? JsonArray
            fixedCols?.mapNotNull { it as? JsonObject }?.flatMap(::extractRuns)?.forEach { (txt, _) ->
                if (DURATION_REGEX.matches(txt.trim())) {
                    durationSec = parseDurationText(txt.trim())
                }
            }
        }

        // Fallback artist extraction from upload title `"Artist - Song"` or first meta token
        var finalTitle = rawTitle
        var finalArtist = artists.distinct().joinToString(", ")
        if (finalArtist.isBlank()) {
            val firstMeta = metaRuns.firstOrNull { (txt, _) ->
                val c = txt.trim()
                c.length > 1 && c != "•" && c != "Titre" && c != "Vidéo" &&
                    !c.endsWith("lectures") && !c.endsWith("vues") && !DURATION_REGEX.matches(c)
            }?.first?.removeSuffix(" - Topic").orEmpty()
            finalArtist = firstMeta
        }
        if (rawTitle.contains(" - ") && (finalArtist.isBlank() || rawTitle.startsWith(finalArtist, ignoreCase = true))) {
            val left = rawTitle.substringBefore(" - ").trim()
            val right = rawTitle.substringAfter(" - ").trim()
            if (left.isNotBlank() && right.isNotBlank()) {
                if (finalArtist.isBlank()) finalArtist = left
                finalTitle = right
            }
        }

        val thumb = upgradeGoogleThumbToSquareHiRes(extractLargestThumb(item), 1000)

        return YtmAudioMatch(
            videoId = videoId,
            title = finalTitle,
            artist = finalArtist.ifBlank { "Artiste" },
            album = album,
            durationSec = durationSec,
            squareCoverUrl = thumb
        )
    }

    private val DURATION_REGEX = Regex("""^\d{1,2}:\d{2}(?::\d{2})?$""")

    private fun parseDurationText(text: String): Int {
        val parts = text.split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private fun extractRuns(container: JsonObject): List<Pair<String, String?>> {
        val out = mutableListOf<Pair<String, String?>>()
        val runsArrays = mutableListOf<JsonArray>()
        collectArraysByKey(container, "runs", runsArrays)
        for (arr in runsArrays) {
            for (el in arr) {
                val r = el as? JsonObject ?: continue
                val txt = r["text"]?.jsonPrimitive?.content.orEmpty()
                val pageType = findFirstStringByKey(r, "pageType")
                if (txt.isNotBlank()) out.add(txt to pageType)
            }
        }
        return out
    }

    private fun extractFirstRunText(element: JsonElement?): String {
        val obj = element as? JsonObject ?: return ""
        return extractRuns(obj).joinToString("") { it.first }.trim()
    }

    private fun extractLargestThumb(container: JsonObject): String {
        val thumbArrays = mutableListOf<JsonArray>()
        collectArraysByKey(container, "thumbnails", thumbArrays)
        var bestUrl = ""
        var bestWidth = -1
        for (arr in thumbArrays) {
            for (el in arr) {
                val t = el as? JsonObject ?: continue
                val url = t["url"]?.jsonPrimitive?.content.orEmpty()
                val w = t["width"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                if (url.isNotBlank() && w >= bestWidth) {
                    bestWidth = w
                    bestUrl = url
                }
            }
        }
        return bestUrl
    }

    private fun collectRenderers(el: JsonElement, key: String, out: MutableList<JsonObject>) {
        when (el) {
            is JsonObject -> {
                val match = el[key] as? JsonObject
                if (match != null) out.add(match)
                for ((k, v) in el) {
                    if (k != key) collectRenderers(v, key, out)
                }
            }
            is JsonArray -> el.forEach { collectRenderers(it, key, out) }
            else -> {}
        }
    }

    private fun collectArraysByKey(el: JsonElement, key: String, out: MutableList<JsonArray>) {
        when (el) {
            is JsonObject -> {
                (el[key] as? JsonArray)?.let { out.add(it) }
                for ((k, v) in el) {
                    if (k != key) collectArraysByKey(v, key, out)
                }
            }
            is JsonArray -> el.forEach { collectArraysByKey(it, key, out) }
            else -> {}
        }
    }

    private fun findFirstStringByKey(el: JsonElement, key: String): String? {
        when (el) {
            is JsonObject -> {
                el[key]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() && it != "null" }?.let { return it }
                for (v in el.values) {
                    findFirstStringByKey(v, key)?.let { return it }
                }
            }
            is JsonArray -> {
                for (v in el) {
                    findFirstStringByKey(v, key)?.let { return it }
                }
            }
            else -> {}
        }
        return null
    }

    private fun escapeJson(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
}
