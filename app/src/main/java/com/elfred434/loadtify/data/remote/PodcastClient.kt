package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.PodcastEpisodeItem
import com.elfred434.loadtify.model.PodcastShowCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder

/**
 * 1:1 port of Downtify's `downtify/podcasts.py`:
 * Keyless podcast directory search via Apple iTunes Podcast API + RSS 2.0 XML episode parser.
 */
object PodcastClient {

    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

    suspend fun searchPodcasts(query: String, limit: Int = 18): List<PodcastShowCard> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext emptyList()
            runCatching {
                val enc = URLEncoder.encode(q, "UTF-8")
                val url = "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=$limit&term=$enc"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", HttpClients.BROWSER_UA)
                    .build()
                val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    resp.body?.string().orEmpty()
                }
                val root = HttpClients.json.parseToJsonElement(body).jsonObject
                val results = root["results"] as? JsonArray ?: return@withContext emptyList()
                results.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val feedUrl = obj.str("feedUrl")
                    val title = obj.str("collectionName").ifBlank { obj.str("trackName") }
                    if (feedUrl.isBlank() || title.isBlank()) return@mapNotNull null
                    val author = obj.str("artistName")
                    val art = obj.str("artworkUrl600").ifBlank { obj.str("artworkUrl100") }
                    val genre = obj.str("primaryGenreName")
                    val count = obj["trackCount"]?.jsonPrimitive?.intOrNull ?: 0
                    PodcastShowCard(
                        feedUrl = feedUrl,
                        title = title,
                        author = author,
                        artworkUrl = art,
                        genre = genre,
                        episodeCount = count
                    )
                }
            }.getOrDefault(emptyList())
        }

    suspend fun fetchEpisodes(
        feedUrl: String,
        fallbackShowTitle: String = "",
        fallbackAuthor: String = "",
        fallbackArtwork: String = "",
        maxEpisodes: Int = 40
    ): Pair<PodcastShowCard, List<PodcastEpisodeItem>> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(feedUrl.trim())
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        val xml = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Flux RSS indisponible (HTTP ${resp.code})")
            resp.body?.string().orEmpty()
        }
        parseRssFeed(
            xml = xml,
            feedUrl = feedUrl,
            fallbackShowTitle = fallbackShowTitle,
            fallbackAuthor = fallbackAuthor,
            fallbackArtwork = fallbackArtwork,
            maxEpisodes = maxEpisodes
        )
    }

    internal fun parseRssFeed(
        xml: String,
        feedUrl: String,
        fallbackShowTitle: String = "",
        fallbackAuthor: String = "",
        fallbackArtwork: String = "",
        maxEpisodes: Int = 40
    ): Pair<PodcastShowCard, List<PodcastEpisodeItem>> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var showTitle = fallbackShowTitle
        var showAuthor = fallbackAuthor
        var showArtwork = fallbackArtwork

        var insideItem = false
        var insideChannelImage = false
        var epGuid = ""
        var epTitle = ""
        var epAudioUrl = ""
        var epArt = ""
        var epPubDate = ""
        var epDuration = 0
        var epDesc = ""

        val episodes = mutableListOf<PodcastEpisodeItem>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && episodes.size < maxEpisodes) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase()
                    if (tag == "item") {
                        insideItem = true
                        epGuid = ""
                        epTitle = ""
                        epAudioUrl = ""
                        epArt = ""
                        epPubDate = ""
                        epDuration = 0
                        epDesc = ""
                    } else if (!insideItem) {
                        when (tag) {
                            "image" -> insideChannelImage = true
                            "itunes:image" -> {
                                val href = parser.getAttributeValue(null, "href").orEmpty()
                                if (href.isNotBlank() && showArtwork.isBlank()) showArtwork = href
                            }
                            "title" -> if (!insideChannelImage && showTitle.isBlank()) {
                                showTitle = parser.safeNextText()
                            }
                            "itunes:author", "author" -> if (showAuthor.isBlank()) {
                                showAuthor = parser.safeNextText()
                            }
                            "url" -> if (insideChannelImage && showArtwork.isBlank()) {
                                showArtwork = parser.safeNextText()
                            }
                        }
                    } else {
                        when (tag) {
                            "guid" -> epGuid = parser.safeNextText()
                            "title" -> epTitle = parser.safeNextText()
                            "enclosure" -> {
                                val u = parser.getAttributeValue(null, "url").orEmpty()
                                if (u.isNotBlank()) epAudioUrl = u
                            }
                            "itunes:image" -> {
                                val href = parser.getAttributeValue(null, "href").orEmpty()
                                if (href.isNotBlank()) epArt = href
                            }
                            "pubdate" -> epPubDate = parser.safeNextText().take(16).trim()
                            "itunes:duration" -> epDuration = parseDurationToSec(parser.safeNextText())
                            "description", "itunes:summary" -> {
                                if (epDesc.isBlank()) {
                                    epDesc = HTML_TAG_REGEX.replace(parser.safeNextText(), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                        .take(240)
                                }
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase()
                    if (tag == "image") insideChannelImage = false
                    if (tag == "item") {
                        insideItem = false
                        if (epTitle.isNotBlank() && epAudioUrl.startsWith("http")) {
                            episodes.add(
                                PodcastEpisodeItem(
                                    guid = epGuid.ifBlank { epAudioUrl },
                                    title = epTitle,
                                    showTitle = showTitle.ifBlank { "Podcast" },
                                    author = showAuthor,
                                    audioUrl = epAudioUrl,
                                    artworkUrl = epArt.ifBlank { showArtwork },
                                    publishedLabel = epPubDate,
                                    durationSec = epDuration,
                                    description = epDesc
                                )
                            )
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        val show = PodcastShowCard(
            feedUrl = feedUrl,
            title = showTitle.ifBlank { "Podcast" },
            author = showAuthor,
            artworkUrl = showArtwork,
            episodeCount = episodes.size
        )
        return show to episodes
    }

    private fun XmlPullParser.safeNextText(): String =
        runCatching { nextText().trim() }.getOrDefault("")

    private fun parseDurationToSec(raw: String): Int {
        val clean = raw.trim()
        if (clean.isBlank()) return 0
        clean.toIntOrNull()?.let { return it.coerceAtLeast(0) }
        val parts = clean.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty() }
            .getOrDefault("")
}
