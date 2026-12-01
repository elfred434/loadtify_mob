package com.elfred434.loadtify

import com.elfred434.loadtify.data.remote.SpotifyClient
import com.elfred434.loadtify.data.remote.UrlAndCsvResolver
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.ReleaseAssetInfo
import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.LyricsParser
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.SongIdentity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadtifyV3Test {

    @Test
    fun songIdentity_foldsFeatAndExplicit_whilePreservingSlowedAndRemix() {
        val k1 = SongIdentity.buildKey("Damso, Angèle", "Tout tenter (Explicit Version)")
        val k2 = SongIdentity.buildKey("Damso", "Tout tenter (feat. Angèle)")
        assertEquals(k1, k2)

        val normalKey = SongIdentity.buildKey("Zericxxn", "Raya")
        val slowedKey = SongIdentity.buildKey("Zericxxn", "Raya - Slowed")
        assertFalse("Slowed version must never collide with normal studio version", normalKey == slowedKey)
    }

    @Test
    fun isSameRecording_matchesAcrossSpotifyIdIsrcAndSongKey() {
        assertTrue(
            SongIdentity.isSameRecording(
                spotifyIdA = "22SOANeAcevq3OGpQEOtoG",
                spotifyIdB = "22SOANeAcevq3OGpQEOtoG"
            )
        )
        assertTrue(
            SongIdentity.isSameRecording(
                isrcA = "BE67Y2400014",
                isrcB = "be67y2400014",
                durationSecA = 205,
                durationSecB = 206
            )
        )
        assertTrue(
            SongIdentity.isSameRecording(
                songKeyA = SongIdentity.buildKey("Suspect 95", "Kpaflotage"),
                songKeyB = SongIdentity.buildKey("Suspect 95", "Kpaflotage (Album Version)"),
                durationSecA = 165,
                durationSecB = 166
            )
        )
        assertFalse(
            SongIdentity.isSameRecording(
                songKeyA = SongIdentity.buildKey("Suspect 95", "Kpaflotage"),
                songKeyB = SongIdentity.buildKey("Suspect 95", "Kpaflotage"),
                durationSecA = 165,
                durationSecB = 340 // Extended live mix must not match studio track
            )
        )
    }

    @Test
    fun artworkUrls_rejectsPlaylistMosaicsAndUpgradesReleaseCoversTo1200px() {
        assertTrue(ArtworkUrls.isNonReleaseCoverUrl("https://mosaic.scdn.co/640/ab67616d00001e02"))
        assertTrue(ArtworkUrls.isNonReleaseCoverUrl("https://i.scdn.co/image/ab67706c0000da84abcdef"))
        assertTrue(ArtworkUrls.isNonReleaseCoverUrl("https://i.scdn.co/image/ab6761610000e5ebabcdef"))
        assertFalse(ArtworkUrls.isNonReleaseCoverUrl("https://i.scdn.co/image/ab67616d0000b273452db679be9a1e3374122bd9"))

        val upgradedSp = ArtworkUrls.upgradeToHighRes("https://i.scdn.co/image/ab67616d00004851452db679be9a1e3374122bd9", 640)
        assertTrue(upgradedSp.contains("ab67616d0000b273"))

        val upgradedYtm = ArtworkUrls.upgradeToHighRes("https://lh3.googleusercontent.com/abc=w120-h120-l90-rj", 1200)
        assertTrue(upgradedYtm.endsWith("=w1200-h1200-l90-rj"))

        val upgradedItunes = ArtworkUrls.upgradeToHighRes("https://is1-ssl.mzstatic.com/image/thumb/Music/v4/cover/100x100bb.jpg", 1200)
        assertTrue(upgradedItunes.contains("/1200x1200bb."))
    }

    @Test
    fun mosaicCovers_builds4DistinctReleaseCoversWhenPlaylistCoverEmpty() {
        val songs = (1..6).map { i ->
            CatalogSong(
                id = "id_$i",
                title = "Song $i",
                artists = listOf("Artist $i"),
                coverUrl = "https://i.scdn.co/image/ab67616d0000b273000000000000000$i"
            )
        }
        val link = ResolvedLink(
            kind = LinkKind.PLAYLIST,
            provider = "spotify",
            id = "6UlVtbp9LUt8xwNkmUtkp8",
            title = "Moi",
            coverUrl = "",
            sourceUrl = "https://open.spotify.com/playlist/6UlVtbp9LUt8xwNkmUtkp8",
            tracks = songs
        )
        assertEquals(4, link.mosaicCovers.size)
    }

    @Test
    fun csvPlaylistParser_parsesExportifyFormat() {
        val csv = """
            Track URI,Track Name,Artist Name(s),Album Name,Duration (ms),Release Date
            spotify:track:22SOANeAcevq3OGpQEOtoG,Tout tenter,"Damso;Angèle",J'AI MENTI.,205346,2024-11-15
            spotify:track:3k0dXOEk62AIfO7nwBHH1B,Kpaflotage,Suspect 95,Société Suspecte,165000,2023-05-12
        """.trimIndent()

        val res = UrlAndCsvResolver.parsePlaylistCsv(csv, "Moi.csv").getOrThrow()
        assertEquals(LinkKind.PLAYLIST, res.kind)
        assertEquals("Moi", res.title)
        assertEquals(2, res.tracks.size)
        assertEquals("22SOANeAcevq3OGpQEOtoG", res.tracks[0].spotifyId)
        assertEquals(listOf("Damso", "Angèle"), res.tracks[0].artists)
        assertEquals("J'AI MENTI.", res.tracks[0].albumName)
    }

    @Test
    fun lyricsParser_parsesMillisecondSyncedLrc() {
        val lrc = """
            [00:12.40] Première ligne synchronisée
            [00:16.85] Deuxième ligne
        """.trimIndent()
        val parsed = LyricsParser.parseLrc(lrc)
        assertEquals(2, parsed.size)
        assertEquals(12_400L, parsed[0].timeMs)
        assertEquals("Première ligne synchronisée", parsed[0].text)
    }

    @Test
    fun appUpdater_detectsUpgradeFromV2_7_26ToV3_0() {
        assertTrue(
            AppUpdater.isRemoteNewer(
                currentVersion = "2.7.26",
                currentCode = 10026L,
                remoteVersion = "3.0.27",
                remoteCode = 10027L
            )
        )
        val assets = listOf(
            ReleaseAssetInfo("Loadtify-v3.0.27-armeabi-v7a.apk", "https://example.com/arm32.apk", 100L),
            ReleaseAssetInfo("Loadtify-v3.0.27-arm64-v8a.apk", "https://example.com/arm64.apk", 100L),
            ReleaseAssetInfo("Loadtify-v3.0.27-universal.apk", "https://example.com/univ.apk", 200L)
        )
        val picked = AppUpdater.selectBestAbiAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(picked)
        assertEquals("Loadtify-v3.0.27-arm64-v8a.apk", picked?.name)
    }

    @Test
    fun spotifyPartnerGraphQl_resolvesMoiPlaylistWithIndividualAlbumsAndCovers() = runBlocking {
        val resolved = SpotifyClient.resolve("https://open.spotify.com/playlist/6UlVtbp9LUt8xwNkmUtkp8?si=wEzSKZHVT0OkCVyceOhpIg")
        assertNotNull("Spotify playlist 'Moi' must resolve cleanly", resolved)
        val pl = resolved!!
        assertEquals("Moi", pl.title)
        assertTrue("Playlist 'Moi' must return all 30 tracks", pl.tracks.size >= 30)
        assertTrue(
            "Every song in 'Moi' must carry its own release cover URL",
            pl.tracks.all { it.coverUrl.isNotBlank() && !ArtworkUrls.isNonReleaseCoverUrl(it.coverUrl) }
        )
        val toutTenter = pl.tracks.firstOrNull { it.title.contains("Tout tenter", ignoreCase = true) }
        assertNotNull(toutTenter)
        assertTrue(toutTenter!!.albumName.contains("MENTI", ignoreCase = true))
    }
}
