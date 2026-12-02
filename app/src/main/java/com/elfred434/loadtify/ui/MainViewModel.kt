package com.elfred434.loadtify.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.elfred434.loadtify.AppContainer
import com.elfred434.loadtify.LoadtifyApp
import com.elfred434.loadtify.data.download.AudioProcessor
import com.elfred434.loadtify.data.download.BatchEnqueueSummary
import com.elfred434.loadtify.data.download.BrokenTrackReport
import com.elfred434.loadtify.data.download.LibraryUpgradeSummary
import com.elfred434.loadtify.data.local.PlayHistoryEntity
import com.elfred434.loadtify.data.local.PlaylistEntity
import com.elfred434.loadtify.data.local.PlaylistTrackCrossRef
import com.elfred434.loadtify.data.local.PlaylistWithOrderedTracks
import com.elfred434.loadtify.data.local.PodcastProgressEntity
import com.elfred434.loadtify.data.local.PodcastSubEntity
import com.elfred434.loadtify.data.local.QueueTaskEntity
import com.elfred434.loadtify.data.local.SavedLinkEntity
import com.elfred434.loadtify.data.local.TaskState
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.local.UserSettings
import com.elfred434.loadtify.data.local.WatchItemEntity
import com.elfred434.loadtify.data.remote.DeezerClient
import com.elfred434.loadtify.data.remote.ItunesClient
import com.elfred434.loadtify.data.remote.LyricsEngine
import com.elfred434.loadtify.data.remote.PodcastRepository
import com.elfred434.loadtify.data.remote.SpotifyClient
import com.elfred434.loadtify.data.remote.UrlAndCsvResolver
import com.elfred434.loadtify.data.remote.YouTubeMusicClient
import com.elfred434.loadtify.data.update.ApkInstallPreparation
import com.elfred434.loadtify.data.update.AppReleaseInfo
import com.elfred434.loadtify.data.update.AppUpdater
import com.elfred434.loadtify.data.update.UpdateCheckResult
import com.elfred434.loadtify.model.AccountStatsReport
import com.elfred434.loadtify.model.AppThemeMode
import com.elfred434.loadtify.model.ArtworkPreference
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.CatalogAlbum
import com.elfred434.loadtify.model.CatalogArtist
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.DownloadEventInput
import com.elfred434.loadtify.model.LinkKind
import com.elfred434.loadtify.model.LyricsPayload
import com.elfred434.loadtify.model.PlayEventInput
import com.elfred434.loadtify.model.PodcastEpisode
import com.elfred434.loadtify.model.PodcastShow
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.ResolvedLink
import com.elfred434.loadtify.model.SongIdentity
import com.elfred434.loadtify.model.StatsCalculator
import com.elfred434.loadtify.model.StorageForecastCalculator
import com.elfred434.loadtify.model.StorageForecastResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

data class LocalAlbumGroup(
    val key: String,
    val name: String,
    val artist: String,
    val year: String,
    val releaseKind: ReleaseKind,
    val tracks: List<TrackEntity>
) {
    val artworkModel: Any?
        get() = tracks.firstNotNullOfOrNull { it.bestArtworkModel }
}

data class LocalArtistGroup(
    val name: String,
    val tracks: List<TrackEntity>,
    val albumCount: Int
) {
    val artworkModel: Any?
        get() = tracks.firstNotNullOfOrNull { it.bestArtworkModel }
}

data class SearchUiState(
    val query: String = "",
    val tab: Int = 0, // 0=Songs, 1=Albums, 2=Artists, 3=Lyrics Finder
    val isLoading: Boolean = false,
    val songs: List<CatalogSong> = emptyList(),
    val albums: List<CatalogAlbum> = emptyList(),
    val artists: List<CatalogArtist> = emptyList(),
    val lyricsMatches: List<CatalogSong> = emptyList(),
    val error: String = ""
)

data class LinkUiState(
    val inputUrl: String = "",
    val isLoading: Boolean = false,
    val resolved: ResolvedLink? = null,
    val error: String = ""
)

data class DiscoverUiState(
    val isLoading: Boolean = false,
    val countryTopSongs: List<CatalogSong> = emptyList(),
    val globalTopSongs: List<CatalogSong> = emptyList(),
    val topAlbums: List<CatalogAlbum> = emptyList(),
    val similarSeedArtist: String = "",
    val similarArtists: List<CatalogArtist> = emptyList(),
    val similarSongs: List<CatalogSong> = emptyList(),
    val isSimilarLoading: Boolean = false
)

data class PodcastUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val searchResults: List<PodcastShow> = emptyList(),
    val activeShow: PodcastShow? = null,
    val activeEpisodes: List<PodcastEpisode> = emptyList(),
    val isShowLoading: Boolean = false
)

data class DoctorUiState(
    val isScanningBroken: Boolean = false,
    val scanProgress: Float = 0f,
    val hasScannedBroken: Boolean = false,
    val brokenTracks: List<BrokenTrackReport> = emptyList(),
    val isUpgrading: Boolean = false,
    val upgradeProgress: Float = 0f,
    val lastUpgradeSummary: LibraryUpgradeSummary? = null,
    val lowBitrateThresholdKbps: Int = 192,
    val streamCacheBytes: Long = 0L,
    val freeDiskBytes: Long = 0L,
    val totalDiskBytes: Long = 0L
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val isDownloadingApk: Boolean = false,
    val downloadProgress: Float = 0f,
    val availableRelease: AppReleaseInfo? = null,
    val statusMessage: String = "",
    val downloadedApk: File? = null
)

class MainViewModel(
    app: Application,
    val container: AppContainer
) : AndroidViewModel(app) {

    private val dao get() = container.database.libraryDao()
    val downloadManager get() = container.downloadManager
    val playerController get() = container.playerController
    val settingsStore get() = container.settingsStore

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents

    val settings: StateFlow<UserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val activeTracks: StateFlow<List<TrackEntity>> = dao.observeActiveTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashTracks: StateFlow<List<TrackEntity>> = dao.observeTrashTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedTracks: StateFlow<List<TrackEntity>> = dao.observeLikedTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val queueTasks: StateFlow<List<QueueTaskEntity>> = dao.observeQueueTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchItems: StateFlow<List<WatchItemEntity>> = dao.observeWatchItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val podcastSubs: StateFlow<List<PodcastSubEntity>> = dao.observePodcastSubs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedLinks: StateFlow<List<SavedLinkEntity>> = dao.observeSavedLinks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val podcastProgressMap: StateFlow<Map<String, PodcastProgressEntity>> = dao.observePodcastProgress()
        .map { list -> list.associateBy { it.episodeGuid } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val playHistory: StateFlow<List<PlayHistoryEntity>> = dao.observePlayHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _statsPeriodDays = MutableStateFlow(30)
    val statsPeriodDays: StateFlow<Int> = _statsPeriodDays

    val statsReport: StateFlow<AccountStatsReport> = combine(
        _statsPeriodDays,
        playHistory,
        activeTracks
    ) { days, plays, tracks ->
        val playInputs = plays.map { p ->
            PlayEventInput(
                songKey = p.songKey,
                title = p.title,
                artist = p.artist,
                coverUrl = p.coverUrl,
                durationPlayedMs = p.durationPlayedMs,
                playedAtMs = p.playedAt
            )
        }
        val dlInputs = tracks.map { t ->
            DownloadEventInput(
                artist = t.artist,
                coverUrl = t.remoteCoverUrl.ifBlank { t.coverPath },
                fileSizeBytes = t.fileSizeBytes,
                addedAtMs = t.addedAt
            )
        }
        StatsCalculator.compute(
            periodDays = days,
            plays = playInputs,
            downloads = dlInputs
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        StatsCalculator.compute(30, emptyList(), emptyList())
    )

    val playlistsWithTracks: StateFlow<List<PlaylistWithOrderedTracks>> = combine(
        dao.observePlaylists(),
        dao.observeAllPlaylistCrossRefs(),
        activeTracks
    ) { playlists, refs, tracks ->
        val trackMap = tracks.associateBy { it.id }
        val refsByPlaylist = refs.groupBy { it.playlistId }
        playlists.map { pl ->
            val ordered = refsByPlaylist[pl.playlistId]
                .orEmpty()
                .sortedWith(compareBy<PlaylistTrackCrossRef> { it.position }.thenBy { it.addedAt })
                .mapNotNull { trackMap[it.trackId] }
            PlaylistWithOrderedTracks(playlist = pl, tracks = ordered)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localAlbums: StateFlow<List<LocalAlbumGroup>> = activeTracks.combine(settings) { tracks, _ ->
        tracks
            .groupBy { t ->
                val albName = t.album.trim().ifBlank { "${t.title} (Single)" }
                val albArtist = t.albumArtist.trim().ifBlank { t.artist }
                "${SongIdentity.normalizeToken(albArtist)}::${SongIdentity.normalizeToken(albName)}"
            }
            .map { (key, list) ->
                val sorted = list.sortedWith(compareBy<TrackEntity> { it.discNumber }.thenBy {
                    if (it.trackNumber > 0) it.trackNumber else 999
                }.thenBy { it.title })
                val first = sorted.first()
                val albName = first.album.ifBlank { "${first.title} (Single)" }
                val kind = ReleaseKind.fromCode(
                    raw = first.releaseKind,
                    trackCount = sorted.size,
                    albumTitle = first.album,
                    trackTitle = first.title
                )
                LocalAlbumGroup(
                    key = key,
                    name = albName,
                    artist = first.albumArtist.ifBlank { first.artist },
                    year = sorted.firstNotNullOfOrNull { it.releaseYear.takeIf(String::isNotBlank) }.orEmpty(),
                    releaseKind = kind,
                    tracks = sorted
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localArtists: StateFlow<List<LocalArtistGroup>> = activeTracks.combine(settings) { tracks, _ ->
        tracks
            .groupBy { SongIdentity.primaryArtistToken(it.artist) }
            .filterKeys { it.isNotBlank() }
            .map { (_, list) ->
                val displayName = list.first().artist.substringBefore(",").trim().ifBlank { list.first().artist }
                val distinctAlbums = list.map { it.album.lowercase() }.filter { it.isNotBlank() }.distinct().size
                LocalArtistGroup(
                    name = displayName,
                    tracks = list,
                    albumCount = distinctAlbums.coerceAtLeast(1)
                )
            }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState

    private val _linkState = MutableStateFlow(LinkUiState())
    val linkState: StateFlow<LinkUiState> = _linkState

    private val _discoverState = MutableStateFlow(DiscoverUiState())
    val discoverState: StateFlow<DiscoverUiState> = _discoverState

    private val _podcastState = MutableStateFlow(PodcastUiState())
    val podcastState: StateFlow<PodcastUiState> = _podcastState

    private val _doctorState = MutableStateFlow(DoctorUiState())
    val doctorState: StateFlow<DoctorUiState> = _doctorState

    private val _updateState = MutableStateFlow(UpdateUiState())
    val updateState: StateFlow<UpdateUiState> = _updateState

    private val _catalogAlbumDetail = MutableStateFlow<CatalogAlbum?>(null)
    val catalogAlbumDetail: StateFlow<CatalogAlbum?> = _catalogAlbumDetail

    private val _catalogArtistDetail = MutableStateFlow<CatalogArtist?>(null)
    val catalogArtistDetail: StateFlow<CatalogArtist?> = _catalogArtistDetail

    private val _isDetailLoading = MutableStateFlow(false)
    val isDetailLoading: StateFlow<Boolean> = _isDetailLoading

    init {
        loadDiscoverAndCharts()
        refreshStorageMetrics()
        scheduleStartupWatchCheckWithBudget()
    }

    /**
     * Port of Downtify PR #745: Time-budgeted background watch check (45s max budget so startup stays snappy).
     */
    private fun scheduleStartupWatchCheckWithBudget() {
        viewModelScope.launch(Dispatchers.IO) {
            delay(15_000L)
            val s = settingsStore.settingsFlow.first()
            if (!s.autoSyncWatchesOnStart) return@launch
            val now = System.currentTimeMillis()
            val dueItems = dao.getAllWatchItems().filter { (now - it.lastCheckedAt) > 6L * 3600L * 1000L }
            if (dueItems.isEmpty()) return@launch
            withTimeoutOrNull(45_000L) {
                for (item in dueItems) {
                    syncWatchItemInternal(item, silent = true)
                }
            }
        }
    }

    fun emitToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    fun setStatsPeriodDays(days: Int) {
        _statsPeriodDays.value = days
    }

    // --- Song Library State Helpers ---
    fun isSongInLibrary(song: CatalogSong, library: List<TrackEntity>): TrackEntity? =
        downloadManager.matchInTrackList(library, song)

    fun isSongInQueue(song: CatalogSong, tasks: List<QueueTaskEntity>): QueueTaskEntity? {
        val spId = song.spotifyId.ifBlank { SongIdentity.extractSpotifyTrackId(song.sourceUrl) }
        val ytId = song.youtubeVideoId.ifBlank { SongIdentity.extractYoutubeVideoId(song.sourceUrl) }
        val key = song.songKey
        return tasks.firstOrNull { t ->
            (t.status == TaskState.QUEUED || t.status == TaskState.DOWNLOADING) &&
                SongIdentity.isSameRecording(
                    spotifyIdA = spId,
                    spotifyIdB = t.spotifyId,
                    isrcA = song.isrc,
                    isrcB = t.isrc,
                    youtubeIdA = ytId,
                    youtubeIdB = t.youtubeId,
                    songKeyA = key,
                    songKeyB = t.songKey,
                    durationSecA = song.durationSec,
                    durationSecB = t.durationSec
                )
        }
    }

    // --- Link, CSV & Saved Links (`LinkView.vue` + PR #732 `saved_links.py`) ---
    fun setLinkInput(value: String) {
        _linkState.update { it.copy(inputUrl = value) }
    }

    fun resolveUrl(rawUrl: String) {
        val clean = UrlAndCsvResolver.extractMusicUrl(rawUrl)
        if (clean.isBlank()) return
        _linkState.update { it.copy(inputUrl = clean, isLoading = true, error = "") }
        viewModelScope.launch {
            UrlAndCsvResolver.resolveUrl(clean)
                .onSuccess { resolved ->
                    _linkState.update { it.copy(isLoading = false, resolved = resolved, error = "") }
                }
                .onFailure { err ->
                    _linkState.update {
                        it.copy(isLoading = false, error = err.message ?: "Impossible de résoudre ce lien.")
                    }
                }
        }
    }

    fun toggleSavedLink(resolved: ResolvedLink) {
        if (resolved.sourceUrl.isBlank()) return
        viewModelScope.launch {
            val existing = savedLinks.value.any { it.url.equals(resolved.sourceUrl, ignoreCase = true) }
            if (existing) {
                dao.deleteSavedLink(resolved.sourceUrl)
                emitToast("Lien retiré des favoris de streaming")
            } else {
                dao.upsertSavedLink(
                    SavedLinkEntity(
                        url = resolved.sourceUrl,
                        provider = resolved.provider,
                        kind = resolved.kind.name,
                        title = resolved.title,
                        subtitle = resolved.subtitle,
                        coverUrl = resolved.coverUrl,
                        mosaicUrlsCsv = resolved.mosaicCovers.joinToString("|"),
                        trackCount = resolved.tracks.size
                    )
                )
                val count = dao.countSavedLinks()
                if (count > MAX_SAVED_LINKS) {
                    dao.trimOldestSavedLinks(count - MAX_SAVED_LINKS)
                }
                emitToast("« ${resolved.title} » sauvegardé pour écoute sans téléchargement")
            }
        }
    }

    fun removeSavedLink(url: String) {
        viewModelScope.launch {
            dao.deleteSavedLink(url)
            emitToast("Lien sauvegardé supprimé")
        }
    }

    fun streamResolvedCollection(resolved: ResolvedLink, startIndex: Int = 0) {
        if (resolved.tracks.isEmpty()) return
        playerController.streamCatalogCollection(resolved.tracks, startIndex) { err ->
            emitToast(err)
        }
    }

    fun importCsvFromUri(context: Context, uri: Uri) {
        _linkState.update { it.copy(isLoading = true, error = "") }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "Import CSV"
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("Impossible de lire ce fichier CSV.")
                UrlAndCsvResolver.parsePlaylistCsv(text, fileName).getOrThrow()
            }.onSuccess { resolved ->
                _linkState.update { it.copy(isLoading = false, resolved = resolved, error = "") }
                emitToast("CSV importé : ${resolved.tracks.size} titres détectés")
            }.onFailure { err ->
                _linkState.update { it.copy(isLoading = false, error = err.message ?: "CSV invalide") }
            }
        }
    }

    fun downloadResolvedCollection(
        resolved: ResolvedLink,
        selectedSongs: List<CatalogSong> = resolved.tracks,
        createLocalPlaylist: Boolean = resolved.kind == LinkKind.PLAYLIST,
        compileAsAlbum: Boolean = false,
        forceRedownload: Boolean = false
    ) {
        if (selectedSongs.isEmpty()) return
        viewModelScope.launch {
            val playlistId = if (createLocalPlaylist) {
                downloadManager.getOrCreateLocalPlaylist(
                    name = resolved.title,
                    sourceUrl = resolved.sourceUrl,
                    spotifyId = if (resolved.provider == "spotify") resolved.id else "",
                    coverUrl = resolved.coverUrl,
                    expectedCount = resolved.tracks.size,
                    isAlbumMode = compileAsAlbum
                ).playlistId
            } else {
                0L
            }

            val summary = downloadManager.enqueueBatch(
                songs = selectedSongs,
                targetPlaylistId = playlistId,
                compileAsAlbumName = if (compileAsAlbum) resolved.title else "",
                forceRedownload = forceRedownload
            )
            emitSummaryToast(summary, playlistName = if (createLocalPlaylist) resolved.title else "")
        }
    }

    fun downloadCatalogSong(song: CatalogSong, targetPlaylistId: Long = 0L) {
        viewModelScope.launch {
            val summary = downloadManager.enqueueSingle(song, targetPlaylistId = targetPlaylistId)
            emitSummaryToast(summary)
        }
    }

    fun playOrStreamSong(song: CatalogSong) {
        val local = isSongInLibrary(song, activeTracks.value)
        if (local != null) {
            playerController.playLocalTracks(listOf(local), 0)
        } else {
            playerController.streamCatalogSong(song) { err -> emitToast(err) }
        }
    }

    private fun emitSummaryToast(summary: BatchEnqueueSummary, playlistName: String = "") {
        val parts = mutableListOf<String>()
        if (summary.queuedNew > 0) parts += "${summary.queuedNew} en téléchargement"
        if (summary.linkedExisting > 0) {
            parts += if (playlistName.isNotBlank()) {
                "${summary.linkedExisting} déjà locaux liés à « $playlistName »"
            } else {
                "${summary.linkedExisting} liés directement"
            }
        }
        if (summary.attachedInFlight > 0) parts += "${summary.attachedInFlight} déjà en file"
        if (summary.skippedAlreadyInLibrary > 0) parts += "Déjà dans votre bibliothèque"
        if (parts.isNotEmpty()) emitToast(parts.joinToString(" · "))
    }

    // --- Catalog Search (`SearchView.vue` + Lyrics Finder) ---
    fun updateSearchQuery(q: String) {
        _searchState.update { it.copy(query = q) }
    }

    fun setSearchTab(tab: Int) {
        _searchState.update { it.copy(tab = tab) }
        if (_searchState.value.query.isNotBlank()) performSearch()
    }

    fun performSearch() {
        val q = _searchState.value.query.trim()
        if (q.isBlank()) return
        if (q.startsWith("http://") || q.startsWith("https://") || q.startsWith("spotify:")) {
            resolveUrl(q)
            return
        }

        _searchState.update { it.copy(isLoading = true, error = "") }
        viewModelScope.launch {
            runCatching {
                when (_searchState.value.tab) {
                    3 -> {
                        val customToken = settings.value.customGeniusToken
                        val matches = LyricsEngine.searchSongsByLyrics(q, customToken)
                        _searchState.update { it.copy(isLoading = false, lyricsMatches = matches) }
                    }
                    else -> {
                        val songsDef = async(Dispatchers.IO) {
                            YouTubeMusicClient.searchSongs(q, 22).ifEmpty { DeezerClient.searchSongs(q, 20) }
                        }
                        val albumsDef = async(Dispatchers.IO) {
                            YouTubeMusicClient.searchAlbums(q, 14).ifEmpty { DeezerClient.searchAlbums(q, 14) }
                        }
                        val artistsDef = async(Dispatchers.IO) {
                            YouTubeMusicClient.searchArtists(q, 10)
                        }
                        _searchState.update {
                            it.copy(
                                isLoading = false,
                                songs = songsDef.await(),
                                albums = albumsDef.await(),
                                artists = artistsDef.await()
                            )
                        }
                    }
                }
            }.onFailure { err ->
                _searchState.update { it.copy(isLoading = false, error = err.message ?: "Erreur de recherche") }
            }
        }
    }

    // --- Catalog Album & Artist Drill-Down (`AlbumView.vue` & `ArtistView.vue`) ---
    fun openCatalogAlbum(album: CatalogAlbum, onLoaded: () -> Unit) {
        _isDetailLoading.value = true
        onLoaded()
        viewModelScope.launch {
            val full = when {
                album.tracks.isNotEmpty() -> album
                album.id.startsWith("MPREb_") -> YouTubeMusicClient.getAlbum(album.id)
                album.id.startsWith("dz:") -> DeezerClient.getAlbum(album.id)
                album.provider == "spotify" || album.id.length == 22 -> {
                    SpotifyClient.resolveAlbumLink(album.id)?.let { res ->
                        album.copy(tracks = res.tracks, year = res.releaseYear.ifBlank { album.year })
                    }
                }
                else -> null
            } ?: album
            _catalogAlbumDetail.value = full
            _isDetailLoading.value = false
        }
    }

    fun openCatalogArtist(artist: CatalogArtist, onLoaded: () -> Unit) {
        _isDetailLoading.value = true
        onLoaded()
        viewModelScope.launch {
            val full = when {
                artist.topSongs.isNotEmpty() && artist.releases.isNotEmpty() -> artist
                artist.id.startsWith("UC") -> YouTubeMusicClient.getArtist(artist.id)
                artist.id.startsWith("dz:") -> DeezerClient.getArtist(artist.id)
                artist.provider == "spotify" || artist.id.length == 22 -> {
                    SpotifyClient.resolveArtistLink(artist.id)?.let { res ->
                        artist.copy(
                            headerUrl = res.coverUrl,
                            topSongs = res.tracks,
                            releases = res.albums,
                            relatedArtists = res.relatedArtists
                        )
                    }
                }
                else -> null
            } ?: artist
            _catalogArtistDetail.value = full
            _isDetailLoading.value = false
        }
    }

    // --- Playlist Management (`PR #716`, `PR #728`, `PR #741`) ---
    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            downloadManager.getOrCreateLocalPlaylist(name.trim())
            emitToast("Playlist « ${name.trim()} » créée")
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val old = dao.getPlaylistById(playlistId)
            if (old != null && old.m3uPath.isNotBlank()) {
                runCatching { File(old.m3uPath).delete() }
            }
            dao.renamePlaylist(playlistId, clean)
            downloadManager.writePlaylistM3uFile(playlistId)
            emitToast("Playlist renommée en « $clean »")
        }
    }

    fun togglePlaylistHidden(playlist: PlaylistEntity) {
        viewModelScope.launch {
            val next = !playlist.isHidden
            dao.setPlaylistHidden(playlist.playlistId, next)
            emitToast(if (next) "Playlist masquée" else "Playlist réaffichée")
        }
    }

    /**
     * Port of PR #716: Deleting an imported/local playlist deletes the playlist & `.m3u`,
     * while keeping all local songs untouched in the library.
     */
    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            val pl = dao.getPlaylistById(playlistId)
            if (pl != null && pl.m3uPath.isNotBlank()) {
                runCatching { File(pl.m3uPath).delete() }
            }
            dao.deletePlaylist(playlistId)
            emitToast("Playlist supprimée (les fichiers audio restent dans la bibliothèque)")
        }
    }

    fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            if (dao.isTrackInPlaylist(playlistId, trackId)) {
                emitToast("Déjà présent dans cette playlist")
                return@launch
            }
            val nextPos = dao.getMaxPositionInPlaylist(playlistId) + 1
            dao.upsertPlaylistTrack(PlaylistTrackCrossRef(playlistId, trackId, nextPos))
            downloadManager.writePlaylistM3uFile(playlistId)
            emitToast("Ajouté à la playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            dao.removeTrackFromPlaylist(playlistId, trackId)
            downloadManager.writePlaylistM3uFile(playlistId)
        }
    }

    // --- Track Likes, Trash, Metadata & Lyrics Picker ---
    fun toggleTrackLike(track: TrackEntity) {
        viewModelScope.launch {
            dao.setTrackLiked(track.id, !track.liked)
        }
    }

    fun moveTrackToTrash(track: TrackEntity) {
        viewModelScope.launch {
            downloadManager.moveTrackToTrash(track.id)
            emitToast("« ${track.title} » déplacé dans la corbeille")
        }
    }

    fun restoreFromTrash(track: TrackEntity) {
        viewModelScope.launch {
            downloadManager.restoreTrackFromTrash(track.id)
            emitToast("« ${track.title} » restauré")
        }
    }

    fun deletePermanently(track: TrackEntity) {
        viewModelScope.launch {
            downloadManager.permanentlyDeleteTrack(track.id)
            refreshStorageMetrics()
            emitToast("Supprimé définitivement")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = downloadManager.emptyTrash()
            refreshStorageMetrics()
            emitToast("Corbeille vidée ($count fichiers supprimés)")
        }
    }

    fun saveTrackMetadata(
        track: TrackEntity,
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        trackNumber: Int,
        year: String
    ) {
        viewModelScope.launch {
            dao.updateTrackMetadata(
                id = track.id,
                title = title.trim().ifBlank { track.title },
                artist = artist.trim().ifBlank { track.artist },
                album = album.trim(),
                albumArtist = albumArtist.trim().ifBlank { artist.trim() },
                trackNumber = trackNumber.coerceAtLeast(0),
                releaseYear = year.trim(),
                songKey = SongIdentity.buildKey(artist, title)
            )
            emitToast("Métadonnées mises à jour")
        }
    }

    suspend fun searchLyricsForTrack(title: String, artist: String): List<LyricsPayload> =
        LyricsEngine.searchLyricsCandidates(title, artist)

    fun applyLyricsToTrack(trackId: String, payload: LyricsPayload) {
        viewModelScope.launch {
            dao.updateLyrics(trackId, payload.syncedLrc, payload.plainLyrics)
            playerController.refreshLyricsForTrack(trackId, payload.syncedLrc, payload.plainLyrics)
            emitToast("Paroles enregistrées (${payload.provider})")
        }
    }

    // --- Doctor, Broken Songs, Low Bitrate, Library Upgrade & Storage Forecast (`PR #746`, `PR #738`, `PR #752`) ---
    fun refreshStorageMetrics() {
        viewModelScope.launch(Dispatchers.IO) {
            val disk = AudioProcessor.inspectDiskSpace(downloadManager.tracksDir)
            val cacheBytes = downloadManager.getStreamCacheBytes()
            _doctorState.update {
                it.copy(
                    streamCacheBytes = cacheBytes,
                    freeDiskBytes = disk.availableBytes,
                    totalDiskBytes = disk.totalBytes
                )
            }
        }
    }

    fun computeStorageForecast(): StorageForecastResult {
        val doc = _doctorState.value
        val active = activeTracks.value
        val trash = trashTracks.value
        val libBytes = active.sumOf { it.fileSizeBytes }
        val trBytes = trash.sumOf { it.fileSizeBytes }
        val reserveBytes = settings.value.minFreeDiskMb * 1024L * 1024L
        val steadyPerDay = StorageForecastCalculator.computeSteadyBytesPerDay(
            addedTrackEvents = active.map { it.addedAt to it.fileSizeBytes }
        )
        val estDays = StorageForecastCalculator.estimateDaysRemaining(
            freeBytes = doc.freeDiskBytes,
            reserveBytes = reserveBytes,
            steadyBytesPerDay = steadyPerDay
        )
        return StorageForecastResult(
            freeBytes = doc.freeDiskBytes,
            totalBytes = doc.totalDiskBytes,
            libraryBytes = libBytes,
            streamCacheBytes = doc.streamCacheBytes,
            trashBytes = trBytes,
            steadyBytesPerDay = steadyPerDay,
            estimatedDaysRemaining = estDays
        )
    }

    fun clearStreamCache() {
        viewModelScope.launch {
            val removed = downloadManager.clearStreamCache()
            refreshStorageMetrics()
            emitToast("Cache de streaming vidé ($removed fichier(s))")
        }
    }

    fun scanBrokenLibrarySongs() {
        if (_doctorState.value.isScanningBroken) return
        _doctorState.update { it.copy(isScanningBroken = true, scanProgress = 0f, brokenTracks = emptyList()) }
        viewModelScope.launch {
            val found = downloadManager.scanBrokenLibraryTracks { checked, total ->
                val pct = if (total > 0) checked.toFloat() / total.toFloat() else 1f
                _doctorState.update { it.copy(scanProgress = pct) }
            }
            _doctorState.update {
                it.copy(
                    isScanningBroken = false,
                    scanProgress = 1f,
                    hasScannedBroken = true,
                    brokenTracks = found
                )
            }
            emitToast(
                if (found.isEmpty()) "Aucun fichier audio corrompu détecté ✓"
                else "${found.size} fichier(s) audio corrompu(s) détecté(s)"
            )
        }
    }

    fun repairBrokenTracks(reports: List<BrokenTrackReport>) {
        if (reports.isEmpty()) return
        viewModelScope.launch {
            var count = 0
            for (rep in reports) {
                downloadManager.enqueueSingle(
                    song = rep.track.toCatalogSong(),
                    forceRedownload = true,
                    replaceExistingTrackId = rep.track.id
                )
                count++
            }
            _doctorState.update { state ->
                val repairedIds = reports.mapTo(HashSet()) { it.track.id }
                state.copy(brokenTracks = state.brokenTracks.filterNot { it.track.id in repairedIds })
            }
            emitToast("$count titre(s) corrompu(s) mis en file de réparation")
        }
    }

    fun setLowBitrateThreshold(kbps: Int) {
        _doctorState.update { it.copy(lowBitrateThresholdKbps = kbps) }
    }

    fun upgradeLowBitrateTracks(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            for (t in tracks) {
                downloadManager.enqueueSingle(
                    song = t.toCatalogSong(),
                    forceRedownload = true,
                    replaceExistingTrackId = t.id
                )
            }
            emitToast("${tracks.size} titre(s) envoyés en mise à niveau qualité")
        }
    }

    fun runLibraryUpgrade(doLyrics: Boolean, doCovers: Boolean, doReplayGain: Boolean) {
        if (_doctorState.value.isUpgrading) return
        _doctorState.update { it.copy(isUpgrading = true, upgradeProgress = 0f, lastUpgradeSummary = null) }
        viewModelScope.launch {
            val summary = downloadManager.upgradeExistingLibrary(
                upgradeLyrics = doLyrics,
                upgradeCovers = doCovers,
                upgradeReplayGain = doReplayGain
            ) { done, total ->
                val pct = if (total > 0) done.toFloat() / total.toFloat() else 1f
                _doctorState.update { it.copy(upgradeProgress = pct) }
            }
            _doctorState.update {
                it.copy(
                    isUpgrading = false,
                    upgradeProgress = 1f,
                    lastUpgradeSummary = summary
                )
            }
            emitToast(
                "Enrichissement terminé : ${summary.lyricsAdded} paroles · ${summary.coversUpgraded} pochettes · ${summary.replayGainTagged} ReplayGain"
            )
        }
    }

    // --- Discover, Charts & Similar ---
    fun loadDiscoverAndCharts(countryOverride: String? = null) {
        _discoverState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val cc = countryOverride ?: settings.value.countryCode
            val countryDef = async(Dispatchers.IO) { ItunesClient.getCountryTopSongs(cc, 25) }
            val globalDef = async(Dispatchers.IO) { DeezerClient.getGlobalChart() }
            val countrySongs = countryDef.await()
            val (globalSongs, topAlbums) = globalDef.await()
            _discoverState.update {
                it.copy(
                    isLoading = false,
                    countryTopSongs = countrySongs,
                    globalTopSongs = globalSongs,
                    topAlbums = topAlbums
                )
            }
        }
    }

    fun loadSimilarForArtist(artistName: String) {
        val clean = artistName.trim()
        if (clean.isEmpty()) return
        _discoverState.update { it.copy(similarSeedArtist = clean, isSimilarLoading = true) }
        viewModelScope.launch {
            val (artists, songs) = DeezerClient.findSimilarForArtistName(clean)
            _discoverState.update {
                it.copy(
                    isSimilarLoading = false,
                    similarArtists = artists,
                    similarSongs = songs
                )
            }
        }
    }

    // --- Watch / Monitor (`PR #712`, `PR #728`, `PR #734`, `PR #737`) ---
    fun watchUrl(rawUrl: String) {
        viewModelScope.launch {
            val res = UrlAndCsvResolver.resolveUrl(rawUrl).getOrNull()
            if (res == null || (res.kind != LinkKind.PLAYLIST && res.kind != LinkKind.ARTIST)) {
                emitToast("Collez un lien de Playlist ou d'Artiste Spotify / Deezer / YouTube Music.")
                return@launch
            }
            val playlistId = if (res.kind == LinkKind.PLAYLIST) {
                downloadManager.getOrCreateLocalPlaylist(
                    name = res.title,
                    sourceUrl = res.sourceUrl,
                    coverUrl = res.coverUrl,
                    expectedCount = res.tracks.size
                ).playlistId
            } else {
                0L
            }
            val initialSeenReleases = if (res.kind == LinkKind.ARTIST) {
                res.albums.map { it.id }.filter { it.isNotBlank() }.joinToString("|")
            } else {
                ""
            }
            val watch = WatchItemEntity(
                kind = res.kind.name,
                name = res.title,
                sourceUrl = res.sourceUrl,
                coverUrl = res.coverUrl.ifBlank { res.mosaicCovers.firstOrNull().orEmpty() },
                targetPlaylistId = playlistId,
                lastKnownCount = if (res.kind == LinkKind.ARTIST) res.albums.size else res.tracks.size,
                seenReleaseIdsCsv = initialSeenReleases,
                lastCheckedAt = System.currentTimeMillis()
            )
            dao.upsertWatchItem(watch)
            val summary = downloadManager.enqueueBatch(res.tracks, targetPlaylistId = playlistId)
            emitToast("« ${res.title} » ajouté à la surveillance (${summary.queuedNew} nouveaux)")
        }
    }

    fun syncWatchItem(item: WatchItemEntity) {
        viewModelScope.launch {
            syncWatchItemInternal(item, silent = false)
        }
    }

    private suspend fun syncWatchItemInternal(item: WatchItemEntity, silent: Boolean) {
        val resResult = UrlAndCsvResolver.resolveUrl(item.sourceUrl)
        val res = resResult.getOrNull()
        if (res == null) {
            // PR #737 (`watch_reads.py`): Track unreadable / private / deleted watched playlists
            val errMsg = resResult.exceptionOrNull()?.message ?: "Playlist ou artiste inaccessible (privé ou supprimé)"
            dao.upsertWatchItem(
                item.copy(
                    consecutiveReadFailures = item.consecutiveReadFailures + 1,
                    lastReadError = errMsg,
                    lastCheckedAt = System.currentTimeMillis()
                )
            )
            if (!silent) emitToast("Impossible de lire « ${item.name} » : $errMsg")
            return
        }

        val freshCover = res.coverUrl.ifBlank { res.mosaicCovers.firstOrNull().orEmpty() }

        // PR #728 & PR #734: Follow upstream playlist renames & cover updates!
        if (item.kind == LinkKind.PLAYLIST.name && item.targetPlaylistId > 0L) {
            val localPl = dao.getPlaylistById(item.targetPlaylistId)
            if (localPl != null) {
                if (res.title.isNotBlank() && res.title != localPl.name) {
                    if (localPl.m3uPath.isNotBlank()) runCatching { File(localPl.m3uPath).delete() }
                    dao.renamePlaylist(localPl.playlistId, res.title)
                    downloadManager.writePlaylistM3uFile(localPl.playlistId)
                }
                if (res.coverUrl.isNotBlank() && res.coverUrl != localPl.coverUrl) {
                    dao.updatePlaylistCover(localPl.playlistId, res.coverUrl)
                }
            }
        }

        if (item.kind == LinkKind.ARTIST.name) {
            // PR #712: Only download/notify genuinely unseen releases on watched artists!
            val prevSeen = item.seenReleaseIdsCsv.split("|").filter { it.isNotBlank() }.toSet()
            val unseenAlbums = res.albums.filter { it.id.isNotBlank() && it.id !in prevSeen }
            var queuedFromNewReleases = 0
            for (alb in unseenAlbums.take(5)) {
                val fullAlb = when {
                    alb.tracks.isNotEmpty() -> alb
                    alb.provider == "spotify" || alb.id.length == 22 ->
                        SpotifyClient.resolveAlbumLink(alb.id)?.let { alb.copy(tracks = it.tracks) }
                    alb.id.startsWith("MPREb_") -> YouTubeMusicClient.getAlbum(alb.id)
                    alb.id.startsWith("dz:") -> DeezerClient.getAlbum(alb.id)
                    else -> null
                }
                val tracks = fullAlb?.tracks.orEmpty()
                if (tracks.isNotEmpty()) {
                    val sum = downloadManager.enqueueBatch(tracks)
                    queuedFromNewReleases += sum.queuedNew
                }
            }
            val updatedSeen = (prevSeen + res.albums.map { it.id }.filter { it.isNotBlank() }).joinToString("|")
            dao.upsertWatchItem(
                item.copy(
                    name = res.title.ifBlank { item.name },
                    coverUrl = freshCover.ifBlank { item.coverUrl },
                    lastKnownCount = res.albums.size,
                    lastSyncedNewCount = unseenAlbums.size,
                    consecutiveReadFailures = 0,
                    lastReadError = "",
                    seenReleaseIdsCsv = updatedSeen,
                    lastCheckedAt = System.currentTimeMillis()
                )
            )
            if (!silent) {
                emitToast(
                    if (unseenAlbums.isEmpty()) "« ${res.title} » : aucune nouvelle sortie"
                    else "« ${res.title} » : ${unseenAlbums.size} nouvelle(s) sortie(s) ($queuedFromNewReleases titres)"
                )
            }
            return
        }

        val summary = downloadManager.enqueueBatch(res.tracks, targetPlaylistId = item.targetPlaylistId)
        dao.upsertWatchItem(
            item.copy(
                name = res.title.ifBlank { item.name },
                coverUrl = freshCover.ifBlank { item.coverUrl },
                lastKnownCount = res.tracks.size,
                lastSyncedNewCount = summary.queuedNew,
                consecutiveReadFailures = 0,
                lastReadError = "",
                lastCheckedAt = System.currentTimeMillis()
            )
        )
        if (!silent) {
            emitToast("Sync « ${res.title.ifBlank { item.name }} » : ${summary.queuedNew} nouveaux · ${summary.linkedExisting} liés")
        }
    }

    fun syncAllWatchItems() {
        viewModelScope.launch {
            val items = dao.getAllWatchItems()
            if (items.isEmpty()) {
                emitToast("Aucun élément surveillé")
                return@launch
            }
            items.forEach { syncWatchItemInternal(it, silent = false) }
        }
    }

    fun removeWatchItem(watchId: Long) {
        viewModelScope.launch { dao.deleteWatchItem(watchId) }
    }

    // --- Podcasts (`PodcastsView.vue` & PR #758 Episode Progress Resume) ---
    fun setPodcastQuery(q: String) {
        _podcastState.update { it.copy(query = q) }
    }

    fun searchPodcasts() {
        val q = _podcastState.value.query.trim()
        if (q.isEmpty()) return
        _podcastState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val shows = PodcastRepository.searchPodcasts(q)
            _podcastState.update { it.copy(isLoading = false, searchResults = shows) }
        }
    }

    fun openPodcastShow(show: PodcastShow) {
        _podcastState.update { it.copy(activeShow = show, isShowLoading = true, activeEpisodes = emptyList()) }
        viewModelScope.launch {
            val loaded = PodcastRepository.fetchEpisodes(show.feedUrl, show.title, show.artworkUrl)
            if (loaded != null) {
                _podcastState.update {
                    it.copy(isShowLoading = false, activeShow = loaded.first, activeEpisodes = loaded.second)
                }
            } else {
                _podcastState.update { it.copy(isShowLoading = false) }
                emitToast("Impossible de charger ce flux RSS")
            }
        }
    }

    fun closePodcastShow() {
        _podcastState.update { it.copy(activeShow = null, activeEpisodes = emptyList()) }
    }

    fun playPodcastEpisodeWithResume(episode: PodcastEpisode, feedUrl: String) {
        viewModelScope.launch {
            val saved = dao.getPodcastProgress(episode.guid)
            val resumeMs = if (saved != null && !saved.completed && saved.positionMs > 3_000L) {
                saved.positionMs
            } else {
                0L
            }
            playerController.playPodcastEpisode(episode, feedUrl = feedUrl, startPositionMs = resumeMs)
            if (resumeMs > 0L) {
                emitToast("Reprise à ${resumeMs / 60_000L}m${(resumeMs / 1000L) % 60L}s")
            }
        }
    }

    fun togglePodcastSubscription(show: PodcastShow) {
        viewModelScope.launch {
            val isSub = podcastSubs.value.any { it.feedUrl == show.feedUrl }
            if (isSub) {
                dao.deletePodcastSub(show.feedUrl)
                emitToast("Désabonné de « ${show.title} »")
            } else {
                dao.upsertPodcastSub(
                    PodcastSubEntity(
                        feedUrl = show.feedUrl,
                        title = show.title,
                        author = show.author,
                        artworkUrl = show.artworkUrl,
                        description = show.description
                    )
                )
                emitToast("Abonné à « ${show.title} »")
            }
        }
    }

    fun downloadPodcastEpisode(episode: PodcastEpisode) {
        val song = CatalogSong(
            id = "pod:${episode.guid.hashCode()}",
            title = episode.title,
            artists = listOf(episode.showTitle),
            albumName = episode.showTitle,
            coverUrl = episode.showArtworkUrl,
            durationSec = episode.durationSec,
            sourceUrl = episode.audioUrl
        )
        viewModelScope.launch {
            downloadManager.enqueueSingle(song, audioOverride = episode.audioUrl)
            emitToast("Épisode ajouté aux téléchargements")
        }
    }

    // --- Self-Update Wiring (`AppUpdater.kt` preserved verbatim) ---
    fun checkForAppUpdates(context: Context, silentWhenUpToDate: Boolean = false) {
        _updateState.update { it.copy(isChecking = true, statusMessage = "Vérification GitHub Releases…") }
        viewModelScope.launch {
            when (val res = AppUpdater.checkForUpdates(context)) {
                is UpdateCheckResult.Available -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = res.release,
                            statusMessage = "Nouvelle version ${res.release.tagName} disponible !"
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = null,
                            statusMessage = "Vous utilisez la dernière version (${res.currentVersion})"
                        )
                    }
                    if (!silentWhenUpToDate) {
                        emitToast("Loadtify est à jour (${res.currentVersion})")
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updateState.update {
                        it.copy(isChecking = false, statusMessage = res.message)
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context, release: AppReleaseInfo) {
        val asset = release.selectedAsset ?: return
        _updateState.update { it.copy(isDownloadingApk = true, downloadProgress = 0f, statusMessage = "Téléchargement de ${asset.name}…") }
        viewModelScope.launch {
            AppUpdater.downloadReleaseApk(context, asset) { pct ->
                _updateState.update { it.copy(downloadProgress = pct) }
            }.onSuccess { apkFile ->
                _updateState.update {
                    it.copy(
                        isDownloadingApk = false,
                        downloadProgress = 100f,
                        downloadedApk = apkFile,
                        statusMessage = "APK vérifié — prêt à installer"
                    )
                }
                triggerApkInstall(context, apkFile)
            }.onFailure { err ->
                _updateState.update {
                    it.copy(
                        isDownloadingApk = false,
                        statusMessage = err.message ?: "Échec du téléchargement de la mise à jour"
                    )
                }
            }
        }
    }

    fun triggerApkInstall(context: Context, apkFile: File) {
        when (val prep = AppUpdater.prepareInstall(context, apkFile)) {
            is ApkInstallPreparation.Ready -> context.startActivity(prep.installIntent)
            is ApkInstallPreparation.NeedsUnknownSourcesPermission -> {
                emitToast("Autorisez l'installation depuis cette source puis relancez.")
                context.startActivity(prep.settingsIntent)
            }
            is ApkInstallPreparation.ConflictDetected -> {
                _updateState.update { it.copy(statusMessage = prep.reason) }
                emitToast(prep.reason)
            }
        }
    }

    // --- Settings Shortcuts ---
    fun setThemeMode(mode: AppThemeMode) = viewModelScope.launch { settingsStore.setThemeMode(mode) }
    fun setAudioFormat(fmt: AudioFormat) = viewModelScope.launch { settingsStore.setAudioFormat(fmt) }
    fun setArtworkPref(pref: ArtworkPreference) = viewModelScope.launch { settingsStore.setArtworkPreference(pref) }
    fun setMaxDurationMin(min: Int) = viewModelScope.launch { settingsStore.setMaxTrackDurationMinutes(min) }
    fun setSaveLrc(enabled: Boolean) = viewModelScope.launch { settingsStore.setSaveSyncedLrcSidecar(enabled) }
    fun setExportPublicMusic(enabled: Boolean) = viewModelScope.launch { settingsStore.setExportPublicMusicFolder(enabled) }
    fun setConcurrentDownloads(n: Int) = viewModelScope.launch { settingsStore.setConcurrentDownloads(n) }
    fun setVerifyAudioIntegrity(enabled: Boolean) = viewModelScope.launch { settingsStore.setVerifyAudioIntegrity(enabled) }
    fun setKeepBetterAudioOnly(enabled: Boolean) = viewModelScope.launch { settingsStore.setKeepBetterAudioOnly(enabled) }
    fun setWriteReplayGainTags(enabled: Boolean) = viewModelScope.launch { settingsStore.setWriteReplayGainTags(enabled) }
    fun setNormalizePlaybackLoudness(enabled: Boolean) = viewModelScope.launch { settingsStore.setNormalizePlaybackLoudness(enabled) }
    fun setAutoUpdateYtDlp(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoUpdateYtDlp(enabled) }
    fun setMinFreeDiskMb(mb: Int) = viewModelScope.launch { settingsStore.setMinFreeDiskMb(mb) }
    fun setAutoSyncWatchesOnStart(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoSyncWatchesOnStart(enabled) }
    fun setCountryCode(cc: String) = viewModelScope.launch {
        settingsStore.setCountryCode(cc)
        loadDiscoverAndCharts(cc)
    }
    fun setYoutubeCookies(txt: String) = viewModelScope.launch {
        settingsStore.setYoutubeCookies(txt)
        emitToast("Cookies YouTube enregistrés")
    }
    fun setCustomGeniusToken(tok: String) = viewModelScope.launch {
        settingsStore.setCustomGeniusToken(tok)
        emitToast("Jeton Genius enregistré")
    }

    companion object {
        const val MAX_SAVED_LINKS = 500

        fun factory(app: LoadtifyApp): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(app, app.container) as T
            }
        }
    }
}
