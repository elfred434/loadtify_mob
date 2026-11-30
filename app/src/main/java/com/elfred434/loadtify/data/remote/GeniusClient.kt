package com.elfred434.loadtify.data.remote

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.model.LyricsCandidate
import com.elfred434.loadtify.model.ReleaseClassifier
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Base64
import kotlin.coroutines.resume

data class GeniusSongHit(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String = "",
    val url: String,
    val coverUrl: String = "",
    val highlightedSnippet: String = "",
    val instrumental: Boolean = false,
    val lyricsState: String = ""
)

data class GeniusPageData(
    val title: String,
    val artist: String,
    val lyrics: String,
    val url: String,
    val coverUrl: String = ""
)

/**
 * Complete Genius.com client for Loadtify:
 * - Song & lyric-phrase search via `genius.com/api/search/lyric`, `genius.com/api/search/multi`,
 *   and official `api.genius.com/search` (when an optional Genius Client Access Token is configured)
 * - Direct canonical Genius slug lookup (`https://genius.com/{artist}-{title}-lyrics`)
 * - 2025–2026 SSR HTML lyrics extraction (`[data-lyrics-container="true"]`) with balanced-tag
 *   stripping of `data-exclude-from-selection="true"` / `LyricsHeader__` / `LyricsFooter__`
 * - Automatic Android Chromium `WebView` + `CookieManager` fallback if Cloudflare challenges OkHttp
 */
object GeniusClient {

    private const val GENIUS_WEB_BASE = "https://genius.com"
    private const val GENIUS_API_BASE = "https://api.genius.com"
    private const val CHROME_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val GENIUS_URL_REGEX = Regex(
        """^https?://(?:(?:www|m|amp)\.)?genius\.com/([A-Za-z0-9_%-]+)/?(?:\?.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val NON_SONG_ARTIST_NOISE = listOf(
        "genius traductions",
        "genius english translations",
        "genius romanizations",
        "genius traducciones",
        "genius brasil",
        "genius deutschland",
        "genius italia",
        "spotify"
    )
    private val CONTAINER_OPEN_REGEX = Regex(
        """<div\b[^>]*\bdata-lyrics-container=(?:"true"|'true'|true)[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val LEGACY_LYRICS_OPEN_REGEX = Regex(
        """<div\b[^>]*\bclass=(?:"lyrics"|'lyrics')[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val EXCLUDED_SUBTREE_OPEN_REGEX = Regex(
        """<([a-zA-Z0-9]+)\b[^>]*(?:data-exclude-from-selection=(?:"true"|'true'|true)|LyricsHeader__|LyricsFooter__|RightSidebar__|InreadAd__|RecommendedSongs__)[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val BR_OR_BLOCK_END_REGEX = Regex(
        """<(?:br\s*/?|/p|/div|/li|/h[1-6]|/blockquote|/section)\s*>\s*\r?\n?""",
        RegexOption.IGNORE_CASE
    )
    private val ANY_HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val LEADING_CONTRIBUTORS_HEADER_REGEX = Regex(
        """^\s*\d+\s*Contributors?.*?Lyrics\s*""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val TRAILING_DIGIT_EMBED_REGEX = Regex("""\d+\s*Embed\s*$""", RegexOption.IGNORE_CASE)
    private val TRAILING_EMBED_REGEX = Regex("""Embed\s*$""", RegexOption.IGNORE_CASE)
    private val TICKET_BANNER_REGEX = Regex(
        """^See\s+.+?\s+LiveGet\s+tickets\s+as\s+low\s+as\s+\$\d+.*$""",
        RegexOption.IGNORE_CASE
    )
    private val SECTION_HEADER_LINE_REGEX = Regex("""^\[[^\]]{1,80}]$""")
    private val OG_TITLE_REGEX = Regex(
        """<meta\b[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_IMAGE_REGEX = Regex(
        """<meta\b[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val HTML_TITLE_REGEX = Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var configuredAccessToken: String = ""

    private val buildSecretToken: String by lazy {
        unmaskBuildSecretToken(BuildConfig.GENIUS_TOKEN_MASKED, BuildConfig.GENIUS_TOKEN_KEY)
    }

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val webViewMutex = Mutex()

    fun hasBuildSecretToken(): Boolean = buildSecretToken.isNotBlank()

    internal fun unmaskBuildSecretToken(maskedB64: String, keyB64: String): String = runCatching {
        if (maskedB64.isBlank() || keyB64.isBlank()) return ""
        val encBytes = Base64.getDecoder().decode(maskedB64)
        val keyBytes = Base64.getDecoder().decode(keyB64)
        if (encBytes.isEmpty() || encBytes.size != keyBytes.size) return ""
        val plain = ByteArray(encBytes.size) { i -> (encBytes[i].toInt() xor keyBytes[i].toInt()).toByte() }
        String(plain, Charsets.UTF_8).trim()
    }.getOrDefault("")

    private fun resolveEffectiveToken(explicitToken: String?): String {
        if (!explicitToken.isNullOrBlank()) return explicitToken.trim()
        if (configuredAccessToken.isNotBlank()) return configuredAccessToken.trim()
        return buildSecretToken
    }

    fun init(context: Context, settingsStore: SettingsStore) {
        appContext = context.applicationContext
        bgScope.launch {
            settingsStore.settingsFlow.collectLatest { s ->
                configuredAccessToken = s.geniusAccessToken.trim()
            }
        }
    }

    fun isGeniusUrl(url: String): Boolean {
        val trimmed = url.trim()
        val match = GENIUS_URL_REGEX.find(trimmed) ?: return false
        val slug = match.groupValues[1].lowercase()
        return slug.isNotBlank() && slug != "api" && slug != "artists" && slug != "albums" && slug != "search"
    }

    /**
     * Builds the canonical Genius song URL slug (`https://genius.com/{artist}-{title}-lyrics`),
     * e.g. `Chris Grey` + `HAUNTED` -> `https://genius.com/Chris-grey-haunted-lyrics`.
     */
    fun buildDirectGeniusUrl(artist: String, title: String): String {
        val primaryArtist = artist.split(",", "/", ";").firstOrNull()?.trim().orEmpty()
        val cleanTitle = LrcLibClient.cleanSearchTitle(title).ifBlank { title.trim() }
        val combined = "$primaryArtist $cleanTitle".trim()
        if (combined.isBlank()) return ""

        val slug = Normalizer.normalize(combined, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("&", " and ")
            .replace("'", "")
            .replace("\u2019", "")
            .replace(".", "")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')

        if (slug.isBlank()) return ""
        val capitalized = slug.replaceFirstChar { it.uppercaseChar() }
        return "$GENIUS_WEB_BASE/$capitalized-lyrics"
    }

    /**
     * Searches Genius for songs matching either `artist + title` OR a phrase of lyrics!
     */
    suspend fun searchSongsAndLyrics(
        query: String,
        lyricPhraseMode: Boolean = false,
        limit: Int = 8,
        explicitToken: String? = null
    ): List<GeniusSongHit> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val token = resolveEffectiveToken(explicitToken)

        val hits = mutableListOf<GeniusSongHit>()

        // 1. If an official Genius API token is configured, query api.genius.com/search first (immune to CF)
        if (token.isNotBlank() && !lyricPhraseMode) {
            val apiHits = searchViaOfficialApi(q, token, limit)
            hits.addAll(apiHits)
        }

        // 2. Query genius.com web JSON endpoints (`search/lyric` for lyric snippets + `search/multi` for songs)
        if (hits.isEmpty() || lyricPhraseMode) {
            coroutineScope {
                val lyricDef = if (lyricPhraseMode) {
                    async(Dispatchers.IO) {
                        val url = "$GENIUS_WEB_BASE/api/search/lyric?per_page=$limit&q=${enc(q)}"
                        fetchGeniusText(url, expectJson = true)?.let { parseSearchResponse(it) }.orEmpty()
                    }
                } else null

                val multiDef = async(Dispatchers.IO) {
                    val url = "$GENIUS_WEB_BASE/api/search/multi?per_page=$limit&q=${enc(q)}"
                    fetchGeniusText(url, expectJson = true)?.let { parseSearchResponse(it) }.orEmpty()
                }

                lyricDef?.await()?.let { hits.addAll(it) }
                hits.addAll(multiDef.await())
            }
        }

        // 3. Fallback to official API even in lyricPhraseMode if web search returned nothing and token exists
        if (hits.isEmpty() && token.isNotBlank() && lyricPhraseMode) {
            hits.addAll(searchViaOfficialApi(q, token, limit))
        }

        hits.distinctBy { it.url.lowercase() }.take(limit)
    }

    /**
     * Automatic Genius lyrics lookup for a given song (`title` + `artist`), returning clean plain
     * lyrics with `[Intro]`, `[Verse]`, `[Chorus]` headers intact.
     */
    suspend fun fetchLyricsForTrack(
        title: String,
        artist: String
    ): LyricsPayload = withContext(Dispatchers.IO) {
        val cleanTitle = LrcLibClient.cleanSearchTitle(title).ifBlank { title.trim() }
        val primaryArtist = artist.split(",", "&", "/").firstOrNull()?.trim().orEmpty()
        if (cleanTitle.isBlank()) return@withContext LyricsPayload()

        // 1. Search Genius API/web for the best matching song URL
        val query = "$primaryArtist $cleanTitle".trim()
        val hits = searchSongsAndLyrics(query, lyricPhraseMode = false, limit = 8)
        val bestHit = pickBestSongHit(hits, cleanTitle, primaryArtist)

        if (bestHit != null) {
            if (bestHit.instrumental) return@withContext LyricsPayload()
            val lyrics = fetchLyricsFromSongUrl(bestHit.url)
            if (lyrics.isNotBlank()) {
                return@withContext LyricsPayload(
                    synced = "",
                    plain = lyrics,
                    provider = "Genius"
                )
            }
        }

        // 2. Direct deterministic Genius slug fallback (`https://genius.com/{Artist}-{title}-lyrics`)
        if (primaryArtist.isNotBlank()) {
            val directUrl = buildDirectGeniusUrl(primaryArtist, cleanTitle)
            if (directUrl.isNotBlank() && directUrl != bestHit?.url) {
                val page = resolveGeniusSongUrl(directUrl)
                if (page != null && page.lyrics.isNotBlank()) {
                    val titleScore = LrcLibClient.scoreMetadataMatch(
                        candTitle = page.title.ifBlank { cleanTitle },
                        candArtist = page.artist.ifBlank { primaryArtist },
                        wantedTitle = cleanTitle,
                        wantedArtist = primaryArtist,
                        candDurationSec = 0,
                        wantedDurationSec = 0
                    )
                    if (titleScore >= 40) {
                        return@withContext LyricsPayload(
                            synced = "",
                            plain = page.lyrics,
                            provider = "Genius"
                        )
                    }
                }
            }
        }

        LyricsPayload()
    }

    /**
     * Interactive Genius candidate search for `LyricsPickerBottomSheet`.
     * Also supports pasting a direct `https://genius.com/...-lyrics` URL right into the search box!
     */
    suspend fun searchCandidates(
        rawQuery: String,
        artistHint: String = "",
        titleHint: String = ""
    ): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        val q = rawQuery.trim()
        if (q.isBlank()) return@withContext emptyList()

        // Direct Genius URL pasted into the picker!
        if (isGeniusUrl(q)) {
            val page = resolveGeniusSongUrl(q) ?: return@withContext emptyList()
            if (page.lyrics.isBlank()) return@withContext emptyList()
            return@withContext listOf(
                LyricsCandidate(
                    id = "genius:url:${page.url.hashCode()}",
                    provider = "Genius",
                    trackName = page.title.ifBlank { titleHint.ifBlank { "Titre Genius" } },
                    artistName = page.artist.ifBlank { artistHint },
                    syncedLyrics = "",
                    plainLyrics = page.lyrics,
                    sourceUrl = page.url
                )
            )
        }

        val allowTranslations = q.contains("traduction", ignoreCase = true) ||
            q.contains("translation", ignoreCase = true) ||
            q.contains("romaniz", ignoreCase = true)

        val hits = searchSongsAndLyrics(q, lyricPhraseMode = false, limit = 6)
            .filter { !it.instrumental }
            .filter { hit ->
                allowTranslations || NON_SONG_ARTIST_NOISE.none { noise ->
                    hit.artist.lowercase().contains(noise)
                }
            }
            .take(3)

        coroutineScope {
            hits.map { hit ->
                async(Dispatchers.IO) {
                    val lyrics = fetchLyricsFromSongUrl(hit.url)
                    if (lyrics.isBlank()) return@async null
                    LyricsCandidate(
                        id = "genius:${hit.id}",
                        provider = "Genius",
                        trackName = hit.title,
                        artistName = hit.artist,
                        albumName = hit.album,
                        durationSec = 0,
                        syncedLyrics = "",
                        plainLyrics = lyrics,
                        sourceUrl = hit.url
                    )
                }
            }.mapNotNull { it.await() }
        }
    }

    /**
     * Fetches & parses a full Genius song page (`https://genius.com/...-lyrics`), extracting
     * song title, primary artist, cover image, and clean lyrics.
     */
    suspend fun resolveGeniusSongUrl(url: String): GeniusPageData? = withContext(Dispatchers.IO) {
        val cleanUrl = url.substringBefore("?").substringBefore("#").trim()
        if (!isGeniusUrl(cleanUrl)) return@withContext null

        val html = fetchGeniusText(cleanUrl, expectJson = false) ?: return@withContext null
        val lyrics = extractLyricsFromHtml(html)
        val (artist, title) = extractArtistAndTitleFromHtml(html, cleanUrl)
        val cover = OG_IMAGE_REGEX.find(html)?.groupValues?.get(1)?.let { decodeHtmlEntities(it) }.orEmpty()

        if (title.isBlank() && lyrics.isBlank()) return@withContext null
        GeniusPageData(
            title = title,
            artist = artist,
            lyrics = lyrics,
            url = cleanUrl,
            coverUrl = cover
        )
    }

    suspend fun fetchLyricsFromSongUrl(url: String): String = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return@withContext ""
        val html = fetchGeniusText(cleanUrl, expectJson = false) ?: return@withContext ""
        extractLyricsFromHtml(html)
    }

    /**
     * Extracts clean lyrics from a Genius song HTML page (`[data-lyrics-container="true"]`),
     * stripping Genius's 2025–2026 nested `LyricsHeader` / `data-exclude-from-selection="true"`
     * contributor/translation/bio subtrees before converting HTML to clean text.
     */
    internal fun extractLyricsFromHtml(html: String): String {
        if (html.isBlank()) return ""

        // If returned via WebView plaintext marker shortcut
        if (html.contains("<!--GENIUS_PLAIN-->")) {
            return cleanExtractedPlainLyrics(html.substringAfter("<!--GENIUS_PLAIN-->"))
        }

        val rawBlocks = extractBalancedContainers(html, CONTAINER_OPEN_REGEX)
            .ifEmpty { extractBalancedContainers(html, LEGACY_LYRICS_OPEN_REGEX) }
        if (rawBlocks.isEmpty()) return ""

        val cleanedChunks = rawBlocks.map { block ->
            val withoutExcluded = stripExcludedSubtrees(block)
            val withNewlines = BR_OR_BLOCK_END_REGEX.replace(withoutExcluded, "\n")
            val withoutTags = ANY_HTML_TAG_REGEX.replace(withNewlines, "")
            decodeHtmlEntities(withoutTags)
        }

        return cleanExtractedPlainLyrics(cleanedChunks.joinToString("\n"))
    }

    internal fun cleanExtractedPlainLyrics(raw: String): String {
        var text = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')

        // Safety net if Genius changes class names on the contributor header
        text = LEADING_CONTRIBUTORS_HEADER_REGEX.replaceFirst(text, "")

        val outLines = mutableListOf<String>()
        for (rawLine in text.lineSequence()) {
            var line = rawLine.replace(Regex("[ \\t]+"), " ").trim()
            if (line.equals("You might also like", ignoreCase = true)) continue
            if (TICKET_BANNER_REGEX.matches(line)) continue
            if (line.equals("Embed", ignoreCase = true) || Regex("""^\d+\s*Embed$""", RegexOption.IGNORE_CASE).matches(line)) {
                continue
            }
            // Strip trailing "...14Embed" glued to the final lyric line on Genius pages
            if (TRAILING_DIGIT_EMBED_REGEX.containsMatchIn(line)) {
                line = TRAILING_DIGIT_EMBED_REGEX.replace(line, "").trim()
                if (line.isBlank()) continue
            } else if (outLines.isNotEmpty() && line.endsWith("Embed", ignoreCase = true) && !line.contains(" ")) {
                line = TRAILING_EMBED_REGEX.replace(line, "").trim()
                if (line.isBlank()) continue
            }

            if (SECTION_HEADER_LINE_REGEX.matches(line) && outLines.isNotEmpty() && outLines.last().isNotBlank()) {
                outLines.add("")
            }
            if (line.isBlank()) {
                if (outLines.isNotEmpty() &&
                    outLines.last().isNotBlank() &&
                    !SECTION_HEADER_LINE_REGEX.matches(outLines.last())
                ) {
                    outLines.add("")
                }
            } else {
                outLines.add(line)
            }
        }

        return outLines.joinToString("\n").trim()
    }

    private fun extractBalancedContainers(html: String, openRegex: Regex): List<String> {
        val blocks = mutableListOf<String>()
        val divTagRegex = Regex("""<(/?)div\b[^>]*>""", RegexOption.IGNORE_CASE)
        var searchFrom = 0

        while (searchFrom < html.length) {
            val openMatch = openRegex.find(html, searchFrom) ?: break
            val contentStart = openMatch.range.last + 1
            var depth = 1
            var cursor = contentStart
            var contentEnd = html.length

            while (cursor < html.length && depth > 0) {
                val tagMatch = divTagRegex.find(html, cursor) ?: break
                val isClosing = tagMatch.groupValues[1] == "/"
                val fullTag = tagMatch.value
                val isSelfClosing = !isClosing && fullTag.trimEnd().endsWith("/>")
                if (isClosing) {
                    depth -= 1
                    if (depth == 0) {
                        contentEnd = tagMatch.range.first
                        searchFrom = tagMatch.range.last + 1
                        break
                    }
                } else if (!isSelfClosing) {
                    depth += 1
                }
                cursor = tagMatch.range.last + 1
            }

            if (depth > 0) {
                searchFrom = html.length
            }
            blocks.add(html.substring(contentStart, contentEnd))
        }
        return blocks
    }

    private fun stripExcludedSubtrees(fragment: String): String {
        var current = fragment
        var safety = 0
        while (safety++ < 40) {
            val match = EXCLUDED_SUBTREE_OPEN_REGEX.find(current) ?: break
            val tagName = match.groupValues[1]
            val startIdx = match.range.first
            if (match.value.trimEnd().endsWith("/>")) {
                current = current.removeRange(match.range)
                continue
            }
            val sameTagRegex = Regex("""<(/?)${Regex.escape(tagName)}\b[^>]*>""", RegexOption.IGNORE_CASE)
            var depth = 1
            var cursor = match.range.last + 1
            var removeEnd = current.length
            while (cursor < current.length && depth > 0) {
                val nextTag = sameTagRegex.find(current, cursor) ?: break
                val isClose = nextTag.groupValues[1] == "/"
                val isSelfClose = !isClose && nextTag.value.trimEnd().endsWith("/>")
                if (isClose) {
                    depth -= 1
                    if (depth == 0) {
                        removeEnd = nextTag.range.last + 1
                        break
                    }
                } else if (!isSelfClose) {
                    depth += 1
                }
                cursor = nextTag.range.last + 1
            }
            current = current.removeRange(startIdx, removeEnd)
        }
        return current
    }

    internal fun extractArtistAndTitleFromHtml(html: String, fallbackUrl: String): Pair<String, String> {
        val rawOg = OG_TITLE_REGEX.find(html)?.groupValues?.get(1)
            ?: HTML_TITLE_REGEX.find(html)?.groupValues?.get(1)
            ?: ""
        val decoded = decodeHtmlEntities(rawOg)
            .replace(Regex("""\s*\|\s*Genius\s*Lyrics.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*Lyrics\s*$""", RegexOption.IGNORE_CASE), "")
            .trim()

        // Genius og:title format: `Chris Grey – HAUNTED` (uses en-dash `\u2013` or `-` or `by`)
        for (sep in listOf(" \u2013 ", " \u2014 ", " - ")) {
            if (decoded.contains(sep)) {
                val artist = decoded.substringBefore(sep).trim()
                val title = decoded.substringAfter(sep).trim()
                if (artist.isNotBlank() && title.isNotBlank()) return artist to title
            }
        }
        if (decoded.contains(" by ")) {
            val title = decoded.substringBeforeLast(" by ").trim()
            val artist = decoded.substringAfterLast(" by ").trim()
            if (artist.isNotBlank() && title.isNotBlank()) return artist to title
        }

        // Fallback from URL slug (`https://genius.com/Chris-grey-haunted-lyrics`)
        val slug = GENIUS_URL_REGEX.find(fallbackUrl)?.groupValues?.get(1).orEmpty()
            .removeSuffix("-lyrics")
            .replace("-", " ")
            .trim()
        return "" to decoded.ifBlank { slug }
    }

    internal fun parseSearchResponse(rawJson: String): List<GeniusSongHit> = runCatching {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) return emptyList()
        val root = HttpClients.json.parseToJsonElement(trimmed).jsonObject
        val response = root["response"] as? JsonObject ?: return emptyList()

        val rawHitObjects = mutableListOf<JsonObject>()

        // Format A: `api.genius.com/search` -> `response.hits[]`
        (response["hits"] as? JsonArray)?.forEach { el ->
            (el as? JsonObject)?.let { rawHitObjects.add(it) }
        }

        // Format B: `genius.com/api/search/multi` or `/lyric` -> `response.sections[].hits[]`
        (response["sections"] as? JsonArray)?.forEach { secEl ->
            val secObj = secEl as? JsonObject ?: return@forEach
            val secType = secObj.str("type")
            if (secType.isBlank() || secType == "top_hit" || secType == "song" || secType == "lyric") {
                (secObj["hits"] as? JsonArray)?.forEach { hitEl ->
                    (hitEl as? JsonObject)?.let { rawHitObjects.add(it) }
                }
            }
        }

        rawHitObjects.mapNotNull { hitObj ->
            val hitType = hitObj.str("type").ifBlank { hitObj.str("index") }
            val res = hitObj["result"] as? JsonObject ?: return@mapNotNull null
            val resType = res.str("_type")
            if (hitType.isNotBlank() && hitType != "song" && hitType != "lyric" && resType != "song") {
                return@mapNotNull null
            }

            val id = res.long("id") ?: 0L
            val title = res.str("title").ifBlank { res.str("title_with_featured") }
            val primaryArtistObj = res["primary_artist"] as? JsonObject
            val artist = primaryArtistObj?.str("name").orEmpty()
                .ifBlank { res.str("primary_artist_names") }
                .ifBlank { res.str("artist_names") }
            val url = res.str("url").let { u ->
                when {
                    u.startsWith("http") -> u
                    res.str("path").isNotBlank() -> "$GENIUS_WEB_BASE${res.str("path")}"
                    else -> ""
                }
            }
            if (title.isBlank() || url.isBlank()) return@mapNotNull null

            val album = (res["album"] as? JsonObject)?.str("name").orEmpty()
            val cover = res.str("song_art_image_url").ifBlank { res.str("header_image_url") }
            val snippet = extractHighlightSnippet(hitObj["highlights"])
            val instrumental = res.bool("instrumental")
            val state = res.str("lyrics_state")

            GeniusSongHit(
                id = id,
                title = title,
                artist = artist,
                album = album,
                url = url,
                coverUrl = cover,
                highlightedSnippet = snippet,
                instrumental = instrumental,
                lyricsState = state
            )
        }
    }.getOrDefault(emptyList())

    private fun extractHighlightSnippet(highlightsEl: JsonElement?): String {
        val arr = highlightsEl as? JsonArray ?: return ""
        val lines = arr.mapNotNull { el ->
            (el as? JsonObject)?.str("value")?.trim()?.takeIf { it.isNotBlank() }
        }
        if (lines.isEmpty()) return ""
        return lines.joinToString("\n")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(3)
            .joinToString(" / ")
    }

    internal fun pickBestSongHit(
        hits: List<GeniusSongHit>,
        wantedTitle: String,
        wantedArtist: String
    ): GeniusSongHit? {
        var best: GeniusSongHit? = null
        var bestScore = -1
        for (hit in hits) {
            if (hit.instrumental) continue
            val lowerArtist = hit.artist.lowercase()
            if (NON_SONG_ARTIST_NOISE.any { lowerArtist.contains(it) }) continue

            val score = LrcLibClient.scoreMetadataMatch(
                candTitle = hit.title,
                candArtist = hit.artist,
                wantedTitle = wantedTitle,
                wantedArtist = wantedArtist,
                candDurationSec = 0,
                wantedDurationSec = 0
            )
            if (score > bestScore) {
                bestScore = score
                best = hit
            }
        }
        return if (bestScore >= 40) best else null
    }

    private fun searchViaOfficialApi(query: String, bearerToken: String, limit: Int): List<GeniusSongHit> = runCatching {
        val url = "$GENIUS_API_BASE/search?per_page=$limit&q=${enc(query)}"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $bearerToken")
            .header("Accept", "application/json")
            .header("User-Agent", CHROME_MOBILE_UA)
            .build()
        val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        parseSearchResponse(body)
    }.getOrDefault(emptyList())

    private suspend fun fetchGeniusText(url: String, expectJson: Boolean): String? {
        // 1. Fast OkHttp attempt with mobile Chrome headers + any synced WebView cookies
        val directResult = runCatching {
            val cookieHeader = runCatching {
                if (appContext != null) CookieManager.getInstance().getCookie(GENIUS_WEB_BASE) else null
            }.getOrNull()

            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", CHROME_MOBILE_UA)
                .header(
                    "Accept",
                    if (expectJson) "application/json, text/plain, */*"
                    else "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )
                .header("Accept-Language", "fr-FR,fr;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Referer", "https://genius.com/")
                .header("Sec-CH-UA", "\"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"")
                .header("Sec-CH-UA-Mobile", "?1")
                .header("Sec-CH-UA-Platform", "\"Android\"")
            if (!cookieHeader.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookieHeader)
            }

            HttpClients.okHttp.newCall(reqBuilder.build()).execute().use { resp ->
                val cfMitigated = resp.header("cf-mitigated")
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful && cfMitigated == null && !looksLikeCloudflareChallenge(body, expectJson)) {
                    body
                } else {
                    null
                }
            }
        }.getOrNull()

        if (!directResult.isNullOrBlank()) return directResult

        // 2. Transparent Android Chromium WebView fallback if Cloudflare challenged OkHttp
        val ctx = appContext ?: return null
        return fetchViaAndroidWebView(ctx, url, expectJson)
    }

    private fun looksLikeCloudflareChallenge(body: String, expectJson: Boolean): Boolean {
        if (body.isBlank()) return true
        if (expectJson && !body.trimStart().startsWith("{")) return true
        return body.contains("cf-mitigated", ignoreCase = true) ||
            body.contains("Just a moment...", ignoreCase = true) ||
            body.contains("cloudflare_content", ignoreCase = true)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun fetchViaAndroidWebView(
        context: Context,
        url: String,
        expectJson: Boolean
    ): String? = webViewMutex.withLock {
        withTimeoutOrNull(8_000L) {
            withContext(Dispatchers.Main) {
                var webView: WebView? = null
                try {
                    suspendCancellableCoroutine<String?> { cont ->
                        val wv = WebView(context)
                        webView = wv
                        CookieManager.getInstance().setAcceptCookie(true)
                        wv.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            userAgentString = CHROME_MOBILE_UA
                            blockNetworkImage = true
                        }
                        wv.webViewClient = object : WebViewClient() {
                            private var resolved = false

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                if (resolved || view == null) return
                                val js = if (expectJson) {
                                    "(function(){ return document.body ? document.body.innerText : ''; })();"
                                } else {
                                    """
                                    (function(){
                                      var boxes = document.querySelectorAll('[data-lyrics-container="true"]');
                                      if (!boxes || boxes.length === 0) return '';
                                      var cloneRoot = document.createElement('div');
                                      boxes.forEach(function(b){
                                        var c = b.cloneNode(true);
                                        c.querySelectorAll('[data-exclude-from-selection="true"], [class*="LyricsHeader__"], [class*="LyricsFooter__"]').forEach(function(n){ n.remove(); });
                                        c.querySelectorAll('br').forEach(function(br){ br.replaceWith('\n'); });
                                        cloneRoot.appendChild(c);
                                        cloneRoot.appendChild(document.createTextNode('\n'));
                                      });
                                      return '<title>' + (document.title || '') + '</title><!--GENIUS_PLAIN-->' + cloneRoot.innerText;
                                    })();
                                    """.trimIndent()
                                }
                                view.evaluateJavascript(js) { rawJsResult ->
                                    val unescaped = unescapeEvaluateJsString(rawJsResult)
                                    if (!unescaped.isNullOrBlank() &&
                                        (!expectJson || unescaped.trimStart().startsWith("{"))
                                    ) {
                                        resolved = true
                                        runCatching { CookieManager.getInstance().flush() }
                                        cont.safeResume(unescaped)
                                    }
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true && !resolved) {
                                    resolved = true
                                    cont.safeResume(null)
                                }
                            }
                        }
                        cont.invokeOnCancellation {
                            runCatching {
                                wv.stopLoading()
                                wv.destroy()
                            }
                        }
                        wv.loadUrl(url, mapOf("Referer" to "https://genius.com/"))
                    }
                } catch (_: Throwable) {
                    null
                } finally {
                    runCatching {
                        webView?.stopLoading()
                        webView?.destroy()
                    }
                }
            }
        }
    }

    private fun CancellableContinuation<String?>.safeResume(value: String?) {
        if (isActive) resume(value)
    }

    private fun unescapeEvaluateJsString(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return runCatching {
            HttpClients.json.parseToJsonElement(raw).jsonPrimitive.content
        }.getOrNull()
    }

    internal fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        var s = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&ndash;", "\u2013")
            .replace("&mdash;", "\u2014")
            .replace("&rsquo;", "\u2019")
            .replace("&lsquo;", "\u2018")
            .replace("&rdquo;", "\u201D")
            .replace("&ldquo;", "\u201C")

        s = Regex("""&#x([0-9a-fA-F]{1,6});""").replace(s) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { code -> String(Character.toChars(code)) } ?: m.value
        }
        s = Regex("""&#(\d{1,7});""").replace(s) { m ->
            m.groupValues[1].toIntOrNull()?.let { code -> String(Character.toChars(code)) } ?: m.value
        }
        return s
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.takeIf { !it.isString || it.content != "null" }?.content.orEmpty() }
            .getOrDefault("")

    private fun JsonObject.long(key: String): Long? =
        runCatching { this[key]?.jsonPrimitive?.content?.toLongOrNull() }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean =
        runCatching { this[key]?.jsonPrimitive?.booleanOrNull ?: false }.getOrDefault(false)
}
