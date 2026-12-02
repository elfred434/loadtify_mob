package com.elfred434.loadtify

import com.elfred434.loadtify.data.download.AudioProcessor
import com.elfred434.loadtify.data.download.DownloadManager
import com.elfred434.loadtify.data.remote.SpotifyClient
import com.elfred434.loadtify.data.remote.SpotifyHashStore
import com.elfred434.loadtify.data.remote.SpotifyThrottleGate
import com.elfred434.loadtify.data.remote.UrlAndCsvResolver
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.ReleaseAssetInfo
import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.CookiesHealthChecker
import com.elfred434.loadtify.model.CookiesHealthState
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.LyricsParser
import com.elfred434.loadtify.model.PlayHistoryRecordInput
import com.elfred434.loadtify.model.ReplayGainResult
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.RetryBackoffPolicy
import com.elfred434.loadtify.model.SongIdentity
import com.elfred434.loadtify.model.SourceAttemptRecord
import com.elfred434.loadtify.model.SourceAttemptsCodec
import com.elfred434.loadtify.model.StatsCalculator
import com.elfred434.loadtify.model.StorageForecastCalculator
import com.elfred434.loadtify.model.TrackStatRecordInput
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
                durationSecB = 340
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
    fun appUpdater_detectsUpgradeFromV2_7_26ToV3_1() {
        assertTrue(
            AppUpdater.isRemoteNewer(
                currentVersion = "2.7.26",
                currentCode = 10026L,
                remoteVersion = "3.1.29",
                remoteCode = 10029L
            )
        )
        val assets = listOf(
            ReleaseAssetInfo("Loadtify-v3.1.29-armeabi-v7a.apk", "https://example.com/arm32.apk", 100L),
            ReleaseAssetInfo("Loadtify-v3.1.29-arm64-v8a.apk", "https://example.com/arm64.apk", 100L),
            ReleaseAssetInfo("Loadtify-v3.1.29-universal.apk", "https://example.com/univ.apk", 200L)
        )
        val picked = AppUpdater.selectBestAbiAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(picked)
        assertEquals("Loadtify-v3.1.29-arm64-v8a.apk", picked?.name)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Downtify v3.14 -> HEAD (`e1f13312`) Parity Unit Tests
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun spotifyHashStore_extractsPersistedQueryHashAndLazyArtistChunks() {
        val fakeBundle = """
            var a={3575:"xpui-routes-artist",9001:"other"};
            var h={3575:"a1b2c3d4",9001:"00112233"};
            e.exports=JSON.parse('{"fetchPlaylist","query","cd2275433bfac08ab5ee9db0fa0eb1ed2a3fd99e6372940f5133db687dd5c036"}');
            var p="queryArtistOverview","query","35648a112beb1794e39ab931365f6ae4a8d45e65396d641eeda94e4003d41497";
        """.trimIndent()

        assertEquals(
            "cd2275433bfac08ab5ee9db0fa0eb1ed2a3fd99e6372940f5133db687dd5c036",
            SpotifyHashStore.findHashInBundle(fakeBundle, "fetchPlaylist")
        )
        assertEquals(
            "35648a112beb1794e39ab931365f6ae4a8d45e65396d641eeda94e4003d41497",
            SpotifyHashStore.findHashInBundle(fakeBundle, "queryArtistOverview")
        )
        val lazyUrls = SpotifyHashStore.findLazyChunkUrls(
            bundle = fakeBundle,
            bundleUrl = "https://open.spotifycdn.com/cdn/build/web-player/web-player.abc123.js"
        )
        assertEquals(
            listOf("https://open.spotifycdn.com/cdn/build/web-player/xpui-routes-artist.a1b2c3d4.js"),
            lazyUrls
        )
        assertTrue(SpotifyHashStore.isPersistedQueryStale("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
        assertFalse(SpotifyHashStore.isPersistedQueryStale("""{"data":{"playlistV2":{}}}"""))
    }

    @Test
    fun spotifyThrottleGate_parsesRetryAfterAndCapsAt120Seconds() {
        assertEquals(15L, SpotifyThrottleGate.parseRetryAfterSeconds("15"))
        assertEquals(1L, SpotifyThrottleGate.parseRetryAfterSeconds("0"))
        assertEquals(5L, SpotifyThrottleGate.parseRetryAfterSeconds(null))
        assertTrue(SpotifyThrottleGate.MAX_WAIT_SECONDS == 120L)
    }

    @Test
    fun downloadResilience_detectsPageReloadAndExcludesUnreadableFormat() {
        assertTrue(DownloadManager.isPageReloadError("ERROR: [youtube] dQw4w9WgXcQ: The page needs to be reloaded."))
        assertFalse(DownloadManager.isPageReloadError("ERROR: Video unavailable"))

        val spec1 = DownloadManager.excludeFormatFromSpec("bestaudio/best", listOf("251"))
        assertEquals("(bestaudio/best)[format_id!='251']", spec1)

        val spec2 = DownloadManager.excludeFormatFromSpec("bestaudio/best", listOf("251", "140"))
        assertEquals("(bestaudio/best)[format_id!='251'][format_id!='140']", spec2)
    }

    @Test
    fun audioQualityGuard_candidateReplacesExistingFollowsDowntifyRules() {
        // Lossless always beats lossy
        assertTrue(
            AudioProcessor.candidateReplacesExisting(
                candidateLossless = true,
                candidateBitrateKbps = 900,
                existingLossless = false,
                existingBitrateKbps = 320
            )
        )
        // Lossy never replaces lossless unless forced
        assertFalse(
            AudioProcessor.candidateReplacesExisting(
                candidateLossless = false,
                candidateBitrateKbps = 320,
                existingLossless = true,
                existingBitrateKbps = 900,
                forceReplace = false
            )
        )
        assertTrue(
            AudioProcessor.candidateReplacesExisting(
                candidateLossless = false,
                candidateBitrateKbps = 320,
                existingLossless = true,
                existingBitrateKbps = 900,
                forceReplace = true
            )
        )
        // Lossy replaces lossy only if >= 90% of existing bitrate
        assertFalse(
            AudioProcessor.candidateReplacesExisting(
                candidateLossless = false,
                candidateBitrateKbps = 128,
                existingLossless = false,
                existingBitrateKbps = 320
            )
        )
        assertTrue(
            AudioProcessor.candidateReplacesExisting(
                candidateLossless = false,
                candidateBitrateKbps = 295,
                existingLossless = false,
                existingBitrateKbps = 320
            )
        )
    }

    @Test
    fun replayGain20AndOpusR128_computesExactEbuTagsAndFfmpegMetadataArgs() {
        val ebur128Stderr = """
            [Parsed_ebur128_0 @ 0x7f8b1] Summary:
              Integrated loudness:
                I:         -14.5 LUFS
                Threshold: -24.8 LUFS
              True peak:
                Peak:       -0.8 dBFS
        """.trimIndent()
        val parsed = AudioProcessor.parseEbuR128Output(ebur128Stderr)
        assertNotNull(parsed)
        // -18.0 - (-14.5) = -3.5 dB ; Opus (-23.0 - (-14.5)) * 256 = -8.5 * 256 = -2176
        assertEquals(-3.5f, parsed!!.gainDb, 0.02f)
        assertEquals(-2176, parsed.opusR128Q78)
        assertTrue(parsed.peakLinear in 0.90f..0.93f)

        val opusArgs = AudioProcessor.buildFfmpegMetadataArgs("opus", ReplayGainResult(-3.5f, 0.912f, -2176))
        assertTrue(opusArgs.contains("R128_TRACK_GAIN=-2176"))

        val mp3Args = AudioProcessor.buildFfmpegMetadataArgs("mp3", ReplayGainResult(-3.5f, 0.912f, -2176))
        assertTrue(mp3Args.any { it.startsWith("REPLAYGAIN_TRACK_GAIN=-3.50 dB") })
        assertTrue(mp3Args.any { it.startsWith("REPLAYGAIN_TRACK_PEAK=0.912000") })
    }

    @Test
    fun cookiesHealthAndSourceAttemptsAndRetryBackoff_workDeterministically() {
        assertEquals(CookiesHealthState.NOT_CONFIGURED, CookiesHealthChecker.inspect("").state)

        val futureExp = (System.currentTimeMillis() / 1000L) + 86_400L * 30
        val authCookies = """
            # Netscape HTTP Cookie File
            .youtube.com	TRUE	/	TRUE	$futureExp	SAPISID	abc123xyz
            .youtube.com	TRUE	/	TRUE	$futureExp	SID	sidvalue
        """.trimIndent()
        assertEquals(CookiesHealthState.VALID_AUTHENTICATED, CookiesHealthChecker.inspect(authCookies).state)

        val anonCookies = ".youtube.com\tTRUE\t/\tTRUE\t$futureExp\tPREF\tf6=400"
        assertEquals(CookiesHealthState.SIGNED_OUT, CookiesHealthChecker.inspect(anonCookies).state)

        val encoded = SourceAttemptsCodec.encode(
            listOf(
                SourceAttemptRecord("youtube_music", "FAILED", "HTTP 403"),
                SourceAttemptRecord("soundcloud", "OK", "OPUS 160 kbps")
            )
        )
        val decoded = SourceAttemptsCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals("youtube_music", decoded[0].source)
        assertEquals("OK", decoded[1].outcome)

        val now = 1_700_000_000_000L
        assertEquals(now + 15 * 60_000L, RetryBackoffPolicy.computeNextRetryMs(1, now))
        assertEquals(now + 60 * 60_000L, RetryBackoffPolicy.computeNextRetryMs(2, now))
        assertEquals(now + 6 * 3600_000L, RetryBackoffPolicy.computeNextRetryMs(3, now))
        assertEquals(now + 24 * 3600_000L, RetryBackoffPolicy.computeNextRetryMs(5, now))
    }

    @Test
    fun statsAndStorageForecast_aggregatePlaysOwnedLibraryAndOrganicDailyGrowth() {
        val now = 1_760_000_000_000L
        val dayMs = 86_400_000L
        val plays = listOf(
            PlayHistoryRecordInput("t1", "Tout tenter", "Damso", 205_000L, now - dayMs),
            PlayHistoryRecordInput("t1", "Tout tenter", "Damso", 205_000L, now - 2 * dayMs),
            PlayHistoryRecordInput("t2", "Kpaflotage", "Suspect 95", 165_000L, now - 2 * dayMs)
        )
        val tracks = (1..20).map { i ->
            TrackStatRecordInput(
                artist = if (i % 2 == 0) "Damso" else "Suspect 95",
                fileSizeBytes = 8_000_000L,
                durationMs = 200_000L,
                addedAtMs = now - (i % 10) * dayMs
            )
        }
        val stats = StatsCalculator.compute(
            periodDays = 30,
            plays = plays,
            tracks = tracks,
            nowMs = now
        )
        assertEquals(3, stats.totalPlays)
        assertEquals(575_000L, stats.totalPlayedMs)
        assertEquals(20, stats.ownedDownloads)
        assertEquals("Tout tenter", stats.topTracks.first().title)

        val forecast = StorageForecastCalculator.compute(
            freeBytes = 1_000_000_000L,
            totalBytes = 10_000_000_000L,
            libraryBytes = 160_000_000L,
            trackEvents = tracks.map { it.addedAtMs to it.fileSizeBytes },
            nowMs = now
        )
        assertTrue(forecast.organicBytesPerDay > 0L)
        assertNotNull(forecast.estimatedDaysRemaining)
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
