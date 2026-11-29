package com.elfred434.loadtify.model

import com.elfred434.loadtify.data.local.TrackEntity
import java.text.Normalizer

/**
 * Unified classifier that distinguishes:
 * - **Playlists** (`playlist`)
 * - **Albums / EPs** (`album`)
 * - **Titres simples / Singles** (`track` / `single`)
 *
 * Ensures single releases (e.g. "HAUNTED" by Chris Grey — 1 track or main track + Sped Up/Instrumental)
 * are NEVER misclassified as Albums, and playlists are categorized into Playlists rather than Albums.
 */
object ReleaseClassifier {

    const val CATEGORY_LEGACY = ""
    const val CATEGORY_SINGLE = "single"
    const val CATEGORY_ALBUM = "album"
    const val CATEGORY_PLAYLIST = "playlist"

    private val PAREN_TAG_REGEX = Regex(
        """\s*[\(\[][^\)\]]*(?:official|audio|video|lyric|lyrics|visualizer|sped up|slowed|reverb|remix|live|instrumental|acoustic|radio edit|extended|version|remaster|single|explicit|clean|feat\.?|ft\.?|with\s)[^\)\]]*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val DASH_VARIANT_REGEX = Regex(
        """\s+-\s+(?:sped up|slowed(?:\s*\+\s*reverb|\s*&\s*reverb)?|instrumental|acoustic|radio edit|extended(?:\s+mix|\s+version)?|remix|live|single|explicit|clean|remaster(?:ed)?(?:\s+\d{4})?|version.*|acappella|a cappella).*$""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_TAIL_REGEX = Regex(
        """\s+(?:feat\.?|ft\.?|featuring)\s+.*$""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")

    /**
     * Canonical song identity stripping variant suffixes so "HAUNTED",
     * "HAUNTED - Sped Up", "HAUNTED (Instrumental)", and "HAUNTED - Single"
     * all resolve to `"haunted"`.
     */
    fun baseSongKey(raw: String): String {
        if (raw.isBlank()) return ""
        val s1 = PAREN_TAG_REGEX.replace(raw.trim(), "")
        val s2 = DASH_VARIANT_REGEX.replace(s1, "")
        val s3 = FEAT_TAIL_REGEX.replace(s2, "")
        val ascii = Normalizer.normalize(s3, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
        return NON_ALNUM_REGEX.replace(ascii, " ").trim()
    }

    fun isSingleTitleMarker(albumOrCollectionTitle: String): Boolean {
        val trimmed = albumOrCollectionTitle.trim()
        if (trimmed.isBlank()) return true
        return trimmed.equals("Single", ignoreCase = true) ||
            trimmed.endsWith("- Single", ignoreCase = true) ||
            trimmed.endsWith("(Single)", ignoreCase = true) ||
            trimmed.endsWith("[Single]", ignoreCase = true)
    }

    /**
     * Determines whether an `/album/` or `OLAK5uy_` / `MPREb_` collection is actually
     * a **Single ("Titre simple")** rather than a multi-song Album/EP.
     */
    fun isSingleRelease(
        collectionTitle: String,
        tracks: List<ResolvedTrack>,
        explicitRecordType: String = ""
    ): Boolean {
        if (explicitRecordType.equals("single", ignoreCase = true)) return true
        if (tracks.size <= 1) return true
        if (isSingleTitleMarker(collectionTitle)) return true

        val distinctSongs = tracks
            .map { baseSongKey(it.title) }
            .filter { it.isNotBlank() }
            .distinct()

        // 2 to 4 tracks that are all variants of the same song (e.g. HAUNTED + HAUNTED - Sped Up)
        if (tracks.size <= 4 && distinctSongs.size <= 1) return true

        // 2-track single (A-side + B-side or Sped Up) titled after the lead track
        val colKey = baseSongKey(collectionTitle)
        if (tracks.size == 2 && colKey.isNotBlank() && distinctSongs.firstOrNull() == colKey) {
            return true
        }

        return false
    }

    /**
     * Classifies any resolved link into `"playlist"`, `"album"`, `"track"` (Titre simple), or `"artist"`.
     */
    fun classifyCollectionKind(
        rawKind: String,
        collectionTitle: String,
        tracks: List<ResolvedTrack>,
        explicitRecordType: String = "",
        listId: String = ""
    ): String {
        val kind = rawKind.lowercase().trim()
        if (kind == "artist") return "artist"

        val isYtmAlbumOrSingle = listId.startsWith("OLAK5uy_") || listId.startsWith("MPREb_")
        if (kind == "playlist" && !isYtmAlbumOrSingle) {
            return "playlist"
        }

        if (kind == "track" || kind == "single") {
            return "track"
        }

        if (kind == "album" || isYtmAlbumOrSingle) {
            return if (isSingleRelease(collectionTitle, tracks, explicitRecordType)) {
                "track"
            } else {
                "album"
            }
        }

        return "track"
    }

    fun releaseCategoryForCollectionKind(kind: String): String = when (kind.lowercase()) {
        "album" -> CATEGORY_ALBUM
        "playlist" -> CATEGORY_PLAYLIST
        else -> CATEGORY_SINGLE
    }

    /**
     * Groups ONLY genuine Albums in the user's library:
     * - Excludes single tracks (`releaseCategory == "single"`), playlist tracks (`"playlist"`),
     *   `- Single` markers, and 1-song self-titled singles (like "HAUNTED" by Chris Grey).
     * - Preserves legacy multi-song albums (`distinctSongs >= 2`) from earlier versions.
     */
    fun groupLibraryAlbums(
        tracks: List<TrackEntity>
    ): List<Triple<String, String, List<TrackEntity>>> {
        return tracks
            .filter { t ->
                t.album.isNotBlank() && !isSingleTitleMarker(t.album)
            }
            .groupBy { t ->
                val cleanAlbum = t.album.trim()
                val primaryArtist = t.albumArtist.ifBlank { t.artist }
                    .substringBefore(",")
                    .trim()
                    .lowercase()
                cleanAlbum.lowercase() to primaryArtist
            }
            .values
            .filter { group ->
                val albumTitle = group.first().album.trim()
                val distinctBaseSongs = group
                    .map { baseSongKey(it.title) }
                    .filter { it.isNotBlank() }
                    .distinct()

                val hasExplicitAlbumTrack = group.any { it.releaseCategory == CATEGORY_ALBUM }
                val allExplicitNonAlbum = group.all {
                    it.releaseCategory == CATEGORY_SINGLE || it.releaseCategory == CATEGORY_PLAYLIST
                }

                // Never treat a 1-song self-titled single (e.g. HAUNTED -> album HAUNTED) as an Album
                val isSelfTitledSingle = distinctBaseSongs.size <= 1 &&
                    baseSongKey(albumTitle) == distinctBaseSongs.firstOrNull()

                when {
                    isSelfTitledSingle && group.size <= 2 && !hasExplicitAlbumTrack -> false
                    hasExplicitAlbumTrack -> !(distinctBaseSongs.size <= 1 && group.size == 1 && isSelfTitledSingle)
                    allExplicitNonAlbum -> false
                    // Legacy tracks (before releaseCategory): require at least 2 distinct songs in the album
                    else -> distinctBaseSongs.size >= 2
                }
            }
            .map { group ->
                val sorted = group.sortedWith(
                    compareBy<TrackEntity> { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
                val displayAlbum = sorted.first().album.trim()
                val displayArtist = sorted.first().albumArtist.ifBlank { sorted.first().artist }
                Triple(displayAlbum, displayArtist, sorted)
            }
    }

    /**
     * Formats the subtitle under a song row in `Titres` / `Favoris` so single tracks
     * never display their own title a second time as a fake album name.
     */
    fun formatTrackRowSubtitle(track: TrackEntity): String {
        val albumTrim = track.album.trim()
        val isSingleLike = track.releaseCategory == CATEGORY_SINGLE ||
            albumTrim.isBlank() ||
            isSingleTitleMarker(albumTrim) ||
            baseSongKey(albumTrim) == baseSongKey(track.title)

        return if (isSingleLike) {
            "${track.artist} · Titre simple"
        } else {
            "${track.artist} · $albumTrim"
        }
    }

    /**
     * Port of Downtify's `ReleaseCard.vue` `typeLabel`:
     * Returns `"Single"`, `"EP"`, or `"Album"` for top-left release card badges.
     */
    fun releaseTypeBadgeLabel(
        recordType: String,
        title: String = "",
        trackCount: Int = 0
    ): String {
        val norm = recordType.trim().lowercase()
        return when {
            norm == "single" || trackCount == 1 || (title.isNotBlank() && isSingleTitleMarker(title)) -> "Single"
            norm == "ep" -> "EP"
            norm == "compile" || norm == "compilation" -> "Compilation"
            else -> "Album"
        }
    }
}
