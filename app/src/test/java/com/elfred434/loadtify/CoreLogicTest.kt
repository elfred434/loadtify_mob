package com.elfred434.loadtify

import com.elfred434.loadtify.data.download.DownloadEngine
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.ItunesCoverClient
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.data.remote.SpotifyResolver
import com.elfred434.loadtify.data.remote.StreamResolver
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.ReleaseAssetInfo
import com.elfred434.loadtify.model.BuyLinksBuilder
import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.model.PodcastEpisodeItem
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {

    @Test
    fun parsesSpotifyUrlsAndInternationalPaths() {
        assertEquals(
            "track" to "4cOdK2wGLETKBW3PvgPWqT",
            SpotifyResolver.parseSpotifyUrl("https://open.spotify.com/intl-fr/track/4cOdK2wGLETKBW3PvgPWqT?si=abc")
        )
        assertEquals(
            "playlist" to "37i9dQZF1DXcBWIGoYBM5M",
            SpotifyResolver.parseSpotifyUrl("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")
        )
        assertEquals(
            "playlist" to "37i9dQZF1DXcBWIGoYBM5M",
            SpotifyResolver.parseSpotifyUrl("https://open.spotify.com/user/spotify/playlist/37i9dQZF1DXcBWIGoYBM5M")
        )
    }

    @Test
    fun acceptsOnlyGenuineReleaseCoversAndRejectsEveryPlaylistCoverVariant() {
        val small = "https://i.scdn.co/image/ab67616d000048511234567890abcdef"
        val upgraded = SpotifyResolver.upgradeCoverUrl(small)
        assertEquals("https://i.scdn.co/image/ab67616d0000b2731234567890abcdef", upgraded)
        assertFalse(ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(upgraded))
        assertFalse(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://cdn-images.dzcdn.net/images/cover/abcdef123456/1000x1000-000000-80-0-0.jpg"
            )
        )
        assertFalse(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://lh3.googleusercontent.com/abc=w1000-h1000-l94-rj"
            )
        )

        // Reject all playlist, editorial, mosaic, artist, and 16:9 video covers
        assertTrue(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://image-cdn-fa.spotifycdn.com/image/ab67706f00000001e348e0feea8739b7d101c3d2"
            )
        )
        assertTrue(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://pickasso.spotifycdn.com/image/ab67c0de0000deef/dt/v1/img/radio/artist/1Xyo4u8uXC1ZmMpatF05PJ/fr"
            )
        )
        assertTrue(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://i.scdn.co/image/ab6761610000e5eb1234567890abcdef12345678"
            )
        )
        assertTrue(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://mosaic.scdn.co/640/ab67616d00001e02111111"
            )
        )
        assertTrue(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://cdn-images.dzcdn.net/images/playlist/abcdef123456/1000x1000-000000-80-0-0.jpg"
            )
        )
        assertTrue(
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(
                "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
            )
        )
    }

    @Test
    fun matchesIndividualTrackReleaseAndRejectsUnrelatedOrRemixCovers() {
        assertTrue(
            ItunesCoverClient.sameSong(
                wantedArtist = "The Weeknd",
                wantedTitle = "Blinding Lights",
                candidateArtists = listOf("The Weeknd"),
                candidateTitle = "Blinding Lights"
            )
        )
        assertFalse(
            ItunesCoverClient.sameSong(
                wantedArtist = "The Weeknd",
                wantedTitle = "Blinding Lights",
                candidateArtists = listOf("Random Tribute Band"),
                candidateTitle = "Blinding Lights (Karaoke)"
            )
        )
        assertFalse(
            ItunesCoverClient.sameSong(
                wantedArtist = "The Weeknd",
                wantedTitle = "Blinding Lights",
                candidateArtists = listOf("The Weeknd", "Major Lazer"),
                candidateTitle = "Blinding Lights (Major Lazer Remix)"
            )
        )
    }

    @Test
    fun extractsSharedUrlFromSurroundingText() {
        val shared = "Écoute ce son incroyable sur Spotify ! https://open.spotify.com/track/1234567890abcdefghijkl."
        val extracted = LinkResolver.extractUrlOrNull(shared)
        assertEquals("https://open.spotify.com/track/1234567890abcdefghijkl", extracted)
        assertTrue(LinkResolver.looksLikeSupportedLink(shared))
    }

    @Test
    fun parsesTimeSyncedLrcLyricsCorrectly() {
        val raw = """
            [00:12.50] Première ligne
            [01:05.050] Deuxième ligne
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertEquals(12_500L, lines[0].timeMs)
        assertEquals("Première ligne", lines[0].text)
        assertEquals(65_050L, lines[1].timeMs)
        assertEquals(0, LrcParser.activeLineIndex(lines, 20_000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 65_100L))
    }

    @Test
    fun selectsExactAbiApkAndDetectsNewerVersionsWithoutConflict() {
        val assets = listOf(
            ReleaseAssetInfo("Loadtify-v1.0.5-armeabi-v7a.apk", "https://example.com/v7a.apk", 100L),
            ReleaseAssetInfo("Loadtify-v1.0.5-arm64-v8a.apk", "https://example.com/arm64.apk", 100L),
            ReleaseAssetInfo("Loadtify-v1.0.5-universal.apk", "https://example.com/uni.apk", 200L)
        )
        val picked = AppUpdater.selectBestAbiAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(picked)
        assertEquals("Loadtify-v1.0.5-arm64-v8a.apk", picked?.name)

        assertTrue(AppUpdater.isRemoteNewer("1.0.1", 10001L, "1.0.2", 10002L))
        assertFalse(AppUpdater.isRemoteNewer("1.0.2", 10002L, "1.0.2", 10002L))
        assertFalse(AppUpdater.isRemoteNewer("1.0.3", 10003L, "1.0.2", 10001L))
    }

    @Test
    fun classifiesPlaylistsAlbumsAndSinglesAccuratelyIncludingChrisGreyHaunted() {
        // 1. Chris Grey - HAUNTED (2-track Single: HAUNTED + HAUNTED - Sped Up) -> MUST be "track" (Titre simple), NEVER "album"!
        val hauntedTracks = listOf(
            ResolvedTrack(id = "1", source = "spotify", title = "HAUNTED", artist = "Chris Grey"),
            ResolvedTrack(id = "2", source = "spotify", title = "HAUNTED - Sped Up", artist = "Chris Grey")
        )
        assertEquals(
            "track",
            ReleaseClassifier.classifyCollectionKind(
                rawKind = "album",
                collectionTitle = "HAUNTED",
                tracks = hauntedTracks
            )
        )
        assertEquals(
            "track",
            ReleaseClassifier.classifyCollectionKind(
                rawKind = "playlist",
                collectionTitle = "HAUNTED",
                tracks = hauntedTracks,
                listId = "OLAK5uy_lJ-GumOqamd9YocxBJ4t0vfiNtDrst-wY"
            )
        )

        // 2. Real multi-song album (THE CASTLE NEVER FALLS) -> MUST be "album"
        val castleTracks = listOf(
            ResolvedTrack(id = "a", source = "spotify", title = "THE CASTLE", artist = "Chris Grey"),
            ResolvedTrack(id = "b", source = "spotify", title = "HAUNTED", artist = "Chris Grey"),
            ResolvedTrack(id = "c", source = "spotify", title = "LET THE WORLD BURN", artist = "Chris Grey")
        )
        assertEquals(
            "album",
            ReleaseClassifier.classifyCollectionKind(
                rawKind = "album",
                collectionTitle = "THE CASTLE NEVER FALLS",
                tracks = castleTracks
            )
        )

        // 3. Playlist -> MUST stay "playlist"
        assertEquals(
            "playlist",
            ReleaseClassifier.classifyCollectionKind(
                rawKind = "playlist",
                collectionTitle = "Dark Pop Vibes",
                tracks = castleTracks,
                listId = "PL1234567890"
            )
        )

        // 4. Library grouping: HAUNTED single MUST NOT appear in Library Albums, whereas real albums DO
        val hauntedSingleEntity = TrackEntity(
            id = "t1",
            title = "HAUNTED",
            artist = "Chris Grey",
            album = "HAUNTED",
            albumArtist = "Chris Grey",
            durationSec = 175,
            trackNumber = 1,
            releaseYear = "2024",
            format = "m4a",
            filePath = "/tmp/haunted.m4a",
            releaseCategory = ReleaseClassifier.CATEGORY_LEGACY
        )
        assertTrue(ReleaseClassifier.groupLibraryAlbums(listOf(hauntedSingleEntity)).isEmpty())

        val realAlbumTrack1 = hauntedSingleEntity.copy(
            id = "a1",
            title = "THE CASTLE",
            album = "THE CASTLE NEVER FALLS",
            releaseCategory = ReleaseClassifier.CATEGORY_ALBUM
        )
        val realAlbumTrack2 = hauntedSingleEntity.copy(
            id = "a2",
            title = "LET THE WORLD BURN",
            album = "THE CASTLE NEVER FALLS",
            releaseCategory = ReleaseClassifier.CATEGORY_ALBUM
        )
        val grouped = ReleaseClassifier.groupLibraryAlbums(
            listOf(hauntedSingleEntity, realAlbumTrack1, realAlbumTrack2)
        )
        assertEquals(1, grouped.size)
        assertEquals("THE CASTLE NEVER FALLS", grouped.first().first)
    }

    @Test
    fun sanitizesIllegalFilesystemCharacters() {
        val dirty = "Artiste / Feat: \"Test\" *Song*? <Live>"
        val clean = DownloadEngine.sanitizeFileName(dirty)
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains(":"))
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("?"))
    }

    @Test
    fun supportsDowntifyParityStreamingBuyLinksPodcastsAndBadges() {
        // 1. Release type badge labels
        assertEquals("Single", ReleaseClassifier.releaseTypeBadgeLabel("single"))
        assertEquals("EP", ReleaseClassifier.releaseTypeBadgeLabel("ep"))
        assertEquals("Album", ReleaseClassifier.releaseTypeBadgeLabel("album"))

        // 2. StreamResolver direct videoId extraction & cache keys
        val ytTrack = ResolvedTrack(
            id = "yt:dQw4w9WgXcQ",
            source = "youtube",
            title = "Never Gonna Give You Up",
            artist = "Rick Astley",
            directMediaUrl = "https://music.youtube.com/watch?v=dQw4w9WgXcQ"
        )
        assertEquals("dQw4w9WgXcQ", StreamResolver.extractDirectVideoId(ytTrack))
        assertEquals("vid:dQw4w9WgXcQ", StreamResolver.cacheKeyFor(ytTrack))

        // 3. BuyLinksBuilder artist support links
        val buyLinks = BuyLinksBuilder.forTrack("Chris Grey", "HAUNTED")
        assertEquals(5, buyLinks.size)
        assertTrue(buyLinks.any { it.storeName == "Bandcamp" && it.url.contains("bandcamp.com/search") })
        assertTrue(buyLinks.any { it.storeName == "Qobuz" && it.url.contains("qobuz.com") })

        // 4. PodcastEpisodeItem -> ResolvedTrack conversion
        val ep = PodcastEpisodeItem(
            guid = "ep-01",
            title = "Épisode #1",
            showTitle = "Tech & Musique",
            author = "Studio FR",
            audioUrl = "https://cdn.example.com/ep1.mp3",
            artworkUrl = "https://cdn.example.com/cover.jpg",
            durationSec = 1800
        )
        val epTrack = ep.toResolvedTrack()
        assertEquals("podcast", epTrack.source)
        assertEquals("https://cdn.example.com/ep1.mp3", epTrack.directMediaUrl)

        // 5. YouTube Music artist channel URL detection
        assertTrue(LinkResolver.looksLikeSupportedLink("https://music.youtube.com/channel/UC1234567890abcdefghij"))
    }
}
