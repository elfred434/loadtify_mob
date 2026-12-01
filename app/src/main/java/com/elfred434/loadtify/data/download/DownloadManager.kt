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
import com.elfred434.loadtify.model.SongIdentity
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

data class BatchEnqueueSummary(
    val queuedNew: Int = 0,
    val linkedExisting: Int = 0,
    val attachedInFlight: Int = 0,
    val skippedAlreadyInLibrary: Int = 0
) {
    val zeroRedownloadCount: Int get() = linkedExisting + attachedInFlight + skippedAlreadyInLibrary
}

/**
 * Ground-up Kotlin port of Downtify v3.14.0's `downloader.py` + `download_queue.py` + `m3u.py` + `stream.py`.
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
    private val workerSemaphore = Semaphore(4)
    private val canceledTaskIds = ConcurrentHashMap.newKeySet<String>()

    // Maps in-flight taskId -> list of (playlistId, position) to link as soon as download completes
    private val extraPlaylistLinks = ConcurrentHashMap<String, CopyOnWriteArrayList<Pair<Long, Int>>>()

    @Volatile
    private var initialized = false

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused

    private val _engineStatus = MutableStateFlow("Initialisation yt-dlp…")
    val engineStatus: StateFlow<String> = _engineStatus

    val tracksDir: File by lazy { File(appContext.filesDir, "tracks").apply { mkdirs() } }
    val coversDir: File by lazy { File(appContext.filesDir, "covers").apply { mkdirs() } }
    val lyricsDir: File by lazy { File(appContext.filesDir, "lyrics").apply { mkdirs() } }
    val playlistsDir: File by lazy { File(appContext.filesDir, "playlists").apply { mkdirs() } }
    val streamCacheDir: File by lazy { File(appContext.cacheDir, "stream_cache").apply { mkdirs() } }
    private val workDir: File by lazy { File(appContext.cacheDir, "dl_work").apply { mkdirs() } }

    init {
        scope.launch {
            dao.resetInterruptedDownloads()
            importOrphanedLocalAudioFilesIfAny()
            ensureEngineReady()
            pumpQueue()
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

    suspend fun updateYtDlpNightly(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureEngineReady()
            _engineStatus.value = "Mise à jour yt-dlp Nightly…"
            val status = YoutubeDL.getInstance().updateYoutubeDL(
                appContext,
                YoutubeDL.UpdateChannel._NIGHTLY
            )
            val msg = if (status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                "yt-dlp est déjà à jour (Nightly)"
            } else {
                "yt-dlp mis à jour vers la dernière Nightly"
            }
            _engineStatus.value = msg
            msg
        }.onFailure {
            _engineStatus.value = "Échec mise à jour yt-dlp"
        }
    }

    /**
     * Imports any existing audio files in `filesDir/tracks/` (e.g. after an upgrade from Loadtify v2.7.x)
     * so users never lose previously downloaded music.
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
                        format = audioFile.extension.uppercase().ifBlank { "MP3" },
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

    /**
     * Port of Downtify's `LibrarySongs.find` + `skip_if_in_library`:
     * Checks whether `song` already exists locally on disk (`!inTrash` and `File(filePath).exists()`).
     */
    suspend fun findExistingLocalTrack(song: CatalogSong): TrackEntity? = withContext(Dispatchers.IO) {
        val activeTracks = dao.getAllActiveTracks().filter { File(it.filePath).exists() }
        matchInTrackList(activeTracks, song)
    }

    fun matchInTrackList(tracks: List<TrackEntity>, song: CatalogSong): TrackEntity? {
        val spId = song.spotifyId.ifBlank { SongIdentity.extractSpotifyTrackId(song.sourceUrl) }
        val ytId = song.youtubeVideoId.ifBlank { SongIdentity.extractYoutubeVideoId(song.sourceUrl) }
        val isrc = SongIdentity.normalizeIsrc(song.isrc)
        val key = song.songKey

        // 1. Exact Spotify catalog ID match
        if (spId.isNotBlank()) {
            tracks.firstOrNull { it.spotifyId == spId }?.let { return it }
        }
        // 2. Exact YouTube video ID match
        if (ytId.isNotBlank()) {
            tracks.firstOrNull { it.youtubeId == ytId }?.let { return it }
        }
        // 3. Exact sourceUrl match
        if (song.sourceUrl.isNotBlank()) {
            tracks.firstOrNull { it.sourceUrl.equals(song.sourceUrl, ignoreCase = true) }?.let { return it }
        }
        // 4. Canonical ISRC or SongKey + duration proximity match (`downtify/library_songs.py`)
        return tracks.firstOrNull { existing ->
            SongIdentity.isSameRecording(
                spotifyIdA = spId,
                spotifyIdB = existing.spotifyId,
                isrcA = isrc,
                isrcB = existing.isrc,
                youtubeIdA = ytId,
                youtubeIdB = existing.youtubeId,
                songKeyA = key,
                songKeyB = existing.songKey.ifBlank { SongIdentity.buildKey(existing.artist, existing.title) },
                durationSecA = song.durationSec,
                durationSecB = existing.durationSec
            )
        }
    }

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

    /**
     * Enqueues a single track or links it immediately if already downloaded locally.
     */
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
     * Port of Downtify's `POST /api/download/batch` + `skip_if_in_library` + batch deduplication:
     * - Existing songs in the local library are NEVER re-downloaded: they are linked straight into
     *   `targetPlaylistId` at their exact order position and the `.m3u` file is updated!
     * - Duplicate songs inside the same playlist batch (e.g. `Raya - Slowed` #4 & #5 in `'Moi'`)
     *   are queued ONCE!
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

            // 1. Check existing downloaded library first (Zero Redownload!)
            if (!forceRedownload && replaceExistingTrackId.isBlank()) {
                val existing = matchInTrackList(activeLibrary, song)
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
                    // Upgrade missing album metadata on existing track if new source provides it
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

            // 2. Check active queue OR earlier item in this very same batch (deduplicates #4/#5 Raya - Slowed!)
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
                replaceExistingTrackId = replaceExistingTrackId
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

    fun pauseQueue() {
        _isPaused.value = true
    }

    fun resumeQueue() {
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

    fun retryTask(taskId: String, customAudioOverride: String = "") {
        canceledTaskIds.remove(taskId)
        scope.launch {
            val existing = dao.getQueueTaskById(taskId) ?: return@launch
            dao.retryQueueTask(
                taskId = taskId,
                audioOverride = customAudioOverride.trim().ifBlank { existing.audioOverride }
            )
            pumpQueue()
        }
    }

    fun retryAllFailed() {
        scope.launch {
            dao.retryAllFailedTasks()
            pumpQueue()
        }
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
            val claimed = workerSemaphore.withPermit {
                val task = claimMutex.withLock {
                    if (_isPaused.value) return@withLock null
                    val next = dao.nextQueuedTask() ?: return@withLock null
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
        try {
            ensureEngineReady()
            val settings = settingsStore.settingsFlow.first()
            val targetFormat = AudioFormat.fromName(task.format)
            val maxDurationSec = settings.maxTrackDurationMinutes * 60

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

            // Step 1: Resolve exact audio target URL (`audioOverride` / YTM InnerTube / SoundCloud / ytsearch)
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
                        "https://www.youtube.com/watch?v=${matchedYtm.videoId}"
                    } else {
                        "ytsearch2:${baseSong.artistLine} - ${baseSong.title} audio"
                    }
                }
            }

            if (canceledTaskIds.contains(task.taskId)) return

            dao.updateQueueTaskProgress(task.taskId, TaskState.DOWNLOADING, 0.12f, "Téléchargement & métadonnées HD…")

            // Step 2: Run Audio Stream Download + 1200px Release Cover/Album Enrichment + Synced LRC concurrently!
            val rawOutTemplate = File(workFolder, "raw.%(ext)s").absolutePath
            val cookiesFile = prepareCookiesFileIfConfigured(settings.youtubeCookies, workFolder)

            val (enrichedMeta, lyricsPayload, rawAudioFile) = coroutineScope {
                val metaDef = async(Dispatchers.IO) {
                    if (task.compileAsAlbumName.isNotBlank()) {
                        // "Download as album" mode preserves the compilation album name while still fetching individual song cover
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
                    downloadRawStreamWithFallback(
                        processId = task.taskId,
                        primaryTarget = downloadTarget,
                        fallbackQuery = "scsearch1:${baseSong.artistLine} ${baseSong.title}",
                        outputTemplate = rawOutTemplate,
                        workFolder = workFolder,
                        cookiesFile = cookiesFile
                    ) { pct ->
                        val mapped = (0.14f + (pct.coerceIn(0f, 100f) / 100f) * 0.68f).coerceIn(0.14f, 0.82f)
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

            // Step 3: Probe actual duration & enforce Downtify's `MAX_TRACK_DURATION_SECONDS` guard
            val probedDurationMs = probeAudioDurationMs(rawAudioFile)
            if (maxDurationSec > 0 && probedDurationMs > maxDurationSec * 1000L && task.audioOverride.isBlank()) {
                throw IllegalStateException(
                    "Piste refusée (${probedDurationMs / 60000} min > limite de ${settings.maxTrackDurationMinutes} min dans Paramètres)."
                )
            }

            dao.updateQueueTaskProgress(task.taskId, TaskState.DOWNLOADING, 0.88f, "Encodage FFmpeg & tags 1200px…")

            // Step 4: Prepare normalized JPEG cover file (for FFmpeg attached_pic + local library cache)
            val trackId = task.replaceExistingTrackId.ifBlank { UUID.randomUUID().toString() }
            val coverFile = File(coversDir, "$trackId.jpg")
            val hasCoverFile = writeCleanJpegCover(enrichedMeta.coverBytes, coverFile)

            // Step 5: Single-pass FFmpeg audio conversion + full ID3v2.3 / MP4 / Vorbis / FLAC tags + embedded cover
            val finalSong = enrichedMeta.song
            val finalAudioFile = File(tracksDir, "$trackId.${targetFormat.extension}")
            muxAndTagWithFfmpeg(
                rawInput = rawAudioFile,
                coverFile = coverFile.takeIf { hasCoverFile },
                outputFile = finalAudioFile,
                format = targetFormat,
                song = finalSong,
                plainLyrics = lyricsPayload.plainLyrics.ifBlank { lyricsPayload.syncedLrc }
            )

            // Step 6: Save synced `.lrc` sidecar if available
            var savedLrcPath = ""
            if (settings.saveSyncedLrcSidecar && lyricsPayload.syncedLrc.isNotBlank()) {
                val lrcFile = File(lyricsDir, "$trackId.lrc")
                runCatching {
                    lrcFile.writeText(lyricsPayload.syncedLrc, Charsets.UTF_8)
                    savedLrcPath = lrcFile.absolutePath
                }
            }

            // Step 7: Export organized `{AlbumArtist}/{Album}/{Artists} - {Title}.{ext}` to public Music/Loadtify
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

            val previousTrack = if (task.replaceExistingTrackId.isNotBlank()) {
                dao.getTrackById(task.replaceExistingTrackId)
            } else {
                null
            }
            if (previousTrack != null && previousTrack.filePath != finalAudioFile.absolutePath) {
                runCatching { File(previousTrack.filePath).delete() }
            }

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
                bitrateKbps = targetFormat.targetBitrateKbps,
                fileSizeBytes = finalAudioFile.length(),
                syncedLyrics = lyricsPayload.syncedLrc,
                plainLyrics = lyricsPayload.plainLyrics,
                sourceUrl = finalSong.sourceUrl,
                liked = previousTrack?.liked ?: false,
                playCount = previousTrack?.playCount ?: 0,
                inTrash = false
            )
            dao.upsertTrack(trackEntity)

            // Step 8: Link into target playlist(s) at exact positions + update `.m3u`!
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
                detail = "Terminé (${targetFormat.extension.uppercase()})",
                resultTrackId = trackId
            )
        } catch (e: Exception) {
            if (canceledTaskIds.remove(task.taskId)) {
                dao.updateQueueTaskProgress(task.taskId, TaskState.CANCELED, 0f, "Annulé")
            } else {
                Log.e(TAG, "Download failed for ${task.title}", e)
                dao.updateQueueTaskProgress(
                    taskId = task.taskId,
                    status = TaskState.FAILED,
                    progress = 0f,
                    detail = "Échec",
                    error = e.message?.take(220) ?: "Erreur d'extraction audio"
                )
            }
        } finally {
            extraPlaylistLinks.remove(task.taskId)
            runCatching { workFolder.deleteRecursively() }
        }
    }

    private fun downloadRawStreamWithFallback(
        processId: String,
        primaryTarget: String,
        fallbackQuery: String,
        outputTemplate: String,
        workFolder: File,
        cookiesFile: File?,
        onProgress: (Float) -> Unit
    ): File {
        val primaryAttempt = runCatching {
            runYtDlpDownload(processId, primaryTarget, outputTemplate, cookiesFile, useEjsSolver = false, onProgress = onProgress)
            findDownloadedRawFile(workFolder) ?: error("Aucun flux audio reçu")
        }
        if (primaryAttempt.isSuccess) return primaryAttempt.getOrThrow()

        // Second attempt with Downtify's EJS signature challenge solver (`ejs:github`)
        workFolder.listFiles()?.filter { it.name.startsWith("raw.") }?.forEach { it.delete() }
        val ejsAttempt = runCatching {
            runYtDlpDownload(processId, primaryTarget, outputTemplate, cookiesFile, useEjsSolver = true, onProgress = onProgress)
            findDownloadedRawFile(workFolder) ?: error("Aucun flux audio reçu (EJS)")
        }
        if (ejsAttempt.isSuccess) return ejsAttempt.getOrThrow()

        // Fallback to SoundCloud search if YouTube blocked or age-gated without cookies
        workFolder.listFiles()?.filter { it.name.startsWith("raw.") }?.forEach { it.delete() }
        runYtDlpDownload(processId, fallbackQuery, outputTemplate, cookiesFile = null, useEjsSolver = false, onProgress = onProgress)
        return findDownloadedRawFile(workFolder)
            ?: throw (primaryAttempt.exceptionOrNull() ?: IllegalStateException("Flux audio introuvable"))
    }

    private fun runYtDlpDownload(
        processId: String,
        target: String,
        outputTemplate: String,
        cookiesFile: File?,
        useEjsSolver: Boolean,
        onProgress: (Float) -> Unit
    ) {
        val req = YoutubeDLRequest(target).apply {
            addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            addOption("--no-playlist")
            addOption("--no-check-certificates")
            addOption("--concurrent-fragments", "4")
            addOption("--socket-timeout", "20")
            addOption("--retries", "2")
            // Downtify v3.14.0 `_DEFAULT_YT_PLAYER_CLIENTS` anti-bot cascade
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
                    it.length() > 8_192L
            }
            ?.maxByOrNull { it.length() }

    private fun muxAndTagWithFfmpeg(
        rawInput: File,
        coverFile: File?,
        outputFile: File,
        format: AudioFormat,
        song: CatalogSong,
        plainLyrics: String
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

        args += outputFile.absolutePath

        val ok = runFfmpegBinary(args)
        if (!ok || !outputFile.exists() || outputFile.length() < 4096L) {
            // Fallback without cover attachment if FFmpeg container muxing rejected unusual cover
            if (canAttachCover) {
                muxAndTagWithFfmpeg(rawInput, null, outputFile, format, song, plainLyrics)
                return
            }
            throw IllegalStateException("Échec de l'encodage FFmpeg (${format.extension})")
        }
    }

    private fun runFfmpegBinary(argsWithoutBinary: List<String>): Boolean {
        val ffmpegBin = File(appContext.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) return false
        val ffmpegLibDir = File(appContext.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr/lib")
        return runCatching {
            val fullCmd = ArrayList<String>(argsWithoutBinary.size + 1).apply {
                add(ffmpegBin.absolutePath)
                addAll(argsWithoutBinary)
            }
            val pb = ProcessBuilder(fullCmd).redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = ffmpegLibDir.absolutePath
            val proc = pb.start()
            proc.inputStream.bufferedReader().use { it.readText() }
            proc.waitFor() == 0
        }.getOrDefault(false)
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

    private fun probeAudioDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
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
     * Port of Downtify's `{AlbumArtist}/{Album}/{Artists} - {Title}.{ext}` folder layout in Android's Music folder.
     */
    private fun exportTrackToMediaStore(
        audioFile: File,
        lrcContent: String,
        song: CatalogSong,
        format: AudioFormat
    ): String {
        return runCatching {
            val albumArtistFolder = SongIdentity.sanitizeFileSegment(song.effectiveAlbumArtist, "Unknown Artist")
            val albumFolder = SongIdentity.sanitizeFileSegment(
                song.albumName.ifBlank { "Singles" },
                "Singles"
            )
            val baseFileName = SongIdentity.sanitizeFileSegment(
                "${song.artistLine.ifBlank { song.primaryArtist }} - ${song.title}",
                song.title
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = appContext.contentResolver
                val relPath = "${Environment.DIRECTORY_MUSIC}/Loadtify/$albumArtistFolder/$albumFolder"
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
                @Suppress("DEPRECATION")
                val targetDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "Loadtify/$albumArtistFolder/$albumFolder"
                ).apply { mkdirs() }
                val dest = File(targetDir, "$baseFileName.${format.extension}")
                audioFile.copyTo(dest, overwrite = true)
                if (lrcContent.isNotBlank()) {
                    File(targetDir, "$baseFileName.lrc").writeText(lrcContent, Charsets.UTF_8)
                }
                dest.absolutePath
            }
        }.getOrDefault("")
    }

    /**
     * Port of Downtify's `downtify/m3u.py`: writes `/Playlists/{Name}.m3u` with `#EXTM3U` & `#EXTINF`.
     */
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
                val ext = t.format.lowercase().ifBlank { "mp3" }
                appendLine("../$relAlbumArtist/$relAlbum/$base.$ext")
            }
        }
        runCatching {
            m3uFile.writeText(content, Charsets.UTF_8)
            dao.updatePlaylistM3uPath(playlistId, m3uFile.absolutePath)
        }
        m3uFile.absolutePath
    }

    /**
     * Port of Downtify's `downtify/stream.py` (`StreamCache`):
     * Streams any un-downloaded catalog song in full by caching a lightweight M4A stream in `streamCacheDir`,
     * with instant fallback to `song.previewUrl` if YouTube cannot be reached.
     */
    suspend fun resolvePlayableStreamUri(song: CatalogSong): String? = withContext(Dispatchers.IO) {
        // 1. If already in local library, play local file immediately!
        findExistingLocalTrack(song)?.let { local ->
            return@withContext File(local.filePath).toURI().toString()
        }

        ensureEngineReady()
        val settings = settingsStore.settingsFlow.first()
        val maxDurationSec = settings.maxTrackDurationMinutes * 60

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

            // Download once into streamCacheDir (just like Downtify's StreamCache!)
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

        // Fallback to 30s preview URL (Spotify / Deezer) if available
        song.previewUrl.takeIf { it.startsWith("http") }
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
    }
}
