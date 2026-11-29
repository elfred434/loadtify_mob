package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.model.LyricsCandidate
import com.elfred434.loadtify.model.ReleaseClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder
import java.util.Base64
import kotlin.math.abs

data class LyricsPayload(
    val synced: String = "",
    val plain: String = "",
    val provider: String = ""
) {
    val hasAny: Boolean get() = synced.isNotBlank() || plain.isNotBlank()
}

/**
 * Multi-provider keyless lyrics engine ported 1:1 from Downtify's `downtify/lyrics.py`:
 * 1. **LRCLIB** (`https://lrclib.net/api`) — community time-synced `.lrc` & plain lyrics
 * 2. **Kugou Music** (`https://lyrics.kugou.com`) — massive international synced `.lrc` catalog
 * 3. **NetEase Cloud Music** (`https://music.163.com/api`) — synced `.lrc` fallback with credit cleaning
 *
 * Also exposes `searchCandidates(query, ...)` for the interactive Lyrics Search & Picker UI!
 */
object LrcLibClient {

    private const val LRCLIB_BASE = "https://lrclib.net/api"
    private const val KUGOU_BASE = "https://lyrics.kugou.com"
    private const val NETEASE_BASE = "https://music.163.com/api"
    private const val USER_AGENT = "Loadtify/2.6 (https://github.com/elfred434/loadtify_mob)"

    private val TITLE_NOISE_REGEX = Regex(
        """\s*[\(\[](?:official|audio|video|lyric|lyrics|paroles|visualizer|hd|hq|remaster|remastered|deluxe|explicit|clean|version|edit|radio edit|feat\.?|ft\.?)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_SUFFIX_REGEX = Regex(
        """\s+(?:feat\.?|ft\.?|featuring)\s+.*$""",
        RegexOption.IGNORE_CASE
    )
    private val CREDIT_LINE_REGEX = Regex(
        """^\s*(?:作词|作曲|编曲|制作人|录音|混音|母带|监制|出品|发行|词|曲|lyricist|composer|arranger|producer|mixing|mastering|written by|lyrics by|music by|composed by|produced by)\s*[:：].*$""",
        RegexOption.IGNORE_CASE
    )
    private val LRC_HEADER_TAG_REGEX = Regex("""^\s*\[[a-zA-Z#]+:[^\]]*]\s*$""")
    private val LRC_TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun cleanSearchTitle(raw: String): String =
        FEAT_SUFFIX_REGEX.replace(TITLE_NOISE_REGEX.replace(raw, ""), "").trim()

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String = "",
        durationSec: Int = 0,
        syncedOnly: Boolean = false
    ): LyricsPayload = withContext(Dispatchers.IO) {
        val cleanTitle = cleanSearchTitle(title).ifBlank { title.trim() }
        val primaryArtist = artist.split(",", "&", "/").firstOrNull()?.trim().orEmpty()
        if (cleanTitle.isBlank()) return@withContext LyricsPayload()

        var plainFallback: LyricsPayload? = null

        // 1. LRCLIB (fast primary source)
        val lrclib = fetchFromLrcLib(cleanTitle, primaryArtist, album, durationSec)
        if (lrclib.synced.isNotBlank()) return@withContext lrclib
        if (!syncedOnly && lrclib.plain.isNotBlank()) plainFallback = lrclib

        // 2. Kugou Music (keyless base64 LRC catalog)
        val kugou = fetchFromKugou(cleanTitle, primaryArtist, durationSec)
        if (kugou.synced.isNotBlank()) return@withContext kugou
        if (plainFallback == null && !syncedOnly && kugou.plain.isNotBlank()) plainFallback = kugou

        // 3. NetEase Cloud Music (keyless LRC catalog)
        val netease = fetchFromNetEase(cleanTitle, primaryArtist, durationSec)
        if (netease.synced.isNotBlank()) return@withContext netease
        if (plainFallback == null && !syncedOnly && netease.plain.isNotBlank()) plainFallback = netease

        if (plainFallback != null) return@withContext plainFallback

        // 4. Genius.com (curated plain lyrics with [Verse] / [Chorus] structure)
        if (!syncedOnly) {
            val genius = runCatching { GeniusClient.fetchLyricsForTrack(cleanTitle, primaryArtist) }
                .getOrDefault(LyricsPayload())
            if (genius.hasAny) return@withContext genius
        }

        LyricsPayload()
    }

    /**
     * Interactive 4-provider search (`LRCLIB` + `Genius` + `Kugou` + `NetEase`) returning ranked
     * `LyricsCandidate`s (`Synchronisées (.LRC)` first, then `Genius`, then closest duration).
     */
    suspend fun searchCandidates(
        rawQuery: String,
        artistHint: String = "",
        titleHint: String = "",
        durationSec: Int = 0
    ): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim().ifBlank { "$artistHint $titleHint".trim() }
        if (query.isBlank()) return@withContext emptyList()

        if (GeniusClient.isGeniusUrl(query)) {
            return@withContext GeniusClient.searchCandidates(query, artistHint, titleHint)
        }

        coroutineScope {
            val lrcDef = async(Dispatchers.IO) { searchLrcLibCandidates(query, artistHint, titleHint) }
            val geniusDef = async(Dispatchers.IO) { GeniusClient.searchCandidates(query, artistHint, titleHint) }
            val kgDef = async(Dispatchers.IO) { searchKugouCandidates(query, durationSec) }
            val neDef = async(Dispatchers.IO) { searchNetEaseCandidates(query) }

            val all = lrcDef.await() + geniusDef.await() + kgDef.await() + neDef.await()
            all
                .filter { it.syncedLyrics.isNotBlank() || it.plainLyrics.isNotBlank() }
                .distinctBy {
                    "${it.provider}|${ReleaseClassifier.normalizeKey(it.artistName)}|${ReleaseClassifier.normalizeKey(it.trackName)}|${it.isSynced}|${it.durationSec / 3}"
                }
                .sortedWith(
                    compareBy<LyricsCandidate> {
                        when {
                            it.isSynced -> 0
                            it.provider == "Genius" -> 1
                            else -> 2
                        }
                    }.thenBy { cand ->
                        if (durationSec > 0 && cand.durationSec > 0) abs(cand.durationSec - durationSec)
                        else 0
                    }
                )
                .take(28)
        }
    }

    private fun fetchFromLrcLib(
        cleanTitle: String,
        primaryArtist: String,
        album: String,
        durationSec: Int
    ): LyricsPayload {
        // 1a. Exact lookup with duration
        if (durationSec > 0 && primaryArtist.isNotBlank()) {
            runCatching {
                val url = buildString {
                    append("$LRCLIB_BASE/get?track_name=${enc(cleanTitle)}")
                    append("&artist_name=${enc(primaryArtist)}")
                    if (album.isNotBlank()) append("&album_name=${enc(album)}")
                    append("&duration=$durationSec")
                }
                val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val obj = HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                        val parsed = extractLrcLibPayload(obj)
                        if (parsed.hasAny) return parsed
                    }
                }
            }
        }

        // 1b. Structured `track_name` + `artist_name` search
        val urls = buildList {
            if (primaryArtist.isNotBlank()) {
                add("$LRCLIB_BASE/search?track_name=${enc(cleanTitle)}&artist_name=${enc(primaryArtist)}")
            }
            add("$LRCLIB_BASE/search?q=${enc("$primaryArtist $cleanTitle".trim())}")
        }

        for (url in urls) {
            runCatching {
                val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val arr = HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonArray
                        ?: return@use
                    val candidates = arr.mapNotNull { it as? JsonObject }
                    val best = candidates
                        .filter { obj ->
                            val candTitle = obj.str("trackName").ifBlank { obj.str("name") }
                            val candArtist = obj.str("artistName")
                            extractLrcLibPayload(obj).hasAny &&
                                scoreMetadataMatch(candTitle, candArtist, cleanTitle, primaryArtist, obj.int("duration") ?: 0, durationSec) >= 0
                        }
                        .minByOrNull { cand ->
                            val syncedPenalty = if (cand.str("syncedLyrics").isNotBlank()) 0 else 500
                            val candDur = cand.int("duration") ?: durationSec
                            val diff = if (durationSec > 0 && candDur > 0) abs(candDur - durationSec) else 0
                            syncedPenalty + diff
                        }
                    if (best != null) {
                        return extractLrcLibPayload(best)
                    }
                }
            }
        }
        return LyricsPayload()
    }

    private fun searchLrcLibCandidates(
        query: String,
        artistHint: String,
        titleHint: String
    ): List<LyricsCandidate> = runCatching {
        val urls = buildList {
            add("$LRCLIB_BASE/search?q=${enc(query)}")
            val cleanT = cleanSearchTitle(titleHint)
            val cleanA = artistHint.split(",", "&").firstOrNull()?.trim().orEmpty()
            if (cleanT.isNotBlank() && cleanA.isNotBlank() && !query.equals("$cleanA $cleanT", ignoreCase = true)) {
                add("$LRCLIB_BASE/search?track_name=${enc(cleanT)}&artist_name=${enc(cleanA)}")
            }
        }
        val out = mutableListOf<LyricsCandidate>()
        for (url in urls) {
            val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            HttpClients.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val arr = HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonArray
                    ?: return@use
                for (el in arr.take(15)) {
                    val obj = el as? JsonObject ?: continue
                    val synced = obj.str("syncedLyrics").trim()
                    val plain = obj.str("plainLyrics").trim()
                    if (synced.isBlank() && plain.isBlank()) continue
                    val id = obj.int("id")?.toString() ?: "${obj.str("trackName").hashCode()}"
                    out.add(
                        LyricsCandidate(
                            id = "lrclib:$id",
                            provider = "LRCLIB",
                            trackName = obj.str("trackName").ifBlank { obj.str("name") },
                            artistName = obj.str("artistName"),
                            albumName = obj.str("albumName"),
                            durationSec = obj.int("duration") ?: 0,
                            syncedLyrics = synced,
                            plainLyrics = plain.ifBlank { LrcParser.stripTimestamps(synced) }
                        )
                    )
                }
            }
        }
        out
    }.getOrDefault(emptyList())

    private fun fetchFromKugou(
        cleanTitle: String,
        primaryArtist: String,
        durationSec: Int
    ): LyricsPayload = runCatching {
        val kw = if (primaryArtist.isNotBlank()) "$primaryArtist - $cleanTitle" else cleanTitle
        val durParam = if (durationSec > 0) "${durationSec * 1000}" else ""
        val url = "$KUGOU_BASE/search?ver=1&man=yes&client=pc&keyword=${enc(kw)}&duration=$durParam&hash="
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val root = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return LyricsPayload()
            HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        }
        val cands = root["candidates"] as? JsonArray ?: return LyricsPayload()
        var bestObj: JsonObject? = null
        var bestScore = -1
        for (el in cands) {
            val obj = el as? JsonObject ?: continue
            if (obj.str("id").isBlank()) continue
            val candDurSec = (obj.int("duration") ?: 0) / 1000
            val score = scoreMetadataMatch(
                candTitle = obj.str("song"),
                candArtist = obj.str("singer"),
                wantedTitle = cleanTitle,
                wantedArtist = primaryArtist,
                candDurationSec = candDurSec,
                wantedDurationSec = durationSec
            )
            if (score > bestScore) {
                bestScore = score
                bestObj = obj
            }
        }
        val chosen = bestObj ?: return LyricsPayload()
        downloadKugouLrc(chosen.str("id"), chosen.str("accesskey"))
    }.getOrDefault(LyricsPayload())

    private fun searchKugouCandidates(query: String, durationSec: Int): List<LyricsCandidate> = runCatching {
        val durParam = if (durationSec > 0) "${durationSec * 1000}" else ""
        val url = "$KUGOU_BASE/search?ver=1&man=yes&client=pc&keyword=${enc(query)}&duration=$durParam&hash="
        val req = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        val root = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        }
        val cands = root["candidates"] as? JsonArray ?: return emptyList()
        val out = mutableListOf<LyricsCandidate>()
        for (el in cands.take(4)) {
            val obj = el as? JsonObject ?: continue
            val id = obj.str("id")
            if (id.isBlank()) continue
            val payload = downloadKugouLrc(id, obj.str("accesskey"))
            if (!payload.hasAny) continue
            out.add(
                LyricsCandidate(
                    id = "kugou:$id",
                    provider = "Kugou",
                    trackName = obj.str("song").ifBlank { query },
                    artistName = obj.str("singer"),
                    durationSec = (obj.int("duration") ?: 0) / 1000,
                    syncedLyrics = payload.synced,
                    plainLyrics = payload.plain
                )
            )
        }
        out
    }.getOrDefault(emptyList())

    private fun downloadKugouLrc(id: String, accessKey: String): LyricsPayload = runCatching {
        val dlUrl = "$KUGOU_BASE/download?ver=1&client=pc&id=${enc(id)}&accesskey=${enc(accessKey)}&fmt=lrc&charset=utf8"
        val req = Request.Builder().url(dlUrl).header("User-Agent", USER_AGENT).build()
        val root = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return LyricsPayload()
            HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        }
        val b64 = root.str("content")
        if (b64.isBlank()) return LyricsPayload()
        val decoded = String(Base64.getMimeDecoder().decode(b64), Charsets.UTF_8)
        parseCleanedLrcText(decoded, "Kugou")
    }.getOrDefault(LyricsPayload())

    private fun fetchFromNetEase(
        cleanTitle: String,
        primaryArtist: String,
        durationSec: Int
    ): LyricsPayload = runCatching {
        val q = "$primaryArtist $cleanTitle".trim()
        val searchUrl = "$NETEASE_BASE/search/get?s=${enc(q)}&type=1&limit=8&offset=0"
        val req = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com/")
            .build()
        val root = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return LyricsPayload()
            HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        }
        val songs = (root["result"] as? JsonObject)?.get("songs") as? JsonArray ?: return LyricsPayload()
        var bestId = ""
        var bestScore = -1
        for (el in songs) {
            val obj = el as? JsonObject ?: continue
            val id = obj.int("id")?.toString().orEmpty()
            if (id.isBlank()) continue
            val candTitle = obj.str("name")
            val candArtists = (obj["artists"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.str("name") }
                ?.joinToString(", ")
                .orEmpty()
            val candDurSec = (obj.int("duration") ?: 0) / 1000
            val score = scoreMetadataMatch(candTitle, candArtists, cleanTitle, primaryArtist, candDurSec, durationSec)
            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }
        if (bestId.isBlank()) return LyricsPayload()
        downloadNetEaseLyricById(bestId)
    }.getOrDefault(LyricsPayload())

    private fun searchNetEaseCandidates(query: String): List<LyricsCandidate> = runCatching {
        val searchUrl = "$NETEASE_BASE/search/get?s=${enc(query)}&type=1&limit=5&offset=0"
        val req = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com/")
            .build()
        val root = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        }
        val songs = (root["result"] as? JsonObject)?.get("songs") as? JsonArray ?: return emptyList()
        val out = mutableListOf<LyricsCandidate>()
        for (el in songs.take(3)) {
            val obj = el as? JsonObject ?: continue
            val id = obj.int("id")?.toString().orEmpty()
            if (id.isBlank()) continue
            val payload = downloadNetEaseLyricById(id)
            if (!payload.hasAny) continue
            val artists = (obj["artists"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.str("name") }
                ?.joinToString(", ")
                .orEmpty()
            val album = (obj["album"] as? JsonObject)?.str("name").orEmpty()
            out.add(
                LyricsCandidate(
                    id = "netease:$id",
                    provider = "NetEase",
                    trackName = obj.str("name"),
                    artistName = artists,
                    albumName = album,
                    durationSec = (obj.int("duration") ?: 0) / 1000,
                    syncedLyrics = payload.synced,
                    plainLyrics = payload.plain
                )
            )
        }
        out
    }.getOrDefault(emptyList())

    private fun downloadNetEaseLyricById(songId: String): LyricsPayload = runCatching {
        val url = "$NETEASE_BASE/song/lyric?id=${enc(songId)}&lv=1&kv=1&tv=-1"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://music.163.com/")
            .build()
        val root = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return LyricsPayload()
            HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        }
        if (root.bool("nolyric") || root.bool("uncollected")) return LyricsPayload()
        val text = (root["lrc"] as? JsonObject)?.str("lyric").orEmpty().trim()
        if (text.isBlank() || text.contains("纯音乐")) return LyricsPayload()
        parseCleanedLrcText(text, "NetEase")
    }.getOrDefault(LyricsPayload())

    internal fun parseCleanedLrcText(rawText: String, provider: String): LyricsPayload {
        if (rawText.isBlank() || rawText.contains("纯音乐")) return LyricsPayload()
        val syncedLines = mutableListOf<String>()
        val plainLines = mutableListOf<String>()
        for (rawLine in rawText.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isBlank() || LRC_HEADER_TAG_REGEX.matches(trimmed)) continue
            val body = LRC_TIMESTAMP_REGEX.replace(trimmed, "").trim()
            if (body.isBlank() || CREDIT_LINE_REGEX.matches(body)) continue
            if (LRC_TIMESTAMP_REGEX.containsMatchIn(trimmed)) {
                syncedLines.add(trimmed)
            }
            plainLines.add(body)
        }
        return LyricsPayload(
            synced = syncedLines.joinToString("\n").trim(),
            plain = plainLines.joinToString("\n").trim(),
            provider = provider
        )
    }

    internal fun scoreMetadataMatch(
        candTitle: String,
        candArtist: String,
        wantedTitle: String,
        wantedArtist: String,
        candDurationSec: Int,
        wantedDurationSec: Int
    ): Int {
        val ct = ReleaseClassifier.baseSongKey(candTitle)
        val wt = ReleaseClassifier.baseSongKey(wantedTitle)
        if (ct.isBlank() || wt.isBlank()) return -1

        var score = when {
            ct == wt -> 40
            ct.contains(wt) || wt.contains(ct) -> 20
            else -> return -1
        }

        val wa = ReleaseClassifier.normalizeKey(wantedArtist)
        val ca = ReleaseClassifier.normalizeKey(candArtist)
        val artistMatched = wa.isNotBlank() && ca.isNotBlank() && (ca == wa || ca.contains(wa) || wa.contains(ca))
        if (artistMatched) score += 40

        if (wantedDurationSec > 0 && candDurationSec > 0) {
            val delta = abs(candDurationSec - wantedDurationSec)
            if (delta > 18) return -1
            score += (18 - delta)
        } else if (!artistMatched) {
            return -1
        }

        return score
    }

    private fun extractLrcLibPayload(obj: JsonObject): LyricsPayload {
        val synced = obj.str("syncedLyrics").trim()
        val plain = obj.str("plainLyrics").trim().ifBlank { LrcParser.stripTimestamps(synced) }
        return LyricsPayload(synced = synced, plain = plain, provider = "LRCLIB")
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull ?: false }.getOrDefault(false)
}
