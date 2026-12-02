package com.elfred434.loadtify

import com.elfred434.loadtify.data.download.AudioProcessor
import com.elfred434.loadtify.data.download.DownloadManager
import com.elfred434.loadtify.data.download.ProbedAudioInfo
import com.elfred434.loadtify.data.remote.HttpClients
import com.elfred434.loadtify.data.remote.SpotifyClient
import com.elfred434.loadtify.data.remote.SpotifyHashStore
import com.elfred434.loadtify.data.remote.SpotifyThrottleGate
import com.elfred434.loadtify.data.remote.UrlAndCsvResolver
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.ReleaseAssetInfo
import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.CookiesHealthChecker
import com.elfred434.loadtify.model.CookiesHealthState
import com.elfred434.loadtify.model.DownloadEventInput
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.LyricsParser
import com.elfred434.loadtify.model.PlayEventInput
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.RetryBackoffPolicy
import com.elfred434.loadtify.model.SongIdentity
import com.elfred434.loadtify.model.SourceAttemptRecord
import com.elfred434.loadtify.model.SourceAttemptsCodec
import com.elfred434.loadtify.model.StatsCalculator
import com.elfred434.loadtify.model.StorageForecastCalculator
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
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
                remoteVersion = "3.1.31",
                remoteCode = 10031L
            )
        )
        val assets = listOf(
            ReleaseAssetInfo("Loadtify-v3.1.31-armeabi-v7a.apk", "https://example.com/arm32.apk", 100L),
            ReleaseAssetInfo("Loadtify-v3.1.31-arm64-v8a.apk", "https://example.com/arm64.apk", 100L),
            ReleaseAssetInfo("Loadtify-v3.1.31-universal.apk", "https://example.com/univ.apk", 200L)
        )
        val picked = AppUpdater.selectBestAbiAsset(assets, listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(picked)
        assertEquals("Loadtify-v3.1.31-arm64-v8a.apk", picked?.name)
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
            script = fakeBundle,
            baseUrl = "https://open.spotifycdn.com/cdn/build/web-player",
            chunkName = "xpui-routes-artist"
        )
        assertEquals(
            listOf("https://open.spotifycdn.com/cdn/build/web-player/xpui-routes-artist.a1b2c3d4.js"),
            lazyUrls
        )
        val staleJson = HttpClients.json.parseToJsonElement("""{"errors":[{"message":"PersistedQueryNotFound"}]}""").jsonObject
        val okJson = HttpClients.json.parseToJsonElement("""{"data":{"playlistV2":{}}}""").jsonObject
        assertTrue(SpotifyHashStore.isPersistedQueryStale(staleJson))
        assertFalse(SpotifyHashStore.isPersistedQueryStale(okJson))
    }

    @Test
    fun spotifyThrottleGate_parsesRetryAfterAndCapsAt120Seconds() {
        assertEquals(15L, SpotifyThrottleGate.parseRetryAfterSeconds("15"))
        assertEquals(1L, SpotifyThrottleGate.parseRetryAfterSeconds("0"))
        assertEquals(5L, SpotifyThrottleGate.parseRetryAfterSeconds(null))
        assertEquals(120L, SpotifyThrottleGate.MAX_WAIT_SECONDS)
    }

    @Test
    fun downloadResilience_detectsPageReloadAndExcludesUnreadableFormat() {
        assertTrue(DownloadManager.isPageReloadError(RuntimeException("ERROR: [youtube] dQw4w9WgXcQ: The page needs to be reloaded.")))
        assertFalse(DownloadManager.isPageReloadError(RuntimeException("ERROR: Video unavailable")))

        val spec1 = DownloadManager.excludeFormatFromSpec("bestaudio/best", listOf("251"))
        assertEquals("bestaudio[format_id!='251']/best[format_id!='251']", spec1)

        val spec2 = DownloadManager.excludeFormatFromSpec("bestaudio/best", listOf("251", "140"))
        assertEquals("bestaudio[format_id!='251'][format_id!='140']/best[format_id!='251'][format_id!='140']", spec2)
    }

    @Test
    fun audioQualityGuard_candidateReplacesExistingFollowsDowntifyRules() {
        val lossless = ProbedAudioInfo(isReadable = true, codec = "flac", isLossless = true, bitrateBps = 900_000L)
        val lossy320 = ProbedAudioInfo(isReadable = true, codec = "mp3", isLossless = false, bitrateBps = 320_000L)
        val lossy295 = ProbedAudioInfo(isReadable = true, codec = "opus", isLossless = false, bitrateBps = 295_000L)
        val lossy128 = ProbedAudioInfo(isReadable = true, codec = "aac", isLossless = false, bitrateBps = 128_000L)

        // Lossless always beats lossy
        assertTrue(AudioProcessor.candidateReplacesExisting(candidate = lossless, existing = lossy320))
        // Lossy never replaces lossless
        assertFalse(AudioProcessor.candidateReplacesExisting(candidate = lossy320, existing = lossless))
        // Lossy replaces lossy only when >= 90% of existing bitrate
        assertFalse(AudioProcessor.candidateReplacesExisting(candidate = lossy128, existing = lossy320))
        assertTrue(AudioProcessor.candidateReplacesExisting(candidate = lossy295, existing = lossy320))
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
        val rg = parsed!!
        // -18.0 - (-14.5) = -3.5 dB ; Opus (-23.0 - (-14.5)) * 256 = -8.5 * 256 = -2176
        assertEquals(-3.5, rg.trackGainDb, 0.02)
        assertEquals(-2176, rg.opusR128Q78)
        assertTrue(rg.trackPeakRatio in 0.90..0.93)

        val opusArgs = rg.buildFfmpegMetadataArgs(AudioFormat.OPUS)
        assertTrue(opusArgs.contains("R128_TRACK_GAIN=-2176"))

        val mp3Args = rg.buildFfmpegMetadataArgs(AudioFormat.MP3)
        assertTrue(mp3Args.any { arg -> arg.startsWith("REPLAYGAIN_TRACK_GAIN=-3.50 dB") })
        assertTrue(mp3Args.any { arg -> arg.startsWith("REPLAYGAIN_TRACK_PEAK=") })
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
        assertEquals(now + 1 * 3600_000L, RetryBackoffPolicy.computeNextRetryMs(1, now))
        assertEquals(now + 2 * 3600_000L, RetryBackoffPolicy.computeNextRetryMs(2, now))
        assertEquals(now + 4 * 3600_000L, RetryBackoffPolicy.computeNextRetryMs(3, now))
        assertEquals(now + 7 * 24 * 3600_000L, RetryBackoffPolicy.computeNextRetryMs(9, now))
    }

    @Test
    fun statsAndStorageForecast_aggregatePlaysOwnedLibraryAndSteadyDailyGrowth() {
        val now = 1_760_000_000_000L
        val dayMs = 86_400_000L
        val plays = listOf(
            PlayEventInput("t1", "Tout tenter", "Damso", "", 205_000L, now - dayMs),
            PlayEventInput("t1", "Tout tenter", "Damso", "", 205_000L, now - 2 * dayMs),
            PlayEventInput("t2", "Kpaflotage", "Suspect 95", "", 165_000L, now - 2 * dayMs)
        )
        val downloads = (1..20).map { i ->
            DownloadEventInput(
                artist = if (i % 2 == 0) "Damso" else "Suspect 95",
                coverUrl = "",
                fileSizeBytes = 8_000_000L,
                addedAtMs = now - (i % 10) * dayMs
            )
        }
        val stats = StatsCalculator.compute(
            periodDays = 30,
            plays = plays,
            downloads = downloads,
            nowMs = now
        )
        assertEquals(3, stats.totalPlays)
        assertTrue(stats.totalMinutesPlayed >= 9)
        assertEquals(20, stats.downloadedTracksInPeriod)
        assertEquals("Tout tenter", stats.topSongs.first().title)

        val steadyPerDay = StorageForecastCalculator.computeSteadyBytesPerDay(
            addedTrackEvents = downloads.map { d -> d.addedAtMs to d.fileSizeBytes },
            nowMs = now
        )
        assertTrue(steadyPerDay > 0L)
        val remDays = StorageForecastCalculator.estimateDaysRemaining(
            freeBytes = 1_000_000_000L,
            reserveBytes = 100_000_000L,
            steadyBytesPerDay = steadyPerDay
        )
        assertNotNull(remDays)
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
