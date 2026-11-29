package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.model.LyricTrackMatch
import com.elfred434.loadtify.model.ReleaseClassifier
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

/**
 * Finds songs from a remembered snippet of lyrics ("Recherche par paroles"):
 * 1. Instant scan of offline downloaded tracks' embedded `.lrc` / plain lyrics.
 * 2. Parallel full-lyric discovery via YouTube InnerTube lyric-caption index + YouTube Music Songs,
 *    resolved to canonical studio releases (1000x1000 cover + parent album) and verified against
 *    multi-provider `.lrc` / plain lyrics with highlighted excerpt + timestamp!
 */
object LyricsSearchEngine {

    private const val YT_WEB_SEARCH_URL = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val YTM_SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val VIDEO_SUFFIX_NOISE_REGEX = Regex(
        """\s*(?:[\(\[][^\)\]]*(?:lyric|lyrics|paroles|letra|official|audio|video|visualizer|hd|hq|4k|sub\s+\w+|traduction|vostfr)[^\)\]]*[\)\]]|(?://|\||-)\s*(?:lyrics?|paroles?|letra.*|sub\s+\w+.*))$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_LYRIC_WORDS_REGEX = Regex(
        """\s+(?:lyrics?|paroles?|letra|official\s+lyric\s+video|lyric\s+video)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val GENERIC_LYRIC_CHANNELS = setOf(
        "7clouds", "7clouds indie", "7clouds rock", "vibelyrics", "sensations", "god lyrics",
        "tv rap", "paroles", "lyrics", "shadow music", "cakes eclairs", "syrebralvibes",
        "dopelyrics", "unique vibes", "royal music", "latinautor", "koichi"
    )

    data class RawSongSeed(
        val queryHint: String,
        val artistHint: String = "",
        val titleHint: String = "",
        val fallbackTrack: ResolvedTrack? = null,
        val geniusUrl: String = "",
        val geniusHighlight: String = ""
    )

    suspend fun searchTracksByLyrics(
        rawPhrase: String,
        localLibraryTracks: List<TrackEntity> = emptyList()
    ): List<LyricTrackMatch> = withContext(Dispatchers.IO) {
        val phrase = rawPhrase.trim()
        if (phrase.length < 2) return@withContext emptyList()

        // 1. Instant matches inside the user's downloaded library
        val localMatches = findLocalLibraryLyricMatches(phrase, localLibraryTracks)

        // 2. Online discovery across Genius.com + YouTube Lyric Index + YouTube Music Songs
        val seeds = coroutineScope {
            val geniusDef = async(Dispatchers.IO) { queryGeniusLyricSeeds(phrase) }
            val ytWebExactDef = async(Dispatchers.IO) { queryYoutubeWebLyricSeeds("\"$phrase\" lyrics") }
            val ytWebLooseDef = async(Dispatchers.IO) { queryYoutubeWebLyricSeeds("$phrase paroles lyrics") }
            val ytmSongsDef = async(Dispatchers.IO) { queryYoutubeMusicSongSeeds(phrase) }

            val combined = geniusDef.await() + ytWebExactDef.await() + ytWebLooseDef.await() + ytmSongsDef.await()
            combined
                .distinctBy { ReleaseClassifier.normalizeKey(it.queryHint) }
                .take(10)
        }

        val sem = Semaphore(5)
        val onlineMatches = coroutineScope {
            seeds.map { seed ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        resolveAndVerifySeed(seed, phrase)
                    }
                }
            }.awaitAll().filterNotNull()
        }

        val seenKeys = mutableSetOf<String>()
        val merged = mutableListOf<LyricTrackMatch>()

        for (m in (localMatches + onlineMatches)) {
            val key = "${ReleaseClassifier.normalizeKey(m.track.artist)}|${ReleaseClassifier.baseSongKey(m.track.title)}"
            if (seenKeys.add(key)) {
                merged.add(m)
            }
        }

        merged.sortedWith(
            compareByDescending<LyricTrackMatch> { it.isLocalLibraryMatch }
                .thenByDescending { it.exactLyricVerified }
                .thenByDescending { it.syncedLyrics.isNotBlank() }
        )
    }

    internal fun findLocalLibraryLyricMatches(
        phrase: String,
        tracks: List<TrackEntity>
    ): List<LyricTrackMatch> {
        val out = mutableListOf<LyricTrackMatch>()
        for (t in tracks) {
            if (t.syncedLyrics.isBlank() && t.plainLyrics.isBlank()) continue
            val excerptPair = LrcParser.extractMatchingExcerpt(t.syncedLyrics, t.plainLyrics, phrase)
                ?: continue
            out.add(
                LyricTrackMatch(
                    track = ResolvedTrack(
                        id = "local:${t.id}",
                        source = "local",
                        title = t.title,
                        artist = t.artist,
                        album = t.album,
                        albumArtist = t.albumArtist,
                        durationSec = t.durationSec,
                        trackNumber = t.trackNumber,
                        releaseYear = t.releaseYear,
                        coverUrl = t.coverUrl,
                        explicit = t.explicit,
                        sourceUrl = t.sourceUrl
                    ),
                    matchedSnippet = excerptPair.first,
                    matchedTimestampMs = excerptPair.second,
                    syncedLyrics = t.syncedLyrics,
                    plainLyrics = t.plainLyrics,
                    isLocalLibraryMatch = true,
                    exactLyricVerified = true,
                    geniusUrl = GeniusClient.buildDirectGeniusUrl(t.artist, t.title)
                )
            )
        }
        return out
    }

    internal fun cleanVideoTitleToSongSeed(rawVideoTitle: String, rawChannel: String): RawSongSeed? {
        var cleaned = rawVideoTitle.trim()
        // Strip multiple nested `(Lyrics)`, `[Official Lyric Video]`, `// sub español`, etc.
        repeat(3) {
            cleaned = VIDEO_SUFFIX_NOISE_REGEX.replace(cleaned, "").trim()
            cleaned = TRAILING_LYRIC_WORDS_REGEX.replace(cleaned, "").trim()
        }
        if (cleaned.isBlank()) return null

        val cleanChannel = rawChannel.removeSuffix(" - Topic").removeSuffix("VEVO").trim()
        val normChannel = ReleaseClassifier.normalizeKey(cleanChannel)
        val isRepostChannel = normChannel.isBlank() || GENERIC_LYRIC_CHANNELS.any { normChannel.contains(it) }

        return if (cleaned.contains(" - ")) {
            val left = cleaned.substringBefore(" - ").trim()
            val right = TRAILING_LYRIC_WORDS_REGEX.replace(
                VIDEO_SUFFIX_NOISE_REGEX.replace(cleaned.substringAfter(" - ").trim(), ""),
                ""
            ).trim()
            if (left.isBlank() || right.isBlank()) return null
            RawSongSeed(
                queryHint = "$left $right",
                artistHint = left,
                titleHint = right
            )
        } else if (!isRepostChannel) {
            RawSongSeed(
                queryHint = "$cleanChannel $cleaned",
                artistHint = cleanChannel,
                titleHint = cleaned
            )
        } else {
            RawSongSeed(queryHint = cleaned, titleHint = cleaned)
        }
    }

    private suspend fun resolveAndVerifySeed(seed: RawSongSeed, phrase: String): LyricTrackMatch? {
        // Resolve clean canonical catalog track on Deezer (handles both `Artist - Title` and `Title - Artist`!)
        val dzHits = runCatching { DeezerApi.searchTracks(seed.queryHint, limit = 4) }.getOrDefault(emptyList())
        val baseTrack = dzHits.firstOrNull() ?: seed.fallbackTrack ?: return null

        val enrichedTrack = runCatching {
            AlbumAffiliationResolver.enrichTrackWithParentAlbum(baseTrack)
        }.getOrDefault(baseTrack)

        val lyrics = runCatching {
            val baseLyrics = LrcLibClient.fetchLyrics(
                title = enrichedTrack.title,
                artist = enrichedTrack.artist,
                album = enrichedTrack.album,
                durationSec = enrichedTrack.durationSec
            )
            if (baseLyrics.hasAny) {
                baseLyrics
            } else if (seed.geniusUrl.isNotBlank()) {
                val gPlain = GeniusClient.fetchLyricsFromSongUrl(seed.geniusUrl)
                if (gPlain.isNotBlank()) LyricsPayload(plain = gPlain, provider = "Genius")
                else baseLyrics
            } else {
                baseLyrics
            }
        }.getOrDefault(LyricsPayload())

        val excerptPair = if (lyrics.hasAny) {
            LrcParser.extractMatchingExcerpt(lyrics.synced, lyrics.plain, phrase)
        } else null

        val fallbackPreview = when {
            seed.geniusHighlight.isNotBlank() -> seed.geniusHighlight
            excerptPair == null && lyrics.hasAny -> {
                val firstLines = if (lyrics.synced.isNotBlank()) {
                    LrcParser.parse(lyrics.synced).map { it.text }.filter { it.isNotBlank() }.take(2)
                } else {
                    lyrics.plain.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("[") }.take(2).toList()
                }
                firstLines.joinToString(" / ")
            }
            else -> ""
        }

        val resolvedGeniusUrl = seed.geniusUrl.ifBlank {
            GeniusClient.buildDirectGeniusUrl(enrichedTrack.artist, enrichedTrack.title)
        }

        return LyricTrackMatch(
            track = enrichedTrack,
            matchedSnippet = excerptPair?.first ?: fallbackPreview,
            matchedTimestampMs = excerptPair?.second,
            syncedLyrics = lyrics.synced,
            plainLyrics = lyrics.plain,
            isLocalLibraryMatch = false,
            exactLyricVerified = excerptPair != null || seed.geniusHighlight.isNotBlank(),
            geniusUrl = resolvedGeniusUrl
        )
    }

    private suspend fun queryGeniusLyricSeeds(phrase: String): List<RawSongSeed> = runCatching {
        val hits = GeniusClient.searchSongsAndLyrics(phrase, lyricPhraseMode = true, limit = 6)
        hits.filter { !it.instrumental }.take(5).map { hit ->
            RawSongSeed(
                queryHint = "${hit.artist} ${hit.title}".trim(),
                artistHint = hit.artist,
                titleHint = hit.title,
                fallbackTrack = ResolvedTrack(
                    id = "genius:${hit.id}",
                    source = "genius",
                    title = hit.title,
                    artist = hit.artist.ifBlank { "Artiste" },
                    album = hit.album,
                    coverUrl = hit.coverUrl,
                    sourceUrl = hit.url
                ),
                geniusUrl = hit.url,
                geniusHighlight = hit.highlightedSnippet
            )
        }
    }.getOrDefault(emptyList())

    private fun queryYoutubeWebLyricSeeds(query: String): List<RawSongSeed> = runCatching {
        val escaped = query.replace("\\", "\\\\").replace("\"", "\\\"")
        val body = """
            {
              "context": {
                "client": {
                  "clientName": "WEB",
                  "clientVersion": "2.20241120.01.00",
                  "hl": "fr",
                  "gl": "FR"
                }
              },
              "query": "$escaped"
            }
        """.trimIndent()
        val req = Request.Builder()
            .url(YT_WEB_SEARCH_URL)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        val raw = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val root = HttpClients.json.parseToJsonElement(raw).jsonObject
        val videos = mutableListOf<JsonObject>()
        collectObjectsByKey(root, "videoRenderer", videos)

        videos.take(6).mapNotNull { vr ->
            val title = firstRunText(vr["title"])
            val channel = firstRunText(vr["ownerText"]).ifBlank { firstRunText(vr["longBylineText"]) }
            cleanVideoTitleToSongSeed(title, channel)
        }
    }.getOrDefault(emptyList())

    private fun queryYoutubeMusicSongSeeds(phrase: String): List<RawSongSeed> = runCatching {
        val escaped = phrase.replace("\\", "\\\\").replace("\"", "\\\"")
        val body = """
            {
              "context": {
                "client": {
                  "clientName": "WEB_REMIX",
                  "clientVersion": "1.20241118.01.00",
                  "hl": "fr",
                  "gl": "FR"
                }
              },
              "query": "$escaped",
              "params": "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
            }
        """.trimIndent()
        val req = Request.Builder()
            .url(YTM_SEARCH_URL)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .header("Origin", "https://music.youtube.com")
            .post(body.toRequestBody(JSON_MEDIA))
            .build()
        val raw = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val root = HttpClients.json.parseToJsonElement(raw).jsonObject
        val rows = mutableListOf<JsonObject>()
        collectObjectsByKey(root, "musicResponsiveListItemRenderer", rows)

        rows.take(5).mapNotNull { item ->
            val cols = item["flexColumns"] as? JsonArray ?: return@mapNotNull null
            if (cols.size < 2) return@mapNotNull null
            val col0 = (cols[0] as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject
            val col1 = (cols[1] as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject
            val title = firstRunText(col0?.get("text"))
            val artist = firstRunText(col1?.get("text"))
            if (title.isBlank()) return@mapNotNull null
            val vid = (((item["playlistItemData"] as? JsonObject)?.get("videoId"))?.jsonPrimitive?.content).orEmpty()
            val fallback = if (vid.isNotBlank()) {
                ResolvedTrack(
                    id = "yt:$vid",
                    source = "youtube",
                    title = title,
                    artist = artist.ifBlank { "Artiste" },
                    directMediaUrl = "https://music.youtube.com/watch?v=$vid",
                    sourceUrl = "https://music.youtube.com/watch?v=$vid"
                )
            } else null
            RawSongSeed(
                queryHint = "$artist $title".trim(),
                artistHint = artist,
                titleHint = title,
                fallbackTrack = fallback
            )
        }
    }.getOrDefault(emptyList())

    private fun collectObjectsByKey(node: JsonElement?, targetKey: String, out: MutableList<JsonObject>) {
        when (node) {
            is JsonObject -> {
                val hit = node[targetKey] as? JsonObject
                if (hit != null) {
                    out.add(hit)
                } else {
                    for (v in node.values) collectObjectsByKey(v, targetKey, out)
                }
            }
            is JsonArray -> for (el in node) collectObjectsByKey(el, targetKey, out)
            else -> Unit
        }
    }

    private fun firstRunText(node: JsonElement?): String {
        val obj = node as? JsonObject ?: return ""
        val runs = obj["runs"] as? JsonArray ?: return ""
        val first = runs.firstOrNull() as? JsonObject ?: return ""
        return runCatching { first["text"]?.jsonPrimitive?.content.orEmpty() }.getOrDefault("")
    }
}
