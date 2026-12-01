package com.elfred434.loadtify.data.remote

import android.util.Xml
import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.PodcastEpisode
import com.elfred434.loadtify.model.PodcastShow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLEncoder

/**
 * Port of Downtify's `downtify/podcasts.py`:
 * Podcast search via Apple iTunes directory + RSS feed episode parser.
 */
object PodcastRepository {

    suspend fun searchPodcasts(query: String, limit: Int = 18): List<PodcastShow> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val enc = URLEncoder.encode(query.trim(), "UTF-8")
        val raw = HttpClients.getText("https://itunes.apple.com/search?term=$enc&media=podcast&entity=podcast&limit=$limit")
            ?: return@withContext emptyList()

        val arr = runCatching {
            HttpClients.json.parseToJsonElement(raw).jsonObject["results"] as? JsonArray
        }.getOrNull() ?: return@withContext emptyList()

        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val feedUrl = obj.str("feedUrl")
            val title = obj.str("collectionName").ifBlank { obj.str("trackName") }
            if (feedUrl.isBlank() || title.isBlank()) return@mapNotNull null
            PodcastShow(
                id = obj.str("collectionId").ifBlank { feedUrl },
                title = title,
                author = obj.str("artistName"),
                feedUrl = feedUrl,
                artworkUrl = ArtworkUrls.upgradeToHighRes(
                    obj.str("artworkUrl600").ifBlank { obj.str("artworkUrl100") },
                    800
                ),
                episodeCount = obj.int("trackCount")
            )
        }
    }

    suspend fun fetchEpisodes(
        feedUrl: String,
        fallbackShowTitle: String = "",
        fallbackArtwork: String = "",
        limit: Int = 40
    ): Pair<PodcastShow, List<PodcastEpisode>>? = withContext(Dispatchers.IO) {
        val xml = HttpClients.getText(feedUrl) ?: return@withContext null
        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))

            var showTitle = fallbackShowTitle
            var showAuthor = ""
            var showDesc = ""
            var showArt = fallbackArtwork

            val episodes = mutableListOf<PodcastEpisode>()
            var inItem = false
            var epTitle = ""
            var epGuid = ""
            var epAudioUrl = ""
            var epPubDate = ""
            var epDesc = ""
            var epDuration = 0

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && episodes.size < limit) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.lowercase()
                        if (tag == "item") {
                            inItem = true
                            epTitle = ""
                            epGuid = ""
                            epAudioUrl = ""
                            epPubDate = ""
                            epDesc = ""
                            epDuration = 0
                        } else if (!inItem) {
                            when (tag) {
                                "title" -> if (showTitle.isBlank()) showTitle = parser.nextText().trim()
                                "itunes:author", "author" -> if (showAuthor.isBlank()) showAuthor = parser.nextText().trim()
                                "description", "itunes:summary" -> if (showDesc.isBlank()) showDesc = stripHtml(parser.nextText())
                                "itunes:image" -> {
                                    val href = parser.getAttributeValue(null, "href").orEmpty()
                                    if (href.isNotBlank() && showArt.isBlank()) showArt = href
                                }
                            }
                        } else {
                            when (tag) {
                                "title" -> epTitle = parser.nextText().trim()
                                "guid" -> epGuid = parser.nextText().trim()
                                "pubdate" -> epPubDate = parser.nextText().trim().take(16)
                                "description", "itunes:summary" -> if (epDesc.isBlank()) epDesc = stripHtml(parser.nextText())
                                "itunes:duration" -> epDuration = parseRssDuration(parser.nextText().trim())
                                "enclosure" -> {
                                    val urlAttr = parser.getAttributeValue(null, "url").orEmpty()
                                    if (urlAttr.isNotBlank()) epAudioUrl = urlAttr
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.equals("item", ignoreCase = true) && inItem) {
                            inItem = false
                            if (epTitle.isNotBlank() && epAudioUrl.isNotBlank()) {
                                episodes += PodcastEpisode(
                                    guid = epGuid.ifBlank { epAudioUrl },
                                    showTitle = showTitle,
                                    showArtworkUrl = showArt,
                                    title = epTitle,
                                    audioUrl = epAudioUrl,
                                    pubDate = epPubDate,
                                    durationSec = epDuration,
                                    description = epDesc.take(280)
                                )
                            }
                        }
                    }
                }
                event = parser.next()
            }

            val show = PodcastShow(
                id = feedUrl,
                title = showTitle.ifBlank { "Podcast" },
                author = showAuthor,
                feedUrl = feedUrl,
                artworkUrl = showArt,
                description = showDesc.take(400),
                episodeCount = episodes.size
            )
            show to episodes
        }.getOrNull()
    }

    private fun parseRssDuration(raw: String): Int {
        raw.toIntOrNull()?.let { return it }
        val parts = raw.split(":").map { it.toIntOrNull() ?: 0 }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            else -> 0
        }
    }

    private fun stripHtml(html: String): String =
        html.replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content?.takeUnless { it == "null" }.orEmpty()
    private fun JsonObject.int(key: String): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: 0
}
