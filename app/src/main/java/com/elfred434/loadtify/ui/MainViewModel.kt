package com.elfred434.loadtify.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.elfred434.loadtify.LoadtifyApp
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.PlaylistEntity
import com.elfred434.loadtify.data.local.PlaylistTrackCrossRef
import com.elfred434.loadtify.data.local.PlaylistWithTracks
import com.elfred434.loadtify.data.local.PodcastSubscriptionEntity
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.local.UserSettings
import com.elfred434.loadtify.data.local.WatchEntryEntity
import com.elfred434.loadtify.data.remote.DeezerApi
import com.elfred434.loadtify.data.remote.LinkResolver
import com.elfred434.loadtify.data.remote.LrcLibClient
import com.elfred434.loadtify.data.remote.LyricsSearchEngine
import com.elfred434.loadtify.data.remote.PodcastClient
import com.elfred434.loadtify.data.remote.YouTubeMusicClient
import com.elfred434.loadtify.data.update.ApkInstallPreparation
import com.elfred434.loadtify.data.update.AppReleaseInfo
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.UpdateCheckResult
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.ChartBundle
import com.elfred434.loadtify.model.DiscoverBundle
import com.elfred434.loadtify.model.LrcParser
import com.elfred434.loadtify.model.LyricTrackMatch
import com.elfred434.loadtify.model.LyricsCandidate
import com.elfred434.loadtify.model.MissingLyricsScanState
import com.elfred434.loadtify.model.PodcastEpisodeItem
import com.elfred434.loadtify.model.PodcastShowCard
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedAlbumCard
import com.elfred434.loadtify.model.ResolvedArtistCard
import com.elfred434.loadtify.model.ResolvedCollection
import com.elfred434.loadtify.model.ResolvedPlaylistCard
import com.elfred434.loadtify.model.ResolvedTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableRelease: AppReleaseInfo? = null,
    val statusMessage: String? = null,
    val signatureSha256: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as LoadtifyApp).container
    private val dao = container.database.libraryDao()
    private val settingsStore = container.settingsStore
    val downloadEngine = container.downloadEngine
    val player = container.playerController

    val allTracks: StateFlow<List<TrackEntity>> = dao.observeAllTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTracks: StateFlow<List<TrackEntity>> = dao.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistWithTracks>> = dao.observePlaylistsWithTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadTasks: StateFlow<List<DownloadTaskEntity>> = dao.observeDownloadTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchedEntries: StateFlow<List<WatchEntryEntity>> = dao.observeWatchedEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val podcastSubscriptions: StateFlow<List<PodcastSubscriptionEntity>> = dao.observePodcastSubscriptions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userSettings: StateFlow<UserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val ytDlpVersion: StateFlow<String> = downloadEngine.ytDlpVersion
    val isQueuePaused: StateFlow<Boolean> = downloadEngine.isQueuePaused

    // --- LinkView (`LinkScreen`) State ---
    private val _currentLinkUrl = MutableStateFlow("")
    val currentLinkUrl: StateFlow<String> = _currentLinkUrl

    private val _isResolvingLink = MutableStateFlow(false)
    val isResolvingLink: StateFlow<Boolean> = _isResolvingLink

    private val _activeCollection = MutableStateFlow<ResolvedCollection?>(null)
    val activeCollection: StateFlow<ResolvedCollection?> = _activeCollection

    private val _linkError = MutableStateFlow<String?>(null)
    val linkError: StateFlow<String?> = _linkError

    // --- Multi-Entity Search (`SearchScreen`) State ---
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError

    private val _searchTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val searchTracks: StateFlow<List<ResolvedTrack>> = _searchTracks

    private val _searchAlbums = MutableStateFlow<List<ResolvedAlbumCard>>(emptyList())
    val searchAlbums: StateFlow<List<ResolvedAlbumCard>> = _searchAlbums

    private val _searchArtists = MutableStateFlow<List<ResolvedArtistCard>>(emptyList())
    val searchArtists: StateFlow<List<ResolvedArtistCard>> = _searchArtists

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches

    // --- Lyrics Search ("Trouver un titre par ses paroles") & Interactive Lyrics Picker ---
    private val _searchByLyricsMode = MutableStateFlow(false)
    val searchByLyricsMode: StateFlow<Boolean> = _searchByLyricsMode

    private val _lyricsSearchQuery = MutableStateFlow("")
    val lyricsSearchQuery: StateFlow<String> = _lyricsSearchQuery

    private val _isSearchingByLyrics = MutableStateFlow(false)
    val isSearchingByLyrics: StateFlow<Boolean> = _isSearchingByLyrics

    private val _lyricsTrackMatches = MutableStateFlow<List<LyricTrackMatch>>(emptyList())
    val lyricsTrackMatches: StateFlow<List<LyricTrackMatch>> = _lyricsTrackMatches

    private val _isFetchingTrackLyrics = MutableStateFlow(false)
    val isFetchingTrackLyrics: StateFlow<Boolean> = _isFetchingTrackLyrics

    private val _lyricsPickerTargetTrack = MutableStateFlow<TrackEntity?>(null)
    val lyricsPickerTargetTrack: StateFlow<TrackEntity?> = _lyricsPickerTargetTrack

    private val _lyricsPickerQuery = MutableStateFlow("")
    val lyricsPickerQuery: StateFlow<String> = _lyricsPickerQuery

    private val _isSearchingLyricsCandidates = MutableStateFlow(false)
    val isSearchingLyricsCandidates: StateFlow<Boolean> = _isSearchingLyricsCandidates

    private val _lyricsCandidates = MutableStateFlow<List<LyricsCandidate>>(emptyList())
    val lyricsCandidates: StateFlow<List<LyricsCandidate>> = _lyricsCandidates

    private val _missingLyricsScan = MutableStateFlow(MissingLyricsScanState())
    val missingLyricsScan: StateFlow<MissingLyricsScanState> = _missingLyricsScan

    // --- 4-Tab Charts State (`ChartsView.vue`) ---
    private val _chartBundle = MutableStateFlow(ChartBundle())
    val chartBundle: StateFlow<ChartBundle> = _chartBundle

    private val _chartTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val chartTracks: StateFlow<List<ResolvedTrack>> = _chartTracks

    private val _isLoadingCharts = MutableStateFlow(false)
    val isLoadingCharts: StateFlow<Boolean> = _isLoadingCharts

    // --- Personalized Discover + Finder State (`DiscoverHubView.vue`) ---
    private val _discoverBundle = MutableStateFlow(DiscoverBundle())
    val discoverBundle: StateFlow<DiscoverBundle> = _discoverBundle

    private val _discoverTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val discoverTracks: StateFlow<List<ResolvedTrack>> = _discoverTracks

    private val _discoverSeedLabel = MutableStateFlow("")
    val discoverSeedLabel: StateFlow<String> = _discoverSeedLabel

    private val _isLoadingDiscover = MutableStateFlow(false)
    val isLoadingDiscover: StateFlow<Boolean> = _isLoadingDiscover

    private val _finderQuery = MutableStateFlow("")
    val finderQuery: StateFlow<String> = _finderQuery

    private val _isFinderSearching = MutableStateFlow(false)
    val isFinderSearching: StateFlow<Boolean> = _isFinderSearching

    private val _finderTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val finderTracks: StateFlow<List<ResolvedTrack>> = _finderTracks

    private val _finderAlbums = MutableStateFlow<List<ResolvedAlbumCard>>(emptyList())
    val finderAlbums: StateFlow<List<ResolvedAlbumCard>> = _finderAlbums

    private val _finderArtists = MutableStateFlow<List<ResolvedArtistCard>>(emptyList())
    val finderArtists: StateFlow<List<ResolvedArtistCard>> = _finderArtists

    // --- Similar Radio State (`SimilarView.vue`) ---
    private val _similarSeedTitle = MutableStateFlow("")
    val similarSeedTitle: StateFlow<String> = _similarSeedTitle

    private val _similarSeedArtist = MutableStateFlow("")
    val similarSeedArtist: StateFlow<String> = _similarSeedArtist

    private val _similarSeedCoverUrl = MutableStateFlow("")
    val similarSeedCoverUrl: StateFlow<String> = _similarSeedCoverUrl

    private val _similarTracks = MutableStateFlow<List<ResolvedTrack>>(emptyList())
    val similarTracks: StateFlow<List<ResolvedTrack>> = _similarTracks

    private val _isLoadingSimilar = MutableStateFlow(false)
    val isLoadingSimilar: StateFlow<Boolean> = _isLoadingSimilar

    private val _isLoadingMoreSimilar = MutableStateFlow(false)
    val isLoadingMoreSimilar: StateFlow<Boolean> = _isLoadingMoreSimilar

    // --- Monitor (`MonitorView.vue`) State ---
    private val _isCheckingWatches = MutableStateFlow(false)
    val isCheckingWatches: StateFlow<Boolean> = _isCheckingWatches

    // --- Podcasts (`PodcastsView.vue`) State ---
    private val _podcastSearchResults = MutableStateFlow<List<PodcastShowCard>>(emptyList())
    val podcastSearchResults: StateFlow<List<PodcastShowCard>> = _podcastSearchResults

    private val _isSearchingPodcasts = MutableStateFlow(false)
    val isSearchingPodcasts: StateFlow<Boolean> = _isSearchingPodcasts

    private val _activePodcastShow = MutableStateFlow<PodcastShowCard?>(null)
    val activePodcastShow: StateFlow<PodcastShowCard?> = _activePodcastShow

    private val _activePodcastEpisodes = MutableStateFlow<List<PodcastEpisodeItem>>(emptyList())
    val activePodcastEpisodes: StateFlow<List<PodcastEpisodeItem>> = _activePodcastEpisodes

    private val _isLoadingPodcastEpisodes = MutableStateFlow(false)
    val isLoadingPodcastEpisodes: StateFlow<Boolean> = _isLoadingPodcastEpisodes

    // --- In-App Update State ---
    private val _updateState = MutableStateFlow(
        UpdateUiState(signatureSha256 = AppUpdater.installedSignatureSha256(application))
    )
    val updateState: StateFlow<UpdateUiState> = _updateState

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents

    private val _navigationRequest = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigationRequest: SharedFlow<String> = _navigationRequest

    @Volatile
    private var pendingNavigationRoute: String? = null

    fun consumePendingRoute(): String? {
        val route = pendingNavigationRoute
        pendingNavigationRoute = null
        return route
    }

    private fun requestNavigation(route: String) {
        pendingNavigationRoute = route
        _navigationRequest.tryEmit(route)
    }

    init {
        viewModelScope.launch {
            allTracks.collect { tracks ->
                player.syncTrackMetadata(tracks)
            }
        }
        loadCharts("top")
        loadDiscover("for_you")
        viewModelScope.launch {
            val s = settingsStore.settingsFlow.first()
            if (s.autoCheckUpdates) {
                checkUpdates(silentIfUpToDate = true)
            }
        }
    }

    fun submitQueryOrLink(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return
        if (LinkResolver.looksLikeSupportedLink(trimmed)) {
            openLink(trimmed)
        } else {
            requestNavigation("search")
            if (_searchByLyricsMode.value) {
                executeLyricsTrackSearch(trimmed)
            } else {
                executeSearch(trimmed)
            }
        }
    }

    fun handleSharedText(sharedText: String) {
        submitQueryOrLink(sharedText)
    }

    fun openLink(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isBlank()) return
        _currentLinkUrl.value = url
        _isResolvingLink.value = true
        _linkError.value = null
        _activeCollection.value = null
        requestNavigation("link")

        viewModelScope.launch {
            runCatching {
                LinkResolver.resolveLink(
                    rawInput = url,
                    cacheDir = downloadEngine.ytdlpCacheDir,
                    ensureYtDlpReady = downloadEngine::ensureInitialized
                )
            }.onSuccess { col ->
                _isResolvingLink.value = false
                _activeCollection.value = col
            }.onFailure { e ->
                _isResolvingLink.value = false
                _linkError.value = e.message ?: "Impossible d'analyser ce lien"
            }
        }
    }

    fun retryCurrentLink() {
        val url = _currentLinkUrl.value
        if (url.isNotBlank()) openLink(url)
    }

    fun openAlbumCard(album: ResolvedAlbumCard) {
        val cleanId = album.id.removePrefix("deezer:album:")
        val url = album.sourceUrl.ifBlank { "https://www.deezer.com/album/$cleanId" }
        openLink(url)
    }

    fun openCatalogAlbum(artist: String, albumTitle: String) {
        val cleanAlbum = albumTitle.trim()
        val cleanArtist = artist.split(",").firstOrNull()?.trim().orEmpty()
        if (cleanAlbum.isBlank()) return
        viewModelScope.launch {
            val found = runCatching {
                val results = DeezerApi.searchAlbums("$cleanArtist $cleanAlbum".trim(), limit = 12)
                results.firstOrNull { card ->
                    val sameAlb = ReleaseClassifier.canonicalAlbumGroupKey(card.title) ==
                        ReleaseClassifier.canonicalAlbumGroupKey(cleanAlbum)
                    val isMultiTrack = card.recordType.lowercase() != "single"
                    sameAlb && isMultiTrack
                } ?: results.firstOrNull { card ->
                    card.recordType.lowercase() != "single"
                }
            }.getOrNull()

            if (found != null) {
                openAlbumCard(found)
            } else {
                requestNavigation("search")
                executeSearch("$cleanArtist $cleanAlbum".trim())
            }
        }
    }

    fun openArtistCard(artist: ResolvedArtistCard) {
        val cleanId = artist.id.removePrefix("deezer:artist:")
        val url = artist.sourceUrl.ifBlank { "https://www.deezer.com/artist/$cleanId" }
        openLink(url)
    }

    fun openPlaylistCard(playlist: ResolvedPlaylistCard) {
        val cleanId = playlist.id.removePrefix("deezer:playlist:")
        val url = playlist.sourceUrl.ifBlank { "https://www.deezer.com/playlist/$cleanId" }
        openLink(url)
    }

    fun executeSearch(rawQuery: String = _searchQuery.value) {
        val input = rawQuery.trim()
        if (input.isBlank()) return
        if (LinkResolver.looksLikeSupportedLink(input)) {
            openLink(input)
            return
        }

        _searchQuery.value = input
        _isSearching.value = true
        _searchError.value = null
        _recentSearches.update { prev ->
            (listOf(input) + prev.filterNot { it.equals(input, ignoreCase = true) }).take(10)
        }

        // Also trigger lyric-phrase search automatically when typing 3+ words so the `Paroles` tab is ready!
        if (input.split(Regex("\\s+")).size >= 3) {
            executeLyricsTrackSearch(input, syncMainQuery = false)
        }

        viewModelScope.launch {
            val tracksDef = async { runCatching { DeezerApi.searchTracks(input, 30) }.getOrDefault(emptyList()) }
            val albumsDef = async { runCatching { DeezerApi.searchAlbums(input, 14) }.getOrDefault(emptyList()) }
            val artistsDef = async { runCatching { DeezerApi.searchArtists(input, 10) }.getOrDefault(emptyList()) }

            val tracks = tracksDef.await()
            val albums = albumsDef.await()
            val artists = artistsDef.await()

            _searchTracks.value = tracks
            _searchAlbums.value = albums
            _searchArtists.value = artists
            _isSearching.value = false

            if (tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
                _searchError.value = "Aucun résultat trouvé pour « $input »."
            }
        }
    }

    fun setSearchByLyricsMode(enabled: Boolean) {
        _searchByLyricsMode.value = enabled
        if (enabled && _searchQuery.value.isNotBlank() && _lyricsSearchQuery.value != _searchQuery.value) {
            executeLyricsTrackSearch(_searchQuery.value, syncMainQuery = false)
        }
    }

    fun executeLyricsTrackSearch(rawPhrase: String, syncMainQuery: Boolean = true) {
        val phrase = rawPhrase.trim()
        if (phrase.isBlank()) {
            _lyricsSearchQuery.value = ""
            _lyricsTrackMatches.value = emptyList()
            return
        }
        if (LinkResolver.looksLikeSupportedLink(phrase)) {
            openLink(phrase)
            return
        }
        _lyricsSearchQuery.value = phrase
        if (syncMainQuery) {
            _searchQuery.value = phrase
            _recentSearches.update { prev ->
                (listOf(phrase) + prev.filterNot { it.equals(phrase, ignoreCase = true) }).take(10)
            }
        }
        _isSearchingByLyrics.value = true
        viewModelScope.launch {
            val results = runCatching {
                LyricsSearchEngine.searchTracksByLyrics(
                    rawPhrase = phrase,
                    localLibraryTracks = allTracks.value
                )
            }.getOrDefault(emptyList())
            _lyricsTrackMatches.value = results
            _isSearchingByLyrics.value = false
        }
    }

    fun playLyricMatch(match: LyricTrackMatch, jumpToMatchedLine: Boolean = true) {
        player.playLyricMatch(match, jumpToMatchedLine = jumpToMatchedLine)
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
    }

    // --- 4-Tab Charts (`ChartsView.vue`) ---
    fun loadCharts(category: String = "top") {
        viewModelScope.launch {
            _isLoadingCharts.value = true
            if (category == "top") {
                val bundle = runCatching { DeezerApi.fetchChart(limit = 30) }.getOrDefault(ChartBundle())
                if (bundle.tracks.isNotEmpty() || bundle.albums.isNotEmpty()) {
                    _chartBundle.value = bundle
                    _chartTracks.value = bundle.tracks
                }
            } else {
                val query = when (category) {
                    "pop" -> "pop hits global 2026"
                    "rap" -> "rap français hip hop hits"
                    "afro" -> "afrobeats burna boy rema asake"
                    "dance" -> "dance club electro hits"
                    else -> "top hits"
                }
                val tracksDef = async { runCatching { DeezerApi.searchTracks(query, 30) }.getOrDefault(emptyList()) }
                val albumsDef = async { runCatching { DeezerApi.searchAlbums(query, 16) }.getOrDefault(emptyList()) }
                val artistsDef = async { runCatching { DeezerApi.searchArtists(query, 12) }.getOrDefault(emptyList()) }
                val tracks = tracksDef.await()
                val albums = albumsDef.await()
                val artists = artistsDef.await()
                _chartTracks.value = tracks
                _chartBundle.update { prev ->
                    prev.copy(
                        tracks = tracks.ifEmpty { prev.tracks },
                        albums = albums.ifEmpty { prev.albums },
                        artists = artists.ifEmpty { prev.artists }
                    )
                }
            }
            _isLoadingCharts.value = false
        }
    }

    // --- Personalized Discover + Finder (`DiscoverHubView.vue`) ---
    fun loadDiscover(mood: String = "for_you") {
        viewModelScope.launch {
            _isLoadingDiscover.value = true
            val tracksSnapshot = dao.observeAllTracks().first()
            val blocked = settingsStore.settingsFlow.first().blockedDiscoverArtists

            val rankedArtists = tracksSnapshot
                .flatMap { t ->
                    t.artist.split(",", "&", "feat.", "ft.")
                        .map { it.trim() }
                        .filter { it.length > 1 && !it.equals("Artiste inconnu", ignoreCase = true) }
                        .map { name -> name to (1 + t.playCount * 2 + if (t.liked) 4 else 0) }
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, scores) -> scores.sum() }
                .entries
                .sortedByDescending { it.value }
                .map { it.key }
                .filterNot { it.lowercase() in blocked }

            val ownedArtistKeys = rankedArtists.map { it.lowercase() }.toSet()
            val ownedAlbumKeys = tracksSnapshot
                .filter { it.album.isNotBlank() }
                .map { "${it.albumArtist.ifBlank { it.artist }.trim().lowercase()}|${it.album.trim().lowercase()}" }
                .toSet()

            if (mood == "for_you") {
                _discoverSeedLabel.value = rankedArtists.take(2).joinToString(", ")
                val bundle = runCatching {
                    DeezerApi.buildPersonalizedDiscover(
                        seedArtists = rankedArtists.take(5),
                        ownedArtistKeys = ownedArtistKeys,
                        ownedAlbumKeys = ownedAlbumKeys,
                        blockedArtistKeys = blocked
                    )
                }.getOrDefault(DiscoverBundle())
                _discoverBundle.value = bundle

                val seed = rankedArtists.firstOrNull()
                val trackFeed = if (seed != null) {
                    runCatching { DeezerApi.findSimilarTracks(artist = seed, title = "", limit = 25) }
                        .getOrDefault(emptyList())
                } else {
                    bundle.fallbackTracks.ifEmpty {
                        runCatching { DeezerApi.fetchTrendingTracks(25) }.getOrDefault(emptyList())
                    }
                }
                _discoverTracks.value = trackFeed
            } else {
                _discoverSeedLabel.value = ""
                val moodQuery = when (mood) {
                    "afrobeats" -> "afrobeats amapiano hits"
                    "french_rap" -> "rap fr nouveautés"
                    "chill" -> "chill r&b soul late night"
                    "electro" -> "melodic house electronic"
                    else -> "hits 2026"
                }
                _discoverTracks.value = runCatching { DeezerApi.searchTracks(moodQuery, 25) }.getOrDefault(emptyList())
            }
            _isLoadingDiscover.value = false
        }
    }

    fun runDiscoverFinder(rawQuery: String) {
        val q = rawQuery.trim()
        _finderQuery.value = q
        if (q.isBlank()) {
            _finderTracks.value = emptyList()
            _finderAlbums.value = emptyList()
            _finderArtists.value = emptyList()
            return
        }
        viewModelScope.launch {
            _isFinderSearching.value = true
            val tDef = async { runCatching { DeezerApi.searchTracks(q, 10) }.getOrDefault(emptyList()) }
            val aDef = async { runCatching { DeezerApi.searchAlbums(q, 8) }.getOrDefault(emptyList()) }
            val arDef = async { runCatching { DeezerApi.searchArtists(q, 6) }.getOrDefault(emptyList()) }
            _finderTracks.value = tDef.await()
            _finderAlbums.value = aDef.await()
            _finderArtists.value = arDef.await()
            _isFinderSearching.value = false
        }
    }

    fun clearDiscoverFinder() {
        _finderQuery.value = ""
        _finderTracks.value = emptyList()
        _finderAlbums.value = emptyList()
        _finderArtists.value = emptyList()
    }

    fun blockDiscoverArtist(artistName: String) {
        viewModelScope.launch {
            settingsStore.blockDiscoverArtist(artistName)
            _discoverBundle.update { prev ->
                prev.copy(
                    artists = prev.artists.filterNot { it.name.equals(artistName, ignoreCase = true) },
                    recommendedAlbums = prev.recommendedAlbums.filterNot { it.artist.equals(artistName, ignoreCase = true) }
                )
            }
            _snackbarEvents.emit("« $artistName » masqué des suggestions")
        }
    }

    fun unblockDiscoverArtist(artistName: String) {
        viewModelScope.launch {
            settingsStore.unblockDiscoverArtist(artistName)
            loadDiscover("for_you")
        }
    }

    // --- Endless Similar Radio (`SimilarView.vue`) ---
    fun openSimilarForResolvedTrack(track: ResolvedTrack) {
        _similarSeedTitle.value = track.title
        _similarSeedArtist.value = track.artist
        _similarSeedCoverUrl.value = track.coverUrl
        requestNavigation("similar")
        fetchSimilarInternal(artist = track.artist, title = track.title)
    }

    fun openSimilarForLibraryTrack(track: TrackEntity) {
        _similarSeedTitle.value = track.title
        _similarSeedArtist.value = track.artist
        _similarSeedCoverUrl.value = track.coverPath.ifBlank { track.coverUrl }
        requestNavigation("similar")
        fetchSimilarInternal(artist = track.artist, title = track.title)
    }

    fun searchSimilarByArtistAndTitle(artist: String, title: String) {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        if (cleanArtist.isBlank() && cleanTitle.isBlank()) return
        if (cleanArtist.isBlank() || cleanTitle.isBlank()) {
            searchSimilarByQuery("$cleanArtist $cleanTitle".trim())
            return
        }
        viewModelScope.launch {
            _isLoadingSimilar.value = true
            val seedHit = runCatching {
                DeezerApi.searchTracks("$cleanArtist $cleanTitle", 1).firstOrNull()
            }.getOrNull()
            _similarSeedArtist.value = seedHit?.artist ?: cleanArtist
            _similarSeedTitle.value = seedHit?.title ?: cleanTitle
            _similarSeedCoverUrl.value = seedHit?.coverUrl.orEmpty()
            _similarTracks.value = runCatching {
                YouTubeMusicClient.fetchRadioMix(
                    artist = _similarSeedArtist.value,
                    title = _similarSeedTitle.value,
                    limit = 25
                )
            }.getOrDefault(emptyList())
            _isLoadingSimilar.value = false
        }
    }

    fun searchSimilarByQuery(rawQuery: String) {
        val q = rawQuery.trim()
        if (q.isBlank()) return
        viewModelScope.launch {
            _isLoadingSimilar.value = true
            val seed = runCatching { DeezerApi.searchTracks(q, 1).firstOrNull() }.getOrNull()
            if (seed != null) {
                _similarSeedTitle.value = seed.title
                _similarSeedArtist.value = seed.artist
                _similarSeedCoverUrl.value = seed.coverUrl
                _similarTracks.value = runCatching {
                    YouTubeMusicClient.fetchRadioMix(artist = seed.artist, title = seed.title, limit = 25)
                }.getOrDefault(emptyList())
            } else {
                _similarSeedTitle.value = q
                _similarSeedArtist.value = ""
                _similarSeedCoverUrl.value = ""
                _similarTracks.value = runCatching { DeezerApi.searchTracks(q, 25) }.getOrDefault(emptyList())
            }
            _isLoadingSimilar.value = false
        }
    }

    fun loadMoreSimilar() {
        if (_isLoadingMoreSimilar.value || _isLoadingSimilar.value) return
        val current = _similarTracks.value
        val nextSeed = current.lastOrNull()
        val artist = nextSeed?.artist ?: _similarSeedArtist.value
        val title = nextSeed?.title ?: _similarSeedTitle.value
        if (artist.isBlank() && title.isBlank()) return

        viewModelScope.launch {
            _isLoadingMoreSimilar.value = true
            val existingKeys = current.map { it.contentKey }.toSet()
            val more = runCatching {
                YouTubeMusicClient.fetchRadioMix(
                    artist = artist,
                    title = title,
                    limit = 20,
                    excludeKeys = existingKeys
                )
            }.getOrDefault(emptyList())
            if (more.isNotEmpty()) {
                _similarTracks.value = (current + more).distinctBy { it.contentKey }
            } else {
                _snackbarEvents.emit("Aucun titre similaire supplémentaire trouvé")
            }
            _isLoadingMoreSimilar.value = false
        }
    }

    private fun fetchSimilarInternal(artist: String, title: String) {
        viewModelScope.launch {
            _isLoadingSimilar.value = true
            _similarTracks.value = runCatching {
                YouTubeMusicClient.fetchRadioMix(artist = artist, title = title, limit = 25)
            }.getOrDefault(emptyList())
            _isLoadingSimilar.value = false
        }
    }

    // --- Monitor / Watchlists (`MonitorView.vue`) ---
    fun toggleWatchForCollection(collection: ResolvedCollection) {
        val url = collection.sourceUrl.trim()
        if (url.isBlank()) return
        viewModelScope.launch {
            val existing = dao.findWatchByUrl(url)
            if (existing != null) {
                dao.deleteWatchEntry(existing.watchId)
                _snackbarEvents.emit("Suivi retiré : ${collection.title}")
            } else {
                val count = if (collection.kind == "artist") collection.albums.size else collection.tracks.size
                dao.insertWatchEntry(
                    WatchEntryEntity(
                        kind = if (collection.kind == "artist") "artist" else "playlist",
                        name = collection.title.ifBlank { "Suivi" },
                        sourceUrl = url,
                        coverUrl = collection.coverUrl,
                        lastKnownCount = count,
                        lastCheckedAt = System.currentTimeMillis()
                    )
                )
                _snackbarEvents.emit("Ajouté à vos Suivis : ${collection.title}")
            }
        }
    }

    fun addWatchByUrl(rawUrl: String) {
        val url = LinkResolver.extractUrlOrNull(rawUrl)
        if (url == null) {
            viewModelScope.launch { _snackbarEvents.emit("Collez un lien Spotify, Deezer ou YouTube valide") }
            return
        }
        viewModelScope.launch {
            _isCheckingWatches.value = true
            runCatching {
                LinkResolver.resolveLink(
                    rawInput = url,
                    cacheDir = downloadEngine.ytdlpCacheDir,
                    ensureYtDlpReady = downloadEngine::ensureInitialized
                )
            }.onSuccess { col ->
                val count = if (col.kind == "artist") col.albums.size else col.tracks.size
                dao.insertWatchEntry(
                    WatchEntryEntity(
                        kind = if (col.kind == "artist") "artist" else "playlist",
                        name = col.title.ifBlank { url },
                        sourceUrl = col.sourceUrl.ifBlank { url },
                        coverUrl = col.coverUrl,
                        lastKnownCount = count,
                        lastCheckedAt = System.currentTimeMillis()
                    )
                )
                _snackbarEvents.emit("Suivi activé pour « ${col.title} »")
            }.onFailure { e ->
                _snackbarEvents.emit(e.message ?: "Impossible d'ajouter ce suivi")
            }
            _isCheckingWatches.value = false
        }
    }

    fun removeWatch(watchId: Long) {
        viewModelScope.launch {
            dao.deleteWatchEntry(watchId)
            _snackbarEvents.emit("Suivi supprimé")
        }
    }

    fun checkAllWatchesNow(autoDownloadNew: Boolean = true) {
        if (_isCheckingWatches.value) return
        viewModelScope.launch {
            val entries = dao.observeWatchedEntries().first()
            if (entries.isEmpty()) {
                _snackbarEvents.emit("Aucune playlist ou artiste suivi pour le moment")
                return@launch
            }
            _isCheckingWatches.value = true
            var totalQueued = 0
            for (entry in entries) {
                val resolved = runCatching {
                    LinkResolver.resolveLink(
                        rawInput = entry.sourceUrl,
                        cacheDir = downloadEngine.ytdlpCacheDir,
                        ensureYtDlpReady = downloadEngine::ensureInitialized
                    )
                }.getOrNull() ?: continue

                if (resolved.kind == "playlist" && autoDownloadNew) {
                    val plId = ensureLocalPlaylistForCollection(resolved)
                    val res = downloadEngine.enqueueCollection(
                        tracks = resolved.tracks,
                        targetPlaylistId = plId,
                        releaseCategory = ReleaseClassifier.CATEGORY_PLAYLIST
                    )
                    totalQueued += res.queuedNew
                } else if (resolved.kind == "artist" && autoDownloadNew && resolved.tracks.isNotEmpty()) {
                    val res = downloadEngine.enqueueCollection(
                        tracks = resolved.tracks.take(5),
                        releaseCategory = ReleaseClassifier.CATEGORY_SINGLE
                    )
                    totalQueued += res.queuedNew
                }

                val newCount = if (resolved.kind == "artist") resolved.albums.size else resolved.tracks.size
                dao.updateWatchCheckStatus(
                    watchId = entry.watchId,
                    count = newCount,
                    checkedAt = System.currentTimeMillis(),
                    coverUrl = resolved.coverUrl.ifBlank { entry.coverUrl }
                )
            }
            _isCheckingWatches.value = false
            _snackbarEvents.emit(
                if (totalQueued > 0) "Vérification terminée · $totalQueued nouveau(x) titre(s) en file !"
                else "Tous vos suivis sont à jour"
            )
        }
    }

    // --- Podcasts (`PodcastsView.vue`) ---
    fun searchPodcasts(rawQuery: String) {
        val q = rawQuery.trim()
        if (q.isBlank()) return
        if (q.startsWith("http://") || q.startsWith("https://")) {
            openPodcastFeedUrl(q)
            return
        }
        viewModelScope.launch {
            _isSearchingPodcasts.value = true
            _podcastSearchResults.value = PodcastClient.searchPodcasts(q, limit = 18)
            _isSearchingPodcasts.value = false
        }
    }

    fun openPodcastShow(show: PodcastShowCard) {
        _activePodcastShow.value = show
        viewModelScope.launch {
            _isLoadingPodcastEpisodes.value = true
            runCatching {
                PodcastClient.fetchEpisodes(
                    feedUrl = show.feedUrl,
                    fallbackShowTitle = show.title,
                    fallbackAuthor = show.author,
                    fallbackArtwork = show.artworkUrl
                )
            }.onSuccess { (resolvedShow, eps) ->
                _activePodcastShow.value = resolvedShow.copy(
                    genre = show.genre.ifBlank { resolvedShow.genre }
                )
                _activePodcastEpisodes.value = eps
            }.onFailure { e ->
                _activePodcastEpisodes.value = emptyList()
                _snackbarEvents.emit(e.message ?: "Impossible de lire ce flux RSS")
            }
            _isLoadingPodcastEpisodes.value = false
        }
    }

    fun openPodcastFeedUrl(feedUrl: String) {
        openPodcastShow(PodcastShowCard(feedUrl = feedUrl.trim(), title = "Flux RSS"))
    }

    fun closeActivePodcastShow() {
        _activePodcastShow.value = null
        _activePodcastEpisodes.value = emptyList()
    }

    fun togglePodcastSubscription(show: PodcastShowCard) {
        viewModelScope.launch {
            val existing = podcastSubscriptions.value.any { it.feedUrl == show.feedUrl }
            if (existing) {
                dao.deletePodcastSubscription(show.feedUrl)
                _snackbarEvents.emit("Désabonné de « ${show.title} »")
            } else {
                dao.upsertPodcastSubscription(
                    PodcastSubscriptionEntity(
                        feedUrl = show.feedUrl,
                        title = show.title,
                        author = show.author,
                        artworkUrl = show.artworkUrl
                    )
                )
                _snackbarEvents.emit("Abonné à « ${show.title} »")
            }
        }
    }

    fun playPodcastEpisode(ep: PodcastEpisodeItem) {
        player.togglePreview(ep.toResolvedTrack())
    }

    fun downloadPodcastEpisode(ep: PodcastEpisodeItem) {
        enqueueDownload(ep.toResolvedTrack())
    }

    // --- Playlists & Downloads ---
    private suspend fun ensureLocalPlaylistForCollection(collection: ResolvedCollection): Long {
        val cleanName = collection.title.trim().ifBlank { "Playlist importée" }
        val expected = collection.tracks.size
        val existing = dao.findExistingPlaylist(
            sourceUrl = collection.sourceUrl.trim(),
            name = cleanName
        )
        return if (existing != null) {
            dao.updatePlaylistMetadata(
                playlistId = existing.playlistId,
                name = cleanName,
                coverUrl = collection.coverUrl.ifBlank { existing.coverUrl },
                sourceUrl = collection.sourceUrl.ifBlank { existing.sourceUrl },
                expectedCount = maxOf(expected, existing.expectedCount)
            )
            existing.playlistId
        } else {
            dao.insertPlaylist(
                PlaylistEntity(
                    name = cleanName,
                    coverUrl = collection.coverUrl,
                    sourceUrl = collection.sourceUrl,
                    expectedCount = expected
                )
            )
        }
    }

    fun syncPlaylistFromSource(playlist: PlaylistEntity) {
        val url = playlist.sourceUrl.trim()
        if (url.isBlank()) {
            viewModelScope.launch { _snackbarEvents.emit("Cette playlist locale n'a pas de lien source à synchroniser") }
            return
        }
        viewModelScope.launch {
            _snackbarEvents.emit("Synchronisation de « ${playlist.name} »…")
            runCatching {
                LinkResolver.resolveLink(
                    rawInput = url,
                    cacheDir = downloadEngine.ytdlpCacheDir,
                    ensureYtDlpReady = downloadEngine::ensureInitialized
                )
            }.onSuccess { col ->
                val plId = ensureLocalPlaylistForCollection(col)
                val res = downloadEngine.enqueueCollection(
                    tracks = col.tracks,
                    targetPlaylistId = plId,
                    releaseCategory = ReleaseClassifier.CATEGORY_PLAYLIST
                )
                val linked = res.totalLinkedWithoutDownload
                _snackbarEvents.emit(
                    when {
                        res.queuedNew > 0 && linked > 0 ->
                            "${res.queuedNew} nouveau(x) téléchargement(s) + $linked titre(s) existant(s) rattaché(s) à « ${playlist.name} »"
                        res.queuedNew > 0 ->
                            "${res.queuedNew} titre(s) manquant(s) ajouté(s) à la file"
                        linked > 0 ->
                            "Playlist « ${playlist.name} » synchronisée ($linked titre(s) existant(s) rattaché(s) sans retéléchargement)"
                        else ->
                            "Playlist « ${playlist.name} » déjà complète !"
                    }
                )
            }.onFailure { e ->
                _snackbarEvents.emit(e.message ?: "Échec de la synchronisation")
            }
        }
    }

    fun enqueueDownload(track: ResolvedTrack) {
        viewModelScope.launch {
            val knownAlbum = track.album.trim().takeUnless {
                ReleaseClassifier.isSingleTitleMarker(it) ||
                    ReleaseClassifier.baseSongKey(it) == ReleaseClassifier.baseSongKey(track.title)
            }.orEmpty()
            val outcome = downloadEngine.enqueueTrack(
                track = track,
                releaseCategory = if (knownAlbum.isNotBlank()) {
                    ReleaseClassifier.CATEGORY_ALBUM
                } else {
                    ReleaseClassifier.CATEGORY_SINGLE
                }
            )
            when {
                outcome.startsWith("existing:") ->
                    _snackbarEvents.emit("« ${track.title} » est déjà dans votre bibliothèque")
                outcome.startsWith("inflight:") ->
                    _snackbarEvents.emit("« ${track.title} » est déjà en téléchargement")
                knownAlbum.isNotBlank() ->
                    _snackbarEvents.emit("« ${track.title} » ajouté · Classé dans l'album « $knownAlbum »")
                else ->
                    _snackbarEvents.emit("« ${track.title} » ajouté à la file (recherche d'album auto)")
            }
        }
    }

    fun enqueueSingleFromActiveCollection(track: ResolvedTrack) {
        val col = _activeCollection.value
        if (col == null) {
            enqueueDownload(track)
            return
        }
        enqueueSelectionFromCollection(col, listOf(track))
    }

    fun enqueueSelectionFromActiveCollection(tracks: List<ResolvedTrack>) {
        val col = _activeCollection.value
        if (col == null) {
            enqueueTrackList(tracks)
            return
        }
        enqueueSelectionFromCollection(col, tracks)
    }

    private fun enqueueSelectionFromCollection(
        collection: ResolvedCollection,
        tracks: List<ResolvedTrack>
    ) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val category = ReleaseClassifier.releaseCategoryForCollectionKind(collection.kind)
            val targetPlaylistId = if (collection.kind == "playlist") {
                ensureLocalPlaylistForCollection(collection)
            } else null

            val res = downloadEngine.enqueueCollection(
                tracks = tracks,
                targetPlaylistId = targetPlaylistId,
                releaseCategory = category
            )
            val queued = res.queuedNew
            val linked = res.totalLinkedWithoutDownload
            val singleParentAlbum = if (tracks.size == 1 && collection.kind != "album") {
                tracks.first().album.trim().takeUnless { ReleaseClassifier.isSingleTitleMarker(it) }.orEmpty()
            } else ""

            val msg = when {
                collection.kind == "playlist" && queued > 0 && linked > 0 ->
                    "Playlist « ${collection.title} » · $queued en téléchargement + $linked existant(s) ajouté(s) directement"
                collection.kind == "playlist" && queued > 0 ->
                    "Playlist « ${collection.title} » · $queued titre(s) en téléchargement"
                collection.kind == "playlist" && linked > 0 && tracks.size == 1 ->
                    "« ${tracks.first().title} » existe déjà · Ajouté directement à « ${collection.title} »"
                collection.kind == "playlist" && linked > 0 ->
                    "$linked titre(s) existant(s) ajouté(s) à « ${collection.title} » sans retéléchargement"
                collection.kind == "playlist" ->
                    "Playlist « ${collection.title} » mise à jour dans vos Playlists"
                collection.kind == "album" && queued > 0 ->
                    "Album « ${collection.title} » · $queued titre(s) en téléchargement"
                queued == 0 ->
                    "Déjà dans votre bibliothèque"
                tracks.size == 1 && singleParentAlbum.isNotBlank() ->
                    "« ${tracks.first().title} » · Classé dans l'album « $singleParentAlbum »"
                tracks.size == 1 ->
                    "Titre simple ajouté : ${tracks.first().title}"
                else ->
                    "$queued titre(s) ajouté(s) à la file"
            }
            _snackbarEvents.emit(msg)
        }
    }

    fun enqueueTrackList(tracks: List<ResolvedTrack>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val res = downloadEngine.enqueueCollection(
                tracks = tracks,
                releaseCategory = ReleaseClassifier.CATEGORY_SINGLE
            )
            if (res.queuedNew == 0) {
                _snackbarEvents.emit("Ces titres sont déjà dans votre bibliothèque")
            } else {
                _snackbarEvents.emit("${res.queuedNew} titre(s) ajouté(s) à la file")
            }
        }
    }

    fun enqueueCollection(collection: ResolvedCollection) {
        enqueueSelectionFromCollection(collection, collection.tracks)
    }

    fun addCollectionToPlaylists(collection: ResolvedCollection) {
        viewModelScope.launch {
            val playlistId = ensureLocalPlaylistForCollection(collection)
            val res = downloadEngine.enqueueCollection(
                tracks = collection.tracks,
                targetPlaylistId = playlistId,
                releaseCategory = ReleaseClassifier.CATEGORY_PLAYLIST
            )
            val linked = res.totalLinkedWithoutDownload
            _snackbarEvents.emit(
                buildString {
                    append("Playlist « ${collection.title} » enregistrée")
                    if (linked > 0) append(" · $linked existant(s) lié(s)")
                    if (res.queuedNew > 0) append(" · ${res.queuedNew} en téléchargement")
                }
            )
        }
    }

    /**
     * Adds a catalog/streaming [track] directly to an existing local playlist [playlistId]:
     * - If the song already exists locally (or is in-flight), links it directly WITHOUT re-downloading.
     * - Otherwise downloads it once and links it automatically to [playlistId].
     */
    fun addOrQueueResolvedTrackToPlaylist(playlistId: Long, track: ResolvedTrack) {
        viewModelScope.launch {
            val knownAlbum = track.album.trim().takeUnless {
                ReleaseClassifier.isSingleTitleMarker(it) ||
                    ReleaseClassifier.baseSongKey(it) == ReleaseClassifier.baseSongKey(track.title)
            }.orEmpty()
            val outcome = downloadEngine.enqueueTrack(
                track = track,
                targetPlaylistId = playlistId,
                releaseCategory = if (knownAlbum.isNotBlank()) {
                    ReleaseClassifier.CATEGORY_ALBUM
                } else {
                    ReleaseClassifier.CATEGORY_SINGLE
                }
            )
            val msg = when {
                outcome.startsWith("existing:") ->
                    "« ${track.title} » existe déjà · Ajouté directement à la playlist"
                outcome.startsWith("inflight:") ->
                    "« ${track.title} » en cours · Sera ajouté à la playlist"
                else ->
                    "« ${track.title} » en téléchargement vers la playlist"
            }
            _snackbarEvents.emit(msg)
        }
    }

    fun createPlaylistAndAddResolvedTrack(name: String, track: ResolvedTrack) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val playlistId = dao.insertPlaylist(PlaylistEntity(name = clean))
            addOrQueueResolvedTrackToPlaylist(playlistId, track)
        }
    }

    fun toggleQueuePause() {
        val nextPaused = !downloadEngine.isQueuePaused.value
        downloadEngine.setQueuePaused(nextPaused)
        viewModelScope.launch {
            _snackbarEvents.emit(
                if (nextPaused) "File de téléchargement mise en pause"
                else "File de téléchargement relancée"
            )
        }
    }

    fun retryTask(task: DownloadTaskEntity) {
        downloadEngine.retryTask(task.taskId)
    }

    fun retryAllFailedTasks() {
        downloadEngine.retryAllFailed()
    }

    fun removeTask(task: DownloadTaskEntity) {
        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
            downloadEngine.cancelTask(task.taskId)
        }
        viewModelScope.launch {
            dao.deleteTask(task.taskId)
        }
    }

    fun clearCompletedTasks() {
        viewModelScope.launch {
            dao.clearFinishedTasks()
        }
    }

    // --- Library & Cover/Lyrics Repair ---
    fun toggleLike(track: TrackEntity) {
        if (track.id.startsWith("stream:")) return
        viewModelScope.launch {
            dao.setLiked(track.id, !track.liked)
        }
    }

    fun repairTrackCover(track: TrackEntity) {
        if (track.id.startsWith("stream:")) return
        viewModelScope.launch {
            _snackbarEvents.emit("Recherche de la vraie pochette d'album pour « ${track.title} »…")
            downloadEngine.repairTrackCoverAndTags(track)
                .onSuccess { updated ->
                    _snackbarEvents.emit("Pochette & album mis à jour : ${updated.album}")
                }
                .onFailure { e ->
                    _snackbarEvents.emit(e.message ?: "Impossible de mettre à jour la pochette")
                }
        }
    }

    fun refreshLyricsForTrack(track: TrackEntity) {
        viewModelScope.launch {
            _isFetchingTrackLyrics.value = true
            _snackbarEvents.emit("Recherche des paroles (LRCLIB · Genius · Kugou · NetEase)…")
            val syncedOnly = settingsStore.settingsFlow.first().lyricsSyncedOnly
            val payload = LrcLibClient.fetchLyrics(
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationSec = track.durationSec,
                syncedOnly = syncedOnly
            )
            _isFetchingTrackLyrics.value = false
            if (payload.hasAny) {
                player.applyLyricsToTrack(track.id, payload.synced, payload.plain)
                if (!track.id.startsWith("stream:")) {
                    downloadEngine.saveAndEmbedTrackLyrics(track, payload.synced, payload.plain)
                }
                val providerSuffix = if (payload.provider.isNotBlank()) " (${payload.provider})" else ""
                _snackbarEvents.emit(
                    if (payload.synced.isNotBlank()) "Paroles synchronisées enregistrées$providerSuffix !"
                    else "Paroles enregistrées$providerSuffix !"
                )
            } else {
                // Automatically open the manual Lyrics Finder so the user can adjust the query & pick!
                openLyricsPicker(track)
                _snackbarEvents.emit("Aucune correspondance directe — choisissez ou affinez la recherche")
            }
        }
    }

    fun openLyricsPicker(track: TrackEntity) {
        val defaultQuery = "${track.artist.split(",").firstOrNull()?.trim().orEmpty()} ${LrcLibClient.cleanSearchTitle(track.title)}".trim()
        _lyricsPickerTargetTrack.value = track
        _lyricsPickerQuery.value = defaultQuery
        searchLyricsCandidates(defaultQuery)
    }

    fun closeLyricsPicker() {
        _lyricsPickerTargetTrack.value = null
        _lyricsCandidates.value = emptyList()
        _isSearchingLyricsCandidates.value = false
    }

    fun searchLyricsCandidates(rawQuery: String) {
        val target = _lyricsPickerTargetTrack.value
        val q = rawQuery.trim()
        _lyricsPickerQuery.value = rawQuery
        if (q.isBlank()) {
            _lyricsCandidates.value = emptyList()
            return
        }
        _isSearchingLyricsCandidates.value = true
        viewModelScope.launch {
            val hits = runCatching {
                LrcLibClient.searchCandidates(
                    rawQuery = q,
                    artistHint = target?.artist.orEmpty(),
                    titleHint = target?.title.orEmpty(),
                    durationSec = target?.durationSec ?: 0
                )
            }.getOrDefault(emptyList())
            _lyricsCandidates.value = hits
            _isSearchingLyricsCandidates.value = false
        }
    }

    fun applyLyricsCandidate(track: TrackEntity, candidate: LyricsCandidate) {
        viewModelScope.launch {
            player.applyLyricsToTrack(track.id, candidate.syncedLyrics, candidate.plainLyrics)
            if (!track.id.startsWith("stream:")) {
                downloadEngine.saveAndEmbedTrackLyrics(track, candidate.syncedLyrics, candidate.plainLyrics)
            }
            closeLyricsPicker()
            _snackbarEvents.emit(
                if (candidate.isSynced) "Paroles synchronisées appliquées (${candidate.provider})"
                else "Paroles appliquées (${candidate.provider})"
            )
        }
    }

    fun shiftTrackLyrics(track: TrackEntity, offsetMs: Long) {
        if (track.syncedLyrics.isBlank() || offsetMs == 0L) return
        viewModelScope.launch {
            val shifted = LrcParser.shiftTimestamps(track.syncedLyrics, offsetMs)
            player.applyLyricsToTrack(track.id, shifted, track.plainLyrics)
            if (!track.id.startsWith("stream:")) {
                downloadEngine.saveAndEmbedTrackLyrics(track, shifted, track.plainLyrics)
            }
            _snackbarEvents.emit("Synchronisation des paroles enregistrée")
        }
    }

    /**
     * Port of Downtify's `UpgradeView.vue` `lyricsQuickButton` ("Analyser et trouver les paroles"):
     * Scans all downloaded tracks missing lyrics (or missing synced lyrics when `lyricsSyncedOnly` is on)
     * and enriches + embeds them in parallel.
     */
    fun scanAndFetchMissingLyrics() {
        if (_missingLyricsScan.value.isScanning) return
        viewModelScope.launch {
            val settings = settingsStore.settingsFlow.first()
            val syncedOnly = settings.lyricsSyncedOnly
            val all = dao.getAllTracks()
            val missing = all.filter { t ->
                if (syncedOnly) t.syncedLyrics.isBlank()
                else (t.syncedLyrics.isBlank() && t.plainLyrics.isBlank())
            }
            if (missing.isEmpty()) {
                _snackbarEvents.emit("Tous vos titres ont déjà leurs paroles !")
                return@launch
            }
            _missingLyricsScan.value = MissingLyricsScanState(
                isScanning = true,
                processed = 0,
                total = missing.size,
                added = 0,
                notFound = 0
            )
            var added = 0
            var missed = 0
            for ((idx, track) in missing.withIndex()) {
                _missingLyricsScan.update { it.copy(currentTitle = track.title) }
                val payload = runCatching {
                    LrcLibClient.fetchLyrics(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        durationSec = track.durationSec,
                        syncedOnly = syncedOnly
                    )
                }.getOrNull()

                if (payload != null && payload.hasAny) {
                    downloadEngine.saveAndEmbedTrackLyrics(track, payload.synced, payload.plain)
                    player.applyLyricsToTrack(track.id, payload.synced, payload.plain)
                    added++
                } else {
                    missed++
                }
                _missingLyricsScan.value = MissingLyricsScanState(
                    isScanning = true,
                    processed = idx + 1,
                    total = missing.size,
                    added = added,
                    notFound = missed,
                    currentTitle = track.title
                )
            }
            _missingLyricsScan.update { it.copy(isScanning = false) }
            _snackbarEvents.emit("Paroles ajoutées : $added · Introuvables : $missed")
        }
    }

    fun deleteTrack(track: TrackEntity) {
        if (track.id.startsWith("stream:")) return
        viewModelScope.launch {
            runCatching { File(track.filePath).delete() }
            if (track.coverPath.isNotBlank()) {
                runCatching { File(track.coverPath).delete() }
            }
            dao.removeTrackFromAllPlaylists(track.id)
            dao.deleteTrackById(track.id)
            _snackbarEvents.emit("Titre supprimé : ${track.title}")
        }
    }

    fun createPlaylist(name: String, initialTrackId: String? = null) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val id = dao.insertPlaylist(PlaylistEntity(name = clean))
            if (initialTrackId != null) {
                dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = id, trackId = initialTrackId))
            }
            _snackbarEvents.emit("Playlist « $clean » créée")
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            dao.renamePlaylist(playlistId, clean)
            _snackbarEvents.emit("Playlist renommée en « $clean »")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId))
            _snackbarEvents.emit("Ajouté à la playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.removeTrackFromPlaylist(playlistId, trackId)
            _snackbarEvents.emit("Retiré de la playlist")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            dao.clearPlaylistRefs(playlistId)
            dao.deletePlaylist(playlistId)
            _snackbarEvents.emit("Playlist supprimée")
        }
    }

    // --- Settings & Updates ---
    fun setAudioFormat(format: AudioFormat) {
        viewModelScope.launch { settingsStore.setAudioFormat(format) }
    }

    fun setAutoFetchLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoFetchLyrics(enabled) }
    }

    fun setLyricsSyncedOnly(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setLyricsSyncedOnly(enabled) }
    }

    fun setGeniusAccessToken(token: String) {
        viewModelScope.launch {
            settingsStore.setGeniusAccessToken(token)
            _snackbarEvents.emit(
                if (token.trim().isNotEmpty()) "Jeton API Genius.com enregistré"
                else "Jeton API Genius.com effacé (mode direct actif)"
            )
        }
    }

    fun setExportPublicMusic(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setExportToPublicMusic(enabled) }
    }

    fun updateYtDlpEngine() {
        viewModelScope.launch {
            _snackbarEvents.emit("Vérification du moteur yt-dlp…")
            downloadEngine.updateExtractorEngine()
                .onSuccess { msg -> _snackbarEvents.emit(msg) }
                .onFailure { e -> _snackbarEvents.emit("Erreur moteur : ${e.message}") }
        }
    }

    fun checkUpdates(silentIfUpToDate: Boolean = false) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _updateState.update { it.copy(isChecking = true, statusMessage = null) }
            when (val res = AppUpdater.checkForUpdates(ctx)) {
                is UpdateCheckResult.Available -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = res.release,
                            statusMessage = "Nouvelle version ${res.release.versionName} disponible !"
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    val msg = "Loadtify est à jour (v${res.currentVersion}, build ${res.currentCode})"
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = null,
                            statusMessage = msg
                        )
                    }
                    if (!silentIfUpToDate) _snackbarEvents.emit(msg)
                }
                is UpdateCheckResult.Error -> {
                    _updateState.update {
                        it.copy(isChecking = false, statusMessage = res.message)
                    }
                    if (!silentIfUpToDate) _snackbarEvents.emit("Mise à jour : ${res.message}")
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val ctx = getApplication<Application>()
        val release = _updateState.value.availableRelease ?: return
        val asset = release.selectedAsset ?: return
        if (_updateState.value.isDownloading) return

        viewModelScope.launch {
            _updateState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    statusMessage = "Téléchargement de ${asset.name}…"
                )
            }
            AppUpdater.downloadReleaseApk(ctx, asset) { pct ->
                _updateState.update { it.copy(downloadProgress = pct) }
            }.onSuccess { apkFile ->
                _updateState.update {
                    it.copy(isDownloading = false, downloadProgress = 100f)
                }
                when (val prep = AppUpdater.prepareInstall(ctx, apkFile)) {
                    is ApkInstallPreparation.Ready -> {
                        _updateState.update {
                            it.copy(statusMessage = "Signature vérifiée. Lancement de l'installation…")
                        }
                        ctx.startActivity(prep.installIntent)
                    }
                    is ApkInstallPreparation.NeedsUnknownSourcesPermission -> {
                        _snackbarEvents.emit(
                            "Autorisez l'installation depuis cette source puis relancez la mise à jour"
                        )
                        ctx.startActivity(prep.settingsIntent)
                    }
                    is ApkInstallPreparation.ConflictDetected -> {
                        _updateState.update { it.copy(statusMessage = prep.reason) }
                        _snackbarEvents.emit(prep.reason)
                    }
                }
            }.onFailure { e ->
                _updateState.update {
                    it.copy(
                        isDownloading = false,
                        statusMessage = "Échec du téléchargement : ${e.message}"
                    )
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application
                MainViewModel(app)
            }
        }
    }
}
