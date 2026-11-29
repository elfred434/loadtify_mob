package com.elfred434.loadtify

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.AddToPlaylistDialog
import com.elfred434.loadtify.ui.components.MiniPlayerBar
import com.elfred434.loadtify.ui.components.NowPlayingSheet
import com.elfred434.loadtify.ui.screens.HomeScreen
import com.elfred434.loadtify.ui.screens.LibraryScreen
import com.elfred434.loadtify.ui.screens.QueueScreen
import com.elfred434.loadtify.ui.screens.SearchScreen
import com.elfred434.loadtify.ui.screens.SettingsScreen
import com.elfred434.loadtify.ui.theme.EmeraldPrimary
import com.elfred434.loadtify.ui.theme.LoadtifyTheme
import com.elfred434.loadtify.ui.theme.ObsidianBg
import com.elfred434.loadtify.ui.theme.SurfaceDark
import com.elfred434.loadtify.ui.theme.TextSecondary

private data class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeShareIntent(intent)

        setContent {
            LoadtifyTheme {
                LoadtifyRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeShareIntent(intent)
    }

    private fun consumeShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                viewModel.handleIncomingSharedText(shared)
                intent.removeExtra(Intent.EXTRA_TEXT)
            }
        }
    }
}

@Composable
private fun LoadtifyRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloadTasks by viewModel.downloadTasks.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()

    var showNowPlaying by remember { mutableStateOf(false) }
    var trackForPlaylistDialog by remember { mutableStateOf<TrackEntity?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.navigationRequest.collect { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val navTabs = remember {
        listOf(
            BottomNavTab("home", "Accueil", Icons.Rounded.Home),
            BottomNavTab("search", "Recherche", Icons.Rounded.Search),
            BottomNavTab("queue", "Télécharg.", Icons.Rounded.Download),
            BottomNavTab("library", "Bibliothèque", Icons.Rounded.LibraryMusic),
            BottomNavTab("settings", "Paramètres", Icons.Rounded.Settings)
        )
    }

    val activeDownloads = remember(downloadTasks) {
        downloadTasks.count {
            it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                MiniPlayerBar(
                    playerState = playerState,
                    onExpand = { showNowPlaying = true },
                    onTogglePlayPause = viewModel.playerController::togglePlayPause,
                    onNext = viewModel.playerController::next
                )
                NavigationBar(containerColor = SurfaceDark) {
                    navTabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                if (tab.route == "queue" && activeDownloads > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(containerColor = EmeraldPrimary) {
                                                Text(activeDownloads.toString())
                                            }
                                        }
                                    ) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(tab.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = EmeraldPrimary,
                                selectedTextColor = EmeraldPrimary,
                                indicatorColor = EmeraldPrimary.copy(alpha = 0.14f),
                                unselectedIconColor = TextSecondary,
                                unselectedTextColor = TextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable("home") {
                HomeScreen(
                    exploreState = exploreState,
                    libraryTracks = allTracks,
                    playerState = playerState,
                    updateState = updateState,
                    onSubmitLinkOrSearch = { viewModel.submitQueryOrLink(it) },
                    onDownloadTrack = viewModel::downloadSingle,
                    onPreviewTrack = viewModel.playerController::togglePreview,
                    onPlayLibraryTrack = { index -> viewModel.playerController.playTracks(allTracks, index) },
                    onOpenSettingsForUpdate = { navController.navigate("settings") }
                )
            }

            composable("search") {
                SearchScreen(
                    exploreState = exploreState,
                    libraryTracks = allTracks,
                    playerState = playerState,
                    onQueryChange = viewModel::updateQueryInput,
                    onSubmit = { viewModel.submitQueryOrLink() },
                    onDownloadSingle = viewModel::downloadSingle,
                    onDownloadAll = viewModel::downloadAll,
                    onPreviewToggle = viewModel.playerController::togglePreview
                )
            }

            composable("queue") {
                QueueScreen(
                    tasks = downloadTasks,
                    onCancel = viewModel::cancelDownload,
                    onRetry = viewModel::retryDownload,
                    onRetryAllFailed = viewModel::retryAllFailedDownloads,
                    onClearFinished = viewModel::clearFinishedDownloads
                )
            }

            composable("library") {
                LibraryScreen(
                    allTracks = allTracks,
                    likedTracks = likedTracks,
                    playlists = playlists,
                    currentPlayingId = playerState.currentTrack?.id,
                    onPlayQueue = viewModel.playerController::playTracks,
                    onToggleLike = viewModel::toggleLike,
                    onRequestAddToPlaylist = { trackForPlaylistDialog = it },
                    onShareTrack = viewModel::shareTrackFile,
                    onDeleteTrack = viewModel::deleteTrack,
                    onCreatePlaylist = { viewModel.createPlaylist(it) },
                    onDeletePlaylist = viewModel::deletePlaylist
                )
            }

            composable("settings") {
                SettingsScreen(
                    settings = userSettings,
                    updateState = updateState,
                    ytDlpVersion = ytDlpVersion,
                    onSelectFormat = viewModel::setAudioFormat,
                    onToggleAutoLyrics = viewModel::setAutoFetchLyrics,
                    onToggleExportPublicMusic = viewModel::setExportPublicMusic,
                    onToggleAutoCheckUpdates = viewModel::setAutoCheckUpdates,
                    onUpdateYtDlpEngine = viewModel::updateYtDlpEngine,
                    onCheckUpdatesNow = { viewModel.checkUpdates(silentIfUpToDate = false) },
                    onDownloadAndInstallUpdate = viewModel::downloadAndInstallUpdate
                )
            }
        }
    }

    if (showNowPlaying && playerState.currentTrack != null) {
        NowPlayingSheet(
            playerState = playerState,
            onDismiss = { showNowPlaying = false },
            onTogglePlayPause = viewModel.playerController::togglePlayPause,
            onSeekTo = viewModel.playerController::seekTo,
            onPrevious = viewModel.playerController::previous,
            onNext = viewModel.playerController::next,
            onToggleShuffle = viewModel.playerController::toggleShuffle,
            onCycleRepeat = viewModel.playerController::cycleRepeatMode,
            onToggleLike = viewModel::toggleLike,
            onAddToPlaylist = { trackForPlaylistDialog = it },
            onShareTrack = viewModel::shareTrackFile,
            onFetchLyrics = viewModel::refreshLyricsForTrack
        )
    }

    val pendingPlaylistTrack = trackForPlaylistDialog
    if (pendingPlaylistTrack != null) {
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { trackForPlaylistDialog = null },
            onSelectPlaylist = { pid ->
                viewModel.addTrackToPlaylist(pid, pendingPlaylistTrack.id)
            },
            onCreateAndAdd = { name ->
                viewModel.createPlaylist(name, initialTrackId = pendingPlaylistTrack.id)
            }
        )
    }
}
