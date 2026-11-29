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
    }

    @Test
    fun upgradesSpotifySmallCoverTo640Px() {
        val small = "https://i.scdn.co/image/ab67616d000048511234567890abcdef"
        val upgraded = SpotifyResolver.upgradeCoverUrl(small)
        assertEquals("https://i.scdn.co/image/ab67616d0000b2731234567890abcdef", upgraded)
        assertFalse(SpotifyResolver.isPlaylistOrMosaicCoverUrl(upgraded))
        assertTrue(
            SpotifyResolver.isPlaylistOrMosaicCoverUrl(
                "https://image-cdn-fa.spotifycdn.com/image/ab67706f00000001e348e0feea8739b7d101c3d2"
            )
        )
        assertTrue(
            SpotifyResolver.isPlaylistOrMosaicCoverUrl(
                "https://mosaic.scdn.co/640/ab67616d00001e02111111"
            )
        )
    }

    @Test
    fun matchesIndividualTrackReleaseAndRejectsUnrelatedCovers() {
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
