package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves the **true parent studio Album / EP** that a song belongs to (`isGenuineAlbum = true`),
 * combining Deezer + Apple Music/iTunes in parallel (~300ms) with strict artist-ownership validation:
 * - Example 1: `Chris Grey — HAUNTED` (even when shared from its 2-track Spotify Single or a playlist)
 *   -> Resolved to **`THE CASTLE NEVER FALLS` (Piste 11 / 14, 2024)** (`isGenuineAlbum = true`).
 * - Example 2: `Ninho — Lettre à une femme`
 *   -> Resolved to **`M.I.L.S 3` (17 titres)** (`isGenuineAlbum = true`).
 * - Example 3: `Chris Grey — LOVE OF MY LIFE` (standalone single not on any album)
 *   -> `isGenuineAlbum = false`, `albumName = ""` (classified as `Titre simple`, never a fake album).
 */
object AlbumAffiliationResolver {

    private val cache = ConcurrentHashMap<String, ReleaseArtworkMatch>()

    fun cacheKey(artist: String, title: String): String {
        val primary = ItunesCoverClient.normalizeKey(artist.split(",", "&").firstOrNull().orEmpty())
        val song = ReleaseClassifier.baseSongKey(title)
        return "$primary|$song"
    }

    suspend fun resolve(artist: String, title: String): ReleaseArtworkMatch? =
        withContext(Dispatchers.IO) {
            if (artist.isBlank() && title.isBlank()) return@withContext null
            val key = cacheKey(artist, title)
            cache[key]?.let { return@withContext it }

            val winner = coroutineScope {
                val itunesDef = async(Dispatchers.IO) {
                    runCatching { ItunesCoverClient.findTrackRelease(artist, title) }.getOrNull()
                }
                val deezerDef = async(Dispatchers.IO) {
                    runCatching { DeezerApi.findExactTrackRelease(artist, title) }.getOrNull()
                }
                val itunes = itunesDef.await()
                val deezer = deezerDef.await()
                pickBestMatch(itunes = itunes, deezer = deezer, title = title)
            }

            if (winner != null) {
                cache[key] = winner
            }
            winner
        }

    internal fun pickBestMatch(
        itunes: ReleaseArtworkMatch?,
        deezer: ReleaseArtworkMatch?,
        title: String
    ): ReleaseArtworkMatch? {
        val itAlbum = itunes?.takeIf { it.isGenuineAlbum && it.albumName.isNotBlank() }
        val dzAlbum = deezer?.takeIf { it.isGenuineAlbum && it.albumName.isNotBlank() }

        if (itAlbum != null && dzAlbum != null) {
            val itScore = ItunesCoverClient.scoreGenuineAlbumCandidate(
                itAlbum.albumName,
                itAlbum.totalTracks,
                title
            )
            val dzScore = ItunesCoverClient.scoreGenuineAlbumCandidate(
                dzAlbum.albumName,
                dzAlbum.totalTracks,
                title
            )
            return if (itScore >= dzScore) {
                itAlbum.copy(
                    coverUrl = itAlbum.coverUrl.ifBlank { dzAlbum.coverUrl },
                    trackNumber = if (itAlbum.trackNumber > 0) itAlbum.trackNumber else dzAlbum.trackNumber,
                    releaseYear = itAlbum.releaseYear.ifBlank { dzAlbum.releaseYear }
                )
            } else {
                dzAlbum.copy(
                    coverUrl = dzAlbum.coverUrl.ifBlank { itAlbum.coverUrl },
                    trackNumber = if (dzAlbum.trackNumber > 0) dzAlbum.trackNumber else itAlbum.trackNumber,
                    releaseYear = dzAlbum.releaseYear.ifBlank { itAlbum.releaseYear }
                )
            }
        }

        if (itAlbum != null) return itAlbum
        if (dzAlbum != null) return dzAlbum

        // Neither catalog has a multi-track parent album -> standalone single!
        // Keep high-res single cover art while ensuring `albumName = ""` and `isGenuineAlbum = false`.
        val singleCover = deezer?.coverUrl?.takeIf { it.isNotBlank() }
            ?: itunes?.coverUrl?.takeIf { it.isNotBlank() }
            ?: ""
        if (singleCover.isBlank()) return null

        val ref = deezer ?: itunes!!
        return ReleaseArtworkMatch(
            coverUrl = singleCover,
            albumName = "",
            albumArtist = ref.albumArtist,
            trackNumber = 1,
            releaseYear = itunes?.releaseYear?.ifBlank { deezer?.releaseYear.orEmpty() }.orEmpty(),
            isGenuineAlbum = false,
            totalTracks = 1
        )
    }

    /**
     * Enriches a `ResolvedTrack` (from a single track link, single release, or playlist)
     * with its true parent album name, track number, year, and genuine release cover if missing.
     */
    suspend fun enrichTrackWithParentAlbum(track: ResolvedTrack): ResolvedTrack {
        val match = resolve(track.artist, track.title) ?: return track
        val cleanCover = track.coverUrl
            .takeUnless { ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(it) }
            .orEmpty()
            .ifBlank { match.coverUrl }

        return if (match.isGenuineAlbum && match.albumName.isNotBlank()) {
            track.copy(
                album = match.albumName,
                albumArtist = match.albumArtist.ifBlank { track.albumArtist.ifBlank { track.artist } },
                trackNumber = if (match.trackNumber > 0) match.trackNumber else track.trackNumber,
                releaseYear = track.releaseYear.ifBlank { match.releaseYear },
                coverUrl = cleanCover
            )
        } else {
            track.copy(
                album = "",
                coverUrl = cleanCover,
                releaseYear = track.releaseYear.ifBlank { match.releaseYear }
            )
        }
    }
}
