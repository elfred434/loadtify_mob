package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * Port of Downtify v3.14.0's `GET /api/url/resolve` + `downtify/apple_music.py` + `downtify/library_import.py`:
 * - Extracts the first supported music URL from shared Android text (`Intent.ACTION_SEND`)
 * - Resolves Spotify, Deezer, YouTube, YouTube Music, SoundCloud, and Apple Music URLs
 * - Parses Exportify / Soundiiz / TuneMyMusic `.csv` playlist exports into a `ResolvedLink(PLAYLIST)`
 */
object UrlAndCsvResolver {

    private val URL_EXTRACTOR_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val YT_LIST_PARAM_REGEX = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
    private val YT_BROWSE_REGEX = Regex("""music\.youtube\.com/browse/(MPREb_[A-Za-z0-9_-]+|VL[A-Za-z0-9_-]+|UC[A-Za-z0-9_-]+)""")
    private val APPLE_TITLE_REGEX = Regex("""<meta\s+property=["']og:title["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val APPLE_IMAGE_REGEX = Regex("""<meta\s+property=["']og:image["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    fun extractMusicUrl(rawSharedText: String): String {
        val trimmed = rawSharedText.trim()
        if (trimmed.startsWith("spotify:", ignoreCase = true)) return trimmed
        return URL_EXTRACTOR_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']') ?: trimmed
    }

    suspend fun resolveUrl(rawInput: String): Result<ResolvedLink> = withContext(Dispatchers.IO) {
        runCatching {
            val url = extractMusicUrl(rawInput)
            require(url.isNotBlank()) { "Veuillez coller un lien musical valide." }

            // 1. Spotify
            if (SpotifyClient.isSpotifyUrl(url)) {
                return@runCatching SpotifyClient.resolve(url)
                    ?: error("Impossible de résoudre ce lien Spotify.")
            }

            // 2. Deezer
            if (DeezerClient.isDeezerUrl(url)) {
                return@runCatching DeezerClient.resolve(url)
                    ?: error("Impossible de résoudre ce lien Deezer.")
            }

            // 3. YouTube & YouTube Music
            if (isYouTubeFamilyUrl(url)) {
                return@runCatching resolveYouTubeUrl(url)
                    ?: error("Impossible de résoudre ce lien YouTube / YouTube Music.")
            }

            // 4. SoundCloud
            if (url.contains("soundcloud.com/", ignoreCase = true) || url.contains("on.soundcloud.com/", ignoreCase = true)) {
                return@runCatching resolveSoundCloudUrl(url)
                    ?: error("Impossible de résoudre ce lien SoundCloud.")
            }

            // 5. Apple Music
            if (url.contains("music.apple.com/", ignoreCase = true)) {
                return@runCatching resolveAppleMusicUrl(url)
                    ?: error("Impossible de résoudre ce lien Apple Music.")
            }

            error("Plateforme non reconnue. Liens pris en charge : Spotify, YouTube Music, YouTube, Deezer, SoundCloud, Apple Music.")
        }
    }

    private fun isYouTubeFamilyUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("youtube.com/") ||
            lower.contains("youtu.be/") ||
            lower.contains("music.youtube.com/")
    }

    private suspend fun resolveYouTubeUrl(url: String): ResolvedLink? {
        YT_BROWSE_REGEX.find(url)?.groupValues?.get(1)?.let { browseId ->
            when {
                browseId.startsWith("MPREb_") -> {
                    val alb = YouTubeMusicClient.getAlbum(browseId) ?: return null
                    return ResolvedLink(
                        kind = LinkKind.ALBUM,
                        provider = "ytmusic",
                        id = browseId,
                        title = alb.name,
                        subtitle = alb.artist,
                        coverUrl = alb.coverUrl,
                        sourceUrl = url,
                        releaseYear = alb.year,
                        releaseKind = alb.releaseKind,
                        tracks = alb.tracks
                    )
                }
                browseId.startsWith("UC") -> {
                    val art = YouTubeMusicClient.getArtist(browseId) ?: return null
                    return ResolvedLink(
                        kind = LinkKind.ARTIST,
                        provider = "ytmusic",
                        id = browseId,
                        title = art.name,
                        subtitle = "${art.releases.size} sorties",
                        coverUrl = art.photoUrl,
                        sourceUrl = url,
                        tracks = art.topSongs,
                        albums = art.releases,
                        relatedArtists = art.relatedArtists
                    )
                }
                else -> {
                    val pl = YouTubeMusicClient.getPlaylist(browseId) ?: return null
                    return ResolvedLink(
                        kind = LinkKind.PLAYLIST,
                        provider = "ytmusic",
                        id = browseId,
                        title = pl.first,
                        sourceUrl = url,
                        tracks = pl.second
                    )
                }
            }
        }

        val listId = YT_LIST_PARAM_REGEX.find(url)?.groupValues?.get(1).orEmpty()
        val videoId = SongIdentity.extractYoutubeVideoId(url)

        if (listId.isNotBlank() && (url.contains("/playlist", ignoreCase = true) || videoId.isBlank())) {
            if (listId.startsWith("OLAK5uy_")) {
                val pl = YouTubeMusicClient.getPlaylist(listId)
                if (pl != null) {
                    return ResolvedLink(
                        kind = LinkKind.ALBUM,
                        provider = "ytmusic",
                        id = listId,
                        title = pl.first,
                        coverUrl = pl.second.firstOrNull()?.coverUrl.orEmpty(),
                        sourceUrl = url,
                        tracks = pl.second
                    )
                }
            }
            val pl = YouTubeMusicClient.getPlaylist(listId)
            if (pl != null) {
                return ResolvedLink(
                    kind = LinkKind.PLAYLIST,
                    provider = "ytmusic",
                    id = listId,
                    title = pl.first,
                    sourceUrl = url,
                    tracks = pl.second
                )
            }
        }

        if (videoId.length == 11) {
            val ytmMatch = YouTubeMusicClient.searchSongs(videoId, limit = 3)
                .firstOrNull { it.youtubeVideoId == videoId }
            if (ytmMatch != null) {
                return ResolvedLink(
                    kind = LinkKind.TRACK,
                    provider = "ytmusic",
                    id = videoId,
                    title = ytmMatch.title,
                    subtitle = ytmMatch.artistLine,
                    coverUrl = ytmMatch.coverUrl,
                    sourceUrl = url,
                    tracks = listOf(ytmMatch)
                )
            }

            // Fallback to YouTube oEmbed for regular YouTube videos
            val enc = URLEncoder.encode("https://www.youtube.com/watch?v=$videoId", "UTF-8")
            val oembedRaw = HttpClients.getText("https://www.youtube.com/oembed?url=$enc&format=json")
            val obj = oembedRaw?.let { runCatching { HttpClients.json.parseToJsonElement(it).jsonObject }.getOrNull() }
            val rawTitle = obj?.get("title")?.jsonPrimitive?.content.orEmpty().ifBlank { "YouTube Audio" }
            val author = obj?.get("author_name")?.jsonPrimitive?.content.orEmpty()
                .removeSuffix(" - Topic").trim()
            val thumb = obj?.get("thumbnail_url")?.jsonPrimitive?.content.orEmpty()

            val song = CatalogSong(
                id = "yt:$videoId",
                title = rawTitle,
                artists = listOfNotNull(author.takeIf { it.isNotBlank() }),
                coverUrl = thumb,
                sourceUrl = "https://www.youtube.com/watch?v=$videoId",
                youtubeVideoId = videoId,
                releaseKind = ReleaseKind.SINGLE
            )
            return ResolvedLink(
                kind = LinkKind.TRACK,
                provider = "youtube",
                id = videoId,
                title = song.title,
                subtitle = song.artistLine,
                coverUrl = song.coverUrl,
                sourceUrl = song.sourceUrl,
                releaseKind = ReleaseKind.SINGLE,
                tracks = listOf(song)
            )
        }
        return null
    }

    private suspend fun resolveSoundCloudUrl(rawUrl: String): ResolvedLink? {
        val resolved = if (rawUrl.contains("on.soundcloud.com/", ignoreCase = true)) {
            HttpClients.resolveRedirectUrl(rawUrl)
        } else {
            rawUrl
        }
        val enc = URLEncoder.encode(resolved, "UTF-8")
        val oembed = HttpClients.getText("https://soundcloud.com/oembed?format=json&url=$enc") ?: return null
        val obj = runCatching { HttpClients.json.parseToJsonElement(oembed).jsonObject }.getOrNull() ?: return null
        val fullTitle = obj["title"]?.jsonPrimitive?.content.orEmpty().trim()
        val author = obj["author_name"]?.jsonPrimitive?.content.orEmpty().trim()
        val thumb = obj["thumbnail_url"]?.jsonPrimitive?.content.orEmpty()
            .replace("-t500x500", "-t1080x1080")
        val cleanTitle = fullTitle.substringBefore(" by $author").trim().ifBlank { fullTitle }

        val song = CatalogSong(
            id = "sc:${resolved.hashCode()}",
            title = cleanTitle,
            artists = listOfNotNull(author.takeIf { it.isNotBlank() }),
            coverUrl = thumb,
            sourceUrl = resolved,
            releaseKind = ReleaseKind.SINGLE
        )
        return ResolvedLink(
            kind = LinkKind.TRACK,
            provider = "soundcloud",
            id = song.id,
            title = song.title,
            subtitle = song.artistLine,
            coverUrl = thumb,
            sourceUrl = resolved,
            releaseKind = ReleaseKind.SINGLE,
            tracks = listOf(song)
        )
    }

    private suspend fun resolveAppleMusicUrl(url: String): ResolvedLink? {
        val html = HttpClients.getText(url) ?: return null
        val ogTitle = APPLE_TITLE_REGEX.find(html)?.groupValues?.get(1)
            ?.replace("&amp;", "&")?.replace("&#x27;", "'").orEmpty()
        val ogImage = ArtworkUrls.upgradeToHighRes(
            APPLE_IMAGE_REGEX.find(html)?.groupValues?.get(1).orEmpty(),
            1200
        )
        if (ogTitle.isBlank()) return null

        // Match title + artist against YouTube Music or Deezer
        val cleanedSearch = ogTitle
            .replace(" on Apple Music", "", ignoreCase = true)
            .replace(" sur Apple Music", "", ignoreCase = true)
            .replace(" par ", " ")
            .replace(" by ", " ")
            .trim()

        if (url.contains("/album/", ignoreCase = true) && !url.contains("?i=")) {
            val alb = YouTubeMusicClient.searchAlbums(cleanedSearch, limit = 3).firstOrNull()
                ?.let { YouTubeMusicClient.getAlbum(it.id) }
            if (alb != null && alb.tracks.isNotEmpty()) {
                return ResolvedLink(
                    kind = LinkKind.ALBUM,
                    provider = "apple_music",
                    id = alb.id,
                    title = alb.name,
                    subtitle = alb.artist,
                    coverUrl = ogImage.ifBlank { alb.coverUrl },
                    sourceUrl = url,
                    releaseYear = alb.year,
                    releaseKind = alb.releaseKind,
                    tracks = alb.tracks
                )
            }
        }

        val song = YouTubeMusicClient.searchSongs(cleanedSearch, limit = 3).firstOrNull() ?: return null
        return ResolvedLink(
            kind = LinkKind.TRACK,
            provider = "apple_music",
            id = song.id,
            title = song.title,
            subtitle = song.artistLine,
            coverUrl = ogImage.ifBlank { song.coverUrl },
            sourceUrl = url,
            tracks = listOf(song.copy(coverUrl = ogImage.ifBlank { song.coverUrl }))
        )
    }

    /**
     * Port of Downtify's `downtify/library_import.py`:
     * Parses Exportify, Soundiiz, and TuneMyMusic CSV playlist files.
     */
    fun parsePlaylistCsv(csvContent: String, fallbackPlaylistName: String = "Import CSV"): Result<ResolvedLink> =
        runCatching {
            val lines = csvContent
                .removePrefix("\uFEFF")
                .lineSequence()
                .map { it.trimEnd('\r') }
                .filter { it.isNotBlank() }
                .toList()
            require(lines.size >= 2) { "Le fichier CSV est vide ou ne contient aucun titre." }

            val delimiter = if (lines.first().count { it == ';' } > lines.first().count { it == ',' }) ';' else ','
            val header = splitCsvLine(lines.first(), delimiter).map { it.trim().lowercase() }

            fun colIndex(vararg candidates: String): Int =
                header.indexOfFirst { col -> candidates.any { col == it || col.contains(it) } }

            val titleIdx = colIndex("track name", "title", "titre", "song")
            val artistIdx = colIndex("artist name(s)", "artist name", "artists", "artist", "artiste")
            val albumIdx = colIndex("album name", "album")
            val uriIdx = colIndex("track uri", "spotify id", "spotify uri", "uri")
            val durationMsIdx = colIndex("duration (ms)", "duration_ms")
            val durationSecIdx = colIndex("duration", "length")
            val isrcIdx = colIndex("isrc")
            val releaseIdx = colIndex("release date", "year")

            require(titleIdx >= 0) { "Colonne Titre ('Track Name' / 'Title') introuvable dans ce CSV." }

            val songs = lines.drop(1).mapIndexedNotNull { idx, rawLine ->
                val cols = splitCsvLine(rawLine, delimiter)
                val title = cols.getOrNull(titleIdx)?.trim().orEmpty()
                if (title.isBlank()) return@mapIndexedNotNull null

                val rawArtist = if (artistIdx >= 0) cols.getOrNull(artistIdx)?.trim().orEmpty() else ""
                val artists = rawArtist.split(";", ",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

                val album = if (albumIdx >= 0) cols.getOrNull(albumIdx)?.trim().orEmpty() else ""
                val rawUri = if (uriIdx >= 0) cols.getOrNull(uriIdx)?.trim().orEmpty() else ""
                val spId = SongIdentity.extractSpotifyTrackId(rawUri)
                val durSec = when {
                    durationMsIdx >= 0 -> ((cols.getOrNull(durationMsIdx)?.toLongOrNull() ?: 0L) / 1000.0).roundToInt()
                    durationSecIdx >= 0 -> cols.getOrNull(durationSecIdx)?.toIntOrNull() ?: 0
                    else -> 0
                }
                val isrc = if (isrcIdx >= 0) SongIdentity.normalizeIsrc(cols.getOrNull(isrcIdx)) else ""
                val year = if (releaseIdx >= 0) cols.getOrNull(releaseIdx)?.trim()?.take(4).orEmpty() else ""

                CatalogSong(
                    id = spId.ifBlank { "csv_${idx}_${SongIdentity.buildKey(rawArtist, title)}" },
                    spotifyId = spId,
                    title = title,
                    artists = artists,
                    albumName = album,
                    albumArtist = artists.firstOrNull().orEmpty(),
                    durationSec = durSec,
                    releaseYear = year.takeIf { it.length == 4 }.orEmpty(),
                    isrc = isrc,
                    sourceUrl = if (spId.isNotBlank()) "https://open.spotify.com/track/$spId" else ""
                )
            }

            require(songs.isNotEmpty()) { "Aucun titre valide trouvé dans ce fichier CSV." }

            ResolvedLink(
                kind = LinkKind.PLAYLIST,
                provider = "csv",
                id = "csv:${fallbackPlaylistName.hashCode()}",
                title = fallbackPlaylistName.removeSuffix(".csv").trim().ifBlank { "Import CSV" },
                subtitle = "Exportify / Soundiiz / TuneMyMusic (${songs.size} titres)",
                sourceUrl = "",
                tracks = songs
            )
        }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    result += sb.toString()
                    sb.clear()
                }
                else -> sb.append(c)
            }
            i++
        }
        result += sb.toString()
        return result
    }
}
