package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.net.URLEncoder

/**
 * Unified, sub-second link resolver for:
 * - Spotify links (track, album, playlist, artist, short links)
 * - Deezer links (track, album, playlist, artist, short links)
 * - YouTube / YouTube Music / SoundCloud links (playlists via fast InnerTube API,
 *   single tracks via fast oEmbed + catalog enrichment, yt-dlp fallback)
 */
object LinkResolver {

    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val DIRECT_MEDIA_HOST_REGEX = Regex(
        """https?://(?:(?:www\.|m\.|music\.)?youtube\.com|youtu\.be|(?:www\.|m\.|on\.)?soundcloud\.com)/.+""",
        RegexOption.IGNORE_CASE
    )
    private val YT_VIDEO_ID_REGEX = Regex(
        """(?:[?&]v=|youtu\.be/|/shorts/)([A-Za-z0-9_-]{11})"""
    )
    private val YT_LIST_ID_REGEX = Regex(
        """[?&]list=([A-Za-z0-9_-]+)"""
    )
    private val YT_BROWSE_ID_REGEX = Regex(
        """/browse/(MPREb_[A-Za-z0-9_-]+|VL[A-Za-z0-9_-]+|UC[A-Za-z0-9_-]+)"""
    )
    private val YT_CHANNEL_ID_REGEX = Regex(
        """/channel/(UC[A-Za-z0-9_-]+)"""
    )

    fun extractUrlOrNull(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.startsWith("spotify:")) return trimmed
        return URL_EXTRACT_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']')
    }

    fun looksLikeSupportedLink(input: String): Boolean {
        val url = extractUrlOrNull(input) ?: return false
        return SpotifyResolver.isSpotifyUrl(url) ||
            DeezerApi.isDeezerUrl(url) ||
            GeniusClient.isGeniusUrl(url) ||
            DIRECT_MEDIA_HOST_REGEX.matches(url)
    }

    suspend fun resolveLink(
        rawInput: String,
        cacheDir: File? = null,
        ensureYtDlpReady: suspend () -> Unit = {}
    ): ResolvedCollection {
        val url = extractUrlOrNull(rawInput)
            ?: throw IllegalArgumentException("Aucune URL valide trouvée")

        val rawCollection = when {
            SpotifyResolver.isSpotifyUrl(url) -> SpotifyResolver.resolve(url)
            DeezerApi.isDeezerUrl(url) -> DeezerApi.resolveUrl(url)
            GeniusClient.isGeniusUrl(url) -> resolveGeniusUrl(url)
            DIRECT_MEDIA_HOST_REGEX.matches(url) -> resolveDirectMediaFast(url, cacheDir, ensureYtDlpReady)
            else -> throw IllegalArgumentException("Plateforme non supportée : $url")
        }

        // Hard guarantee: individual tracks in playlists/artists NEVER inherit playlist/mosaic covers
        return if (rawCollection.kind == "playlist" || rawCollection.kind == "artist") {
            rawCollection.copy(
                tracks = rawCollection.tracks.map { t ->
                    if (ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(t.coverUrl)) {
                        t.copy(coverUrl = "")
                    } else t
                }
            )
        } else {
            rawCollection
        }
    }

    private suspend fun resolveGeniusUrl(url: String): ResolvedCollection = withContext(Dispatchers.IO) {
        val page = GeniusClient.resolveGeniusSongUrl(url)
        val slugFallback = url.substringAfterLast("/").removeSuffix("-lyrics").replace("-", " ").trim()
        val query = if (page != null && (page.artist.isNotBlank() || page.title.isNotBlank())) {
            "${page.artist} ${page.title}".trim()
        } else {
            slugFallback
        }
        val dzHit = runCatching { DeezerApi.searchTracks(query, limit = 4) }.getOrDefault(emptyList()).firstOrNull()
        val baseTrack = dzHit ?: ResolvedTrack(
            id = "genius:${url.hashCode()}",
            source = "genius",
            title = page?.title?.ifBlank { slugFallback } ?: slugFallback,
            artist = page?.artist.orEmpty(),
            coverUrl = page?.coverUrl.orEmpty(),
            sourceUrl = url
        )
        val enriched = runCatching {
            AlbumAffiliationResolver.enrichTrackWithParentAlbum(baseTrack)
        }.getOrDefault(baseTrack)

        ResolvedCollection(
            kind = "track",
            title = enriched.title,
            subtitle = listOfNotNull(
                enriched.artist.takeIf { it.isNotBlank() },
                enriched.album.takeIf { it.isNotBlank() }
            ).joinToString(" · "),
            coverUrl = enriched.coverUrl.ifBlank { page?.coverUrl.orEmpty() },
            source = "genius",
            sourceUrl = url,
            releaseYear = enriched.releaseYear,
            tracks = listOf(enriched)
        )
    }

    private suspend fun resolveDirectMediaFast(
        url: String,
        cacheDir: File?,
        ensureYtDlpReady: suspend () -> Unit
    ): ResolvedCollection = withContext(Dispatchers.IO) {
        val isSoundCloud = url.contains("soundcloud.com", ignoreCase = true)
        val videoId = if (!isSoundCloud) YT_VIDEO_ID_REGEX.find(url)?.groupValues?.get(1).orEmpty() else ""
        val channelId = if (!isSoundCloud) {
            YT_CHANNEL_ID_REGEX.find(url)?.groupValues?.get(1)
                ?: YT_BROWSE_ID_REGEX.find(url)?.groupValues?.get(1)?.takeIf { it.startsWith("UC") }
                ?: ""
        } else ""
        val listId = if (!isSoundCloud && channelId.isBlank()) {
            YT_LIST_ID_REGEX.find(url)?.groupValues?.get(1)
                ?: YT_BROWSE_ID_REGEX.find(url)?.groupValues?.get(1)
                ?: ""
        } else ""

        // 0. Fast YouTube / YouTube Music artist channel resolution
        if (channelId.isNotBlank() && videoId.isBlank()) {
            val fastChannel = YouTubeMusicClient.resolveArtistChannelFast(channelId, url)
            if (fastChannel != null && fastChannel.tracks.isNotEmpty()) {
                return@withContext fastChannel
            }
        }

        // 1. Fast ~300ms YouTube / YouTube Music playlist, album, or browse release via InnerTube
        if (listId.isNotBlank() && videoId.isBlank()) {
            val fastPlaylist = YouTubeMusicClient.resolvePlaylistFast(listId, url)
            if (fastPlaylist != null && fastPlaylist.tracks.isNotEmpty()) {
                return@withContext fastPlaylist
            }
        }

        // 2. Fast ~250ms single YouTube / YouTube Music track resolution via oEmbed + Deezer/iTunes
        if (videoId.length == 11) {
            val fastSingle = resolveYoutubeVideoFast(videoId, url)
            if (fastSingle != null) return@withContext fastSingle
        }

        // 3. Fallback to yt-dlp for SoundCloud or unusual YouTube URLs
        ensureYtDlpReady()
        resolveWithYtDlpFallback(url, cacheDir)
    }

    private suspend fun resolveYoutubeVideoFast(videoId: String, sourceUrl: String): ResolvedCollection? =
        withContext(Dispatchers.IO) {
            runCatching {
                val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                val oembedUrl = "https://www.youtube.com/oembed?url=${URLEncoder.encode(watchUrl, "UTF-8")}&format=json"
                val req = Request.Builder()
                    .url(oembedUrl)
                    .header("User-Agent", HttpClients.BROWSER_UA)
                    .build()
                val body = HttpClients.okHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    resp.body?.string().orEmpty()
                }
                val info = HttpClients.json.parseToJsonElement(body).jsonObject
                val rawTitle = info.str("title").trim()
                if (rawTitle.isBlank()) return@withContext null
                val rawAuthor = info.str("author_name").removeSuffix(" - Topic").trim()

                var artist = rawAuthor.ifBlank { "Artiste" }
                var title = rawTitle
                if (rawTitle.contains(" - ")) {
                    val left = rawTitle.substringBefore(" - ").trim()
                    val right = rawTitle.substringAfter(" - ").trim()
                    if (left.isNotBlank() && right.isNotBlank()) {
                        artist = left
                        title = right
                    }
                }

                // Enrich with true parent studio album + real 1000x1000 square release cover
                val release = AlbumAffiliationResolver.resolve(artist, title)

                val track = ResolvedTrack(
                    id = "youtube:$videoId",
                    source = "youtube",
                    title = title,
                    artist = artist,
                    album = if (release?.isGenuineAlbum == true) release.albumName else "",
                    albumArtist = release?.albumArtist?.ifBlank { artist } ?: artist,
                    trackNumber = if (release?.isGenuineAlbum == true) release.trackNumber else 0,
                    releaseYear = release?.releaseYear.orEmpty(),
                    coverUrl = release?.coverUrl.orEmpty(),
                    directMediaUrl = watchUrl,
                    sourceUrl = sourceUrl
                )
                ResolvedCollection(
                    kind = "track",
                    title = track.title,
                    subtitle = track.artist,
                    coverUrl = track.coverUrl.ifBlank { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" },
                    source = "YouTube",
                    sourceUrl = sourceUrl,
                    releaseYear = track.releaseYear,
                    tracks = listOf(track)
                )
            }.getOrNull()
        }

    private suspend fun resolveWithYtDlpFallback(url: String, cacheDir: File?): ResolvedCollection =
        withContext(Dispatchers.IO) {
            val isPlaylist = url.contains("list=") && !url.contains("watch?v=")
            if (isPlaylist) {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--flat-playlist")
                    addOption("--dump-json")
                    addOption("--no-check-certificates")
                    addOption("--playlist-end", 150)
                    if (cacheDir != null) addOption("--cache-dir", cacheDir.absolutePath)
                }
                val resp = YoutubeDL.getInstance().execute(req)
                val lines = resp.out.lineSequence().filter { it.trim().startsWith("{") }.toList()
                var playlistTitle = "Playlist YouTube Music"
                val parsed = lines.mapIndexedNotNull { idx, line ->
                    val obj = runCatching {
                        HttpClients.json.parseToJsonElement(line).jsonObject
                    }.getOrNull() ?: return@mapIndexedNotNull null
                    val pTitle = obj.str("playlist_title")
                    if (pTitle.isNotBlank()) playlistTitle = pTitle
                    val vid = obj.str("id")
                    val rawTitle = obj.str("title")
                    if (rawTitle.isBlank()) return@mapIndexedNotNull null
                    val uploader = obj.str("channel").ifBlank { obj.str("uploader") }
                        .removeSuffix(" - Topic").ifBlank { "Artiste" }
                    val artist = if (rawTitle.contains(" - ")) rawTitle.substringBefore(" - ").trim() else uploader
                    val cleanTitle = if (rawTitle.contains(" - ")) rawTitle.substringAfter(" - ").trim() else rawTitle
                    val dur = obj.int("duration") ?: 0
                    val webpage = obj.str("url").let { u ->
                        if (u.startsWith("http")) u else "https://www.youtube.com/watch?v=$vid"
                    }
                    ResolvedTrack(
                        id = "yt:${vid.ifBlank { idx.toString() }}",
                        source = "youtube",
                        title = cleanTitle,
                        artist = artist,
                        album = "",
                        albumArtist = artist,
                        durationSec = dur,
                        trackNumber = 0,
                        coverUrl = "",
                        directMediaUrl = webpage,
                        sourceUrl = webpage
                    )
                }

                val sem = Semaphore(6)
                val enriched = coroutineScope {
                    parsed.map { t ->
                        async(Dispatchers.IO) {
                            sem.withPermit {
                                val dz = DeezerApi.findExactTrackRelease(t.artist, t.title)
                                if (dz != null) {
                                    t.copy(
                                        coverUrl = dz.coverUrl,
                                        album = dz.albumName,
                                        albumArtist = dz.albumArtist.ifBlank { t.albumArtist }
                                    )
                                } else t
                            }
                        }
                    }.awaitAll()
                }

                ResolvedCollection(
                    kind = "playlist",
                    title = playlistTitle,
                    subtitle = "YouTube Music",
                    coverUrl = enriched.firstOrNull()?.coverUrl.orEmpty(),
                    source = "YouTube",
                    sourceUrl = url,
                    tracks = enriched
                )
            } else {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--dump-json")
                    addOption("--no-check-certificates")
                    if (cacheDir != null) addOption("--cache-dir", cacheDir.absolutePath)
                }
                val resp = YoutubeDL.getInstance().execute(req)
                val firstJsonLine = resp.out.lineSequence()
                    .firstOrNull { it.trim().startsWith("{") }
                    ?: throw IllegalStateException("Métadonnées introuvables pour ce lien")
                val info = HttpClients.json.parseToJsonElement(firstJsonLine).jsonObject

                val cleanArtist = info.str("artist")
                    .ifBlank { info.str("channel") }
                    .ifBlank { info.str("uploader") }
                    .removeSuffix(" - Topic")
                    .trim()
                    .ifBlank { "Artiste" }
                val rawTitle = info.str("track")
                    .ifBlank { info.str("title") }
                    .trim()
                    .ifBlank { "Titre Audio" }
                val thumb = info.str("thumbnail")
                val sourceLabel = if (url.contains("soundcloud", ignoreCase = true)) {
                    "SoundCloud"
                } else {
                    "YouTube"
                }
                val videoId = info.str("id").ifBlank { rawTitle.hashCode().toString() }
                val dz = DeezerApi.findExactTrackRelease(cleanArtist, rawTitle)
                val track = ResolvedTrack(
                    id = "${sourceLabel.lowercase()}:$videoId",
                    source = sourceLabel.lowercase(),
                    title = rawTitle,
                    artist = cleanArtist,
                    album = info.str("album").trim().ifBlank { dz?.albumName.orEmpty() },
                    albumArtist = cleanArtist,
                    durationSec = info.int("duration") ?: 0,
                    releaseYear = info.str("upload_date").take(4),
                    coverUrl = dz?.coverUrl?.takeIf { it.isNotBlank() }
                        ?: thumb.takeUnless { ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(it) }.orEmpty(),
                    directMediaUrl = url,
                    sourceUrl = url
                )
                ResolvedCollection(
                    kind = "track",
                    title = track.title,
                    subtitle = track.artist,
                    coverUrl = track.coverUrl.ifBlank { thumb },
                    source = sourceLabel,
                    sourceUrl = url,
                    releaseYear = track.releaseYear,
                    tracks = listOf(track)
                )
            }
        }

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")

    private fun JsonObject.int(key: String): Int? =
        runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()
}
