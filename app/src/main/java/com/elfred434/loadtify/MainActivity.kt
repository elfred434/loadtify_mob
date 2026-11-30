package com.elfred434.loadtify

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedTrack
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.DowntifyBottomNav
import com.elfred434.loadtify.ui.components.DowntifyTopBar
import com.elfred434.loadtify.ui.components.LyricsPickerBottomSheet
import com.elfred434.loadtify.ui.components.MiniPlayerBar
import com.elfred434.loadtify.ui.components.NowPlayingSheet
import com.elfred434.loadtify.ui.screens.ChartsScreen
import com.elfred434.loadtify.ui.screens.DiscoverScreen
import com.elfred434.loadtify.ui.screens.HomeScreen
import com.elfred434.loadtify.ui.screens.LibraryScreen
import com.elfred434.loadtify.ui.screens.LinkScreen
import com.elfred434.loadtify.ui.screens.MonitorScreen
import com.elfred434.loadtify.ui.screens.PodcastsScreen
import com.elfred434.loadtify.ui.screens.QueueScreen
import com.elfred434.loadtify.ui.screens.SearchScreen
import com.elfred434.loadtify.ui.screens.SettingsScreen
import com.elfred434.loadtify.ui.screens.SimilarScreen
import com.elfred434.loadtify.ui.theme.LoadtifyTheme
import com.elfred434.loadtify.ui.theme.NocturneAccent
import com.elfred434.loadtify.ui.theme.NocturneBg
import com.elfred434.loadtify.ui.theme.NocturneSurface2
import com.elfred434.loadtify.ui.theme.NocturneText
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.parseColor("#0F1012"))
        )
        handleIncomingShareIntent(intent)

        setContent {
            LoadtifyTheme {
                LoadtifyRootScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val urlRegex = Regex("https?://\\S+")
            val extractedUrl = urlRegex.find(sharedText)?.value ?: sharedText.trim()
            if (extractedUrl.isNotBlank()) {
                intent.removeExtra(Intent.EXTRA_TEXT)
                viewModel.handleSharedText(extractedUrl)
            }
        }
    }
}

@Composable
fun LoadtifyRootScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var currentRoute by remember { mutableStateOf("home") }
    var previousRoute by remember { mutableStateOf("home") }

    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
    val isQueuePaused by viewModel.isQueuePaused.collectAsStateWithLifecycle()
    val watchedEntries by viewModel.watchedEntries.collectAsStateWithLifecycle()
    val isCheckingWatches by viewModel.isCheckingWatches.collectAsStateWithLifecycle()
    val podcastSubscriptions by viewModel.podcastSubscriptions.collectAsStateWithLifecycle()
    val podcastSearchResults by viewModel.podcastSearchResults.collectAsStateWithLifecycle()
    val isSearchingPodcasts by viewModel.isSearchingPodcasts.collectAsStateWithLifecycle()
    val activePodcastShow by viewModel.activePodcastShow.collectAsStateWithLifecycle()
    val activePodcastEpisodes by viewModel.activePodcastEpisodes.collectAsStateWithLifecycle()
    val isLoadingPodcastEpisodes by viewModel.isLoadingPodcastEpisodes.collectAsStateWithLifecycle()

    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val playerState by viewModel.player.state.collectAsStateWithLifecycle()

    val currentLinkUrl by viewModel.currentLinkUrl.collectAsStateWithLifecycle()
    val isResolvingLink by viewModel.isResolvingLink.collectAsStateWithLifecycle()
    val activeCollection by viewModel.activeCollection.collectAsStateWithLifecycle()
    val linkError by viewModel.linkError.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchError by viewModel.searchError.collectAsStateWithLifecycle()
    val searchTracks by viewModel.searchTracks.collectAsStateWithLifecycle()
    val searchAlbums by viewModel.searchAlbums.collectAsStateWithLifecycle()
    val searchArtists by viewModel.searchArtists.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()

    val chartBundle by viewModel.chartBundle.collectAsStateWithLifecycle()
    val chartTracks by viewModel.chartTracks.collectAsStateWithLifecycle()
    val isLoadingCharts by viewModel.isLoadingCharts.collectAsStateWithLifecycle()

    val discoverBundle by viewModel.discoverBundle.collectAsStateWithLifecycle()
    val discoverTracks by viewModel.discoverTracks.collectAsStateWithLifecycle()
    val discoverSeedLabel by viewModel.discoverSeedLabel.collectAsStateWithLifecycle()
    val isLoadingDiscover by viewModel.isLoadingDiscover.collectAsStateWithLifecycle()
    val finderQuery by viewModel.finderQuery.collectAsStateWithLifecycle()
    val isFinderSearching by viewModel.isFinderSearching.collectAsStateWithLifecycle()
    val finderTracks by viewModel.finderTracks.collectAsStateWithLifecycle()
    val finderAlbums by viewModel.finderAlbums.collectAsStateWithLifecycle()
    val finderArtists by viewModel.finderArtists.collectAsStateWithLifecycle()

    val similarSeedTitle by viewModel.similarSeedTitle.collectAsStateWithLifecycle()
    val similarSeedArtist by viewModel.similarSeedArtist.collectAsStateWithLifecycle()
    val similarSeedCoverUrl by viewModel.similarSeedCoverUrl.collectAsStateWithLifecycle()
    val similarTracks by viewModel.similarTracks.collectAsStateWithLifecycle()
    val isLoadingSimilar by viewModel.isLoadingSimilar.collectAsStateWithLifecycle()
    val isLoadingMoreSimilar by viewModel.isLoadingMoreSimilar.collectAsStateWithLifecycle()

    val searchByLyricsMode by viewModel.searchByLyricsMode.collectAsStateWithLifecycle()
    val lyricsSearchQuery by viewModel.lyricsSearchQuery.collectAsStateWithLifecycle()
    val isSearchingByLyrics by viewModel.isSearchingByLyrics.collectAsStateWithLifecycle()
    val lyricsTrackMatches by viewModel.lyricsTrackMatches.collectAsStateWithLifecycle()

    val lyricsPickerTargetTrack by viewModel.lyricsPickerTargetTrack.collectAsStateWithLifecycle()
    val lyricsPickerQuery by viewModel.lyricsPickerQuery.collectAsStateWithLifecycle()
    val lyricsCandidates by viewModel.lyricsCandidates.collectAsStateWithLifecycle()
    val isSearchingLyricsCandidates by viewModel.isSearchingLyricsCandidates.collectAsStateWithLifecycle()
    val isFetchingTrackLyrics by viewModel.isFetchingTrackLyrics.collectAsStateWithLifecycle()
    val missingLyricsScanState by viewModel.missingLyricsScan.collectAsStateWithLifecycle()

    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    fun navigateTo(route: String) {
        if (route != currentRoute) {
            previousRoute = currentRoute
            currentRoute = route
        }
    }

    BackHandler(enabled = currentRoute != "home") {
        when {
            currentRoute == "podcasts" && activePodcastShow != null -> viewModel.closeActivePodcastShow()
            currentRoute == "link" -> currentRoute = if (previousRoute == "link") "home" else previousRoute
            else -> currentRoute = "home"
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.consumePendingRoute()?.let { route ->
            navigateTo(route)
        }
        viewModel.navigationRequest.collect { route ->
            viewModel.consumePendingRoute()
            navigateTo(route)
        }
    }

    var nowPlayingExpanded by remember { mutableStateOf(false) }
    var trackForPlaylistDialog by remember { mutableStateOf<TrackEntity?>(null) }
    var resolvedTrackForPlaylistDialog by remember { mutableStateOf<ResolvedTrack?>(null) }

    val downloadedKeys = remember(allTracks) {
        buildSet {
            for (t in allTracks) {
                add("${t.artist.trim().lowercase()}|${t.title.trim().lowercase()}")
                add(ReleaseClassifier.canonicalSongMatchKey(t.artist, t.title))
            }
        }
    }

    val watchedUrlSet = remember(watchedEntries) {
        watchedEntries.map { it.sourceUrl.trim() }.toSet()
    }

    val activeDownloadsCount = remember(downloadTasks) {
        downloadTasks.count {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }
    }

    val missingLyricsCount = remember(allTracks) {
        allTracks.count { it.syncedLyrics.isBlank() && it.plainLyrics.isBlank() }
    }

    fun shareTrackFile(track: TrackEntity) {
        runCatching {
            val file = File(track.filePath)
            if (!file.exists()) return
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "${track.title} - ${track.artist}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Partager ${track.title}"))
        }
    }

    Scaffold(
        containerColor = NocturneBg,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = NocturneSurface2,
                    contentColor = NocturneText,
                    actionColor = NocturneAccent
                )
            }
        },
        topBar = {
            DowntifyTopBar(
                externalTextMirror = when (currentRoute) {
                    "search" -> searchQuery
                    "link" -> currentLinkUrl
                    else -> ""
                },
                onLogoClick = { navigateTo("home") },
                onSubmitQueryOrLink = viewModel::submitQueryOrLink
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NocturneBg)
                    .navigationBarsPadding()
            ) {
                MiniPlayerBar(
                    playerState = playerState,
                    onExpand = { nowPlayingExpanded = true },
                    onToggleLike = viewModel::toggleLike,
                    onDownloadStreamTrack = viewModel::enqueueDownload,
                    onPrevious = { viewModel.player.previous() },
                    onTogglePlayPause = { viewModel.player.togglePlayPause() },
                    onNext = { viewModel.player.next() },
                    onDismissPlayer = { viewModel.player.dismissPlayer() }
                )
                DowntifyBottomNav(
                    currentRoute = currentRoute,
                    activeDownloadsCount = activeDownloadsCount,
                    updateVersionLabel = updateState.availableRelease?.tagName,
                    onNavigate = { navigateTo(it) },
                    onInstallUpdate = viewModel::downloadAndInstallUpdate
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NocturneBg)
                .padding(innerPadding)
        ) {
            when (currentRoute) {
                "home" -> HomeScreen(
                    libraryTracks = allTracks,
                    playlists = playlists,
                    downloadTasks = downloadTasks,
                    chartTracks = chartTracks,
                    downloadedKeys = downloadedKeys,
                    playerState = playerState,
                    onSubmitQueryOrLink = viewModel::submitQueryOrLink,
                    onOpenLyricsSearch = { phrase ->
                        viewModel.setSearchByLyricsMode(true)
                        navigateTo("search")
                        if (phrase.isNotBlank()) {
                            viewModel.executeLyricsTrackSearch(phrase)
                        }
                    },
                    onPlayLibraryTrack = { queue, idx -> viewModel.player.playTracks(queue, idx) },
                    onDownloadTrack = viewModel::enqueueDownload,
                    onAddTrackToPlaylist = { resolvedTrackForPlaylistDialog = it },
                    onPreviewTrack = { viewModel.player.togglePreview(it) },
                    onFindSimilar = viewModel::openSimilarForResolvedTrack,
                    onNavigateLibrary = { navigateTo("library") },
                    onNavigateQueue = { navigateTo("queue") },
                    onNavigateCharts = { navigateTo("charts") }
                )

                "link" -> LinkScreen(
                    isLoading = isResolvingLink,
                    errorMessage = linkError,
                    collection = activeCollection,
                    downloadedKeys = downloadedKeys,
                    downloadTasks = downloadTasks,
                    playlists = playlists,
                    playerState = playerState,
                    isWatched = activeCollection?.sourceUrl?.trim()?.let { watchedUrlSet.contains(it) } == true,
                    onBack = {
                        currentRoute = if (previousRoute == "link") "home" else previousRoute
                    },
                    onRetry = viewModel::retryCurrentLink,
                    onDownloadSingle = viewModel::enqueueSingleFromActiveCollection,
                    onDownloadSelection = viewModel::enqueueSelectionFromActiveCollection,
                    onDownloadAllNew = viewModel::enqueueCollection,
                    onAddCollectionToPlaylists = viewModel::addCollectionToPlaylists,
                    onAddTrackToAnyPlaylist = { resolvedTrackForPlaylistDialog = it },
                    onToggleWatch = viewModel::toggleWatchForCollection,
                    onPlayMixedQueue = { list, idx, shuffle ->
                        viewModel.player.playMixedQueue(list, idx, shuffle)
                    },
                    onPreviewTrack = { viewModel.player.togglePreview(it) },
                    onFindSimilar = viewModel::openSimilarForResolvedTrack,
                    onOpenAlbumCard = viewModel::openAlbumCard,
                    onOpenParentAlbum = viewModel::openCatalogAlbum
                )

                "search" -> SearchScreen(
                    query = searchQuery,
                    isLoading = isSearching,
                    errorMessage = searchError,
                    searchTracks = searchTracks,
                    searchAlbums = searchAlbums,
                    searchArtists = searchArtists,
                    recentSearches = recentSearches,
                    downloadedKeys = downloadedKeys,
                    downloadTasks = downloadTasks,
                    playerState = playerState,
                    searchByLyricsMode = searchByLyricsMode,
                    lyricsQuery = lyricsSearchQuery,
                    isSearchingByLyrics = isSearchingByLyrics,
                    lyricsMatches = lyricsTrackMatches,
                    onToggleLyricsMode = viewModel::setSearchByLyricsMode,
                    onSubmitLyricsSearch = { q -> viewModel.executeLyricsTrackSearch(q) },
                    onPlayLyricMatch = { m -> viewModel.playLyricMatch(m) },
                    onRunRecentSearch = viewModel::executeSearch,
                    onClearRecentSearches = viewModel::clearRecentSearches,
                    onDownloadSingle = viewModel::enqueueDownload,
                    onAddTrackToPlaylist = { resolvedTrackForPlaylistDialog = it },
                    onPreviewTrack = { viewModel.player.togglePreview(it) },
                    onFindSimilar = viewModel::openSimilarForResolvedTrack,
                    onOpenAlbum = viewModel::openAlbumCard,
                    onOpenArtist = viewModel::openArtistCard
                )

                "library" -> LibraryScreen(
                    allTracks = allTracks,
                    likedTracks = likedTracks,
                    playlists = playlists,
                    playerState = playerState,
                    onPlayQueue = { queue, idx -> viewModel.player.playTracks(queue, idx) },
                    onShufflePlay = { queue ->
                        val shuffled = queue.shuffled()
                        viewModel.player.playTracks(shuffled, 0)
                    },
                    onToggleLike = viewModel::toggleLike,
                    onDeleteTrack = viewModel::deleteTrack,
                    onShareTrack = ::shareTrackFile,
                    onRefreshLyrics = viewModel::refreshLyricsForTrack,
                    onOpenLyricsPicker = viewModel::openLyricsPicker,
                    onRepairCover = viewModel::repairTrackCover,
                    onFindSimilar = viewModel::openSimilarForLibraryTrack,
                    onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
                    onRenamePlaylist = viewModel::renamePlaylist,
                    onSyncPlaylist = viewModel::syncPlaylistFromSource,
                    onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                    onOpenCatalogArtist = viewModel::submitQueryOrLink,
                    onOpenCatalogAlbum = viewModel::openCatalogAlbum,
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                    onCreateAndAddTrack = { name, trackId ->
                        viewModel.createPlaylist(name, initialTrackId = trackId)
                    }
                )

                "queue" -> QueueScreen(
                    tasks = downloadTasks,
                    isQueuePaused = isQueuePaused,
                    onToggleQueuePause = viewModel::toggleQueuePause,
                    onRetryTask = viewModel::retryTask,
                    onRetryAllFailed = viewModel::retryAllFailedTasks,
                    onRemoveTask = viewModel::removeTask,
                    onClearCompleted = viewModel::clearCompletedTasks
                )

                "discover" -> DiscoverScreen(
                    isLoading = isLoadingDiscover,
                    seedArtistLabel = discoverSeedLabel,
                    discoverBundle = discoverBundle,
                    discoverTracks = discoverTracks,
                    finderQuery = finderQuery,
                    isFinderSearching = isFinderSearching,
                    finderTracks = finderTracks,
                    finderAlbums = finderAlbums,
                    finderArtists = finderArtists,
                    downloadedKeys = downloadedKeys,
                    downloadTasks = downloadTasks,
                    playerState = playerState,
                    onRunFinder = viewModel::runDiscoverFinder,
                    onClearFinder = viewModel::clearDiscoverFinder,
                    onBlockArtist = viewModel::blockDiscoverArtist,
                    onOpenAlbum = viewModel::openAlbumCard,
                    onOpenArtist = viewModel::openArtistCard,
                    onOpenPlaylist = viewModel::openPlaylistCard,
                    onPlayMixedQueue = { list, idx, shuffle ->
                        viewModel.player.playMixedQueue(list, idx, shuffle)
                    },
                    onSelectMood = viewModel::loadDiscover,
                    onRefresh = { viewModel.loadDiscover("for_you") },
                    onDownloadSingle = viewModel::enqueueDownload,
                    onAddTrackToPlaylist = { resolvedTrackForPlaylistDialog = it },
                    onPreviewTrack = { viewModel.player.togglePreview(it) },
                    onFindSimilar = viewModel::openSimilarForResolvedTrack
                )

                "monitor" -> MonitorScreen(
                    watchedEntries = watchedEntries,
                    isChecking = isCheckingWatches,
                    onAddWatchUrl = viewModel::addWatchByUrl,
                    onCheckAllNow = { viewModel.checkAllWatchesNow(autoDownloadNew = true) },
                    onOpenWatchedUrl = viewModel::openLink,
                    onRemoveWatch = viewModel::removeWatch
                )

                "podcasts" -> PodcastsScreen(
                    subscriptions = podcastSubscriptions,
                    searchResults = podcastSearchResults,
                    isSearching = isSearchingPodcasts,
                    activeShow = activePodcastShow,
                    activeEpisodes = activePodcastEpisodes,
                    isLoadingEpisodes = isLoadingPodcastEpisodes,
                    playerState = playerState,
                    onSearch = viewModel::searchPodcasts,
                    onOpenShow = viewModel::openPodcastShow,
                    onCloseShow = viewModel::closeActivePodcastShow,
                    onToggleSubscribe = viewModel::togglePodcastSubscription,
                    onPlayEpisode = viewModel::playPodcastEpisode,
                    onDownloadEpisode = viewModel::downloadPodcastEpisode
                )

                "charts" -> ChartsScreen(
                    isLoading = isLoadingCharts,
                    chartBundle = chartBundle,
                    chartTracks = chartTracks,
                    downloadedKeys = downloadedKeys,
                    downloadTasks = downloadTasks,
                    playerState = playerState,
                    onSelectCategory = viewModel::loadCharts,
                    onDownloadSingle = viewModel::enqueueDownload,
                    onDownloadAll = viewModel::enqueueTrackList,
                    onPlayMixedQueue = { list, idx, shuffle ->
                        viewModel.player.playMixedQueue(list, idx, shuffle)
                    },
                    onOpenAlbum = viewModel::openAlbumCard,
                    onOpenArtist = viewModel::openArtistCard,
                    onOpenPlaylist = viewModel::openPlaylistCard,
                    onAddTrackToPlaylist = { resolvedTrackForPlaylistDialog = it },
                    onPreviewTrack = { viewModel.player.togglePreview(it) },
                    onFindSimilar = viewModel::openSimilarForResolvedTrack
                )

                "similar" -> SimilarScreen(
                    isLoading = isLoadingSimilar,
                    isLoadingMore = isLoadingMoreSimilar,
                    seedTitle = similarSeedTitle,
                    seedArtist = similarSeedArtist,
                    seedCoverUrl = similarSeedCoverUrl,
                    similarTracks = similarTracks,
                    downloadedKeys = downloadedKeys,
                    downloadTasks = downloadTasks,
                    playerState = playerState,
                    onSearchSeed = viewModel::searchSimilarByQuery,
                    onSearchArtistAndTitle = viewModel::searchSimilarByArtistAndTitle,
                    onLoadMore = viewModel::loadMoreSimilar,
                    onPlayMixedQueue = { list, idx, shuffle ->
                        viewModel.player.playMixedQueue(list, idx, shuffle)
                    },
                    onDownloadSingle = viewModel::enqueueDownload,
                    onDownloadAll = viewModel::enqueueTrackList,
                    onAddTrackToPlaylist = { resolvedTrackForPlaylistDialog = it },
                    onPreviewTrack = { viewModel.player.togglePreview(it) },
                    onFindSimilar = viewModel::openSimilarForResolvedTrack
                )

                "settings" -> SettingsScreen(
                    settings = settings,
                    tracksCount = allTracks.size,
                    missingLyricsCount = missingLyricsCount,
                    missingLyricsScanState = missingLyricsScanState,
                    ytDlpVersion = ytDlpVersion,
                    updateState = updateState,
                    onSelectFormat = viewModel::setAudioFormat,
                    onToggleAutoLyrics = viewModel::setAutoFetchLyrics,
                    onToggleLyricsSyncedOnly = viewModel::setLyricsSyncedOnly,
                    onSaveGeniusToken = viewModel::setGeniusAccessToken,
                    onScanMissingLyrics = viewModel::scanAndFetchMissingLyrics,
                    onToggleExportPublicMusic = viewModel::setExportPublicMusic,
                    onUpdateYtDlpEngine = viewModel::updateYtDlpEngine,
                    onCheckUpdates = { viewModel.checkUpdates(silentIfUpToDate = false) },
                    onInstallUpdate = viewModel::downloadAndInstallUpdate
                )
            }
        }
    }

    if (nowPlayingExpanded && playerState.currentTrack != null) {
        NowPlayingSheet(
            playerState = playerState,
            onDismiss = { nowPlayingExpanded = false },
            onTogglePlayPause = { viewModel.player.togglePlayPause() },
            onSeekTo = { viewModel.player.seekTo(it) },
            onPrevious = { viewModel.player.previous() },
            onNext = { viewModel.player.next() },
            onToggleShuffle = { viewModel.player.toggleShuffle() },
            onCycleRepeat = { viewModel.player.cycleRepeatMode() },
            onPlayQueueIndex = { idx -> viewModel.player.skipToQueueIndex(idx) },
            onRemoveFromQueue = { idx -> viewModel.player.removeFromQueue(idx) },
            onDownloadStreamTrack = viewModel::enqueueDownload,
            onToggleLike = viewModel::toggleLike,
            onAddToPlaylist = { track ->
                if (!track.id.startsWith("stream:")) {
                    trackForPlaylistDialog = track
                } else {
                    resolvedTrackForPlaylistDialog = ResolvedTrack(
                        id = track.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        albumArtist = track.albumArtist,
                        coverUrl = track.coverUrl,
                        durationSec = track.durationSec,
                        trackNumber = track.trackNumber,
                        releaseYear = track.releaseYear,
                        explicit = track.explicit,
                        source = "youtube",
                        sourceUrl = track.sourceUrl
                    )
                }
            },
            onShareTrack = ::shareTrackFile,
            onFetchLyrics = viewModel::refreshLyricsForTrack,
            onOpenLyricsPicker = viewModel::openLyricsPicker,
            onShiftLyrics = viewModel::shiftTrackLyrics,
            isFetchingLyrics = isFetchingTrackLyrics,
            onRepairCover = viewModel::repairTrackCover,
            onFindSimilar = viewModel::openSimilarForLibraryTrack
        )
    }

    lyricsPickerTargetTrack?.let { pickerTrack ->
        LyricsPickerBottomSheet(
            targetTrack = pickerTrack,
            initialQuery = lyricsPickerQuery,
            isLoading = isSearchingLyricsCandidates,
            candidates = lyricsCandidates,
            onSearch = viewModel::searchLyricsCandidates,
            onApplyCandidate = { candidate -> viewModel.applyLyricsCandidate(pickerTrack, candidate) },
            onDismiss = viewModel::closeLyricsPicker
        )
    }

    if (trackForPlaylistDialog != null) {
        val targetTrack = trackForPlaylistDialog!!
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { trackForPlaylistDialog = null },
            onSelectPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, targetTrack.id)
            },
            onCreateAndAdd = { newName ->
                viewModel.createPlaylist(newName, initialTrackId = targetTrack.id)
            }
        )
    }

    if (resolvedTrackForPlaylistDialog != null) {
        val targetResolved = resolvedTrackForPlaylistDialog!!
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { resolvedTrackForPlaylistDialog = null },
            onSelectPlaylist = { playlistId ->
                viewModel.addOrQueueResolvedTrackToPlaylist(playlistId, targetResolved)
            },
            onCreateAndAdd = { newName ->
                viewModel.createPlaylistAndAddResolvedTrack(newName, targetResolved)
            }
        )
    }
}
