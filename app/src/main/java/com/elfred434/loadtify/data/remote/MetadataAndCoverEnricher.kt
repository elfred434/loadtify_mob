package com.elfred434.loadtify.data.remote

import android.graphics.BitmapFactory
import com.elfred434.loadtify.model.ArtworkPreference
import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Direct Kotlin port of Downtify v3.14.0's `downtify/cover_sources.py` + `downloader.py` `_enrich_metadata`:
 * 1. Enriches missing album, trackNumber, discNumber, releaseYear, ISRC & ReleaseKind across
 *    YouTube Music Album Browse (`MPREb_...`), Deezer, iTunes, and Spotify.
 * 2. Downloads candidate release covers in parallel, measures their real pixel short-side
 *    (`BitmapFactory.Options.inJustDecodeBounds`), and picks the sharpest square release cover
 *    (1200x1200 YouTube Music / iTunes, 1000x1000 Deezer, 640x640 Spotify) — NEVER a playlist cover!
 */
object MetadataAndCoverEnricher {

    data class EnrichedReleaseResult(
        val song: CatalogSong,
        val coverBytes: ByteArray?,
        val coverUrl: String,
        val coverWidthPx: Int
    )

    private data class MeasuredCover(
        val source: ArtworkPreference,
        val url: String,
        val bytes: ByteArray,
        val shortSidePx: Int
    )

    suspend fun enrichSongAndFetchBestCover(
        inputSong: CatalogSong,
        ytmMatch: YouTubeMusicClient.AudioMatch?,
        preference: ArtworkPreference
    ): EnrichedReleaseResult = coroutineScope {
        var song = inputSong
        if (ArtworkUrls.isNonReleaseCoverUrl(song.coverUrl)) {
            song = song.copy(coverUrl = "")
        }

        // Launch iTunes, Deezer & YTM Album Browse lookups concurrently
        val itunesDef = async(Dispatchers.IO) { ItunesClient.lookupTrack(song, sizePx = 1200) }
        val deezerDef = async(Dispatchers.IO) {
            DeezerClient.searchSongs("${song.primaryArtist} ${song.title}".trim(), limit = 5)
                .firstOrNull { cand ->
                    SongIdentity.titleKey(cand.title) == SongIdentity.titleKey(song.title) &&
                        (song.primaryArtist.isBlank() ||
                            SongIdentity.primaryArtistToken(cand.primaryArtist) == SongIdentity.primaryArtistToken(song.primaryArtist))
                }
        }
        val ytmAlbumDef = async(Dispatchers.IO) {
            val browseId = ytmMatch?.albumBrowseId?.takeIf { it.startsWith("MPREb_") }
                ?: song.albumId.takeIf { it.startsWith("MPREb_") }
                ?: ""
            if (browseId.isNotBlank()) YouTubeMusicClient.getAlbum(browseId) else null
        }

        val itunes = itunesDef.await()
        val deezer = deezerDef.await()
        val ytmAlbum = ytmAlbumDef.await()

        val ytmAlbumTrack = ytmAlbum?.tracks?.firstOrNull {
            (ytmMatch != null && it.youtubeVideoId == ytmMatch.videoId) ||
                SongIdentity.titleKey(it.title) == SongIdentity.titleKey(song.title)
        }

        val resolvedAlbum = listOf(
            song.albumName,
            ytmAlbum?.name.orEmpty(),
            ytmMatch?.albumName.orEmpty(),
            itunes?.albumName.orEmpty(),
            deezer?.albumName.orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedAlbumArtist = listOf(
            song.albumArtist,
            ytmAlbum?.artist.orEmpty(),
            itunes?.albumArtist.orEmpty(),
            deezer?.albumArtist.orEmpty(),
            song.primaryArtist
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedTrackNumber = listOf(
            song.trackNumber,
            ytmAlbumTrack?.trackNumber ?: 0,
            itunes?.trackNumber ?: 0,
            deezer?.trackNumber ?: 0
        ).firstOrNull { it > 0 } ?: 0

        val resolvedDiscNumber = listOf(
            song.discNumber.takeIf { it > 1 } ?: 0,
            itunes?.discNumber ?: 0,
            deezer?.discNumber ?: 0
        ).firstOrNull { it > 0 } ?: 1

        val resolvedYear = listOf(
            song.releaseYear,
            ytmAlbum?.year.orEmpty(),
            itunes?.releaseYear.orEmpty(),
            deezer?.releaseYear.orEmpty()
        ).firstOrNull { it.length == 4 }.orEmpty()

        val resolvedIsrc = listOf(
            song.isrc,
            deezer?.isrc.orEmpty()
        ).map { SongIdentity.normalizeIsrc(it) }.firstOrNull { it.isNotBlank() }.orEmpty()

        val resolvedKind = when {
            song.releaseKind != ReleaseKind.SINGLE && song.albumName.isNotBlank() -> song.releaseKind
            ytmAlbum != null -> ytmAlbum.releaseKind
            itunes != null -> itunes.releaseKind
            deezer != null -> deezer.releaseKind
            else -> ReleaseKind.fromCode(null, albumTitle = resolvedAlbum, trackTitle = song.title)
        }

        // Candidate release cover URLs (strictly excluding playlist mosaics & artist portraits)
        val candidateUrls = linkedMapOf<ArtworkPreference, String>()
        val ytmCover = listOf(
            ytmAlbum?.coverUrl.orEmpty(),
            ytmMatch?.coverUrl.orEmpty(),
            if (song.coverUrl.contains("googleusercontent.com")) song.coverUrl else ""
        ).firstOrNull { it.isNotBlank() && !ArtworkUrls.isNonReleaseCoverUrl(it) }
        if (!ytmCover.isNullOrBlank()) {
            candidateUrls[ArtworkPreference.YOUTUBE_MUSIC] = ArtworkUrls.upgradeToHighRes(ytmCover, 1200)
        }
        if (!itunes?.artworkUrl.isNullOrBlank() && !ArtworkUrls.isNonReleaseCoverUrl(itunes?.artworkUrl)) {
            candidateUrls[ArtworkPreference.ITUNES] = ArtworkUrls.upgradeToHighRes(itunes?.artworkUrl, 1200)
        }
        if (!deezer?.coverUrl.isNullOrBlank() && !ArtworkUrls.isNonReleaseCoverUrl(deezer?.coverUrl)) {
            candidateUrls[ArtworkPreference.DEEZER] = ArtworkUrls.upgradeToHighRes(deezer?.coverUrl, 1000)
        }
        val spotifyCover = song.coverUrl.takeIf { it.isNotBlank() && !ArtworkUrls.isNonReleaseCoverUrl(it) }
        if (!spotifyCover.isNullOrBlank()) {
            candidateUrls[ArtworkPreference.SPOTIFY] = ArtworkUrls.upgradeToHighRes(spotifyCover, 640)
        }

        val measured = fetchCandidates(candidateUrls, preference)
        val chosen = when {
            preference != ArtworkPreference.HIGHEST ->
                measured.firstOrNull { it.source == preference } ?: measured.maxByOrNull { it.shortSidePx }
            else -> measured.maxByOrNull { it.shortSidePx }
        }

        val finalCoverUrl = chosen?.url
            ?: candidateUrls.values.firstOrNull().orEmpty()

        val enrichedSong = song.copy(
            albumName = resolvedAlbum,
            albumArtist = resolvedAlbumArtist,
            trackNumber = resolvedTrackNumber,
            discNumber = resolvedDiscNumber,
            releaseYear = resolvedYear,
            isrc = resolvedIsrc,
            coverUrl = finalCoverUrl,
            releaseKind = resolvedKind
        )

        EnrichedReleaseResult(
            song = enrichedSong,
            coverBytes = chosen?.bytes,
            coverUrl = finalCoverUrl,
            coverWidthPx = chosen?.shortSidePx ?: 0
        )
    }

    private suspend fun fetchCandidates(
        urls: Map<ArtworkPreference, String>,
        preference: ArtworkPreference
    ): List<MeasuredCover> = coroutineScope {
        if (urls.isEmpty()) return@coroutineScope emptyList()

        // If the user explicitly chose one provider and we have its URL, try it first to save bandwidth
        if (preference != ArtworkPreference.HIGHEST) {
            urls[preference]?.let { preferredUrl ->
                downloadAndMeasure(preference, preferredUrl)?.let { return@coroutineScope listOf(it) }
            }
        }

        urls.map { (src, url) ->
            async(Dispatchers.IO) { downloadAndMeasure(src, url) }
        }.mapNotNull { it.await() }
    }

    private suspend fun downloadAndMeasure(source: ArtworkPreference, url: String): MeasuredCover? =
        withContext(Dispatchers.IO) {
            val bytes = HttpClients.getBytes(url) ?: return@withContext null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            val shortSide = minOf(opts.outWidth, opts.outHeight)
            if (shortSide <= 0) return@withContext null
            MeasuredCover(source = source, url = url, bytes = bytes, shortSidePx = shortSide)
        }
}
