package com.elfred434.loadtify.data.download

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.R
import com.elfred434.loadtify.data.local.AppDatabase
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.LibraryDao
import com.elfred434.loadtify.data.local.PlaylistTrackCrossRef
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.AlbumAffiliationResolver
import com.elfred434.loadtify.data.remote.DeezerApi
import com.elfred434.loadtify.data.remote.HttpClients
import com.elfred434.loadtify.data.remote.ItunesCoverClient
import com.elfred434.loadtify.data.remote.LrcLibClient
import com.elfred434.loadtify.data.remote.LyricsPayload
import com.elfred434.loadtify.data.remote.ReleaseArtworkMatch
import com.elfred434.loadtify.data.remote.SpotifyResolver
import com.elfred434.loadtify.data.remote.YouTubeMusicClient
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.ReleaseClassifier
import com.elfred434.loadtify.model.ResolvedTrack
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * High-speed download & tagging engine for Loadtify Mobile:
 * - 3 parallel download workers (`Semaphore(3)`) with atomic task claiming
 * - ~250ms YouTube Music InnerTube audio matching (eliminates slow `ytsearch5:` / `scsearch5:` Python subprocesses)
 * - Concurrent individual song cover + album + LRCLIB lyrics resolution while audio downloads
 * - Direct native stream download (`--concurrent-fragments 4`, no `-x` double transcode) + single-pass FFmpeg muxing
 * - Strict per-song cover guarantee: playlist/mosaic/artist covers are NEVER saved on tracks
 */
data class EnqueueCollectionResult(
    val queuedNew: Int = 0,
    val addedExistingToPlaylist: Int = 0,
    val attachedInFlight: Int = 0,
    val skippedAlreadyInLibrary: Int = 0
) {
    val totalLinkedWithoutDownload: Int get() = addedExistingToPlaylist + attachedInFlight
}

class DownloadEngine(
    private val appContext: Context,
    private val db: AppDatabase,
    private val settingsStore: SettingsStore
) {
    private val dao: LibraryDao
        get() = db.libraryDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    private val claimMutex = Mutex()
    private val workerSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val canceledIds = ConcurrentHashMap.newKeySet<String>()
    private val pendingPlaylistLinks = ConcurrentHashMap<String, MutableSet<Long>>()

    @Volatile
    private var engineReady = false

    private val _isQueuePaused = MutableStateFlow(false)
    val isQueuePaused: StateFlow<Boolean> = _isQueuePaused

    private val _ytDlpVersion = MutableStateFlow("Moteur Turbo actif")
    val ytDlpVersion: StateFlow<String> = _ytDlpVersion

    val tracksDir: File by lazy {
        File(appContext.filesDir, "tracks").apply { mkdirs() }
    }
    val coversDir: File by lazy {
        File(appContext.filesDir, "covers").apply { mkdirs() }
    }
    val workDir: File by lazy {
        File(appContext.cacheDir, "dl_work").apply { mkdirs() }
    }
    val ytdlpCacheDir: File by lazy {
        File(appContext.cacheDir, "ytdlp_cache").apply { mkdirs() }
    }

    init {
        scope.launch {
            dao.resetInterruptedDownloads()
            ensureInitialized()
            processQueue()
            // Repair any tracks from older versions that still carry a playlist cover
            delay(1500)
            repairExistingPlaylistCoversIfNeeded()
            // Automatically affiliate & classify already-downloaded songs into their real parent albums
            backfillExistingTrackAlbumsIfNeeded()
            // Non-intrusive yt-dlp update check only once per 48h when idle
            maybeUpdateYtDlpWhenIdle()
        }
    }

    suspend fun ensureInitialized() {
        if (engineReady) return
        initMutex.withLock {
            if (engineReady) return
            withContext(Dispatchers.IO) {
                runCatching {
                    val baseDir = File(appContext.noBackupFilesDir, YoutubeDL.baseName).apply { mkdirs() }
                    val stampFile = File(baseDir, "apk_build_stamp.txt")
                    val currentStamp = "${BuildConfig.VERSION_CODE}"
                    val previousStamp = runCatching { stampFile.readText().trim() }.getOrDefault("")

                    val ytdlpDir = File(baseDir, YoutubeDL.ytdlpDirName).apply { mkdirs() }
                    val ytdlpBin = File(ytdlpDir, YoutubeDL.ytdlpBin)
                    if (previousStamp != currentStamp || !ytdlpBin.exists() || ytdlpBin.length() < 100_000L) {
                        appContext.resources.openRawResource(R.raw.ytdlp).use { input ->
                            FileOutputStream(ytdlpBin, false).use { output ->
                                input.copyTo(output)
                                output.flush()
                            }
                        }
                        ytdlpBin.setExecutable(true)
                        runCatching { stampFile.writeText(currentStamp) }
                    }

                    YoutubeDL.getInstance().init(appContext)
                    FFmpeg.getInstance().init(appContext)
                    engineReady = true
                    _ytDlpVersion.value = "Moteur Turbo actif"
                }.onFailure { err ->
                    Log.e(TAG, "Failed to init YoutubeDL/FFmpeg", err)
                    _ytDlpVersion.value = "Erreur moteur: ${err.message}"
                }
            }
        }
    }

    private suspend fun maybeUpdateYtDlpWhenIdle() = withContext(Dispatchers.IO) {
        val stampFile = File(appContext.filesDir, "ytdlp_last_update_ts.txt")
        val lastTs = runCatching { stampFile.readText().trim().toLong() }.getOrDefault(0L)
        if (System.currentTimeMillis() - lastTs < 48L * 3600L * 1000L) return@withContext
        if (dao.nextQueuedTask() != null) return@withContext
        updateExtractorEngine()
    }

    suspend fun updateExtractorEngine(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            _ytDlpVersion.value = "Mise à jour yt-dlp…"
            val status = YoutubeDL.getInstance().updateYoutubeDL(
                appContext,
                YoutubeDL.UpdateChannel._NIGHTLY
            )
            File(appContext.filesDir, "ytdlp_last_update_ts.txt")
                .writeText(System.currentTimeMillis().toString())
            val msg = if (status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                "yt-dlp est déjà à jour (Nightly)"
            } else {
                "Moteur yt-dlp mis à jour (Nightly)"
            }
            _ytDlpVersion.value = msg
            msg
        }.onFailure {
            _ytDlpVersion.value = "Moteur Turbo actif"
        }
    }

    /**
     * Finds an already-downloaded local track matching [title] + [artist] (or exact [sourceUrl])
     * even when artist credits or title suffixes differ across Spotify, Deezer, and YouTube.
     */
    suspend fun findExistingLocalTrack(
        title: String,
        artist: String,
        sourceUrl: String = ""
    ): TrackEntity? {
        val exact = dao.findExistingTrack(title.trim(), artist.trim())
        if (exact != null && isValidAudioFile(exact.filePath)) {
            return exact
        }
        val allValid = dao.getAllTracks().filter { isValidAudioFile(it.filePath) }
        return matchExistingTrack(
            libraryTracks = allValid,
            title = title,
            artist = artist,
            sourceUrl = sourceUrl,
            requireFileExists = false
        )
    }

    private suspend fun upgradeExistingTrackAlbumIfNeeded(
        existing: TrackEntity,
        track: ResolvedTrack,
        releaseCategory: String
    ) {
        val candidateAlbum = track.album.trim().takeUnless {
            ReleaseClassifier.isSingleTitleMarker(it) ||
                (releaseCategory != ReleaseClassifier.CATEGORY_ALBUM &&
                    ReleaseClassifier.baseSongKey(it) == ReleaseClassifier.baseSongKey(track.title))
        }.orEmpty()
        if (candidateAlbum.isNotBlank() &&
            (existing.album.isBlank() || existing.releaseCategory != ReleaseClassifier.CATEGORY_ALBUM)
        ) {
            dao.upsertTrack(
                existing.copy(
                    album = candidateAlbum,
                    albumArtist = track.albumArtist.ifBlank { existing.albumArtist.ifBlank { existing.artist } },
                    trackNumber = if (track.trackNumber > 0) track.trackNumber else existing.trackNumber,
                    releaseYear = existing.releaseYear.ifBlank { track.releaseYear },
                    releaseCategory = ReleaseClassifier.CATEGORY_ALBUM
                )
            )
        }
    }

    suspend fun enqueueTrack(
        track: ResolvedTrack,
        overrideFormat: AudioFormat? = null,
        targetPlaylistId: Long? = null,
        releaseCategory: String = ReleaseClassifier.CATEGORY_SINGLE
    ): String {
        val validPlaylistId = targetPlaylistId?.takeIf { it > 0L }

        // 1. If the song already exists locally, NEVER re-download: add directly to target playlist!
        val existing = findExistingLocalTrack(
            title = track.title,
            artist = track.artist,
            sourceUrl = track.sourceUrl
        )
        if (existing != null) {
            if (validPlaylistId != null) {
                dao.addTrackToPlaylist(
                    PlaylistTrackCrossRef(playlistId = validPlaylistId, trackId = existing.id)
                )
            }
            upgradeExistingTrackAlbumIfNeeded(existing, track, releaseCategory)
            return "existing:${existing.id}"
        }

        // 2. If the song is already QUEUED or DOWNLOADING, attach targetPlaylistId instead of duplicating!
        val activeMatch = dao.getActiveTasks().firstOrNull { active ->
            isSameSongAsTask(active, track.title, track.artist, track.sourceUrl)
        }
        if (activeMatch != null) {
            if (validPlaylistId != null) {
                pendingPlaylistLinks
                    .computeIfAbsent(activeMatch.taskId) { ConcurrentHashMap.newKeySet() }
                    .add(validPlaylistId)
                dao.setTaskTargetPlaylistIfUnset(activeMatch.taskId, validPlaylistId)
            }
            processQueue()
            return "inflight:${activeMatch.taskId}"
        }

        val settings = settingsStore.settingsFlow.first()
        val fmt = overrideFormat ?: settings.audioFormat
        val taskId = UUID.randomUUID().toString()
        // Never allow a playlist/mosaic/artist cover URL onto a download task
        val cleanCoverUrl = track.coverUrl.takeUnless {
            ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(it)
        }.orEmpty()

        if (validPlaylistId != null) {
            pendingPlaylistLinks
                .computeIfAbsent(taskId) { ConcurrentHashMap.newKeySet() }
                .add(validPlaylistId)
        }

        val entity = DownloadTaskEntity(
            taskId = taskId,
            title = track.title.trim().ifBlank { "Titre inconnu" },
            artist = track.artist.trim().ifBlank { "Artiste inconnu" },
            album = track.album.trim(),
            albumArtist = track.albumArtist.trim().ifBlank { track.artist.trim() },
            coverUrl = cleanCoverUrl,
            durationSec = track.durationSec,
            trackNumber = track.trackNumber,
            releaseYear = track.releaseYear,
            explicit = track.explicit,
            source = track.source,
            sourceUrl = track.sourceUrl,
            directMediaUrl = track.directMediaUrl,
            format = fmt.id,
            status = DownloadStatus.QUEUED,
            progress = 0f,
            statusMessage = "En attente…",
            releaseCategory = releaseCategory,
            targetPlaylistId = validPlaylistId ?: 0L
        )
        dao.upsertTask(entity)
        processQueue()
        return taskId
    }

    /**
     * Enqueues a list of tracks while:
     * - NEVER re-downloading songs that already exist locally (instead linking them directly to [targetPlaylistId])
     * - NEVER duplicating songs already `QUEUED` or `DOWNLOADING` (instead attaching [targetPlaylistId])
     * - Strictly preserving each song's individual release cover & album.
     */
    suspend fun enqueueCollection(
        tracks: List<ResolvedTrack>,
        targetPlaylistId: Long? = null,
        releaseCategory: String = ReleaseClassifier.CATEGORY_SINGLE
    ): EnqueueCollectionResult {
        if (tracks.isEmpty()) return EnqueueCollectionResult()
        val validPlaylistId = targetPlaylistId?.takeIf { it > 0L }
        val settings = settingsStore.settingsFlow.first()
        val fmt = settings.audioFormat

        val validLocalTracks = dao.getAllTracks().filter { isValidAudioFile(it.filePath) }
        val activeTasks = dao.getActiveTasks().toMutableList()

        var queuedNew = 0
        var addedExisting = 0
        var attachedInFlight = 0
        var skippedAlreadyInLibrary = 0

        for (track in tracks) {
            // 1. Check existing local library (canonical key + fuzzy sameSong + sourceUrl)
            val existing = matchExistingTrack(
                libraryTracks = validLocalTracks,
                title = track.title,
                artist = track.artist,
                sourceUrl = track.sourceUrl,
                requireFileExists = false
            )
            if (existing != null) {
                if (validPlaylistId != null) {
                    dao.addTrackToPlaylist(
                        PlaylistTrackCrossRef(playlistId = validPlaylistId, trackId = existing.id)
                    )
                    addedExisting++
                } else {
                    skippedAlreadyInLibrary++
                }
                upgradeExistingTrackAlbumIfNeeded(existing, track, releaseCategory)
                continue
            }

            // 2. Check active in-flight tasks (or an identical song earlier in this same playlist)
            val inFlight = activeTasks.firstOrNull { active ->
                isSameSongAsTask(active, track.title, track.artist, track.sourceUrl)
            }
            if (inFlight != null) {
                if (validPlaylistId != null) {
                    pendingPlaylistLinks
                        .computeIfAbsent(inFlight.taskId) { ConcurrentHashMap.newKeySet() }
                        .add(validPlaylistId)
                    dao.setTaskTargetPlaylistIfUnset(inFlight.taskId, validPlaylistId)
                    attachedInFlight++
                } else {
                    skippedAlreadyInLibrary++
                }
                continue
            }

            // 3. Genuinely new song -> queue for download
            val cleanCoverUrl = track.coverUrl.takeUnless {
                ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(it)
            }.orEmpty()
            val taskId = UUID.randomUUID().toString()
            if (validPlaylistId != null) {
                pendingPlaylistLinks
                    .computeIfAbsent(taskId) { ConcurrentHashMap.newKeySet() }
                    .add(validPlaylistId)
            }
            val entity = DownloadTaskEntity(
                taskId = taskId,
                title = track.title.trim().ifBlank { "Titre inconnu" },
                artist = track.artist.trim().ifBlank { "Artiste inconnu" },
                album = track.album.trim(),
                albumArtist = track.albumArtist.trim().ifBlank { track.artist.trim() },
                coverUrl = cleanCoverUrl,
                durationSec = track.durationSec,
                trackNumber = track.trackNumber,
                releaseYear = track.releaseYear,
                explicit = track.explicit,
                source = track.source,
                sourceUrl = track.sourceUrl,
                directMediaUrl = track.directMediaUrl,
                format = fmt.id,
                status = DownloadStatus.QUEUED,
                progress = 0f,
                statusMessage = "En attente…",
                releaseCategory = releaseCategory,
                targetPlaylistId = validPlaylistId ?: 0L
            )
            dao.upsertTask(entity)
            activeTasks.add(entity)
            queuedNew++
        }
        if (queuedNew > 0) processQueue()
        return EnqueueCollectionResult(
            queuedNew = queuedNew,
            addedExistingToPlaylist = addedExisting,
            attachedInFlight = attachedInFlight,
            skippedAlreadyInLibrary = skippedAlreadyInLibrary
        )
    }

    fun cancelTask(taskId: String) {
        canceledIds.add(taskId)
        YoutubeDL.getInstance().destroyProcessById(taskId)
        scope.launch {
            dao.updateTaskProgress(
                taskId = taskId,
                status = DownloadStatus.CANCELED,
                progress = 0f,
                message = "Annulé"
            )
        }
    }

    fun retryTask(taskId: String) {
        canceledIds.remove(taskId)
        scope.launch {
            dao.updateTaskProgress(
                taskId = taskId,
                status = DownloadStatus.QUEUED,
                progress = 0f,
                message = "En attente…"
            )
            processQueue()
        }
    }

    fun retryAllFailed() {
        scope.launch {
            val all = dao.observeDownloadTasks().first()
            all.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
                .forEach { t ->
                    canceledIds.remove(t.taskId)
                    dao.updateTaskProgress(
                        taskId = t.taskId,
                        status = DownloadStatus.QUEUED,
                        progress = 0f,
                        message = "En attente…"
                    )
                }
            processQueue()
        }
    }

    private suspend fun claimNextTask(): DownloadTaskEntity? = claimMutex.withLock {
        val next = dao.nextQueuedTask() ?: return@withLock null
        dao.updateTaskProgress(
            taskId = next.taskId,
            status = DownloadStatus.DOWNLOADING,
            progress = 3f,
            message = "Préparation…"
        )
        next
    }

    fun setQueuePaused(paused: Boolean) {
        _isQueuePaused.value = paused
        if (!paused) {
            processQueue()
        }
    }

    /**
     * Launches up to `MAX_CONCURRENT_DOWNLOADS` (3) parallel workers so playlists
     * download 3 songs simultaneously.
     */
    fun processQueue() {
        if (_isQueuePaused.value) return
        repeat(MAX_CONCURRENT_DOWNLOADS) {
            scope.launch {
                workerSemaphore.withPermit {
                    ensureInitialized()
                    while (!_isQueuePaused.value) {
                        val next = claimNextTask() ?: break
                        if (canceledIds.remove(next.taskId)) {
                            dao.updateTaskProgress(next.taskId, DownloadStatus.CANCELED, 0f, "Annulé")
                            continue
                        }
                        executeTask(next)
                    }
                }
            }
        }
    }

    private data class PreparedArtwork(
        val coverUrl: String,
        val coverFile: File?,
        val albumName: String,
        val albumArtist: String,
        val trackNumber: Int,
        val releaseYear: String,
        val isGenuineAlbum: Boolean
    )

    private suspend fun executeTask(task: DownloadTaskEntity) = coroutineScope {
        // Pre-flight guard: if another worker already finished downloading this song,
        // attach it straight to all destination playlists instead of re-downloading!
        val alreadyDownloaded = findExistingLocalTrack(
            title = task.title,
            artist = task.artist,
            sourceUrl = task.sourceUrl
        )
        if (alreadyDownloaded != null) {
            val allPlaylistIds = buildSet {
                if (task.targetPlaylistId > 0L) add(task.targetPlaylistId)
                pendingPlaylistLinks.remove(task.taskId)?.let { addAll(it) }
            }
            allPlaylistIds.forEach { plId ->
                dao.addTrackToPlaylist(
                    PlaylistTrackCrossRef(playlistId = plId, trackId = alreadyDownloaded.id)
                )
            }
            val msg = if (allPlaylistIds.isNotEmpty()) {
                "Déjà présent · Ajouté à la playlist"
            } else {
                "Déjà dans la bibliothèque"
            }
            dao.markTaskCompleted(task.taskId, alreadyDownloaded.id, msg)
            return@coroutineScope
        }

        val taskWorkDir = File(workDir, task.taskId).apply {
            deleteRecursively()
            mkdirs()
        }
        val trackId = UUID.randomUUID().toString()

        try {
            val settings = settingsStore.settingsFlow.first()
            val format = AudioFormat.fromId(task.format)

            // 1. Instant (~250ms) audio URL lookup via YouTube Music InnerTube (NO slow ytsearch5 subprocess!)
            val ytmMatch = if (task.directMediaUrl.isBlank()) {
                dao.updateTaskProgress(
                    task.taskId,
                    DownloadStatus.DOWNLOADING,
                    6f,
                    "Correspondance audio rapide…"
                )
                YouTubeMusicClient.findBestAudioMatch(
                    artist = task.artist,
                    title = task.title,
                    expectedDurationSec = task.durationSec
                )
            } else null

            if (canceledIds.contains(task.taskId)) throw InterruptedException("Annulé")

            // 2. Launch individual song cover + album + JPEG download IN PARALLEL with audio stream!
            val artworkJob = async(Dispatchers.IO) {
                resolveAndDownloadTrackArtwork(
                    task = task,
                    trackId = trackId,
                    ytmSquareCoverUrl = ytmMatch?.squareCoverUrl.orEmpty()
                )
            }

            // 3. Launch multi-provider lyrics IN PARALLEL (LRCLIB + Kugou + NetEase, bounded to 5s)
            val lyricsJob = async(Dispatchers.IO) {
                if (settings.autoFetchLyrics) {
                    withTimeoutOrNull(5_000L) {
                        LrcLibClient.fetchLyrics(
                            title = task.title,
                            artist = task.artist,
                            album = task.album,
                            durationSec = task.durationSec,
                            syncedOnly = settings.lyricsSyncedOnly
                        )
                    } ?: LyricsPayload()
                } else LyricsPayload()
            }

            // 4. Download raw audio stream at full multi-fragment speed (no `-x` double transcode!)
            dao.updateTaskProgress(
                task.taskId,
                DownloadStatus.DOWNLOADING,
                12f,
                "Téléchargement haute vitesse…"
            )
            val rawAudio = downloadRawAudioFast(
                task = task,
                format = format,
                primaryTarget = task.directMediaUrl.ifBlank { ytmMatch?.watchUrl.orEmpty() },
                taskWorkDir = taskWorkDir
            ) ?: throw IllegalStateException("Aucune source audio disponible pour ce titre")

            if (canceledIds.contains(task.taskId)) throw InterruptedException("Annulé")

            // 5. Collect already-finished parallel cover & lyrics jobs
            val artwork = artworkJob.await()
            val lyrics = lyricsJob.await()

            dao.updateTaskProgress(
                task.taskId,
                DownloadStatus.DOWNLOADING,
                91f,
                "Intégration pochette & tags…"
            )

            // 6. Single-pass FFmpeg mux/encode (`-c:a copy` for native M4A/Opus -> ~0.15s!)
            val safeFileBase = sanitizeFileName("${task.artist} - ${task.title}")
                .take(90)
                .ifBlank { trackId }
            val finalFile = File(tracksDir, "${safeFileBase}_${trackId.take(6)}.${format.extension}")

            // Retain & classify into parent album whenever verified (`isGenuineAlbum == true`),
            // while keeping standalone singles (`isGenuineAlbum == false`) clean as `CATEGORY_SINGLE`.
            val resolvedAlbum = if (artwork.isGenuineAlbum) {
                artwork.albumName.trim()
            } else {
                ""
            }
            val finalReleaseCategory = if (artwork.isGenuineAlbum && resolvedAlbum.isNotBlank()) {
                ReleaseClassifier.CATEGORY_ALBUM
            } else {
                ReleaseClassifier.CATEGORY_SINGLE
            }
            val resolvedAlbumArtist = artwork.albumArtist.ifBlank { task.artist }
            val resolvedTrackNum = artwork.trackNumber
            val resolvedYear = artwork.releaseYear

            finalizeAudioSinglePass(
                inputAudio = rawAudio,
                outputFile = finalFile,
                format = format,
                coverFile = artwork.coverFile,
                title = task.title,
                artist = task.artist,
                album = resolvedAlbum,
                albumArtist = resolvedAlbumArtist,
                trackNumber = resolvedTrackNum,
                year = resolvedYear,
                lyrics = lyrics.synced.ifBlank { lyrics.plain }
            )
            if (lyrics.synced.isNotBlank()) {
                runCatching {
                    File(finalFile.parentFile, "${finalFile.nameWithoutExtension}.lrc")
                        .writeText(lyrics.synced, Charsets.UTF_8)
                }
            }

            val finalDuration = when {
                task.durationSec > 0 -> task.durationSec
                ytmMatch != null && ytmMatch.durationSec > 0 -> ytmMatch.durationSec
                else -> probeDurationSec(finalFile)
            }

            var publicUriStr = ""
            if (settings.exportToPublicMusic) {
                publicUriStr = runCatching {
                    exportToMediaStoreMusic(
                        audioFile = finalFile,
                        displayName = "$safeFileBase.${format.extension}",
                        format = format,
                        title = task.title,
                        artist = task.artist,
                        album = resolvedAlbum
                    )
                }.getOrDefault("")
            }

            val savedTrack = TrackEntity(
                id = trackId,
                title = task.title,
                artist = task.artist,
                album = resolvedAlbum,
                albumArtist = resolvedAlbumArtist,
                durationSec = finalDuration,
                trackNumber = resolvedTrackNum,
                releaseYear = resolvedYear,
                format = format.id,
                filePath = finalFile.absolutePath,
                publicUri = publicUriStr,
                coverPath = artwork.coverFile?.absolutePath.orEmpty(),
                coverUrl = artwork.coverUrl,
                explicit = task.explicit,
                liked = false,
                syncedLyrics = lyrics.synced,
                plainLyrics = lyrics.plain,
                sourceUrl = task.sourceUrl,
                releaseCategory = finalReleaseCategory
            )
            dao.upsertTrack(savedTrack)

            // Link to any target local playlist (persisted in Room + in-memory set)
            val targetPids = LinkedHashSet<Long>()
            if (task.targetPlaylistId > 0L) {
                targetPids.add(task.targetPlaylistId)
            }
            pendingPlaylistLinks.remove(task.taskId)?.let { targetPids.addAll(it) }
            targetPids.forEach { pid ->
                dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = pid, trackId = trackId))
            }

            dao.markTaskCompleted(taskId = task.taskId, trackId = trackId, message = "Téléchargé")
        } catch (cancelled: InterruptedException) {
            pendingPlaylistLinks.remove(task.taskId)
            dao.updateTaskProgress(task.taskId, DownloadStatus.CANCELED, 0f, "Annulé")
        } catch (err: Throwable) {
            pendingPlaylistLinks.remove(task.taskId)
            if (canceledIds.remove(task.taskId)) {
                dao.updateTaskProgress(task.taskId, DownloadStatus.CANCELED, 0f, "Annulé")
            } else {
                Log.e(TAG, "Download failed for ${task.title}", err)
                val cleanErr = (err.message ?: "Échec du téléchargement")
                    .lineSequence()
                    .lastOrNull { it.isNotBlank() }
                    ?.removePrefix("ERROR:")
                    ?.trim()
                    ?.take(140)
                    ?: "Échec du téléchargement"
                dao.updateTaskProgress(
                    taskId = task.taskId,
                    status = DownloadStatus.FAILED,
                    progress = 0f,
                    message = cleanErr
                )
            }
        } finally {
            taskWorkDir.deleteRecursively()
        }
    }

    /**
     * Resolves ONLY genuine individual release cover art & true parent studio album metadata for `task`,
     * and writes a normalized square JPEG file ready for UI display and FFmpeg embedding.
     */
    private suspend fun resolveAndDownloadTrackArtwork(
        task: DownloadTaskEntity,
        trackId: String,
        ytmSquareCoverUrl: String
    ): PreparedArtwork {
        var validCoverUrl = task.coverUrl
            .takeUnless { ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(it) }
            .orEmpty()
        var albumName = task.album.trim()
        var albumArtist = task.albumArtist.ifBlank { task.artist }
        var trackNum = task.trackNumber
        var year = task.releaseYear
        var isGenuineAlbum = task.releaseCategory == ReleaseClassifier.CATEGORY_ALBUM &&
            albumName.isNotBlank() &&
            !ReleaseClassifier.isSingleTitleMarker(albumName)

        // Fast Spotify track oEmbed lookup if sourceUrl is a Spotify track and cover is missing
        if (validCoverUrl.isBlank() && task.sourceUrl.contains("spotify.com/track/", ignoreCase = true)) {
            val spId = task.sourceUrl.substringAfter("track/").substringBefore("?").substringBefore("/").trim()
            if (spId.length == 22) {
                validCoverUrl = SpotifyResolver.fetchTrackOembedCover(spId)
            }
        }

        // Resolve true parent multi-track Album / EP (parallel Deezer + iTunes with memory cache)
        // whenever not already explicitly downloading a known full album, or when cover is missing.
        if (!isGenuineAlbum || validCoverUrl.isBlank()) {
            val aff: ReleaseArtworkMatch? = AlbumAffiliationResolver.resolve(task.artist, task.title)
            if (aff != null) {
                if (validCoverUrl.isBlank() && aff.coverUrl.isNotBlank()) {
                    validCoverUrl = aff.coverUrl
                }
                if (!isGenuineAlbum && aff.isGenuineAlbum && aff.albumName.isNotBlank()) {
                    albumName = aff.albumName
                    albumArtist = aff.albumArtist.ifBlank { albumArtist }
                    if (trackNum <= 0 && aff.trackNumber > 0) trackNum = aff.trackNumber
                    if (year.isBlank() && aff.releaseYear.isNotBlank()) year = aff.releaseYear
                    isGenuineAlbum = true
                } else if (year.isBlank() && aff.releaseYear.isNotBlank()) {
                    year = aff.releaseYear
                }
            }
        }

        // Preserve non-self-titled Spotify/Deezer album metadata on playlist tracks even on niche regional releases
        if (!isGenuineAlbum &&
            albumName.isNotBlank() &&
            !ReleaseClassifier.isSingleTitleMarker(albumName) &&
            ReleaseClassifier.baseSongKey(albumName) != ReleaseClassifier.baseSongKey(task.title) &&
            !ItunesCoverClient.isCompilationLikeTitle(albumName)
        ) {
            isGenuineAlbum = true
        }

        if (!isGenuineAlbum) {
            albumName = ""
        }

        // Last-resort square YouTube Music album thumbnail (`googleusercontent.com` w1000-h1000)
        if (validCoverUrl.isBlank() &&
            ytmSquareCoverUrl.isNotBlank() &&
            !ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(ytmSquareCoverUrl)
        ) {
            validCoverUrl = ytmSquareCoverUrl
        }

        val coverFile = if (validCoverUrl.isNotBlank()) {
            runCatching {
                downloadSquareCoverJpeg(validCoverUrl, File(coversDir, "${trackId}_cover.jpg"))
            }.getOrNull()
        } else null

        return PreparedArtwork(
            coverUrl = validCoverUrl,
            coverFile = coverFile,
            albumName = albumName,
            albumArtist = albumArtist,
            trackNumber = trackNum,
            releaseYear = year,
            isGenuineAlbum = isGenuineAlbum
        )
    }

    /**
     * Downloads the native audio stream directly without `-x` transcoding overhead:
     * - Attempt 1: Fast native stream (`--concurrent-fragments 4`, `--http-chunk-size 10M`)
     * - Attempt 2: Resilient multi-client + `ejs:github` solver if Attempt 1 encounters a gated stream
     * - Attempt 3: SoundCloud fallback (`scsearch1:`) if YouTube fails completely
     */
    private suspend fun downloadRawAudioFast(
        task: DownloadTaskEntity,
        format: AudioFormat,
        primaryTarget: String,
        taskWorkDir: File
    ): File? = withContext(Dispatchers.IO) {
        val formatSelector = when (format) {
            AudioFormat.M4A -> "bestaudio[ext=m4a]/bestaudio/best"
            AudioFormat.OPUS -> "bestaudio[acodec=opus]/bestaudio/best"
            AudioFormat.MP3 -> "bestaudio[ext=m4a]/bestaudio/best"
            AudioFormat.FLAC -> "bestaudio/best"
        }

        val cleanQuery = "${task.artist} - ${task.title}"
            .replace(Regex("""["\\]"""), " ")
            .trim()
        val firstTarget = primaryTarget.ifBlank { "ytsearch1:$cleanQuery" }

        // Attempt 1: Fast path (~3.2s on direct watchUrl!)
        runYtDlpStreamDownload(
            taskId = task.taskId,
            target = firstTarget,
            formatSelector = formatSelector,
            taskWorkDir = taskWorkDir,
            useJsChallengeSolver = false
        )?.let { return@withContext it }

        if (canceledIds.contains(task.taskId)) return@withContext null

        // Attempt 2: Resilient client fallback + ejs:github solver
        cleanWorkDirAudio(taskWorkDir)
        runYtDlpStreamDownload(
            taskId = task.taskId,
            target = firstTarget,
            formatSelector = "bestaudio/best",
            taskWorkDir = taskWorkDir,
            useJsChallengeSolver = true
        )?.let { return@withContext it }

        if (canceledIds.contains(task.taskId)) return@withContext null

        // Attempt 3: SoundCloud fallback
        cleanWorkDirAudio(taskWorkDir)
        runYtDlpStreamDownload(
            taskId = task.taskId,
            target = "scsearch1:$cleanQuery",
            formatSelector = "bestaudio/best",
            taskWorkDir = taskWorkDir,
            useJsChallengeSolver = false
        )
    }

    private fun runYtDlpStreamDownload(
        taskId: String,
        target: String,
        formatSelector: String,
        taskWorkDir: File,
        useJsChallengeSolver: Boolean
    ): File? = runCatching {
        val outTemplate = File(taskWorkDir, "raw.%(ext)s").absolutePath
        val req = YoutubeDLRequest(target).apply {
            addOption("--no-playlist")
            addOption("-f", formatSelector)
            addOption("--concurrent-fragments", 4)
            addOption("--http-chunk-size", "10M")
            addOption("--no-check-certificates")
            addOption("--geo-bypass")
            addOption("--socket-timeout", 12)
            addOption("--retries", 2)
            addOption("--fragment-retries", 2)
            addOption("--cache-dir", ytdlpCacheDir.absolutePath)
            if (useJsChallengeSolver) {
                addOption("--extractor-args", "youtube:player_client=tv,mweb,ios,android")
                addOption("--remote-components", "ejs:github")
            }
            addOption("-o", outTemplate)
        }

        var lastReportedPct = 12f
        YoutubeDL.getInstance().execute(req, taskId) { progress, _, _ ->
            if (progress > 0f) {
                val mapped = 12f + (progress.coerceIn(0f, 100f) * 0.76f)
                if (mapped - lastReportedPct >= 3f || progress >= 99f) {
                    lastReportedPct = mapped
                    scope.launch {
                        dao.updateTaskProgress(
                            taskId = taskId,
                            status = DownloadStatus.DOWNLOADING,
                            progress = mapped,
                            message = "Téléchargement ${progress.toInt().coerceIn(0, 100)}%…"
                        )
                    }
                }
            }
        }

        taskWorkDir.listFiles()?.firstOrNull { f ->
            f.isFile && f.length() > 16_384L && !f.name.endsWith(".part") && !f.name.endsWith(".ytdl")
        }
    }.onFailure { err ->
        Log.w(TAG, "Stream attempt failed ($target, solver=$useJsChallengeSolver): ${err.message}")
    }.getOrNull()

    private fun cleanWorkDirAudio(dir: File) {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun runFfmpegProcess(argsWithoutBinary: List<String>): Boolean {
        val binDir = File(appContext.applicationInfo.nativeLibraryDir)
        val ffmpegBin = File(binDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return false
        val ffmpegLibDir = File(
            appContext.noBackupFilesDir,
            "youtubedl-android/packages/ffmpeg/usr/lib"
        )
        return runCatching {
            val fullCmd = ArrayList<String>(argsWithoutBinary.size + 1).apply {
                add(ffmpegBin.absolutePath)
                addAll(argsWithoutBinary)
            }
            val pb = ProcessBuilder(fullCmd)
            pb.environment()["LD_LIBRARY_PATH"] = ffmpegLibDir.absolutePath
            val proc = pb.start()
            proc.inputStream.bufferedReader().readText()
            proc.errorStream.bufferedReader().readText()
            proc.waitFor() == 0
        }.getOrDefault(false)
    }

    /**
     * Single-pass FFmpeg muxer/encoder:
     * - M4A with `.m4a`/`.mp4` input -> `-c:a copy` + attached MJPEG cover (~0.15s, zero quality loss!)
     * - OPUS with `.webm`/`.opus` input -> `-c:a copy` into `.opus` (~0.15s!)
     * - MP3 -> single-pass 320kbps LAME + ID3v2.3 tags + APIC cover
     * - FLAC -> single-pass FLAC + Vorbis tags + attached cover
     */
    private fun finalizeAudioSinglePass(
        inputAudio: File,
        outputFile: File,
        format: AudioFormat,
        coverFile: File?,
        title: String,
        artist: String,
        album: String,
        albumArtist: String,
        trackNumber: Int,
        year: String,
        lyrics: String
    ) {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val inExt = inputAudio.extension.lowercase()
        val hasCover = coverFile != null && coverFile.exists() && coverFile.length() > 0L

        val args = mutableListOf("-y", "-i", inputAudio.absolutePath)
        if (hasCover && format != AudioFormat.OPUS) {
            args.addAll(listOf("-i", coverFile!!.absolutePath))
        }

        when (format) {
            AudioFormat.M4A -> {
                args.addAll(listOf("-map", "0:a:0"))
                if (hasCover) {
                    args.addAll(listOf("-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
                }
                if (inExt == "m4a" || inExt == "mp4" || inExt == "aac") {
                    args.addAll(listOf("-c:a", "copy"))
                } else {
                    args.addAll(listOf("-c:a", "aac", "-b:a", "256k"))
                }
                args.addAll(listOf("-movflags", "+faststart"))
            }

            AudioFormat.MP3 -> {
                args.addAll(listOf("-map", "0:a:0"))
                if (hasCover) {
                    args.addAll(listOf("-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
                }
                if (inExt == "mp3") {
                    args.addAll(listOf("-c:a", "copy"))
                } else {
                    args.addAll(listOf("-c:a", "libmp3lame", "-b:a", "320k"))
                }
                args.addAll(listOf("-id3v2_version", "3", "-write_id3v1", "1"))
            }

            AudioFormat.FLAC -> {
                args.addAll(listOf("-map", "0:a:0"))
                if (hasCover) {
                    args.addAll(listOf("-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
                }
                args.addAll(listOf("-c:a", "flac"))
            }

            AudioFormat.OPUS -> {
                args.addAll(listOf("-map", "0:a:0", "-vn"))
                if (inExt == "webm" || inExt == "opus" || inExt == "ogg") {
                    args.addAll(listOf("-c:a", "copy"))
                } else {
                    args.addAll(listOf("-c:a", "libopus", "-b:a", "160k"))
                }
            }
        }

        args.addAll(listOf("-metadata", "title=$title"))
        args.addAll(listOf("-metadata", "artist=$artist"))
        if (album.isNotBlank()) args.addAll(listOf("-metadata", "album=$album"))
        if (albumArtist.isNotBlank()) args.addAll(listOf("-metadata", "album_artist=$albumArtist"))
        if (trackNumber > 0) args.addAll(listOf("-metadata", "track=$trackNumber"))
        if (year.isNotBlank()) args.addAll(listOf("-metadata", "date=$year"))
        if (lyrics.isNotBlank()) args.addAll(listOf("-metadata", "lyrics=$lyrics"))
        args.add(outputFile.absolutePath)

        val ok = runFfmpegProcess(args) && outputFile.exists() && outputFile.length() > 8_192L

        if (!ok) {
            if (outputFile.exists()) outputFile.delete()
            val retryArgs = mutableListOf("-y", "-i", inputAudio.absolutePath)
            if (hasCover && format != AudioFormat.OPUS) {
                retryArgs.addAll(listOf("-i", coverFile!!.absolutePath))
            }
            retryArgs.addAll(listOf("-map", "0:a:0"))
            if (hasCover && format != AudioFormat.OPUS) {
                retryArgs.addAll(listOf("-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
            }
            when (format) {
                AudioFormat.M4A -> retryArgs.addAll(listOf("-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart"))
                AudioFormat.MP3 -> retryArgs.addAll(listOf("-c:a", "libmp3lame", "-b:a", "320k", "-id3v2_version", "3"))
                AudioFormat.FLAC -> retryArgs.addAll(listOf("-c:a", "flac"))
                AudioFormat.OPUS -> retryArgs.addAll(listOf("-vn", "-c:a", "libopus", "-b:a", "160k"))
            }
            retryArgs.addAll(listOf("-metadata", "title=$title", "-metadata", "artist=$artist"))
            if (album.isNotBlank()) retryArgs.addAll(listOf("-metadata", "album=$album"))
            retryArgs.add(outputFile.absolutePath)

            runFfmpegProcess(retryArgs)
            if (!outputFile.exists() || outputFile.length() == 0L) {
                inputAudio.copyTo(outputFile, overwrite = true)
            }
        }
    }

    /**
     * Saves & embeds newly searched, manually picked, or time-shifted lyrics into a local
     * library track (`tracks` DB + `.lrc` sidecar + lossless FFmpeg container tag).
     */
    suspend fun saveAndEmbedTrackLyrics(
        track: TrackEntity,
        synced: String,
        plain: String
    ): TrackEntity = withContext(Dispatchers.IO) {
        val cleanSynced = synced.trim()
        val cleanPlain = plain.trim()
        dao.updateLyrics(track.id, cleanSynced, cleanPlain)

        val audioFile = File(track.filePath)
        if (audioFile.exists()) {
            val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
            if (cleanSynced.isNotBlank()) {
                runCatching { lrcFile.writeText(cleanSynced, Charsets.UTF_8) }
            }

            val embedText = cleanSynced.ifBlank { cleanPlain }
            val format = AudioFormat.fromId(track.format)
            if (embedText.isNotBlank() && format != AudioFormat.OPUS) {
                runCatching {
                    ensureInitialized()
                    val tempOut = File(workDir, "lyr_${track.id}.${format.extension}")
                    val coverFile = track.coverPath.takeIf { it.isNotBlank() }?.let { File(it) }
                    val hasCover = coverFile != null && coverFile.exists()
                    val args = mutableListOf("-y", "-i", audioFile.absolutePath)
                    if (hasCover) args.addAll(listOf("-i", coverFile!!.absolutePath))
                    args.addAll(listOf("-map", "0:a:0"))
                    if (hasCover) {
                        args.addAll(listOf("-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
                    }
                    args.addAll(
                        listOf(
                            "-c:a", "copy",
                            "-metadata", "title=${track.title}",
                            "-metadata", "artist=${track.artist}",
                            "-metadata", "album=${track.album}",
                            "-metadata", "lyrics=$embedText"
                        )
                    )
                    if (format == AudioFormat.MP3) {
                        args.addAll(listOf("-id3v2_version", "3", "-write_id3v1", "1"))
                    } else if (format == AudioFormat.M4A) {
                        args.addAll(listOf("-movflags", "+faststart"))
                    }
                    args.add(tempOut.absolutePath)
                    if (runFfmpegProcess(args) && tempOut.exists() && tempOut.length() > 16_384L) {
                        tempOut.copyTo(audioFile, overwrite = true)
                    }
                    tempOut.delete()
                }
            }
        }

        track.copy(syncedLyrics = cleanSynced, plainLyrics = cleanPlain)
    }

    /**
     * Re-fetches genuine single/album release artwork AND true parent studio album
     * for an already-downloaded library track, updating both Room classification and embedded audio tags.
     */
    suspend fun repairTrackCoverAndTags(track: TrackEntity): Result<TrackEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInitialized()
                val release = AlbumAffiliationResolver.resolve(track.artist, track.title)
                    ?: throw IllegalStateException("Aucune pochette single/album trouvée pour « ${track.title} »")

                if (release.coverUrl.isBlank() || ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(release.coverUrl)) {
                    throw IllegalStateException("Pochette officielle introuvable pour « ${track.title} »")
                }

                // Write to a cache-busted filename so Coil immediately reloads the new cover in the UI!
                val stamp = System.currentTimeMillis()
                val newCoverFile = File(coversDir, "${track.id}_${stamp}.jpg")
                val savedCover = downloadSquareCoverJpeg(release.coverUrl, newCoverFile)
                    ?: throw IllegalStateException("Échec du téléchargement de la pochette")

                if (track.coverPath.isNotBlank() && track.coverPath != savedCover.absolutePath) {
                    runCatching { File(track.coverPath).delete() }
                }

                val audioFile = File(track.filePath)
                val format = AudioFormat.fromId(track.format)
                val isGenuineAlbum = release.isGenuineAlbum && release.albumName.isNotBlank()
                val updatedAlbum = if (isGenuineAlbum) {
                    release.albumName
                } else if (track.releaseCategory == ReleaseClassifier.CATEGORY_ALBUM &&
                    track.album.isNotBlank() &&
                    !ReleaseClassifier.isSingleTitleMarker(track.album) &&
                    ReleaseClassifier.baseSongKey(track.album) != ReleaseClassifier.baseSongKey(track.title)
                ) {
                    track.album
                } else {
                    ""
                }
                val updatedCategory = if (updatedAlbum.isNotBlank()) {
                    ReleaseClassifier.CATEGORY_ALBUM
                } else {
                    ReleaseClassifier.CATEGORY_SINGLE
                }
                val updatedAlbumArtist = release.albumArtist.ifBlank { track.albumArtist.ifBlank { track.artist } }
                val updatedTrackNum = if (isGenuineAlbum && release.trackNumber > 0) release.trackNumber else track.trackNumber
                val updatedYear = release.releaseYear.ifBlank { track.releaseYear }

                if (audioFile.exists() && format != AudioFormat.OPUS) {
                    val tempOut = File(workDir, "retag_${track.id}.${format.extension}")
                    val args = mutableListOf(
                        "-y",
                        "-i", audioFile.absolutePath,
                        "-i", savedCover.absolutePath,
                        "-map", "0:a:0",
                        "-map", "1:v:0",
                        "-c:a", "copy",
                        "-c:v", "mjpeg",
                        "-disposition:v:0", "attached_pic",
                        "-metadata", "title=${track.title}",
                        "-metadata", "artist=${track.artist}",
                        "-metadata", "album=$updatedAlbum",
                        "-metadata", "album_artist=$updatedAlbumArtist"
                    )
                    if (updatedTrackNum > 0) {
                        args.addAll(listOf("-metadata", "track=$updatedTrackNum"))
                    }
                    if (updatedYear.isNotBlank()) {
                        args.addAll(listOf("-metadata", "date=$updatedYear"))
                    }
                    if (format == AudioFormat.MP3) {
                        args.addAll(listOf("-id3v2_version", "3", "-write_id3v1", "1"))
                    } else if (format == AudioFormat.M4A) {
                        args.addAll(listOf("-movflags", "+faststart"))
                    }
                    args.add(tempOut.absolutePath)
                    if (runFfmpegProcess(args) && tempOut.exists() && tempOut.length() > 16_384L) {
                        tempOut.copyTo(audioFile, overwrite = true)
                    }
                    tempOut.delete()
                }

                val updated = track.copy(
                    album = updatedAlbum,
                    albumArtist = updatedAlbumArtist,
                    trackNumber = updatedTrackNum,
                    releaseYear = updatedYear,
                    coverUrl = release.coverUrl,
                    coverPath = savedCover.absolutePath,
                    releaseCategory = updatedCategory
                )
                dao.upsertTrack(updated)
                updated
            }
        }

    /**
     * Automatically affiliates already-downloaded songs (from `v2.4.x` or earlier) with their
     * true parent multi-track studio Album / EP (`THE CASTLE NEVER FALLS`, `After Hours`, etc.)
     * so existing songs immediately organize into `Bibliothèque → Albums` without re-downloading.
     */
    private suspend fun backfillExistingTrackAlbumsIfNeeded() = withContext(Dispatchers.IO) {
        val marker = File(appContext.filesDir, "album_affiliation_v25_done.txt")
        if (marker.exists()) return@withContext

        runCatching {
            val all = dao.getAllTracks()
            if (all.isEmpty()) {
                marker.writeText("ok")
                return@withContext
            }

            val candidates = all.filter { t ->
                t.album.isBlank() ||
                    t.releaseCategory != ReleaseClassifier.CATEGORY_ALBUM ||
                    ReleaseClassifier.isSingleTitleMarker(t.album) ||
                    ReleaseClassifier.baseSongKey(t.album) == ReleaseClassifier.baseSongKey(t.title)
            }

            val sem = Semaphore(4)
            coroutineScope {
                candidates.map { track ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            runCatching {
                                val aff = AlbumAffiliationResolver.resolve(track.artist, track.title)
                                    ?: return@runCatching
                                if (aff.isGenuineAlbum && aff.albumName.isNotBlank()) {
                                    val updated = track.copy(
                                        album = aff.albumName,
                                        albumArtist = aff.albumArtist.ifBlank { track.albumArtist.ifBlank { track.artist } },
                                        trackNumber = if (aff.trackNumber > 0) aff.trackNumber else track.trackNumber,
                                        releaseYear = track.releaseYear.ifBlank { aff.releaseYear },
                                        releaseCategory = ReleaseClassifier.CATEGORY_ALBUM
                                    )
                                    dao.upsertTrack(updated)
                                } else if (!aff.isGenuineAlbum &&
                                    (ReleaseClassifier.isSingleTitleMarker(track.album) ||
                                        ReleaseClassifier.baseSongKey(track.album) == ReleaseClassifier.baseSongKey(track.title))
                                ) {
                                    dao.upsertTrack(
                                        track.copy(
                                            album = "",
                                            releaseCategory = ReleaseClassifier.CATEGORY_SINGLE
                                        )
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            marker.writeText("ok")
        }.onFailure { err ->
            Log.w(TAG, "Album affiliation backfill skipped: ${err.message}")
        }
    }

    /**
     * Automatic one-time repair for tracks downloaded in older app versions (`v2.0.x` / `v2.1.x`)
     * that received a playlist cover (`pickasso`, `ab67706f`, shared cover across multiple artists, etc.).
     */
    private suspend fun repairExistingPlaylistCoversIfNeeded() = withContext(Dispatchers.IO) {
        val marker = File(appContext.filesDir, "cover_migration_v22_done.txt")
        if (marker.exists()) return@withContext

        runCatching {
            val all = dao.getAllTracks()
            if (all.isEmpty()) {
                marker.writeText("ok")
                return@withContext
            }

            // Detect shared cover URLs used across different primary artists (symptom of playlist cover stamping)
            val sharedPlaylistUrls = all
                .filter { it.coverUrl.isNotBlank() }
                .groupBy { it.coverUrl }
                .filter { (_, list) ->
                    val distinctArtists = list.map {
                        it.artist.substringBefore(",").trim().lowercase()
                    }.distinct()
                    distinctArtists.size >= 2
                }
                .keys

            val suspectTracks = all.filter { t ->
                t.coverUrl.isBlank() ||
                    ItunesCoverClient.isPlaylistOrNonAlbumCoverUrl(t.coverUrl) ||
                    t.coverUrl in sharedPlaylistUrls ||
                    t.coverPath.isBlank() ||
                    !File(t.coverPath).exists()
            }

            val sem = Semaphore(4)
            coroutineScope {
                suspectTracks.map { track ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            repairTrackCoverAndTags(track)
                        }
                    }
                }.awaitAll()
            }
            marker.writeText("ok")
        }.onFailure { err ->
            Log.w(TAG, "Cover migration skipped: ${err.message}")
        }
    }

    private fun probeDurationSec(file: File): Int = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            (durMs / 1000L).toInt()
        } finally {
            retriever.release()
        }
    }.getOrDefault(0)

    private fun downloadSquareCoverJpeg(url: String, dest: File): File? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClients.BROWSER_UA)
            .build()
        val bytes = HttpClients.okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.bytes()
        } ?: return null

        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val cropped = if (bmp.width != bmp.height) {
            val side = min(bmp.width, bmp.height)
            val x = (bmp.width - side) / 2
            val y = (bmp.height - side) / 2
            Bitmap.createBitmap(bmp, x, y, side, side)
        } else {
            bmp
        }
        val scaled = if (cropped.width > 1000) {
            Bitmap.createScaledBitmap(cropped, 1000, 1000, true)
        } else {
            cropped
        }
        FileOutputStream(dest).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        return dest.takeIf { it.exists() && it.length() > 0 }
    }

    private fun exportToMediaStoreMusic(
        audioFile: File,
        displayName: String,
        format: AudioFormat,
        title: String,
        artist: String,
        album: String
    ): String {
        val mimeType = when (format) {
            AudioFormat.MP3 -> "audio/mpeg"
            AudioFormat.M4A -> "audio/mp4"
            AudioFormat.OPUS -> "audio/ogg"
            AudioFormat.FLAC -> "audio/flac"
        }
        val resolver = appContext.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.ARTIST, artist)
            if (album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, album)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Loadtify")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: return ""
        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(audioFile).use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        }
        return uri.toString()
    }

    companion object {
        private const val TAG = "DownloadEngine"
        private const val MAX_CONCURRENT_DOWNLOADS = 3

        fun sanitizeFileName(raw: String): String =
            raw.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
                .replace(Regex("""\s+"""), " ")
                .trim()

        internal fun isValidAudioFile(path: String): Boolean {
            if (path.isBlank()) return false
            val f = File(path)
            return f.exists() && f.length() > 0L
        }

        fun matchExistingTrack(
            libraryTracks: List<TrackEntity>,
            title: String,
            artist: String,
            sourceUrl: String = "",
            requireFileExists: Boolean = true
        ): TrackEntity? {
            if (libraryTracks.isEmpty()) return null
            val cleanUrl = sourceUrl.trim()
            val wantedCanonical = ReleaseClassifier.canonicalSongMatchKey(artist, title)

            val candidates = if (requireFileExists) {
                libraryTracks.filter { isValidAudioFile(it.filePath) }
            } else {
                libraryTracks
            }
            if (candidates.isEmpty()) return null

            if (cleanUrl.isNotBlank()) {
                candidates.firstOrNull {
                    it.sourceUrl.isNotBlank() && it.sourceUrl.equals(cleanUrl, ignoreCase = true)
                }?.let { return it }
            }

            candidates.firstOrNull {
                ReleaseClassifier.canonicalSongMatchKey(it.artist, it.title) == wantedCanonical
            }?.let { return it }

            return candidates.firstOrNull { t ->
                val artistParts = buildList {
                    if (t.artist.isNotBlank()) {
                        add(t.artist)
                        addAll(t.artist.split(",", "&", "/").map { s -> s.trim() }.filter { s -> s.isNotBlank() })
                    }
                    if (t.albumArtist.isNotBlank()) add(t.albumArtist)
                }
                ItunesCoverClient.sameSong(
                    wantedArtist = artist,
                    wantedTitle = title,
                    candidateArtists = artistParts,
                    candidateTitle = t.title
                )
            }
        }

        fun isSameSongAsTask(
            task: DownloadTaskEntity,
            title: String,
            artist: String,
            sourceUrl: String = ""
        ): Boolean {
            val cleanUrl = sourceUrl.trim()
            if (cleanUrl.isNotBlank() && task.sourceUrl.isNotBlank() &&
                task.sourceUrl.equals(cleanUrl, ignoreCase = true)
            ) {
                return true
            }
            val taskKey = ReleaseClassifier.canonicalSongMatchKey(task.artist, task.title)
            val wantedKey = ReleaseClassifier.canonicalSongMatchKey(artist, title)
            if (taskKey == wantedKey) return true

            val artistParts = buildList {
                if (task.artist.isNotBlank()) {
                    add(task.artist)
                    addAll(task.artist.split(",", "&", "/").map { it.trim() }.filter { it.isNotBlank() })
                }
                if (task.albumArtist.isNotBlank()) add(task.albumArtist)
            }
            return ItunesCoverClient.sameSong(
                wantedArtist = artist,
                wantedTitle = title,
                candidateArtists = artistParts,
                candidateTitle = task.title
            )
        }
    }
}
