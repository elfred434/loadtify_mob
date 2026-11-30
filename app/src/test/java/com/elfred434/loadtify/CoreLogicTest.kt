package com.elfred434.loadtify

import com.elfred434.loadtify.data.download.DownloadEngine
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.AlbumAffiliationResolver
import com.elfred434.loadtify.data.remote.GeniusClient
import com.elfred434.loadtify.data.remote.ItunesCoverClient
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.data.remote.LrcLibClient
import com.elfred434.loadtify.data.remote.LyricsSearchEngine
import com.elfred434.loadtify.data.remote.ReleaseArtworkMatch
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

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

    @Test
    fun affiliatesIndividualSongsToTrueParentStudioAlbumAndClassifiesThemAutomatically() {
        // 1. Chris Grey - HAUNTED: Deezer only knows the 2-track single (`isGenuineAlbum = false`),
        //    whereas iTunes returns `THE CASTLE NEVER FALLS` (Track 11 / 14, `isGenuineAlbum = true`).
        val deezerSingleOnly = ReleaseArtworkMatch(
            coverUrl = "https://cdn-images.dzcdn.net/images/cover/single123/1000x1000-000000-80-0-0.jpg",
            albumName = "",
            albumArtist = "Chris Grey",
            trackNumber = 1,
            releaseYear = "2024",
            isGenuineAlbum = false,
            totalTracks = 2
        )
        val itunesParentAlbum = ReleaseArtworkMatch(
            coverUrl = "https://is1-ssl.mzstatic.com/image/thumb/Music221/castle/1000x1000bb.jpg",
            albumName = "THE CASTLE NEVER FALLS",
            albumArtist = "Chris Grey",
            trackNumber = 11,
            releaseYear = "2024",
            isGenuineAlbum = true,
            totalTracks = 14
        )
        val hauntedResolved = AlbumAffiliationResolver.pickBestMatch(
            itunes = itunesParentAlbum,
            deezer = deezerSingleOnly,
            title = "HAUNTED"
        )
        assertNotNull(hauntedResolved)
        assertTrue(hauntedResolved!!.isGenuineAlbum)
        assertEquals("THE CASTLE NEVER FALLS", hauntedResolved.albumName)
        assertEquals(11, hauntedResolved.trackNumber)

        // 2. Ninho - Lettre à une femme: Deezer finds `M.I.L.S 3` (17 tracks) even when iTunes misses it
        val deezerMils3 = ReleaseArtworkMatch(
            coverUrl = "https://cdn-images.dzcdn.net/images/cover/mils3/1000x1000-000000-80-0-0.jpg",
            albumName = "M.I.L.S 3",
            albumArtist = "Ninho",
            trackNumber = 3,
            releaseYear = "2020",
            isGenuineAlbum = true,
            totalTracks = 17
        )
        val ninhoResolved = AlbumAffiliationResolver.pickBestMatch(
            itunes = null,
            deezer = deezerMils3,
            title = "Lettre à une femme"
        )
        assertNotNull(ninhoResolved)
        assertTrue(ninhoResolved!!.isGenuineAlbum)
        assertEquals("M.I.L.S 3", ninhoResolved.albumName)

        // 3. Standalone single with NO parent album (`Chris Grey - LOVE OF MY LIFE`) stays non-album
        val standaloneResolved = AlbumAffiliationResolver.pickBestMatch(
            itunes = deezerSingleOnly,
            deezer = null,
            title = "LOVE OF MY LIFE"
        )
        assertNotNull(standaloneResolved)
        assertFalse(standaloneResolved!!.isGenuineAlbum)
        assertEquals("", standaloneResolved.albumName)

        // 4. Rejects DJ mixes & Various Artists compilations
        assertFalse(ItunesCoverClient.samePrimaryArtist("Aya Nakamura", "Dredw"))
        assertFalse(ItunesCoverClient.samePrimaryArtist("Chris Grey", "Various Artists"))
        assertTrue(ItunesCoverClient.isCompilationLikeTitle("AFROSTYLE MIX 002 (DJ Mix)"))

        // 5. Library classification: even a SINGLE downloaded song (`HAUNTED`) affiliated with
        //    `THE CASTLE NEVER FALLS` is immediately classified into `Albums`, and later songs
        //    (`LET THE WORLD BURN`, track #4) group into the exact same album sorted by track number!
        val hauntedSaved = TrackEntity(
            id = "cg-11",
            title = "HAUNTED",
            artist = "Chris Grey",
            album = "THE CASTLE NEVER FALLS",
            albumArtist = "Chris Grey",
            durationSec = 175,
            trackNumber = 11,
            releaseYear = "2024",
            format = "m4a",
            filePath = "/tmp/haunted.m4a",
            releaseCategory = ReleaseClassifier.CATEGORY_ALBUM
        )
        val standaloneSingleSaved = TrackEntity(
            id = "cg-single",
            title = "LOVE OF MY LIFE",
            artist = "Chris Grey",
            album = "",
            albumArtist = "Chris Grey",
            durationSec = 160,
            trackNumber = 1,
            releaseYear = "2025",
            format = "m4a",
            filePath = "/tmp/loml.m4a",
            releaseCategory = ReleaseClassifier.CATEGORY_SINGLE
        )

        val albumsAfterFirstSong = ReleaseClassifier.groupLibraryAlbums(
            listOf(hauntedSaved, standaloneSingleSaved)
        )
        assertEquals(1, albumsAfterFirstSong.size)
        assertEquals("THE CASTLE NEVER FALLS", albumsAfterFirstSong.first().first)
        assertEquals("Chris Grey · THE CASTLE NEVER FALLS", ReleaseClassifier.formatTrackRowSubtitle(hauntedSaved))
        assertEquals("Chris Grey · Titre simple", ReleaseClassifier.formatTrackRowSubtitle(standaloneSingleSaved))

        // Add a second song from the same album (even with `(Deluxe)` suffix!) -> merges & sorts #4 before #11
        val letTheWorldBurnSaved = hauntedSaved.copy(
            id = "cg-4",
            title = "LET THE WORLD BURN",
            album = "THE CASTLE NEVER FALLS (Deluxe)",
            trackNumber = 4
        )
        val albumsAfterSecondSong = ReleaseClassifier.groupLibraryAlbums(
            listOf(hauntedSaved, letTheWorldBurnSaved, standaloneSingleSaved)
        )
        assertEquals(1, albumsAfterSecondSong.size)
        assertEquals("THE CASTLE NEVER FALLS", albumsAfterSecondSong.first().first)
        assertEquals(
            listOf("LET THE WORLD BURN", "HAUNTED"),
            albumsAfterSecondSong.first().third.map { it.title }
        )

        // Title-track (`After Hours` on 14-track album `After Hours`) also classifies cleanly into `Albums`
        val titleTrackSaved = hauntedSaved.copy(
            id = "tw-13",
            title = "After Hours",
            artist = "The Weeknd",
            album = "After Hours",
            albumArtist = "The Weeknd",
            trackNumber = 13,
            releaseCategory = ReleaseClassifier.CATEGORY_ALBUM
        )
        val titleTrackAlbums = ReleaseClassifier.groupLibraryAlbums(listOf(titleTrackSaved))
        assertEquals(1, titleTrackAlbums.size)
        assertEquals("After Hours", titleTrackAlbums.first().first)
        assertEquals("The Weeknd · After Hours", ReleaseClassifier.formatTrackRowSubtitle(titleTrackSaved))
    }

    @Test
    fun lyricsParserShiftsTimestampsExtractsMatchingSnippetsAndCleansProviderCredits() {
        val sampleLrc = """
            [00:00.50] 作词 : Chris Grey
            [00:01.00] 作曲 : Chris Grey
            [00:10.30] Send a chill down to your bones
            [00:13.97] Watch me behind closed doors
            [00:18.23] My mind is running out of patience
        """.trimIndent()

        // 1. Provider credit cleaning (`LrcLibClient.parseCleanedLrcText`)
        val cleaned = LrcLibClient.parseCleanedLrcText(sampleLrc, "NetEase")
        assertTrue(cleaned.hasAny)
        assertFalse(cleaned.plain.contains("作词"))
        assertTrue(cleaned.synced.contains("Send a chill down to your bones"))

        // Instrumental detection (`纯音乐`) returns empty payload (`!hasAny`)
        val instrumental = LrcLibClient.parseCleanedLrcText("[00:00.00] 纯音乐，请欣赏", "NetEase")
        assertFalse(instrumental.hasAny)

        // 2. Excerpt & exact timestamp extraction (`LrcParser.extractMatchingExcerpt`)
        val matchPair = LrcParser.extractMatchingExcerpt(
            syncedLyrics = cleaned.synced,
            plainLyrics = cleaned.plain,
            query = "chill down to your bones"
        )
        assertNotNull(matchPair)
        assertTrue(matchPair!!.first.contains("Send a chill down to your bones"))
        assertEquals(10_300L, matchPair.second)

        // 3. LRC timing shift (`LrcParser.shiftTimestamps` +500ms and clamping at 0ms)
        val shiftedPlus = LrcParser.shiftTimestamps("[00:00.20] Intro\n[00:10.30] Verse", 500L)
        val parsedPlus = LrcParser.parse(shiftedPlus)
        assertEquals(700L, parsedPlus[0].timeMs)
        assertEquals(10_800L, parsedPlus[1].timeMs)

        val shiftedClamped = LrcParser.shiftTimestamps("[00:00.20] Intro\n[00:10.30] Verse", -1000L)
        val parsedClamped = LrcParser.parse(shiftedClamped)
        assertEquals(0L, parsedClamped[0].timeMs)
        assertEquals(9_300L, parsedClamped[1].timeMs)

        // 4. Video title splitting for song-by-lyrics search (`LyricsSearchEngine`)
        val parsedVideo = LyricsSearchEngine.cleanVideoTitleToSongSeed(
            rawVideoTitle = "Chris Grey - HAUNTED (Official Lyric Video)",
            rawChannel = "Chris Grey - Topic"
        )
        assertNotNull(parsedVideo)
        assertEquals("Chris Grey", parsedVideo!!.artistHint)
        assertEquals("HAUNTED", parsedVideo.titleHint)

        val parsedFallbackChannel = LyricsSearchEngine.cleanVideoTitleToSongSeed(
            rawVideoTitle = "Blinding Lights (Lyrics)",
            rawChannel = "The Weeknd - Topic"
        )
        assertNotNull(parsedFallbackChannel)
        assertEquals("The Weeknd", parsedFallbackChannel!!.artistHint)
        assertEquals("Blinding Lights", parsedFallbackChannel.titleHint)
    }

    @Test
    fun geniusClientExtractsClean2026LyricsParsesSearchAndBuildsSlugs() {
        // 1. Canonical Genius URL detection & slug builder
        assertTrue(GeniusClient.isGeniusUrl("https://genius.com/Chris-grey-haunted-lyrics"))
        assertFalse(GeniusClient.isGeniusUrl("https://genius.com/api/search/multi?q=test"))
        assertTrue(LinkResolver.looksLikeSupportedLink("Paroles sur Genius : https://genius.com/Chris-grey-haunted-lyrics"))

        assertEquals(
            "https://genius.com/Chris-grey-haunted-lyrics",
            GeniusClient.buildDirectGeniusUrl("Chris Grey", "HAUNTED")
        )
        assertEquals(
            "https://genius.com/Stromae-papaoutai-lyrics",
            GeniusClient.buildDirectGeniusUrl("Stromae", "Papaoutai (Official Video)")
        )

        // 2. 2025-2026 Genius SSR HTML (`[data-lyrics-container="true"]` with nested `data-exclude-from-selection="true"` bio/header)
        val geniusHtml = """
            <html>
            <head>
              <meta property="og:title" content="Chris Grey – HAUNTED" />
              <title>Chris Grey – HAUNTED Lyrics | Genius Lyrics</title>
            </head>
            <body>
              <div id="lyrics-root">
                <div data-lyrics-container="true" class="Lyrics__Container-sc-1ynbvzw-1 kUgSbL">
                  <div data-exclude-from-selection="true" class="LyricsHeader__Container-sc-2ca6447a-1">
                    <div>18 Contributors</div>
                    <div>Translations · Français</div>
                    <h1>HAUNTED Lyrics</h1>
                    <div class="SongBioPreview">“HAUNTED” is a dark pop single by Chris Grey.</div>
                  </div>
                  [Verse 1]<br/>
                  <a href="/3019/Chris-grey-haunted/Chill"><span>Send a chill down to your bones</span></a><br/>
                  Watch me behind closed doors<br/>
                  I&#x27;m losing my patience
                </div>
                <div class="InreadAd__Container">Ad</div>
                <div data-lyrics-container="true" class="Lyrics__Container-sc-1ynbvzw-1 kUgSbL">
                  [Chorus]<br/>
                  You might also like<br/>
                  See Chris Grey LiveGet tickets as low as $45<br/>
                  Now my heart &amp; soul are haunted14Embed
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()

        val extracted = GeniusClient.extractLyricsFromHtml(geniusHtml)
        assertFalse(extracted.contains("Contributors"))
        assertFalse(extracted.contains("SongBioPreview"))
        assertFalse(extracted.contains("dark pop single"))
        assertFalse(extracted.contains("You might also like"))
        assertFalse(extracted.contains("Get tickets"))
        assertFalse(extracted.endsWith("Embed"))
        assertTrue(extracted.startsWith("[Verse 1]\nSend a chill down to your bones"))
        assertTrue(extracted.contains("I'm losing my patience"))
        assertTrue(extracted.contains("[Chorus]\nNow my heart & soul are haunted"))

        val (artist, title) = GeniusClient.extractArtistAndTitleFromHtml(
            geniusHtml,
            "https://genius.com/Chris-grey-haunted-lyrics"
        )
        assertEquals("Chris Grey", artist)
        assertEquals("HAUNTED", title)

        // 3. Genius search JSON parsing (`sections[].hits[]` + `highlights`) & translation noise filtering
        val sampleSearchJson = """
            {
              "meta": { "status": 200 },
              "response": {
                "sections": [
                  {
                    "type": "lyric",
                    "hits": [
                      {
                        "type": "song",
                        "highlights": [{ "property": "lyrics", "value": "Send a chill down to your bones\nWatch me behind closed doors" }],
                        "result": {
                          "_type": "song",
                          "id": 991122,
                          "title": "Chris Grey - HAUNTED (Traduction Française)",
                          "url": "https://genius.com/Genius-traductions-chris-grey-haunted-traduction-francaise-lyrics",
                          "primary_artist": { "name": "Genius Traductions" }
                        }
                      },
                      {
                        "type": "song",
                        "highlights": [{ "property": "lyrics", "value": "Send a chill down to your bones\nWatch me behind closed doors" }],
                        "result": {
                          "_type": "song",
                          "id": 884411,
                          "title": "HAUNTED",
                          "url": "https://genius.com/Chris-grey-haunted-lyrics",
                          "song_art_image_url": "https://images.genius.com/haunted.jpg",
                          "primary_artist": { "name": "Chris Grey" }
                        }
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val hits = GeniusClient.parseSearchResponse(sampleSearchJson)
        assertEquals(2, hits.size)
        assertTrue(hits[1].highlightedSnippet.contains("Send a chill down to your bones"))

        val best = GeniusClient.pickBestSongHit(hits, wantedTitle = "HAUNTED", wantedArtist = "Chris Grey")
        assertNotNull(best)
        assertEquals("Chris Grey", best!!.artist)
        assertEquals("https://genius.com/Chris-grey-haunted-lyrics", best.url)
    }

    @Test
    fun canonicalSongKeyMatchesCrossPlatformVariantsWhileKeepingVersionsDistinct() {
        // Same song across Spotify / Deezer / YouTube
        val kSpotify = ReleaseClassifier.canonicalSongMatchKey(
            artist = "Ninho, Fally Ipupa",
            title = "À Kinshasa (feat. Fally Ipupa)"
        )
        val kYoutube = ReleaseClassifier.canonicalSongMatchKey(
            artist = "Ninho",
            title = "A Kinshasa (Clip Officiel)"
        )
        assertEquals(kSpotify, kYoutube)

        val kHauntedOriginal = ReleaseClassifier.canonicalSongMatchKey("Chris Grey", "HAUNTED")
        val kHauntedLyricVideo = ReleaseClassifier.canonicalSongMatchKey("Chris Grey", "Haunted (Official Lyric Video)")
        assertEquals(kHauntedOriginal, kHauntedLyricVideo)

        // Remixes / Sped Up / Live versions MUST NOT be collapsed into the studio version
        val kHauntedSpedUp = ReleaseClassifier.canonicalSongMatchKey("Chris Grey", "HAUNTED (Sped Up)")
        val kHauntedRemix = ReleaseClassifier.canonicalSongMatchKey("Chris Grey", "HAUNTED - Club Remix")
        assertNotEquals(kHauntedOriginal, kHauntedSpedUp)
        assertNotEquals(kHauntedOriginal, kHauntedRemix)
    }

    @Test
    fun downloadEngineMatchesExistingTrackWithoutRedownloadingAndChecksValidAudioFile() {
        val tempAudio = File.createTempFile("loadtify_test_track_", ".m4a")
        tempAudio.writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x03))
        val emptyAudio = File.createTempFile("loadtify_empty_track_", ".m4a")

        try {
            val existingNinho = TrackEntity(
                id = "track-1",
                title = "Lettre à une femme",
                artist = "Ninho",
                album = "Destin",
                albumArtist = "Ninho",
                durationSec = 175,
                trackNumber = 3,
                releaseYear = "2019",
                format = "m4a",
                filePath = tempAudio.absolutePath,
                sourceUrl = "https://open.spotify.com/track/abc123"
            )
            val brokenEntry = TrackEntity(
                id = "track-broken",
                title = "Broken Song",
                artist = "Artist",
                album = "",
                albumArtist = "Artist",
                durationSec = 120,
                trackNumber = 1,
                releaseYear = "2024",
                format = "m4a",
                filePath = emptyAudio.absolutePath // 0 bytes!
            )
            val lib = listOf(existingNinho, brokenEntry)

            // 1. Matches cross-platform playlist track with extra YouTube suffix & collaborator
            val matched = DownloadEngine.matchExistingTrack(
                libraryTracks = lib,
                title = "Lettre a une femme (Official Audio)",
                artist = "Ninho, Invité",
                requireFileExists = true
            )
            assertNotNull(matched)
            assertEquals("track-1", matched!!.id)

            // 2. Does NOT falsely match a Remix against the studio track
            val remixMatch = DownloadEngine.matchExistingTrack(
                libraryTracks = lib,
                title = "Lettre à une femme (Slowed + Reverb)",
                artist = "Ninho",
                requireFileExists = true
            )
            assertNull(remixMatch)

            // 3. Rejects 0-byte / missing audio files so broken tracks CAN be re-downloaded
            val brokenMatch = DownloadEngine.matchExistingTrack(
                libraryTracks = lib,
                title = "Broken Song",
                artist = "Artist",
                requireFileExists = true
            )
            assertNull(brokenMatch)

            // 4. Detects in-flight duplicate tasks across playlists
            val inFlightTask = DownloadTaskEntity(
                taskId = "task-99",
                title = "HAUNTED",
                artist = "Chris Grey",
                album = "",
                albumArtist = "Chris Grey",
                coverUrl = "",
                durationSec = 182,
                trackNumber = 1,
                releaseYear = "2024",
                explicit = false,
                source = "spotify",
                sourceUrl = "https://open.spotify.com/track/haunted99",
                directMediaUrl = "",
                format = "m4a"
            )
            assertTrue(
                DownloadEngine.isSameSongAsTask(
                    task = inFlightTask,
                    title = "Haunted (Official Video)",
                    artist = "Chris Grey"
                )
            )
            assertFalse(
                DownloadEngine.isSameSongAsTask(
                    task = inFlightTask,
                    title = "HAUNTED (Acoustic)",
                    artist = "Chris Grey"
                )
            )
        } finally {
            tempAudio.delete()
            emptyAudio.delete()
        }
    }

    @Test
    fun geniusClientUnmasksBuildTimeSecretTokenCleanly() {
        val rawSecret = "genius_secret_test_value_12345"
        val rawBytes = rawSecret.toByteArray(Charsets.UTF_8)
        val keyBytes = ByteArray(rawBytes.size) { idx -> ((idx * 31 + 17) and 0xFF).toByte() }
        val maskedBytes = ByteArray(rawBytes.size) { idx -> (rawBytes[idx].toInt() xor keyBytes[idx].toInt()).toByte() }

        val maskedB64 = Base64.getEncoder().encodeToString(maskedBytes)
        val keyB64 = Base64.getEncoder().encodeToString(keyBytes)

        assertEquals(rawSecret, GeniusClient.unmaskBuildSecretToken(maskedB64, keyB64))
        assertEquals("", GeniusClient.unmaskBuildSecretToken("", ""))
        assertEquals("", GeniusClient.unmaskBuildSecretToken(maskedB64, "AAAA"))
    }
}
