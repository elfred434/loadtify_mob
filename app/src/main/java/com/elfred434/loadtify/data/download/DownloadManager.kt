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
import com.elfred434.loadtify.data.local.PlaylistEntity
import com.elfred434.loadtify.data.local.PlaylistTrackCrossRef
import com.elfred434.loadtify.data.local.QueueTaskEntity
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.data.local.TaskState
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.LyricsEngine
import com.elfred434.loadtify.data.remote.MetadataAndCoverEnricher
import com.elfred434.loadtify.data.remote.YouTubeMusicClient
import com.elfred434.loadtify.model.ArtworkUrls
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.CatalogSong
import com.elfred434.loadtify.model.ReleaseKind
import com.elfred434.loadtify.model.RetryBackoffPolicy
import com.elfred434.loadtify.model.SongIdentity
import com.elfred434.loadtify.model.SourceAttemptRecord
import com.elfred434.loadtify.model.SourceAttemptsCodec
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

data class BatchEnqueueSummary(
    val queuedNew: Int = 0,
    val linkedExisting: Int = 0,
    val attachedInFlight: Int = 0,
    val skippedAlreadyInLibrary: Int = 0
) {
    val zeroRedownloadCount: Int get() = linkedExisting + attachedInFlight + skippedAlreadyInLibrary
}

data class BrokenTrackReport(
    val track: TrackEntity,
    val reason: String
)

data class LibraryUpgradeSummary(
    val lyricsAdded: Int = 0,
    val coversUpgraded: Int = 0,
    val replayGainTagged: Int = 0
)

/**
 * Port of Downtify PR #720 (`downtify/library_name_index.py`):
 * O(1) in-memory lookup index over active local tracks so matching 500-song playlists never walks disk per song.
 */
private class LibraryTrackIndex(tracks: List<TrackEntity>) {
    private val bySpotifyId = HashMap<String, TrackEntity>(tracks.size)
    private val byYoutubeId = HashMap<String, TrackEntity>(tracks.size)
    private val byIsrc = HashMap<String, MutableList<TrackEntity>>()
    private val bySongKey = HashMap<String, MutableList<TrackEntity>>()
    private val bySourceUrl = HashMap<String, TrackEntity>()

    init {
        for (t in tracks) {
            if (t.spotifyId.isNotBlank()) bySpotifyId.putIfAbsent(t.spotifyId, t)
            if (t.youtubeId.isNotBlank()) byYoutubeId.putIfAbsent(t.youtubeId, t)
            if (t.sourceUrl.isNotBlank()) bySourceUrl.putIfAbsent(t.sourceUrl.lowercase(Locale.US), t)
            val normIsrc = SongIdentity.normalizeIsrc(t.isrc)
            if (normIsrc.isNotBlank()) {
                byIsrc.getOrPut(normIsrc) { ArrayList(1) }.add(t)
            }
            val key = t.songKey.ifBlank { SongIdentity.buildKey(t.artist, t.title) }
            if (key.isNotBlank()) {
                bySongKey.getOrPut(key) { ArrayList(1) }.add(t)
            }
        }
    }

    fun match(song: CatalogSong): TrackEntity? {
        val spId = song.spotifyId.ifBlank { SongIdentity.extractSpotifyTrackId(song.sourceUrl) }
        if (spId.isNotBlank()) {
            bySpotifyId[spId]?.let { return it }
        }
        val ytId = song.youtubeVideoId.ifBlank { SongIdentity.extractYoutubeVideoId(song.sourceUrl) }
        if (ytId.isNotBlank()) {
            byYoutubeId[ytId]?.let { return it }
        }
        if (song.sourceUrl.isNotBlank()) {
            bySourceUrl[song.sourceUrl.lowercase(Locale.US)]?.let { return it }
        }
        val normIsrc = SongIdentity.normalizeIsrc(song.isrc)
        if (normIsrc.isNotBlank()) {
            byIsrc[normIsrc]?.firstOrNull { existing ->
                song.durationSec <= 0 || existing.durationSec <= 0 ||
                    kotlin.math.abs(song.durationSec - existing.durationSec) <= SongIdentity.ISRC_SECONDS
            }?.let { return it }
        }
        val key = song.songKey
        if (key.isNotBlank()) {
            bySongKey[key]?.firstOrNull { existing ->
                song.durationSec <= 0 || existing.durationSec <= 0 ||
                    kotlin.math.abs(song.durationSec - existing.durationSec) <= SongIdentity.SAME_SONG_SECONDS
            }?.let { return it }
        }
        return null
    }
}

private class UnreadableStreamException(val formatId: String) :
    RuntimeException("Flux YouTube illisible (format $formatId)")

/**
 * Ground-up Kotlin port of Downtify's `downloader.py` + `download_queue.py` + `audio_quality.py`
 * + `replaygain.py` + `ytdlp_update.py` + `broken_songs.py` + `disk_guard.py` + `m3u.py` + `stream.py`.
 */
class DownloadManager(
    private val appContext: Context,
    private val db: AppDatabase,
    private val settingsStore: SettingsStore
) {
    private val dao get() = db.libraryDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val initMutex = Mutex()
    private val claimMutex = Mutex()
    private val ytdlpUpdateMutex = Mutex()
    private val workerSemaphore = Semaphore(4)
    private val canceledTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val consecutiveYoutubeFailures = AtomicInteger(0)

    // Maps in-flight taskId -> list of (playlistId, position) to link as soon as download completes
    private val extraPlaylistLinks = ConcurrentHashMap<String, CopyOnWriteArrayList<Pair<Long, Int>>>()

    @Volatile
    private var initialized = false

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused

    private val _pauseReason = MutableStateFlow("")
    val pauseReason: StateFlow<String> = _pauseReason

    private val _engineStatus = MutableStateFlow("Initialisation yt-dlp…")
    val engineStatus: StateFlow<String> = _engineStatus

    val tracksDir: File by lazy { File(appContext.filesDir, "tracks").apply { mkdirs() } }
    private val incomingDir: File by lazy { File(tracksDir, ".downtify-incoming").apply { mkdirs() } }
    val coversDir: File by lazy { File(appContext.filesDir, "covers").apply { mkdirs() } }
    val lyricsDir: File by lazy { File(appContext.filesDir, "lyrics").apply { mkdirs() } }
    val playlistsDir: File by lazy { File(appContext.filesDir, "playlists").apply { mkdirs() } }
    val streamCacheDir: File by lazy { File(appContext.cacheDir, "stream_cache").apply { mkdirs() } }
    private val workDir: File by lazy { File(appContext.cacheDir, "dl_work").apply { mkdirs() } }

    init {
        scope.launch {
            // Clean any leftover partial files in `.downtify-incoming` (PR #743)
            runCatching { incomingDir.listFiles()?.forEach { it.deleteRecursively() } }
            dao.resetInterruptedDownloads()
            importOrphanedLocalAudioFilesIfAny()
            ensureEngineReady()
            pumpQueue()
            scheduleDailyYtDlpAutoCheck()
        }
    }

    /**
     * Port of Downtify PR #733 (`downtify/ytdlp_update.py`):
     * Waits [STARTUP_DELAY_MS] so app launch is never slowed, then checks once every 24h if `autoUpdateYtDlp` is on.
     */
    private fun scheduleDailyYtDlpAutoCheck() {
        scope.launch {
            delay(STARTUP_DELAY_MS)
            while (true) {
                val settings = settingsStore.settingsFlow.first()
                val now = System.currentTimeMillis()
                if (settings.autoUpdateYtDlp && (now - settings.lastYtDlpCheckMs) >= DAILY_CHECK_MS) {
                    updateYtDlpNightly(triggeredAutomatically = true)
                }
                delay(60L * 60L * 1000L) // Re-evaluate hourly
            }
        }
    }

    suspend fun ensureEngineReady() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                runCatching {
                    val baseDir = File(appContext.noBackupFilesDir, YoutubeDL.baseName).apply { mkdirs() }
                    val stampFile = File(baseDir, "apk_build_stamp_v3.txt")
                    val currentStamp = "${BuildConfig.VERSION_CODE}"
                    val prevStamp = runCatching { stampFile.readText().trim() }.getOrDefault("")

                    val ytdlpDir = File(baseDir, YoutubeDL.ytdlpDirName).apply { mkdirs() }
                    val ytdlpBin = File(ytdlpDir, YoutubeDL.ytdlpBin)
                    if (prevStamp != currentStamp || !ytdlpBin.exists() || ytdlpBin.length() < 100_000L) {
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
                    initialized = true
                    _engineStatus.value = "yt-dlp + FFmpeg prêts"
                }.onFailure { err ->
                    Log.e(TAG, "YoutubeDL/FFmpeg init failed", err)
                    _engineStatus.value = "Erreur moteur: ${err.message}"
                }
            }
        }
    }

    suspend fun updateYtDlpNightly(triggeredAutomatically: Boolean = false): Result<String> =
        ytdlpUpdateMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    ensureEngineReady()
                    _engineStatus.value = if (triggeredAutomatically) {
                        "Auto-vérification yt-dlp Nightly…"
                    } else {
                        "Mise à jour yt-dlp Nightly…"
                    }
                    val status = YoutubeDL.getInstance().updateYoutubeDL(
                        appContext,
                        YoutubeDL.UpdateChannel._NIGHTLY
                    )
                    settingsStore.markYtDlpChecked()
                    val updated = status != YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE
                    if (updated) {
                        // PR #726: Immediately clear retry backoffs when yt-dlp updates!
                        dao.clearAllRetryBackoffs()
                        consecutiveYoutubeFailures.set(0)
                    }
                    val msg = if (!updated) {
                        "yt-dlp est déjà à jour (Nightly)"
                    } else {
                        "yt-dlp mis à jour vers la dernière Nightly"
                    }
                    _engineStatus.value = msg
                    if (updated && !_isPaused.value) {
                        pumpQueue()
                    }
                    msg
                }.onFailure {
                    _engineStatus.value = "Échec mise à jour yt-dlp"
                }
            }
        }

    /**
     * Imports any existing audio files in `filesDir/tracks/` so users never lose previously downloaded music.
     */
    private suspend fun importOrphanedLocalAudioFilesIfAny() = withContext(Dispatchers.IO) {
        val existingFiles = tracksDir.listFiles()?.filter { it.isFile && it.length() > 16_384L }.orEmpty()
        if (existingFiles.isEmpty()) return@withContext
        val knownPaths = dao.getAllTracksIncludingTrash().mapTo(HashSet()) { it.filePath }
        for (audioFile in existingFiles) {
            if (audioFile.absolutePath in knownPaths) continue
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(audioFile.absolutePath)
                    val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: audioFile.nameWithoutExtension
                    val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "Artiste inconnu"
                    val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.trim().orEmpty()
                    val albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                        ?.trim().orEmpty()
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    val year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                        ?.trim()?.take(4).orEmpty()
                    val embeddedPic = retriever.embeddedPicture
                    val id = audioFile.nameWithoutExtension
                    var coverPath = ""
                    if (embeddedPic != null && embeddedPic.size > 512) {
                        val cf = File(coversDir, "$id.jpg")
                        cf.writeBytes(embeddedPic)
                        coverPath = cf.absolutePath
                    } else {
                        val existingCover = File(coversDir, "$id.jpg")
                        if (existingCover.exists()) coverPath = existingCover.absolutePath
                    }

                    val fmt = audioFile.extension.uppercase(Locale.US).ifBlank { "MP3" }
                    val entity = TrackEntity(
                        id = id,
                        songKey = SongIdentity.buildKey(artist, title),
                        title = title,
                        artist = artist,
                        artistsCsv = artist,
                        album = album,
                        albumArtist = albumArtist.ifBlank { artist },
                        releaseKind = ReleaseKind.fromCode(null, albumTitle = album, trackTitle = title).code,
                        durationMs = durMs,
                        releaseYear = year,
                        filePath = audioFile.absolutePath,
                        coverPath = coverPath,
                        format = fmt,
                        isLossless = AudioProcessor.isLosslessCodec(fmt),
                        fileSizeBytes = audioFile.length(),
                        addedAt = audioFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                    dao.upsertTrack(entity)
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }

    suspend fun findExistingLocalTrack(song: CatalogSong): TrackEntity? = withContext(Dispatchers.IO) {
        val activeTracks = dao.getAllActiveTracks().filter { File(it.filePath).exists() }
        LibraryTrackIndex(activeTracks).match(song)
    }

    fun matchInTrackList(tracks: List<TrackEntity>, song: CatalogSong): TrackEntity? =
        LibraryTrackIndex(tracks).match(song)

    suspend fun getOrCreateLocalPlaylist(
        name: String,
        sourceUrl: String = "",
        spotifyId: String = "",
        coverUrl: String = "",
        expectedCount: Int = 0,
        isAlbumMode: Boolean = false
    ): PlaylistEntity = withContext(Dispatchers.IO) {
        val cleanName = name.trim().ifBlank { "Ma Playlist" }
        val existing = (if (sourceUrl.isNotBlank()) dao.getPlaylistBySourceUrl(sourceUrl) else null)
            ?: dao.getPlaylistByName(cleanName)

        if (existing != null) {
            if (expectedCount > existing.expectedCount) {
                dao.updatePlaylistExpectedCount(existing.playlistId, expectedCount)
            }
            if (coverUrl.isNotBlank() && coverUrl != existing.coverUrl) {
                dao.updatePlaylistCover(existing.playlistId, coverUrl)
            }
            return@withContext dao.getPlaylistById(existing.playlistId) ?: existing
        }

        val entity = PlaylistEntity(
            name = cleanName,
            sourceUrl = sourceUrl,
            spotifyId = spotifyId,
            coverUrl = coverUrl,
            expectedCount = expectedCount,
            isAlbumMode = isAlbumMode
        )
        val newId = dao.insertPlaylist(entity)
        entity.copy(playlistId = newId)
    }

    suspend fun enqueueSingle(
        song: CatalogSong,
        targetPlaylistId: Long = 0L,
        playlistPosition: Int = -1,
        forceRedownload: Boolean = false,
        audioOverride: String = "",
        replaceExistingTrackId: String = ""
    ): BatchEnqueueSummary {
        return enqueueBatch(
            songs = listOf(song),
            targetPlaylistId = targetPlaylistId,
            startPosition = playlistPosition,
            forceRedownload = forceRedownload,
            audioOverride = audioOverride,
            replaceExistingTrackId = replaceExistingTrackId
        )
    }

    /**
     * Port of Downtify's `POST /api/download/batch` + `LibraryTrackIndex` (`PR #720`) + Zero-Redownload:
     * - Existing songs in the local library are NEVER re-downloaded: they link directly into `targetPlaylistId`.
     * - Duplicate songs inside the same playlist batch are queued ONCE.
     */
    suspend fun enqueueBatch(
        songs: List<CatalogSong>,
        targetPlaylistId: Long = 0L,
        startPosition: Int = -1,
        compileAsAlbumName: String = "",
        forceRedownload: Boolean = false,
        audioOverride: String = "",
        replaceExistingTrackId: String = ""
    ): BatchEnqueueSummary = withContext(Dispatchers.IO) {
        if (songs.isEmpty()) return@withContext BatchEnqueueSummary()

        val settings = settingsStore.settingsFlow.first()
        val activeLibrary = dao.getAllActiveTracks().filter { File(it.filePath).exists() }
        val libraryIndex = LibraryTrackIndex(activeLibrary)
        val activeTasks = dao.getActiveQueueTasks().toMutableList()

        val basePos = if (targetPlaylistId > 0L) {
            if (startPosition >= 0) startPosition else (dao.getMaxPositionInPlaylist(targetPlaylistId) + 1)
        } else {
            0
        }

        var queuedNew = 0
        var linkedExisting = 0
        var attachedInFlight = 0
        var skippedInLib = 0
        val tasksToInsert = mutableListOf<QueueTaskEntity>()

        songs.forEachIndexed { idx, song ->
            val pos = basePos + idx
            val spId = song.spotifyId.ifBlank { SongIdentity.extractSpotifyTrackId(song.sourceUrl) }
            val ytId = song.youtubeVideoId.ifBlank { SongIdentity.extractYoutubeVideoId(song.sourceUrl) }
            val songKey = song.songKey

            // 1. O(1) Local Library lookup (Zero Redownload!)
            if (!forceRedownload && replaceExistingTrackId.isBlank()) {
                val existing = libraryIndex.match(song)
                if (existing != null) {
                    if (targetPlaylistId > 0L) {
                        dao.upsertPlaylistTrack(
                            PlaylistTrackCrossRef(
                                playlistId = targetPlaylistId,
                                trackId = existing.id,
                                position = pos
                            )
                        )
                        linkedExisting++
                    } else {
                        skippedInLib++
                    }
                    if (existing.album.isBlank() && song.albumName.isNotBlank()) {
                        dao.upsertTrack(
                            existing.copy(
                                album = song.albumName,
                                albumArtist = song.effectiveAlbumArtist.ifBlank { existing.albumArtist },
                                spotifyId = existing.spotifyId.ifBlank { spId }
                            )
                        )
                    }
                    return@forEachIndexed
                }
            }

            // 2. Active Queue & intra-batch deduplication
            if (!forceRedownload && replaceExistingTrackId.isBlank()) {
                val inFlight = activeTasks.firstOrNull { t ->
                    SongIdentity.isSameRecording(
                        spotifyIdA = spId,
                        spotifyIdB = t.spotifyId,
                        isrcA = song.isrc,
                        isrcB = t.isrc,
                        youtubeIdA = ytId,
                        youtubeIdB = t.youtubeId,
                        songKeyA = songKey,
                        songKeyB = t.songKey,
                        durationSecA = song.durationSec,
                        durationSecB = t.durationSec
                    )
                }
                if (inFlight != null) {
                    if (targetPlaylistId > 0L) {
                        extraPlaylistLinks
                            .computeIfAbsent(inFlight.taskId) { CopyOnWriteArrayList() }
                            .add(targetPlaylistId to pos)
                    }
                    attachedInFlight++
                    return@forEachIndexed
                }
            }

            // If forceRedownload is true on an existing track, record its ID so `overwrite_keep_better` (PR #755) applies!
            val targetReplaceId = replaceExistingTrackId.ifBlank {
                if (forceRedownload) libraryIndex.match(song)?.id.orEmpty() else ""
            }

            val cleanCover = song.coverUrl.takeUnless { ArtworkUrls.isNonReleaseCoverUrl(it) }.orEmpty()
            val newTask = QueueTaskEntity(
                taskId = UUID.randomUUID().toString(),
                spotifyId = spId,
                youtubeId = ytId,
                isrc = SongIdentity.normalizeIsrc(song.isrc),
                songKey = songKey,
                title = song.title,
                artist = song.primaryArtist.ifBlank { song.artistLine },
                artistsCsv = song.artists.joinToString("|"),
                album = if (compileAsAlbumName.isNotBlank()) compileAsAlbumName else song.albumName,
                albumArtist = if (compileAsAlbumName.isNotBlank()) "Various Artists" else song.effectiveAlbumArtist,
                releaseKind = if (compileAsAlbumName.isNotBlank()) ReleaseKind.COMPILATION.code else song.releaseKind.code,
                trackNumber = if (compileAsAlbumName.isNotBlank()) (idx + 1) else song.trackNumber,
                discNumber = song.discNumber,
                durationSec = song.durationSec,
                releaseYear = song.releaseYear,
                explicit = song.explicit,
                coverUrl = cleanCover,
                sourceUrl = song.sourceUrl,
                audioOverride = audioOverride.trim(),
                format = settings.audioFormat.name,
                targetPlaylistId = targetPlaylistId,
                playlistPosition = pos,
                compileAsAlbumName = compileAsAlbumName,
                replaceExistingTrackId = targetReplaceId
            )
            tasksToInsert += newTask
            activeTasks += newTask
            queuedNew++
        }

        if (tasksToInsert.isNotEmpty()) {
            dao.upsertQueueTasks(tasksToInsert)
        }
        if (targetPlaylistId > 0L && linkedExisting > 0) {
            writePlaylistM3uFile(targetPlaylistId)
        }
        if (tasksToInsert.isNotEmpty()) {
            pumpQueue()
        }

        BatchEnqueueSummary(
            queuedNew = queuedNew,
            linkedExisting = linkedExisting,
            attachedInFlight = attachedInFlight,
            skippedAlreadyInLibrary = skippedInLib
        )
    }

    fun pauseQueue(reason: String = "En pause manuelle") {
        _pauseReason.value = reason
        _isPaused.value = true
    }

    fun resumeQueue() {
        _pauseReason.value = ""
        _isPaused.value = false
        pumpQueue()
    }

    fun cancelTask(taskId: String) {
        canceledTaskIds.add(taskId)
        YoutubeDL.getInstance().destroyProcessById(taskId)
        scope.launch {
            dao.updateQueueTaskProgress(taskId, TaskState.CANCELED, 0f, "Annulé")
        }
    }

    /**
     * Port of PR #715: Preserves `album` & metadata hints when retrying a task.
     */
    fun retryTask(taskId: String, customAudioOverride: String = "") {
        canceledTaskIds.remove(taskId)
        scope.launch {
            val existing = dao.getQueueTaskById(taskId) ?: return@launch
            dao.retryQueueTask(
                taskId = taskId,
                audioOverride = customAudioOverride.trim().ifBlank { existing.audioOverride }
            )
            if (_isPaused.value && _pauseReason.value.startsWith("Pause auto")) {
                resumeQueue()
            } else {
                pumpQueue()
            }
        }
    }

    fun retryAllFailed() {
        scope.launch {
            dao.retryAllFailedTasks()
            if (_isPaused.value && _pauseReason.value.startsWith("Pause auto")) {
                resumeQueue()
            } else {
                pumpQueue()
            }
        }
    }

    fun dismissStillMissing(taskId: String) {
        scope.launch { dao.dismissStillMissing(taskId) }
    }

    fun clearFinishedTasks() {
        scope.launch { dao.clearFinishedQueueTasks() }
    }

    fun replaceTrackAudio(track: TrackEntity, customAudioSource: String) {
        scope.launch {
            enqueueSingle(
                song = track.toCatalogSong(),
                forceRedownload = true,
                audioOverride = customAudioSource.trim(),
                replaceExistingTrackId = track.id
            )
        }
    }

    private fun pumpQueue() {
        if (_isPaused.value) return
        scope.launch {
            val concurrency = settingsStore.settingsFlow.first().concurrentDownloads.coerceIn(1, 4)
            repeat(concurrency) {
                launch { runWorkerLoop() }
            }
        }
    }

    private suspend fun runWorkerLoop() {
        while (!_isPaused.value) {
            // Disk Space Guard (PR #736 `downtify/disk_guard.py`)
            val settings = settingsStore.settingsFlow.first()
            if (settings.minFreeDiskMb > 0) {
                val diskSnap = AudioProcessor.inspectDiskSpace(tracksDir)
                if (diskSnap.availableMb < settings.minFreeDiskMb) {
                    pauseQueue(
                        "Pause auto : espace disque faible (${diskSnap.availableMb} Mo libres < seuil ${settings.minFreeDiskMb} Mo)"
                    )
                    break
                }
            }

            val claimed = workerSemaphore.withPermit {
                val task = claimMutex.withLock {
                    if (_isPaused.value) return@withLock null
                    val next = dao.nextQueuedTask(System.currentTimeMillis()) ?: return@withLock null
                    dao.updateQueueTaskProgress(next.taskId, TaskState.DOWNLOADING, 0.04f, "Recherche de la piste…")
                    next
                } ?: return@withPermit false

                processSingleTask(task)
                true
            }
            if (!claimed) break
        }
    }

    private suspend fun processSingleTask(task: QueueTaskEntity) {
        val workFolder = File(workDir, task.taskId).apply { mkdirs() }
        val stagedFile = File(incomingDir, "${task.taskId}.${AudioFormat.fromName(task.format).extension}")
        val attemptRecords = CopyOnWriteArrayList<SourceAttemptRecord>()
        try {
            ensureEngineReady()
            val settings = settingsStore.settingsFlow.first()
            val targetFormat = AudioFormat.fromName(task.format)
            // PR #705: When user sets "Unlimited" (0), still enforce Downtify's 6h song sanity ceiling (`_MAX_SONG_SECONDS = 6 * 3600`)
            val maxDurationSec = if (settings.maxTrackDurationMinutes > 0) {
                settings.maxTrackDurationMinutes * 60
            } else {
                MAX_SONG_SANITY_SECONDS
            }

            val artists = task.artistsCsv.split("|").map { it.trim() }.filter { it.isNotBlank() }
                .ifEmpty { listOf(task.artist) }

            val baseSong = CatalogSong(
                id = task.spotifyId.ifBlank { task.taskId },
                spotifyId = task.spotifyId,
                youtubeVideoId = task.youtubeId,
                title = task.title,
                artists = artists,
                albumName = task.album,
                albumArtist = task.albumArtist,
                coverUrl = task.coverUrl,
                durationSec = task.durationSec,
                trackNumber = task.trackNumber,
                discNumber = task.discNumber,
                releaseYear = task.releaseYear,
                isrc = task.isrc,
                explicit = task.explicit,
                sourceUrl = task.sourceUrl,
                releaseKind = ReleaseKind.fromCode(task.releaseKind, albumTitle = task.album, trackTitle = task.title)
            )

            var matchedYtm: YouTubeMusicClient.AudioMatch? = null
            val downloadTarget: String = when {
                task.audioOverride.isNotBlank() -> {
                    val ov = task.audioOverride.trim()
                    val ovVid = SongIdentity.extractYoutubeVideoId(ov)
                    when {
                        ovVid.length == 11 -> "https://www.youtube.com/watch?v=$ovVid"
                        ov.startsWith("http://") || ov.startsWith("https://") -> ov
                        else -> "ytsearch1:$ov"
                    }
                }
                task.sourceUrl.contains("soundcloud.com/", ignoreCase = true) -> task.sourceUrl
                task.youtubeId.length == 11 -> "https://www.youtube.com/watch?v=${task.youtubeId}"
                else -> {
                    matchedYtm = YouTubeMusicClient.findBestAudioMatch(baseSong, maxDurationSec = maxDurationSec)
                    if (matchedYtm != null) {
                        attemptRecords += SourceAttemptRecord("YouTube Music", "OK", "Correspondance ${matchedYtm.videoId}")
                        "https://www.youtube.com/watch?v=${matchedYtm.videoId}"
                    } else {
                        attemptRecords += SourceAttemptRecord("YouTube Music", "SKIPPED", "Aucune correspondance exacte, fallback recherche YouTube")
                        "ytsearch2:${baseSong.artistLine} - ${baseSong.title} audio"
                    }
                }
            }

            if (canceledTaskIds.contains(task.taskId)) return

            dao.updateQueueTaskProgress(task.taskId, TaskState.DOWNLOADING, 0.12f, "Téléchargement & métadonnées HD…")

            val rawOutTemplate = File(workFolder, "raw.%(ext)s").absolutePath
            val cookiesFile = prepareCookiesFileIfConfigured(settings.youtubeCookies, workFolder)

            val (enrichedMeta, lyricsPayload, rawAudioFile) = coroutineScope {
                val metaDef = async(Dispatchers.IO) {
                    if (task.compileAsAlbumName.isNotBlank()) {
                        val res = MetadataAndCoverEnricher.enrichSongAndFetchBestCover(
                            inputSong = baseSong,
                            ytmMatch = matchedYtm,
                            preference = settings.artworkPreference
                        )
                        res.copy(
                            song = res.song.copy(
                                albumName = task.compileAsAlbumName,
                                albumArtist = "Various Artists",
                                trackNumber = task.trackNumber,
                                releaseKind = ReleaseKind.COMPILATION
                            )
                        )
                    } else {
                        MetadataAndCoverEnricher.enrichSongAndFetchBestCover(
                            inputSong = baseSong,
                            ytmMatch = matchedYtm,
                            preference = settings.artworkPreference
                        )
                    }
                }

                val lyricsDef = async(Dispatchers.IO) {
                    LyricsEngine.fetchLyricsForSong(
                        title = baseSong.title,
                        artist = baseSong.primaryArtist,
                        album = baseSong.albumName,
                        durationSec = baseSong.durationSec.takeIf { it > 0 } ?: (matchedYtm?.durationSec ?: 0)
                    )
                }

                val audioDef = async(Dispatchers.IO) {
                    downloadRawStreamWithResilience(
                        processId = task.taskId,
                        primaryTarget = downloadTarget,
                        fallbackQuery = "scsearch1:${baseSong.artistLine} ${baseSong.title}",
                        outputTemplate = rawOutTemplate,
                        workFolder = workFolder,
                        cookiesFile = cookiesFile,
                        attemptRecords = attemptRecords
                    ) { pct ->
                        val mapped = (0.14f + (pct.coerceIn(0f, 100f) / 100f) * 0.64f).coerceIn(0.14f, 0.78f)
                        scope.launch {
                            dao.updateQueueTaskProgress(
                                taskId = task.taskId,
                                status = TaskState.DOWNLOADING,
                                progress = mapped,
                                detail = "Téléchargement ${pct.toInt().coerceIn(0, 100)}%"
                            )
                        }
                    }
                }

                Triple(metaDef.await(), lyricsDef.await(), audioDef.await())
            }

            if (canceledTaskIds.contains(task.taskId)) return
            consecutiveYoutubeFailures.set(0)

            // Probe actual duration & quality of downloaded raw stream
            val rawProbe = AudioProcessor.probeAudioFile(rawAudioFile, ::runFfmpegWithOutput)
            val probedDurationMs = rawProbe.durationMs
            if (maxDurationSec > 0 && probedDurationMs > maxDurationSec * 1000L && task.audioOverride.isBlank()) {
                throw IllegalStateException(
                    "Piste refusée (${probedDurationMs / 60000} min > plafond configuré)."
                )
            }

            // Measure ReplayGain 2.0 / EBU R128 loudness if enabled (`downtify/replaygain.py`, PR #752)
            val replayGain: ReplayGainMeasurement? = if (settings.writeReplayGainTags) {
                dao.updateQueueTaskProgress(task.taskId, TaskState.DOWNLOADING, 0.82f, "Mesure EBU R128 ReplayGain…")
                AudioProcessor.measureReplayGain(rawAudioFile, ::runFfmpegWithOutput)
            } else {
                null
            }

            dao.updateQueueTaskProgress(task.taskId, TaskState.DOWNLOADING, 0.88f, "Encodage FFmpeg & vérification…")

            val trackId = task.replaceExistingTrackId.ifBlank { UUID.randomUUID().toString() }
            val coverFile = File(coversDir, "$trackId.jpg")
            val hasCoverFile = writeCleanJpegCover(enrichedMeta.coverBytes, coverFile)

            // Mux into isolated `.downtify-incoming` staging file first (`ytdlp_folder.py`, PR #743)
            val finalSong = enrichedMeta.song
            muxAndTagWithFfmpeg(
                rawInput = rawAudioFile,
                coverFile = coverFile.takeIf { hasCoverFile },
                outputFile = stagedFile,
                format = targetFormat,
                song = finalSong,
                plainLyrics = lyricsPayload.plainLyrics.ifBlank { lyricsPayload.syncedLrc },
                replayGain = replayGain
            )

            // PR #751: Full FFmpeg audio decode integrity check before accepting into library
            if (settings.verifyAudioIntegrity) {
                val decodeOk = AudioProcessor.verifyFullAudioDecode(stagedFile, ::runFfmpegWithOutput)
                if (!decodeOk) {
                    throw IllegalStateException("Fichier audio rejeté par le contrôle d'intégrité FFmpeg.")
                }
            }

            val candidateProbe = AudioProcessor.probeAudioFile(stagedFile, ::runFfmpegWithOutput)

            // PR #755 (`overwrite_keep_better`): Only overwrite an existing library file with equal or better audio!
            val previousTrack = if (task.replaceExistingTrackId.isNotBlank()) {
                dao.getTrackById(task.replaceExistingTrackId)
            } else {
                null
            }

            if (previousTrack != null &&
                settings.keepBetterAudioOnly &&
                task.audioOverride.isBlank() &&
                File(previousTrack.filePath).exists()
            ) {
                val existingProbe = AudioProcessor.probeAudioFile(File(previousTrack.filePath), ::runFfmpegWithOutput)
                if (!AudioProcessor.candidateReplacesExisting(candidateProbe, existingProbe)) {
                    runCatching { stagedFile.delete() }
                    dao.updateQueueTaskProgress(
                        taskId = task.taskId,
                        status = TaskState.COMPLETED,
                        progress = 1.0f,
                        detail = "Audio existant conservé (meilleure qualité : ${existingProbe.bitrateKbps} kbps)",
                        resultTrackId = previousTrack.id,
                        sourceAttemptsJson = SourceAttemptsCodec.encode(attemptRecords)
                    )
                    return
                }
            }

            val finalAudioFile = File(tracksDir, "$trackId.${targetFormat.extension}")
            if (finalAudioFile.exists()) finalAudioFile.delete()
            if (!stagedFile.renameTo(finalAudioFile)) {
                stagedFile.copyTo(finalAudioFile, overwrite = true)
                stagedFile.delete()
            }

            if (previousTrack != null && previousTrack.filePath != finalAudioFile.absolutePath) {
                runCatching { File(previousTrack.filePath).delete() }
            }

            var savedLrcPath = ""
            if (settings.saveSyncedLrcSidecar && lyricsPayload.syncedLrc.isNotBlank()) {
                val lrcFile = File(lyricsDir, "$trackId.lrc")
                runCatching {
                    lrcFile.writeText(lyricsPayload.syncedLrc, Charsets.UTF_8)
                    savedLrcPath = lrcFile.absolutePath
                }
            }

            val publicUri = if (settings.exportPublicMusicFolder) {
                exportTrackToMediaStore(
                    audioFile = finalAudioFile,
                    lrcContent = if (settings.saveSyncedLrcSidecar) lyricsPayload.syncedLrc else "",
                    song = finalSong,
                    format = targetFormat
                )
            } else {
                ""
            }

            val resolvedYtId = matchedYtm?.videoId
                ?: finalSong.youtubeVideoId.ifBlank { SongIdentity.extractYoutubeVideoId(downloadTarget) }

            val effectiveKbps = candidateProbe.bitrateKbps.takeIf { it > 0 } ?: targetFormat.targetBitrateKbps
            val trackEntity = TrackEntity(
                id = trackId,
                spotifyId = finalSong.spotifyId,
                youtubeId = resolvedYtId,
                isrc = finalSong.isrc,
                songKey = finalSong.songKey,
                title = finalSong.title,
                artist = finalSong.primaryArtist.ifBlank { finalSong.artistLine },
                artistsCsv = finalSong.artists.joinToString("|"),
                album = finalSong.albumName,
                albumArtist = finalSong.effectiveAlbumArtist,
                releaseKind = finalSong.releaseKind.code,
                trackNumber = finalSong.trackNumber,
                discNumber = finalSong.discNumber,
                durationMs = probedDurationMs.takeIf { it > 0L } ?: (finalSong.durationSec * 1000L),
                releaseYear = finalSong.releaseYear,
                explicit = finalSong.explicit,
                filePath = finalAudioFile.absolutePath,
                publicUri = publicUri,
                lrcPath = savedLrcPath,
                coverPath = if (hasCoverFile) coverFile.absolutePath else "",
                remoteCoverUrl = enrichedMeta.coverUrl,
                format = targetFormat.name,
                bitrateKbps = effectiveKbps,
                fileSizeBytes = finalAudioFile.length(),
                syncedLyrics = lyricsPayload.syncedLrc,
                plainLyrics = lyricsPayload.plainLyrics,
                sourceUrl = finalSong.sourceUrl,
                liked = previousTrack?.liked ?: false,
                playCount = previousTrack?.playCount ?: 0,
                inTrash = false,
                loudnessLufs = replayGain?.integratedLufs ?: -18.0,
                replayGainDb = replayGain?.trackGainDb ?: 0.0,
                replayPeak = replayGain?.trackPeakRatio ?: 1.0,
                hasReplayGain = replayGain != null,
                isLossless = candidateProbe.isLossless || targetFormat == AudioFormat.FLAC
            )
            dao.upsertTrack(trackEntity)

            val allPlaylistLinks = mutableListOf<Pair<Long, Int>>()
            if (task.targetPlaylistId > 0L) {
                allPlaylistLinks += (task.targetPlaylistId to task.playlistPosition)
            }
            extraPlaylistLinks.remove(task.taskId)?.let { allPlaylistLinks.addAll(it) }

            val touchedPlaylists = HashSet<Long>()
            for ((plId, pos) in allPlaylistLinks) {
                if (plId > 0L) {
                    dao.upsertPlaylistTrack(
                        PlaylistTrackCrossRef(
                            playlistId = plId,
                            trackId = trackId,
                            position = pos
                        )
                    )
                    touchedPlaylists += plId
                }
            }
            for (plId in touchedPlaylists) {
                writePlaylistM3uFile(plId)
            }

            dao.updateQueueTaskProgress(
                taskId = task.taskId,
                status = TaskState.COMPLETED,
                progress = 1.0f,
                detail = buildString {
                    append("Terminé (${targetFormat.extension.uppercase()})")
                    if (replayGain != null) append(" · RG ${replayGain.formatGainTag()}")
                },
                resultTrackId = trackId,
                sourceAttemptsJson = SourceAttemptsCodec.encode(attemptRecords)
            )
        } catch (e: Exception) {
            if (canceledTaskIds.remove(task.taskId)) {
                dao.updateQueueTaskProgress(task.taskId, TaskState.CANCELED, 0f, "Annulé")
            } else {
                Log.e(TAG, "Download failed for ${task.title}", e)
                val newFailCount = task.failureCount + 1
                val nextRetry = RetryBackoffPolicy.computeNextRetryMs(newFailCount)
                dao.updateQueueTaskProgress(
                    taskId = task.taskId,
                    status = TaskState.FAILED,
                    progress = 0f,
                    detail = "Échec",
                    error = e.message?.take(220) ?: "Erreur d'extraction audio",
                    sourceAttemptsJson = SourceAttemptsCodec.encode(attemptRecords),
                    stillMissing = true, // PR #742 persistent Still Missing tracking
                    failureCount = newFailCount,
                    nextRetryAfterMs = nextRetry
                )

                // PR #733: Urgent yt-dlp self-update check if YouTube fails repeatedly
                val streak = consecutiveYoutubeFailures.incrementAndGet()
                if (streak >= 3) {
                    scope.launch {
                        val s = settingsStore.settingsFlow.first()
                        val now = System.currentTimeMillis()
                        if (s.autoUpdateYtDlp && (now - s.lastYtDlpCheckMs) >= URGENT_CHECK_GAP_MS) {
                            updateYtDlpNightly(triggeredAutomatically = true)
                        }
                    }
                }
            }
        } finally {
            extraPlaylistLinks.remove(task.taskId)
            runCatching { stagedFile.delete() }
            runCatching { workFolder.deleteRecursively() }
        }
    }

    /**
     * Combines Downtify's resilience layers:
     * - PR #770: Retries up to 4× when YouTube answers `"The page needs to be reloaded"` (5s, 10s, 15s, 20s)
     * - PR #714: Skips unreadable YouTube streams (`[format_id!='774']`, up to 3 alternative formats)
     * - EJS signature challenge solver fallback (`ejs:github`)
     * - SoundCloud search fallback + per-source attempt logging (PR #725)
     */
    private suspend fun downloadRawStreamWithResilience(
        processId: String,
        primaryTarget: String,
        fallbackQuery: String,
        outputTemplate: String,
        workFolder: File,
        cookiesFile: File?,
        attemptRecords: MutableList<SourceAttemptRecord>,
        onProgress: (Float) -> Unit
    ): File {
        val primaryAttempt = runCatching {
            runReadableYtDlpLoop(
                processId = processId,
                target = primaryTarget,
                outputTemplate = outputTemplate,
                workFolder = workFolder,
                cookiesFile = cookiesFile,
                useEjsSolver = false,
                onProgress = onProgress
            )
        }
        if (primaryAttempt.isSuccess) {
            attemptRecords += SourceAttemptRecord("YouTube Direct", "OK", "Flux audio vérifié")
            return primaryAttempt.getOrThrow()
        }
        attemptRecords += SourceAttemptRecord(
            "YouTube Direct",
            "FAILED",
            primaryAttempt.exceptionOrNull()?.message?.take(90) ?: "Échec extraction"
        )

        // Second attempt with Downtify's EJS signature challenge solver (`ejs:github`)
        cleanRawFiles(workFolder)
        val ejsAttempt = runCatching {
            runReadableYtDlpLoop(
                processId = processId,
                target = primaryTarget,
                outputTemplate = outputTemplate,
                workFolder = workFolder,
                cookiesFile = cookiesFile,
                useEjsSolver = true,
                onProgress = onProgress
            )
        }
        if (ejsAttempt.isSuccess) {
            attemptRecords += SourceAttemptRecord("YouTube EJS", "OK", "Débloqué via solveur EJS")
            return ejsAttempt.getOrThrow()
        }
        attemptRecords += SourceAttemptRecord(
            "YouTube EJS",
            "FAILED",
            ejsAttempt.exceptionOrNull()?.message?.take(90) ?: "Échec EJS"
        )

        // Third fallback: SoundCloud search
        cleanRawFiles(workFolder)
        val scAttempt = runCatching {
            runYtDlpDownload(
                processId = processId,
                target = fallbackQuery,
                formatSpec = "bestaudio/best",
                outputTemplate = outputTemplate,
                writeInfoJson = false,
                cookiesFile = null,
                useEjsSolver = false,
                onProgress = onProgress
            )
            val file = findDownloadedRawFile(workFolder) ?: error("Aucun résultat SoundCloud")
            val probe = AudioProcessor.probeAudioFile(file, ::runFfmpegWithOutput)
            if (!probe.isReadable) error("Flux SoundCloud illisible")
            file
        }
        if (scAttempt.isSuccess) {
            attemptRecords += SourceAttemptRecord("SoundCloud", "OK", "Flux de secours récupéré")
            return scAttempt.getOrThrow()
        }
        attemptRecords += SourceAttemptRecord(
            "SoundCloud",
            "FAILED",
            scAttempt.exceptionOrNull()?.message?.take(90) ?: "Introuvable sur SoundCloud"
        )

        throw (primaryAttempt.exceptionOrNull() ?: IllegalStateException("Flux audio introuvable sur toutes les sources"))
    }

    private suspend fun runReadableYtDlpLoop(
        processId: String,
        target: String,
        outputTemplate: String,
        workFolder: File,
        cookiesFile: File?,
        useEjsSolver: Boolean,
        onProgress: (Float) -> Unit
    ): File {
        var formatSpec = "bestaudio[ext=m4a]/bestaudio/best"
        val skippedFormats = mutableListOf<String>()
        var pageReloadRetries = 0

        while (true) {
            cleanRawFiles(workFolder)
            try {
                runYtDlpDownload(
                    processId = processId,
                    target = target,
                    formatSpec = formatSpec,
                    outputTemplate = outputTemplate,
                    writeInfoJson = true,
                    cookiesFile = cookiesFile,
                    useEjsSolver = useEjsSolver,
                    onProgress = onProgress
                )
                val rawFile = findDownloadedRawFile(workFolder) ?: error("Aucun flux audio reçu")
                val probed = AudioProcessor.probeAudioFile(rawFile, ::runFfmpegWithOutput)
                if (!probed.isReadable) {
                    val badFmt = readDownloadedFormatId(workFolder)
                    throw UnreadableStreamException(badFmt)
                }
                return rawFile
            } catch (bad: UnreadableStreamException) {
                // PR #714: Skip unreadable format_id (e.g. broken Opus 774) and retry up to 3 formats
                if (bad.formatId.isBlank() || bad.formatId in skippedFormats || skippedFormats.size >= UNREADABLE_FORMAT_RETRIES) {
                    throw bad
                }
                skippedFormats += bad.formatId
                formatSpec = excludeFormatFromSpec("bestaudio[ext=m4a]/bestaudio/best", skippedFormats)
            } catch (err: Exception) {
                // PR #770: Retry YouTube's transient "The page needs to be reloaded" up to 4× with growing wait
                if (isPageReloadError(err) && pageReloadRetries < PAGE_RELOAD_MAX_RETRIES && !canceledTaskIds.contains(processId)) {
                    pageReloadRetries++
                    delay(PAGE_RELOAD_BACKOFF_MS * pageReloadRetries)
                    continue
                }
                throw err
            }
        }
    }

    private fun readDownloadedFormatId(workFolder: File): String = runCatching {
        val infoFile = workFolder.listFiles()?.firstOrNull { it.name.endsWith(".info.json") } ?: return ""
        val txt = infoFile.readText()
        Regex(""""format_id"\s*:\s*"([^"]+)"""").find(txt)?.groupValues?.get(1).orEmpty()
    }.getOrDefault("")

    private fun cleanRawFiles(workFolder: File) {
        workFolder.listFiles()?.filter { it.name.startsWith("raw.") }?.forEach { it.delete() }
    }

    private fun runYtDlpDownload(
        processId: String,
        target: String,
        formatSpec: String,
        outputTemplate: String,
        writeInfoJson: Boolean,
        cookiesFile: File?,
        useEjsSolver: Boolean,
        onProgress: (Float) -> Unit
    ) {
        val req = YoutubeDLRequest(target).apply {
            addOption("-f", formatSpec)
            addOption("--no-playlist")
            addOption("--no-check-certificates")
            addOption("--concurrent-fragments", "4")
            addOption("--socket-timeout", "20")
            addOption("--retries", "2")
            if (writeInfoJson) {
                addOption("--write-info-json")
            }
            if (useEjsSolver) {
                addOption("--extractor-args", "youtube:player_client=tv,mweb,ios,android")
                addOption("--remote-components", "ejs:github")
            } else {
                addOption("--extractor-args", "youtube:player_client=ios,android,web_embedded,mweb,web")
            }
            addOption("-o", outputTemplate)
            if (cookiesFile != null && cookiesFile.exists()) {
                addOption("--cookies", cookiesFile.absolutePath)
            }
        }
        YoutubeDL.getInstance().execute(req, processId) { progress, _, _ ->
            if (progress >= 0f) onProgress(progress)
        }
    }

    private fun findDownloadedRawFile(folder: File): File? =
        folder.listFiles()
            ?.filter {
                it.isFile &&
                    it.name.startsWith("raw.") &&
                    !it.name.endsWith(".part") &&
                    !it.name.endsWith(".ytdl") &&
                    !it.name.endsWith(".json") &&
                    it.length() > 8_192L
            }
            ?.maxByOrNull { it.length() }

    private fun muxAndTagWithFfmpeg(
        rawInput: File,
        coverFile: File?,
        outputFile: File,
        format: AudioFormat,
        song: CatalogSong,
        plainLyrics: String,
        replayGain: ReplayGainMeasurement?
    ) {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val args = mutableListOf("-y", "-i", rawInput.absolutePath)
        val canAttachCover = coverFile != null && coverFile.exists() && format != AudioFormat.OPUS
        if (canAttachCover && coverFile != null) {
            args += listOf("-i", coverFile.absolutePath)
            args += listOf("-map", "0:a:0", "-map", "1:v:0")
        } else {
            args += listOf("-map", "0:a:0")
        }

        when (format) {
            AudioFormat.MP3 -> {
                args += listOf("-c:a", "libmp3lame", "-b:a", "320k", "-id3v2_version", "3")
                if (canAttachCover) {
                    args += listOf(
                        "-c:v", "mjpeg",
                        "-disposition:v:0", "attached_pic",
                        "-metadata:s:v", "title=Album cover",
                        "-metadata:s:v", "comment=Cover (front)"
                    )
                }
            }
            AudioFormat.M4A -> {
                val isAlreadyM4a = rawInput.extension.equals("m4a", ignoreCase = true)
                if (isAlreadyM4a) {
                    args += listOf("-c:a", "copy")
                } else {
                    args += listOf("-c:a", "aac", "-b:a", "256k")
                }
                if (canAttachCover) {
                    args += listOf("-c:v", "mjpeg", "-disposition:v:0", "attached_pic")
                }
            }
            AudioFormat.OPUS -> {
                args += listOf("-c:a", "libopus", "-b:a", "160k")
            }
            AudioFormat.FLAC -> {
                args += listOf("-c:a", "flac")
                if (canAttachCover) {
                    args += listOf("-c:v", "mjpeg", "-disposition:v:0", "attached_pic")
                }
            }
        }

        fun meta(k: String, v: String) {
            if (v.isNotBlank()) {
                args += listOf("-metadata", "$k=$v")
            }
        }

        meta("title", song.title)
        meta("artist", song.artistLine.ifBlank { song.primaryArtist })
        meta("album_artist", song.effectiveAlbumArtist)
        meta("album", song.albumName)
        if (song.trackNumber > 0) meta("track", song.trackNumber.toString())
        if (song.discNumber > 0) meta("disc", song.discNumber.toString())
        meta("date", song.releaseDate.ifBlank { song.releaseYear })
        meta("TSRC", song.isrc)
        meta("ISRC", song.isrc)
        if (plainLyrics.isNotBlank()) meta("lyrics", plainLyrics.take(8000))

        // ReplayGain 2.0 / RFC 7845 Opus R128 tags (`downtify/replaygain.py`, PR #752)
        if (replayGain != null) {
            args += replayGain.buildFfmpegMetadataArgs(format)
        }

        args += outputFile.absolutePath

        val (exitCode, _) = runFfmpegWithOutput(args)
        if (exitCode != 0 || !outputFile.exists() || outputFile.length() < 4096L) {
            if (canAttachCover) {
                muxAndTagWithFfmpeg(rawInput, null, outputFile, format, song, plainLyrics, replayGain)
                return
            }
            throw IllegalStateException("Échec de l'encodage FFmpeg (${format.extension})")
        }
    }

    fun runFfmpegWithOutput(argsWithoutBinary: List<String>): Pair<Int, String> {
        val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return -1 to "libffmpeg.so absent"
        val ffmpegLibDir = File(appContext.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
        return runCatching {
            val fullCmd = ArrayList<String>(argsWithoutBinary.size + 1).apply {
                add(ffmpegBin.absolutePath)
                addAll(argsWithoutBinary)
            }
            val pb = ProcessBuilder(fullCmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ffmpegLibDir.absolutePath
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor() to out
        }.getOrElse { -1 to (it.message ?: "ffmpeg error") }
    }

    private fun writeCleanJpegCover(rawBytes: ByteArray?, destFile: File): Boolean {
        if (rawBytes == null || rawBytes.size < 512) return false
        return runCatching {
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return false
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            destFile.writeBytes(out.toByteArray())
            destFile.exists() && destFile.length() > 512L
        }.getOrDefault(false)
    }

    private fun prepareCookiesFileIfConfigured(cookiesContent: String, folder: File): File? {
        val trimmed = cookiesContent.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            File(folder, "cookies.txt").apply {
                writeText(trimmed, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    /**
     * Port of PR #753: Reuses existing case-insensitive artist/album folders when exporting to Music/Loadtify.
     */
    private fun exportTrackToMediaStore(
        audioFile: File,
        lrcContent: String,
        song: CatalogSong,
        format: AudioFormat
    ): String {
        return runCatching {
            val desiredArtist = SongIdentity.sanitizeFileSegment(song.effectiveAlbumArtist, "Unknown Artist")
            val desiredAlbum = SongIdentity.sanitizeFileSegment(song.albumName.ifBlank { "Singles" }, "Singles")
            val baseFileName = SongIdentity.sanitizeFileSegment(
                "${song.artistLine.ifBlank { song.primaryArtist }} - ${song.title}",
                song.title
            )

            @Suppress("DEPRECATION")
            val publicRoot = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Loadtify")
            val existingArtistFolder = publicRoot.listFiles()
                ?.firstOrNull { it.isDirectory && it.name.equals(desiredArtist, ignoreCase = true) }
                ?.name ?: desiredArtist
            val existingAlbumFolder = File(publicRoot, existingArtistFolder).listFiles()
                ?.firstOrNull { it.isDirectory && it.name.equals(desiredAlbum, ignoreCase = true) }
                ?.name ?: desiredAlbum

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val relPath = "${Environment.DIRECTORY_MUSIC}/Loadtify/$existingArtistFolder/$existingAlbumFolder"
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$baseFileName.${format.extension}")
                    put(MediaStore.Audio.Media.MIME_TYPE, format.mimeType)
                    put(MediaStore.Audio.Media.TITLE, song.title)
                    put(MediaStore.Audio.Media.ARTIST, song.artistLine.ifBlank { song.primaryArtist })
                    put(MediaStore.Audio.Media.ALBUM, song.albumName.ifBlank { "Singles" })
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return ""
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(audioFile).use { it.copyTo(out) }
                }
                val doneValues = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                resolver.update(uri, doneValues, null, null)

                if (lrcContent.isNotBlank()) {
                    runCatching {
                        val lrcValues = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, "$baseFileName.lrc")
                            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                        }
                        val lrcUri = resolver.insert(MediaStore.Files.getContentUri("external"), lrcValues)
                        if (lrcUri != null) {
                            resolver.openOutputStream(lrcUri)?.use { it.write(lrcContent.toByteArray(Charsets.UTF_8)) }
                        }
                    }
                }
                uri.toString()
            } else {
                val targetDir = File(publicRoot, "$existingArtistFolder/$existingAlbumFolder").apply { mkdirs() }
                val dest = File(targetDir, "$baseFileName.${format.extension}")
                audioFile.copyTo(dest, overwrite = true)
                if (lrcContent.isNotBlank()) {
                    File(targetDir, "$baseFileName.lrc").writeText(lrcContent, Charsets.UTF_8)
                }
                dest.absolutePath
            }
        }.getOrDefault("")
    }

    suspend fun writePlaylistM3uFile(playlistId: Long): String = withContext(Dispatchers.IO) {
        val playlist = dao.getPlaylistById(playlistId) ?: return@withContext ""
        val tracks = dao.getOrderedTracksForPlaylist(playlistId)
        val safeName = SongIdentity.sanitizeFileSegment(playlist.name, "Playlist")
        val m3uFile = File(playlistsDir, "$safeName.m3u")

        val content = buildString {
            appendLine("#EXTM3U")
            appendLine("#PLAYLIST:${playlist.name}")
            for (t in tracks) {
                val sec = (t.durationMs / 1000L).toInt().coerceAtLeast(-1)
                appendLine("#EXTINF:$sec,${t.artist} - ${t.title}")
                val relAlbumArtist = SongIdentity.sanitizeFileSegment(t.albumArtist.ifBlank { t.artist }, "Unknown Artist")
                val relAlbum = SongIdentity.sanitizeFileSegment(t.album.ifBlank { "Singles" }, "Singles")
                val base = SongIdentity.sanitizeFileSegment("${t.artist} - ${t.title}", t.title)
                val ext = t.format.lowercase(Locale.US).ifBlank { "mp3" }
                appendLine("../$relAlbumArtist/$relAlbum/$base.$ext")
            }
        }
        runCatching {
            m3uFile.writeText(content, Charsets.UTF_8)
            dao.updatePlaylistM3uPath(playlistId, m3uFile.absolutePath)
        }
        m3uFile.absolutePath
    }

    suspend fun resolvePlayableStreamUri(song: CatalogSong): String? = withContext(Dispatchers.IO) {
        findExistingLocalTrack(song)?.let { local ->
            return@withContext File(local.filePath).toURI().toString()
        }

        ensureEngineReady()
        val settings = settingsStore.settingsFlow.first()
        val maxDurationSec = if (settings.maxTrackDurationMinutes > 0) {
            settings.maxTrackDurationMinutes * 60
        } else {
            MAX_SONG_SANITY_SECONDS
        }

        val videoId = song.youtubeVideoId.takeIf { it.length == 11 }
            ?: YouTubeMusicClient.findBestAudioMatch(song, maxDurationSec = maxDurationSec)?.videoId
            ?: ""

        if (videoId.length == 11) {
            val cached = streamCacheDir.listFiles()?.firstOrNull {
                it.name.startsWith("$videoId.") && !it.name.endsWith(".part") && it.length() > 16_384L
            }
            if (cached != null) {
                cached.setLastModified(System.currentTimeMillis())
                return@withContext cached.toURI().toString()
            }

            val cookiesFile = prepareCookiesFileIfConfigured(settings.youtubeCookies, streamCacheDir)
            val streamOut = File(streamCacheDir, "$videoId.%(ext)s").absolutePath
            val downloaded = runCatching {
                val req = YoutubeDLRequest("https://www.youtube.com/watch?v=$videoId").apply {
                    addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
                    addOption("--no-playlist")
                    addOption("--no-check-certificates")
                    addOption("--concurrent-fragments", "4")
                    addOption("--extractor-args", "youtube:player_client=ios,android,web_embedded,mweb,web")
                    addOption("-o", streamOut)
                    if (cookiesFile != null && cookiesFile.exists()) {
                        addOption("--cookies", cookiesFile.absolutePath)
                    }
                }
                YoutubeDL.getInstance().execute(req, "stream_$videoId") { _, _, _ -> }
                streamCacheDir.listFiles()?.firstOrNull {
                    it.name.startsWith("$videoId.") && !it.name.endsWith(".part") && it.length() > 16_384L
                }
            }.getOrNull()

            trimStreamCacheIfNeeded()
            if (downloaded != null) {
                return@withContext downloaded.toURI().toString()
            }
        }

        song.previewUrl.takeIf { it.startsWith("http") }
    }

    fun getStreamCacheBytes(): Long =
        streamCacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    suspend fun clearStreamCache(): Int = withContext(Dispatchers.IO) {
        val files = streamCacheDir.listFiles()?.filter { it.isFile }.orEmpty()
        var deleted = 0
        for (f in files) {
            if (f.delete()) deleted++
        }
        deleted
    }

    private fun trimStreamCacheIfNeeded(maxBytes: Long = 250L * 1024L * 1024L) {
        runCatching {
            val files = streamCacheDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() }.orEmpty()
            var total = files.sumOf { it.length() }
            for (f in files) {
                if (total <= maxBytes) break
                val len = f.length()
                if (f.delete()) total -= len
            }
        }
    }

    /**
     * Port of Downtify PR #746 (`downtify/broken_songs.py` + `BrokenSection.vue`):
     * Scans the entire local library for missing, truncated, or decode-corrupted audio files.
     */
    suspend fun scanBrokenLibraryTracks(
        onProgress: (checked: Int, total: Int) -> Unit = { _, _ -> }
    ): List<BrokenTrackReport> = withContext(Dispatchers.IO) {
        ensureEngineReady()
        val active = dao.getAllActiveTracks()
        val broken = mutableListOf<BrokenTrackReport>()
        active.forEachIndexed { idx, track ->
            val f = File(track.filePath)
            when {
                !f.exists() -> broken += BrokenTrackReport(track, "Fichier introuvable sur le stockage")
                f.length() < 4096L -> broken += BrokenTrackReport(track, "Fichier vide ou tronqué (${f.length()} octets)")
                else -> {
                    val ok = AudioProcessor.verifyFullAudioDecode(f, ::runFfmpegWithOutput)
                    if (!ok) {
                        broken += BrokenTrackReport(track, "Flux audio corrompu (échec du décodage FFmpeg)")
                    }
                }
            }
            onProgress(idx + 1, active.size)
        }
        broken
    }

    /**
     * Port of Downtify's `UpgradeView.vue` + `downtify/library_upgrade.py` + PR #752 (`replaygain` upgrade category):
     * Backfills missing synced lyrics, 1200px covers, and EBU R128 ReplayGain measurements on existing tracks.
     */
    suspend fun upgradeExistingLibrary(
        upgradeLyrics: Boolean,
        upgradeCovers: Boolean,
        upgradeReplayGain: Boolean,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): LibraryUpgradeSummary = withContext(Dispatchers.IO) {
        ensureEngineReady()
        val settings = settingsStore.settingsFlow.first()
        val active = dao.getAllActiveTracks().filter { File(it.filePath).exists() }
        var lyricsAdded = 0
        var coversAdded = 0
        var rgTagged = 0

        active.forEachIndexed { idx, track ->
            if (upgradeLyrics && track.syncedLyrics.isBlank() && track.plainLyrics.isBlank()) {
                val lyr = LyricsEngine.fetchLyricsForSong(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationSec = track.durationSec
                )
                if (!lyr.isEmpty) {
                    var lrcPath = track.lrcPath
                    if (settings.saveSyncedLrcSidecar && lyr.syncedLrc.isNotBlank()) {
                        val lf = File(lyricsDir, "${track.id}.lrc")
                        runCatching {
                            lf.writeText(lyr.syncedLrc, Charsets.UTF_8)
                            lrcPath = lf.absolutePath
                        }
                    }
                    dao.updateLyrics(track.id, lyr.syncedLrc, lyr.plainLyrics, lrcPath)
                    lyricsAdded++
                }
            }

            if (upgradeCovers && (track.coverPath.isBlank() || !File(track.coverPath).exists())) {
                val enriched = MetadataAndCoverEnricher.enrichSongAndFetchBestCover(
                    inputSong = track.toCatalogSong(),
                    ytmMatch = null,
                    preference = settings.artworkPreference
                )
                val cf = File(coversDir, "${track.id}.jpg")
                if (writeCleanJpegCover(enriched.coverBytes, cf)) {
                    dao.updateTrackCover(track.id, cf.absolutePath, enriched.coverUrl)
                    coversAdded++
                }
            }

            if (upgradeReplayGain && !track.hasReplayGain) {
                val rg = AudioProcessor.measureReplayGain(File(track.filePath), ::runFfmpegWithOutput)
                if (rg != null) {
                    // Rewrite container tags in-place safely via `.downtify-incoming` stream copy + update DB!
                    val srcFile = File(track.filePath)
                    val fmt = AudioFormat.fromName(track.format)
                    val tmpOut = File(incomingDir, "rg_${track.id}.${fmt.extension}")
                    val copyArgs = mutableListOf("-y", "-i", srcFile.absolutePath, "-map", "0", "-c", "copy")
                    copyArgs += rg.buildFfmpegMetadataArgs(fmt)
                    copyArgs += tmpOut.absolutePath
                    val (exitCode, _) = runFfmpegWithOutput(copyArgs)
                    if (exitCode == 0 && tmpOut.exists() && tmpOut.length() > 4096L) {
                        tmpOut.copyTo(srcFile, overwrite = true)
                    }
                    runCatching { tmpOut.delete() }
                    dao.updateTrackReplayGain(track.id, rg.integratedLufs, rg.trackGainDb, rg.trackPeakRatio)
                    rgTagged++
                }
            }

            onProgress(idx + 1, active.size)
        }

        LibraryUpgradeSummary(
            lyricsAdded = lyricsAdded,
            coversUpgraded = coversAdded,
            replayGainTagged = rgTagged
        )
    }

    suspend fun moveTrackToTrash(trackId: String) {
        dao.moveTrackToTrash(trackId)
    }

    suspend fun restoreTrackFromTrash(trackId: String) {
        dao.restoreTrackFromTrash(trackId)
    }

    suspend fun permanentlyDeleteTrack(trackId: String) = withContext(Dispatchers.IO) {
        val track = dao.getTrackById(trackId)
        if (track != null) {
            runCatching { File(track.filePath).delete() }
            if (track.coverPath.isNotBlank()) runCatching { File(track.coverPath).delete() }
            if (track.lrcPath.isNotBlank()) runCatching { File(track.lrcPath).delete() }
            dao.deleteTrackPermanently(trackId)
        }
    }

    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        val trashed = dao.getTrashTracksSnapshot()
        for (t in trashed) {
            permanentlyDeleteTrack(t.id)
        }
        trashed.size
    }

    companion object {
        private const val TAG = "DownloadManager"
        const val MAX_SONG_SANITY_SECONDS = 6 * 3600 // PR #705 `_MAX_SONG_SECONDS`
        const val UNREADABLE_FORMAT_RETRIES = 3 // PR #714
        const val PAGE_RELOAD_MAX_RETRIES = 4 // PR #770
        const val PAGE_RELOAD_BACKOFF_MS = 5_000L // PR #770
        const val STARTUP_DELAY_MS = 90_000L // PR #733
        const val DAILY_CHECK_MS = 24L * 3600L * 1000L // PR #733
        const val URGENT_CHECK_GAP_MS = 2L * 3600L * 1000L // PR #733

        fun isPageReloadError(exc: Throwable?): Boolean {
            var cur = exc
            while (cur != null) {
                if (cur.message?.lowercase(Locale.US)?.contains("page needs to be reloaded") == true) {
                    return true
                }
                cur = cur.cause
            }
            return false
        }

        fun excludeFormatFromSpec(baseSpec: String, skippedFormatIds: List<String>): String {
            if (skippedFormatIds.isEmpty()) return baseSpec
            val filters = skippedFormatIds.joinToString("") { "[format_id!='$it']" }
            return baseSpec.split("/").joinToString("/") { branch -> "${branch.trim()}$filters" }
        }
    }
}
