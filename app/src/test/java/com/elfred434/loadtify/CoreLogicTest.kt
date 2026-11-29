package com.elfred434.loadtify

import com.elfred434.loadtify.data.download.DownloadEngine
import com.elfred434.loadtify.data.remote.ItunesCoverClient
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.data.remote.SpotifyResolver
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.ReleaseAssetInfo
import com.elfred434.loadtify.model.LrcParser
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
    fun sanitizesIllegalFilesystemCharacters() {
        val dirty = "Artiste / Feat: \"Test\" *Song*? <Live>"
        val clean = DownloadEngine.sanitizeFileName(dirty)
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains(":"))
        assertFalse(clean.contains("*"))
        assertFalse(clean.contains("?"))
    }
}
