package com.elfred434.loadtify

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.DowntifyBottomNav
import com.elfred434.loadtify.ui.components.DowntifyTopBar
import com.elfred434.loadtify.ui.components.MiniPlayerBar
import com.elfred434.loadtify.ui.components.NowPlayingSheet
import com.elfred434.loadtify.ui.screens.HomeScreen
import com.elfred434.loadtify.ui.screens.LibraryScreen
import com.elfred434.loadtify.ui.screens.QueueScreen
import com.elfred434.loadtify.ui.screens.SearchScreen
import com.elfred434.loadtify.ui.screens.SettingsScreen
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
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val urlRegex = Regex("https?://\\S+")
            val extractedUrl = urlRegex.find(sharedText)?.value ?: sharedText.trim()
            if (extractedUrl.isNotBlank()) {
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

    var currentTab by remember { mutableStateOf("home") }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigationRequest.collect { route ->
            currentTab = route
        }
    }

    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val playerState by viewModel.player.state.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val resolvedCollection by viewModel.resolvedCollection.collectAsStateWithLifecycle()

    val linkInput by viewModel.linkInput.collectAsStateWithLifecycle()
    val isResolvingLink by viewModel.isResolvingLink.collectAsStateWithLifecycle()
    val homeResolvedCollection by viewModel.homeResolvedCollection.collectAsStateWithLifecycle()
    val linkError by viewModel.linkError.collectAsStateWithLifecycle()

    val trendingTracks by viewModel.trendingTracks.collectAsStateWithLifecycle()
    val isLoadingTrending by viewModel.isLoadingTrending.collectAsStateWithLifecycle()
    val selectedChartGenre by viewModel.selectedChartGenre.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    var nowPlayingExpanded by remember { mutableStateOf(false) }
    var trackForPlaylistDialog by remember { mutableStateOf<TrackEntity?>(null) }

    val downloadedKeys = remember(allTracks) {
        allTracks.map { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }.toSet()
    }

    val activeDownloadsCount = remember(downloadTasks) {
        downloadTasks.count {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }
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
                onLogoClick = { currentTab = "home" },
                onSubmitQuery = { query ->
                    val trimmed = query.trim()
                    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                        currentTab = "home"
                        viewModel.resolveHomeLink(trimmed)
                    } else if (trimmed.isNotBlank()) {
                        currentTab = "search"
                        viewModel.executeSearch(trimmed)
                    }
                }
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
                    onToggleShuffle = { viewModel.player.toggleShuffle() },
                    onPrevious = { viewModel.player.previous() },
                    onTogglePlayPause = { viewModel.player.togglePlayPause() },
                    onNext = { viewModel.player.next() },
                    onCycleRepeat = { viewModel.player.cycleRepeatMode() },
                    onDismissPlayer = { viewModel.player.dismissPlayer() }
                )
                DowntifyBottomNav(
                    currentRoute = currentTab,
                    activeDownloadsCount = activeDownloadsCount,
                    hasUpdateAvailable = updateState.availableRelease != null,
                    onNavigate = { currentTab = it }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NocturneBg)
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            when (currentTab) {
                "home" -> HomeScreen(
                    linkInput = linkInput,
                    isResolvingLink = isResolvingLink,
                    resolvedCollection = homeResolvedCollection,
                    linkError = linkError,
                    trendingTracks = trendingTracks,
                    isLoadingTrending = isLoadingTrending,
                    selectedChartGenre = selectedChartGenre,
                    libraryTracks = allTracks,
                    recentTracks = recentTracks,
                    currentPlayingTrack = playerState.currentTrack,
                    isPlaying = playerState.isPlaying,
                    downloadTasks = downloadTasks,
                    downloadedKeys = downloadedKeys,
                    previewPlayingId = playerState.previewTrack?.id,
                    updateState = updateState,
                    onLinkInputChange = viewModel::onLinkInputChange,
                    onSubmitInput = { raw ->
                        val trimmed = raw.trim()
                        if (trimmed.isBlank()) {
                            currentTab = "search"
                        } else if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                            viewModel.resolveHomeLink(trimmed)
                        } else {
                            currentTab = "search"
                            viewModel.executeSearch(trimmed)
                        }
                    },
                    onDismissResolved = viewModel::dismissHomeResolved,
                    onDownloadSingle = viewModel::enqueueDownload,
                    onDownloadAllResolved = { col ->
                        viewModel.enqueueCollection(col)
                        viewModel.dismissHomeResolved()
                        currentTab = "queue"
                    },
                    onTogglePreview = { viewModel.player.togglePreview(it) },
                    onPlayLibraryTrack = { track, queue ->
                        val idx = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                        viewModel.player.playTracks(queue, idx)
                    },
                    onSelectChartGenre = viewModel::loadTrending,
                    onRefreshTrending = { viewModel.loadTrending(selectedChartGenre) },
                    onOpenLibrary = { currentTab = "library" },
                    onOpenQueue = { currentTab = "queue" },
                    onInstallUpdate = viewModel::downloadAndInstallUpdate
                )

                "search" -> SearchScreen(
                    query = searchQuery,
                    isSearching = isSearching,
                    results = searchResults,
                    resolvedCollection = resolvedCollection,
                    downloadedKeys = downloadedKeys,
                    previewPlayingId = playerState.previewTrack?.id,
                    onQueryChange = viewModel::onSearchQueryChange,
                    onSearch = { viewModel.executeSearch() },
                    onDownloadSingle = viewModel::enqueueDownload,
                    onDownloadAllCollection = { col ->
                        viewModel.enqueueCollection(col)
                        currentTab = "queue"
                    },
                    onDismissCollection = viewModel::dismissResolvedCollection,
                    onTogglePreview = { viewModel.player.togglePreview(it) }
                )

                "library" -> LibraryScreen(
                    allTracks = allTracks,
                    likedTracks = likedTracks,
                    playlists = playlists,
                    currentPlayingId = playerState.currentTrack?.id,
                    isPlaying = playerState.isPlaying,
                    onPlayTrack = { track, queue ->
                        val idx = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                        viewModel.player.playTracks(queue, idx)
                    },
                    onToggleLike = viewModel::toggleLike,
                    onAddToPlaylist = { trackForPlaylistDialog = it },
                    onDeleteTrack = viewModel::deleteTrack,
                    onShareTrack = ::shareTrackFile,
                    onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
                    onDeletePlaylist = viewModel::deletePlaylist,
                    onGoToHomeDownload = { currentTab = "home" }
                )

                "queue" -> QueueScreen(
                    tasks = downloadTasks,
                    onRetryTask = viewModel::retryTask,
                    onRetryAllFailed = viewModel::retryAllFailedTasks,
                    onRemoveTask = viewModel::removeTask,
                    onClearCompleted = viewModel::clearCompletedTasks
                )

                "settings" -> SettingsScreen(
                    settings = settings,
                    tracksCount = allTracks.size,
                    ytDlpVersion = ytDlpVersion,
                    updateState = updateState,
                    onSelectFormat = viewModel::setAudioFormat,
                    onToggleAutoLyrics = viewModel::setAutoFetchLyrics,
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
            onPlayQueueIndex = { idx ->
                if (idx in playerState.queue.indices) {
                    viewModel.player.playTracks(playerState.queue, idx)
                }
            },
            onToggleLike = viewModel::toggleLike,
            onAddToPlaylist = { trackForPlaylistDialog = it },
            onShareTrack = ::shareTrackFile,
            onFetchLyrics = viewModel::refreshLyricsForTrack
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
}
