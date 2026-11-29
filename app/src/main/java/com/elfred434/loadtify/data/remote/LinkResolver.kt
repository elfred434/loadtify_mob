package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedTrack
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Unified resolver that handles:
 * - Spotify links (track, album, playlist, artist, short links)
 * - Deezer links (track, album, playlist, artist, short links)
 * - YouTube / YouTube Music / SoundCloud links (single & playlists via yt-dlp)
 * - Shared text containing an embedded URL
 */
object LinkResolver {

    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val DIRECT_MEDIA_HOST_REGEX = Regex(
        """https?://(?:(?:www\.|m\.|music\.)?youtube\.com|youtu\.be|(?:www\.|m\.|on\.)?soundcloud\.com)/.+""",
        RegexOption.IGNORE_CASE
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
            DIRECT_MEDIA_HOST_REGEX.matches(url)
    }

    suspend fun resolveLink(
        rawInput: String,
        cacheDir: File? = null,
        ensureYtDlpReady: suspend () -> Unit = {}
    ): ResolvedCollection {
        val url = extractUrlOrNull(rawInput)
            ?: throw IllegalArgumentException("Aucune URL valide trouvée")

        return when {
            SpotifyResolver.isSpotifyUrl(url) -> SpotifyResolver.resolve(url)
            DeezerApi.isDeezerUrl(url) -> DeezerApi.resolveUrl(url)
            DIRECT_MEDIA_HOST_REGEX.matches(url) -> {
                ensureYtDlpReady()
                resolveWithYtDlp(url, cacheDir)
            }
            else -> throw IllegalArgumentException("Plateforme non supportée : $url")
        }
    }

    private suspend fun resolveWithYtDlp(url: String, cacheDir: File?): ResolvedCollection =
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
                val tracks = lines.mapIndexedNotNull { idx, line ->
                    val obj = runCatching {
                        HttpClients.json.parseToJsonElement(line).jsonObject
                    }.getOrNull() ?: return@mapIndexedNotNull null
                    val pTitle = obj.str("playlist_title")
                    if (pTitle.isNotBlank()) playlistTitle = pTitle
                    val vid = obj.str("id")
                    val title = obj.str("title")
                    if (title.isBlank()) return@mapIndexedNotNull null
                    val uploader = obj.str("channel").ifBlank { obj.str("uploader") }
                        .removeSuffix(" - Topic").ifBlank { "YouTube" }
                    val dur = obj.int("duration") ?: 0
                    val webpage = obj.str("url").let { u ->
                        if (u.startsWith("http")) u else "https://www.youtube.com/watch?v=$vid"
                    }
                    val thumb = if (vid.isNotBlank()) {
                        "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                    } else ""
                    ResolvedTrack(
                        id = "yt:${vid.ifBlank { idx.toString() }}",
                        source = "youtube",
                        title = title,
                        artist = uploader,
                        // Leave album blank on playlist items so DownloadEngine resolves
                        // each song's genuine single/album release & square artwork!
                        album = "",
                        albumArtist = uploader,
                        durationSec = dur,
                        trackNumber = 0,
                        coverUrl = thumb,
                        directMediaUrl = webpage,
                        sourceUrl = webpage
                    )
                }
                ResolvedCollection(
                    kind = "playlist",
                    title = playlistTitle,
                    subtitle = "YouTube Music",
                    coverUrl = tracks.firstOrNull()?.coverUrl.orEmpty(),
                    source = "YouTube",
                    sourceUrl = url,
                    tracks = tracks
                )
            } else {
                val req = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--dump-json")
                    addOption("--no-check-certificates")
                    addOption("--remote-components", "ejs:github")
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
                val track = ResolvedTrack(
                    id = "${sourceLabel.lowercase()}:$videoId",
                    source = sourceLabel.lowercase(),
                    title = rawTitle,
                    artist = cleanArtist,
                    album = info.str("album").trim(),
                    albumArtist = cleanArtist,
                    durationSec = info.int("duration") ?: 0,
                    releaseYear = info.str("upload_date").take(4),
                    coverUrl = thumb,
                    directMediaUrl = url,
                    sourceUrl = url
                )
                ResolvedCollection(
                    kind = "track",
                    title = track.title,
                    subtitle = track.artist,
                    coverUrl = thumb,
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
