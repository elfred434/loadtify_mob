package com.elfred434.loadtify

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.elfred434.loadtify.data.local.TaskState
import com.elfred434.loadtify.ui.MainViewModel
import com.elfred434.loadtify.ui.components.MiniPlayerBar
import com.elfred434.loadtify.ui.components.NowPlayingSheet
import com.elfred434.loadtify.ui.screens.CatalogAlbumDetailScreen
import com.elfred434.loadtify.ui.screens.CatalogArtistDetailScreen
import com.elfred434.loadtify.ui.screens.DiscoverChartsSimilarScreen
import com.elfred434.loadtify.ui.screens.DoctorAndStorageScreen
import com.elfred434.loadtify.ui.screens.HomeScreen
import com.elfred434.loadtify.ui.screens.LibraryScreen
import com.elfred434.loadtify.ui.screens.LinkScreen
import com.elfred434.loadtify.ui.screens.LocalPlaylistDetailScreen
import com.elfred434.loadtify.ui.screens.PodcastsScreen
import com.elfred434.loadtify.ui.screens.QueueScreen
import com.elfred434.loadtify.ui.screens.SearchScreen
import com.elfred434.loadtify.ui.screens.SettingsScreen
import com.elfred434.loadtify.ui.screens.StatsScreen
import com.elfred434.loadtify.ui.screens.TrashScreen
import com.elfred434.loadtify.ui.screens.WatchMonitorScreen
import com.elfred434.loadtify.ui.theme.DowntifyAccent
import com.elfred434.loadtify.ui.theme.DowntifyBg
import com.elfred434.loadtify.ui.theme.DowntifySurface
import com.elfred434.loadtify.ui.theme.DowntifyTextSecondary
import com.elfred434.loadtify.ui.theme.LoadtifyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest

private object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val LINK = "link"
    const val LIBRARY = "library"
    const val QUEUE = "queue"
    const val SETTINGS = "settings"
    const val DISCOVER = "discover"
    const val WATCH = "watch"
    const val PODCASTS = "podcasts"
    const val STATS = "stats"
    const val DOCTOR = "doctor"
    const val TRASH = "trash"
    const val CATALOG_ALBUM = "catalog_album"
    const val CATALOG_ARTIST = "catalog_artist"
    const val PLAYLIST_DETAIL = "playlist_detail/{id}"
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(application as LoadtifyApp)
    }

    private val incomingSharedText = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(DowntifyBg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(DowntifySurface.toArgb())
        )
        super.onCreate(savedInstanceState)
        extractSharedIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsState()
            LoadtifyTheme(themeMode = settings.themeMode) {
                LoadtifyRootApp(
                    vm = viewModel,
                    sharedUrlFlow = incomingSharedText,
                    onConsumeSharedUrl = { incomingSharedText.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractSharedIntent(intent)
    }

    private fun extractSharedIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!shared.isNullOrBlank()) {
                incomingSharedText.value = shared
            }
        }
    }
}

@Composable
private fun LoadtifyRootApp(
    vm: MainViewModel,
    sharedUrlFlow: MutableStateFlow<String?>,
    onConsumeSharedUrl: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val playerState by vm.playerController.state.collectAsState()
    val queueTasks by vm.queueTasks.collectAsState()
    val sharedText by sharedUrlFlow.collectAsState()

    var showNowPlayingSheet by remember { mutableStateOf(false) }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            vm.importCsvFromUri(context, uri)
            navController.navigate(Routes.LINK) {
                launchSingleTop = true
            }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        vm.checkForAppUpdates(context, silentWhenUpToDate = true)
    }

    LaunchedEffect(Unit) {
        vm.toastEvents.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(sharedText) {
        val incoming = sharedText
        if (!incoming.isNullOrBlank()) {
            onConsumeSharedUrl()
            vm.resolveUrl(incoming)
            navController.navigate(Routes.LINK) {
                launchSingleTop = true
            }
        }
    }

    val activeDownloadCount = queueTasks.count {
        it.status == TaskState.DOWNLOADING || it.status == TaskState.QUEUED
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route.orEmpty()

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding()) {
                MiniPlayerBar(
                    state = playerState,
                    onTogglePlay = { vm.playerController.togglePlayPause() },
                    onNext = { vm.playerController.skipNext() },
                    onExpand = { showNowPlayingSheet = true }
                )

                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val tabs = listOf(
                        Triple(Routes.HOME, "Accueil", Icons.Rounded.Home),
                        Triple(Routes.SEARCH, "Recherche", Icons.Rounded.Search),
                        Triple(Routes.LINK, "Lien", Icons.Rounded.Link),
                        Triple(Routes.LIBRARY, "Bibliothèque", Icons.Rounded.LibraryMusic),
                        Triple(Routes.QUEUE, "File", Icons.Rounded.Download)
                    )
                    tabs.forEach { (route, label, icon) ->
                        val selected = currentRoute == route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTopTab(route) },
                            icon = {
                                if (route == Routes.QUEUE && activeDownloadCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(containerColor = DowntifyAccent, contentColor = Color.Black) {
                                                Text(activeDownloadCount.toString())
                                            }
                                        }
                                    ) {
                                        Icon(icon, contentDescription = label)
                                    }
                                } else {
                                    Icon(icon, contentDescription = label)
                                }
                            },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = DowntifyAccent,
                                selectedTextColor = DowntifyAccent,
                                indicatorColor = DowntifyAccent.copy(alpha = 0.15f),
                                unselectedIconColor = DowntifyTextSecondary,
                                unselectedTextColor = DowntifyTextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        vm = vm,
                        onResolveUrlAndOpenLink = { url ->
                            vm.resolveUrl(url)
                            navigateTopTab(Routes.LINK)
                        },
                        onPickCsvFile = { csvLauncher.launch("text/*") },
                        onOpenPlaylist = { id -> navController.navigate("playlist_detail/$id") },
                        onOpenQueue = { navigateTopTab(Routes.QUEUE) },
                        onOpenDiscover = { navController.navigate(Routes.DISCOVER) },
                        onOpenWatch = { navController.navigate(Routes.WATCH) },
                        onOpenPodcasts = { navController.navigate(Routes.PODCASTS) },
                        onOpenStats = { navController.navigate(Routes.STATS) },
                        onOpenDoctor = { navController.navigate(Routes.DOCTOR) },
                        onOpenTrash = { navController.navigate(Routes.TRASH) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                    )
                }

                composable(Routes.SEARCH) {
                    SearchScreen(
                        vm = vm,
                        onOpenCatalogAlbum = { alb ->
                            vm.openCatalogAlbum(alb) { navController.navigate(Routes.CATALOG_ALBUM) }
                        },
                        onOpenCatalogArtist = { art ->
                            vm.openCatalogArtist(art) { navController.navigate(Routes.CATALOG_ARTIST) }
                        },
                        onOpenSimilar = { artistName ->
                            vm.loadSimilarForArtist(artistName)
                            navController.navigate(Routes.DISCOVER)
                        }
                    )
                }

                composable(Routes.LINK) {
                    LinkScreen(
                        vm = vm,
                        onPickCsvFile = { csvLauncher.launch("text/*") },
                        onOpenCatalogAlbum = { alb ->
                            vm.openCatalogAlbum(alb) { navController.navigate(Routes.CATALOG_ALBUM) }
                        },
                        onOpenSimilar = { artistName ->
                            vm.loadSimilarForArtist(artistName)
                            navController.navigate(Routes.DISCOVER)
                        }
                    )
                }

                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        vm = vm,
                        onOpenPlaylist = { id -> navController.navigate("playlist_detail/$id") },
                        onOpenSavedLink = { url ->
                            vm.resolveUrl(url)
                            navigateTopTab(Routes.LINK)
                        },
                        onOpenTrash = { navController.navigate(Routes.TRASH) },
                        onOpenSimilar = { artistName ->
                            vm.loadSimilarForArtist(artistName)
                            navController.navigate(Routes.DISCOVER)
                        }
                    )
                }

                composable(Routes.QUEUE) {
                    QueueScreen(vm = vm)
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() },
                        onOpenDoctor = { navController.navigate(Routes.DOCTOR) },
                        onOpenStats = { navController.navigate(Routes.STATS) },
                        onOpenTrash = { navController.navigate(Routes.TRASH) }
                    )
                }

                composable(Routes.DISCOVER) {
                    DiscoverChartsSimilarScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = { alb ->
                            vm.openCatalogAlbum(alb) { navController.navigate(Routes.CATALOG_ALBUM) }
                        },
                        onOpenArtist = { art ->
                            vm.openCatalogArtist(art) { navController.navigate(Routes.CATALOG_ARTIST) }
                        }
                    )
                }

                composable(Routes.WATCH) {
                    WatchMonitorScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.PODCASTS) {
                    PodcastsScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.STATS) {
                    StatsScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.DOCTOR) {
                    DoctorAndStorageScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() },
                        onOpenTrash = { navController.navigate(Routes.TRASH) }
                    )
                }

                composable(Routes.TRASH) {
                    TrashScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.CATALOG_ALBUM) {
                    CatalogAlbumDetailScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() },
                        onOpenSimilar = { artistName ->
                            vm.loadSimilarForArtist(artistName)
                            navController.navigate(Routes.DISCOVER)
                        }
                    )
                }

                composable(Routes.CATALOG_ARTIST) {
                    CatalogArtistDetailScreen(
                        vm = vm,
                        onBack = { navController.popBackStack() },
                        onOpenAlbum = { alb ->
                            vm.openCatalogAlbum(alb) { navController.navigate(Routes.CATALOG_ALBUM) }
                        },
                        onOpenArtist = { art ->
                            vm.openCatalogArtist(art) { }
                        }
                    )
                }

                composable(
                    route = Routes.PLAYLIST_DETAIL,
                    arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    val id = entry.arguments?.getLong("id") ?: 0L
                    LocalPlaylistDetailScreen(
                        playlistId = id,
                        vm = vm,
                        onBack = { navController.popBackStack() },
                        onSyncSourceUrl = { srcUrl ->
                            vm.resolveUrl(srcUrl)
                            navigateTopTab(Routes.LINK)
                        }
                    )
                }
            }
        }
    }

    if (showNowPlayingSheet) {
        NowPlayingSheet(
            state = playerState,
            controller = vm.playerController,
            onDismiss = { showNowPlayingSheet = false }
        )
    }
}
