package com.elfred434.loadtify.data.download

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.R
import com.elfred434.loadtify.data.local.AppDatabase
import com.elfred434.loadtify.data.local.DownloadStatus
import com.elfred434.loadtify.data.local.DownloadTaskEntity
import com.elfred434.loadtify.data.local.SettingsStore
import com.elfred434.loadtify.data.local.TrackEntity
import com.elfred434.loadtify.data.remote.HttpClients
import com.elfred434.loadtify.data.remote.ItunesCoverClient
import com.elfred434.loadtify.data.remote.LrcLibClient
import com.elfred434.loadtify.data.remote.SpotifyResolver
import com.elfred434.loadtify.model.AudioFormat
import com.elfred434.loadtify.model.ResolvedTrack
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Standalone on-device download, multi-strategy resilient audio extraction,
 * FFmpeg metadata/cover tagging and LRCLIB lyrics enrichment engine.
 */
class DownloadEngine(
    private val appContext: Context,
    private val db: AppDatabase,
    private val settingsStore: SettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workerMutex = Mutex()
    private val initMutex = Mutex()
    private val activeSubProcesses = ConcurrentHashMap<String, String>()
    private val canceledTasks = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var engineReady = false

    private val _ytDlpVersion = MutableStateFlow("Initialisation…")
    val ytDlpVersion: StateFlow<String> = _ytDlpVersion

    private val dao get() = db.libraryDao()

    val ytdlpCacheDir: File
        get() = File(appContext.cacheDir, "ytdlp_cache").apply { mkdirs() }

    init {
        scope.launch {
            dao.resetInterruptedDownloads()
            runCatching { repairAnyPlaylistCoversInLibrary() }
            runCatching { ensureInitialized() }
            processQueue()
            // Background auto-update check every 24h so YouTube changes never break extraction
            maybeAutoUpdateYtDlpInBackground()
        }
    }

    suspend fun ensureInitialized() = initMutex.withLock {
        if (engineReady) return@withLock
        withContext(Dispatchers.IO) {
            val baseDir = File(appContext.noBackupFilesDir, YoutubeDL.baseName).apply { mkdirs() }
            val stampFile = File(baseDir, "apk_build_stamp.txt")
            val currentStamp = "${BuildConfig.VERSION_CODE}"
            val previousStamp = runCatching { stampFile.readText().trim() }.getOrDefault("")

            // Always overwrite stale cached yt-dlp (e.g. 2025.11.12 from older installs)
            // whenever the APK versionCode increases.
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

            val liveVersion = runCatching {
                YoutubeDL.getInstance()
                    .execute(YoutubeDLRequest(emptyList()).addOption("--version"))
                    .out.trim().lineSequence().firstOrNull()?.trim()
            }.getOrNull()

            _ytDlpVersion.value = liveVersion?.takeIf { it.isNotBlank() }
                ?: YoutubeDL.getInstance().version(appContext)
                ?: "2026.11+"
        }
    }

    private fun maybeAutoUpdateYtDlpInBackground() {
        scope.launch {
            runCatching {
                val marker = File(appContext.noBackupFilesDir, "ytdlp_last_nightly_check.txt")
                val lastCheck = runCatching { marker.readText().trim().toLong() }.getOrDefault(0L)
                val now = System.currentTimeMillis()
                if (now - lastCheck > 24L * 3600L * 1000L) {
                    marker.writeText(now.toString())
                    updateExtractorEngine()
                }
            }
        }
    }

    suspend fun updateExtractorEngine(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val status = YoutubeDL.getInstance().updateYoutubeDL(
                appContext,
                YoutubeDL.UpdateChannel.NIGHTLY
            )
            val ver = runCatching {
                YoutubeDL.getInstance()
                    .execute(YoutubeDLRequest(emptyList()).addOption("--version"))
                    .out.trim().lineSequence().firstOrNull()?.trim()
            }.getOrNull() ?: YoutubeDL.getInstance().version(appContext) ?: "À jour"

            _ytDlpVersion.value = ver
            if (status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                "Moteur yt-dlp déjà à jour ($ver)"
            } else {
                "Moteur yt-dlp mis à jour vers $ver"
            }
        }
    }

    suspend fun enqueueTrack(track: ResolvedTrack): String {
        val settings = settingsStore.settingsFlow.first()
        val taskId = UUID.randomUUID().toString()
        val cleanCover = if (SpotifyResolver.isPlaylistOrMosaicCoverUrl(track.coverUrl)) "" else track.coverUrl
        val entity = DownloadTaskEntity(
            taskId = taskId,
            title = track.title,
            artist = track.artist,
            // Keep blank if unknown so executeTask resolves the real album before tagging
            album = track.album,
            albumArtist = track.albumArtist.ifBlank { track.artist },
            coverUrl = cleanCover,
            durationSec = track.durationSec,
            trackNumber = track.trackNumber,
            releaseYear = track.releaseYear,
            explicit = track.explicit,
            source = track.source,
            sourceUrl = track.sourceUrl,
            directMediaUrl = track.directMediaUrl,
            format = settings.audioFormat.id
        )
        dao.upsertTask(entity)
        scope.launch { processQueue() }
        return taskId
    }

    suspend fun enqueueCollection(
        tracks: List<ResolvedTrack>,
        asAlbumName: String? = null,
        asAlbumCoverUrl: String? = null
    ): Int {
        val settings = settingsStore.settingsFlow.first()
        var count = 0
        for ((index, track) in tracks.withIndex()) {
            val existing = dao.findExistingTrack(track.title, track.artist)
            if (existing != null && File(existing.filePath).exists()) continue
            val taskId = UUID.randomUUID().toString()
            val isAsAlbum = !asAlbumName.isNullOrBlank()
            val cleanCover = when {
                isAsAlbum && !asAlbumCoverUrl.isNullOrBlank() -> asAlbumCoverUrl
                SpotifyResolver.isPlaylistOrMosaicCoverUrl(track.coverUrl) -> ""
                else -> track.coverUrl
            }
            dao.upsertTask(
                DownloadTaskEntity(
                    taskId = taskId,
                    title = track.title,
                    artist = track.artist,
                    album = if (isAsAlbum) asAlbumName!! else track.album,
                    albumArtist = if (isAsAlbum) "Various Artists" else track.albumArtist.ifBlank { track.artist },
                    coverUrl = cleanCover,
                    durationSec = track.durationSec,
                    trackNumber = if (isAsAlbum) index + 1 else track.trackNumber,
                    releaseYear = track.releaseYear,
                    explicit = track.explicit,
                    source = track.source,
                    sourceUrl = track.sourceUrl,
                    directMediaUrl = track.directMediaUrl,
                    format = settings.audioFormat.id
                )
            )
            count++
        }
        if (count > 0) {
            scope.launch { processQueue() }
        }
        return count
    }

    fun cancelTask(taskId: String) {
        canceledTasks.add(taskId)
        scope.launch {
            activeSubProcesses[taskId]?.let { procId ->
                YoutubeDL.getInstance().destroyProcessById(procId)
            }
            YoutubeDL.getInstance().destroyProcessById(taskId)
            dao.updateTaskProgress(taskId, DownloadStatus.CANCELED, 0f, "Annulé")
        }
    }

    fun retryTask(taskId: String) {
        canceledTasks.remove(taskId)
        scope.launch {
            dao.updateTaskProgress(taskId, DownloadStatus.QUEUED, 0f, "En attente…")
            processQueue()
        }
    }

    fun retryAllFailed() {
        scope.launch {
            val current = dao.observeDownloadTasks().first()
            current.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED }
                .forEach { t ->
                    canceledTasks.remove(t.taskId)
                    dao.updateTaskProgress(t.taskId, DownloadStatus.QUEUED, 0f, "En attente…")
                }
            processQueue()
        }
    }

    private suspend fun processQueue() {
        if (!workerMutex.tryLock()) return
        try {
            ensureInitialized()
            while (true) {
                val task = dao.nextQueuedTask() ?: break
                executeTask(task)
            }
        } catch (_: Exception) {
        } finally {
            workerMutex.unlock()
        }
    }

    private data class ExtractionAttempt(
        val label: String,
        val url: String,
        val extraArgs: List<Pair<String, String?>> = emptyList()
    )

    private suspend fun executeTask(task: DownloadTaskEntity) {
        val format = AudioFormat.fromId(task.format)
        val settings = settingsStore.settingsFlow.first()
        canceledTasks.remove(task.taskId)

        val stagingDir = File(appContext.cacheDir, "dl_stage/${task.taskId}").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            dao.updateTaskProgress(
                task.taskId,
                DownloadStatus.DOWNLOADING,
                4f,
                "Recherche de la meilleure source audio…"
            )

            val attempts = buildExtractionPlan(task)
            var rawAudio: File? = null
            var lastError: Throwable? = null

            for ((idx, attempt) in attempts.withIndex()) {
                if (task.taskId in canceledTasks) {
                    throw YoutubeDL.CanceledException()
                }

                // Clean staging dir before each attempt
                stagingDir.listFiles()?.forEach { it.deleteRecursively() }

                dao.updateTaskProgress(
                    task.taskId,
                    DownloadStatus.DOWNLOADING,
                    10f,
                    "${attempt.label} (${format.extension.uppercase()})…"
                )

                val procId = "${task.taskId}_$idx"
                activeSubProcesses[task.taskId] = procId

                val attemptResult = runCatching {
                    val outputTemplate = File(stagingDir, "raw.%(ext)s").absolutePath
                    val request = YoutubeDLRequest(attempt.url).apply {
                        addOption("-f", "bestaudio/best")
                        addOption("--no-playlist")
                        addOption("--no-check-certificates")
                        addOption("--geo-bypass")
                        addOption("--retries", "8")
                        addOption("--fragment-retries", "8")
                        addOption("--extractor-retries", "3")
                        addOption("--socket-timeout", "30")
                        addOption("--cache-dir", ytdlpCacheDir.absolutePath)
                        addOption("--remote-components", "ejs:github")
                        addOption("-x")
                        addOption("--audio-format", format.ytdlpFormat)
                        addOption("--audio-quality", format.qualityArg)
                        addOption("-o", outputTemplate)
                        for ((opt, value) in attempt.extraArgs) {
                            if (value == null) addOption(opt) else addOption(opt, value)
                        }
                    }

                    YoutubeDL.getInstance().execute(request, procId) { progress, eta, _ ->
                        val clamped = progress.coerceIn(0f, 100f)
                        val scaled = 12f + (clamped * 0.72f)
                        val etaText = if (eta > 0) " (${eta}s)" else ""
                        scope.launch {
                            if (task.taskId !in canceledTasks) {
                                dao.updateTaskProgress(
                                    task.taskId,
                                    DownloadStatus.DOWNLOADING,
                                    scaled,
                                    "${attempt.label} : ${clamped.toInt()}%$etaText"
                                )
                            }
                        }
                    }

                    stagingDir.listFiles()
                        ?.firstOrNull {
                            it.isFile && it.length() > 1024L &&
                                !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
                        }
                        ?: throw IllegalStateException("Fichier audio vide ou absent")
                }

                activeSubProcesses.remove(task.taskId)

                if (attemptResult.isSuccess) {
                    rawAudio = attemptResult.getOrThrow()
                    break
                } else {
                    val err = attemptResult.exceptionOrNull()
                    if (err is YoutubeDL.CanceledException || task.taskId in canceledTasks) {
                        throw YoutubeDL.CanceledException()
                    }
                    lastError = err
                }
            }

            val verifiedAudio = rawAudio ?: throw (lastError
                ?: IllegalStateException("Aucune source audio disponible pour ce titre"))

            dao.updateTaskProgress(
                task.taskId,
                DownloadStatus.DOWNLOADING,
                86f,
                "Résolution de la pochette officielle & de l'album…"
            )

            // Resolve the song's genuine individual cover art & album (never playlist art!)
            val enrichedTask = enrichTaskArtworkAndRelease(task)

            dao.updateTaskProgress(
                task.taskId,
                DownloadStatus.DOWNLOADING,
                91f,
                "Intégration de la pochette et des tags…"
            )

            val trackId = "trk_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val coversDir = File(appContext.filesDir, "covers").apply { mkdirs() }
            val musicDir = File(appContext.filesDir, "music").apply { mkdirs() }

            val targetCoverFile = File(coversDir, "$trackId.jpg")
            val coverFile = downloadCoverIfAvailable(enrichedTask.coverUrl, targetCoverFile)
                ?: if (enrichedTask.coverUrl != task.coverUrl && task.coverUrl.isNotBlank() &&
                    !SpotifyResolver.isPlaylistOrMosaicCoverUrl(task.coverUrl)
                ) {
                    downloadCoverIfAvailable(task.coverUrl, targetCoverFile)
                } else null

            val lyrics = if (settings.autoFetchLyrics) {
                LrcLibClient.fetchLyrics(
                    title = enrichedTask.title,
                    artist = enrichedTask.artist,
                    album = enrichedTask.album,
                    durationSec = enrichedTask.durationSec
                )
            } else {
                com.elfred434.loadtify.data.remote.LyricsPayload()
            }

            val safeBaseName = sanitizeFileName("${enrichedTask.artist} - ${enrichedTask.title}")
            val finalFile = File(musicDir, "$safeBaseName (${trackId.takeLast(6)}).${format.extension}")

            remuxWithMetadataAndCover(
                inputAudio = verifiedAudio,
                coverFile = coverFile,
                outputAudio = finalFile,
                format = format,
                task = enrichedTask,
                lyricsText = lyrics.synced.ifBlank { lyrics.plain }
            )

            if (lyrics.synced.isNotBlank()) {
                val lrcSidecar = File(musicDir, finalFile.nameWithoutExtension + ".lrc")
                runCatching { lrcSidecar.writeText(lyrics.synced) }
            }

            val publicUri = if (settings.exportToPublicMusic) {
                exportToPublicMusicFolder(finalFile, enrichedTask, format)
            } else {
                ""
            }

            val actualDuration = if (enrichedTask.durationSec > 0) {
                enrichedTask.durationSec
            } else {
                probeDurationSec(finalFile)
            }

            val trackEntity = TrackEntity(
                id = trackId,
                title = enrichedTask.title,
                artist = enrichedTask.artist,
                album = enrichedTask.album.ifBlank { enrichedTask.title },
                albumArtist = enrichedTask.albumArtist.ifBlank { enrichedTask.artist },
                durationSec = actualDuration,
                trackNumber = enrichedTask.trackNumber,
                releaseYear = enrichedTask.releaseYear,
                format = format.extension,
                filePath = finalFile.absolutePath,
                publicUri = publicUri,
                coverPath = coverFile?.absolutePath.orEmpty(),
                coverUrl = enrichedTask.coverUrl,
                explicit = enrichedTask.explicit,
                syncedLyrics = lyrics.synced,
                plainLyrics = lyrics.plain,
                sourceUrl = enrichedTask.sourceUrl
            )

            dao.upsertTrack(trackEntity)
            dao.markTaskCompleted(task.taskId, trackId, "Terminé (${format.extension.uppercase()})")
        } catch (_: YoutubeDL.CanceledException) {
            dao.updateTaskProgress(task.taskId, DownloadStatus.CANCELED, 0f, "Annulé")
        } catch (e: Exception) {
            val cleanMsg = formatReadableError(e.message)
            dao.updateTaskProgress(task.taskId, DownloadStatus.FAILED, 0f, cleanMsg)
        } finally {
            activeSubProcesses.remove(task.taskId)
            canceledTasks.remove(task.taskId)
            stagingDir.deleteRecursively()
        }
    }

    /**
     * Builds a resilient multi-attempt extraction cascade:
     * 1. Primary YouTube Audio (JS-solved default clients + QuickJS + ejs:github)
     * 2. Downtify multi-client fallback (ios,android,web_embedded,mweb,web,tv + IPv4)
     * 3. Alternative YouTube candidate (avoids age-gated / region-blocked uploads)
     * 4. Full-length SoundCloud fallback (>45s, skips 30s Go+ previews)
     */
    private fun buildExtractionPlan(task: DownloadTaskEntity): List<ExtractionAttempt> {
        val plan = mutableListOf<ExtractionAttempt>()
        val downtifyClients = "youtube:player_client=ios,android,web_embedded,mweb,web,tv"

        if (task.directMediaUrl.isNotBlank()) {
            plan.add(
                ExtractionAttempt(
                    label = "Téléchargement direct",
                    url = task.directMediaUrl
                )
            )
            plan.add(
                ExtractionAttempt(
                    label = "Téléchargement (mode compatibilité IPv4)",
                    url = task.directMediaUrl,
                    extraArgs = listOf(
                        "--extractor-args" to downtifyClients,
                        "--force-ipv4" to null
                    )
                )
            )
            return plan
        }

        val ytCandidates = findRankedYoutubeCandidates(
            artist = task.artist,
            title = task.title,
            expectedDurationSec = task.durationSec
        )

        val primaryUrl = ytCandidates.firstOrNull()
            ?: "ytsearch1:${task.artist.substringBefore(",").trim()} - ${task.title} official audio"

        plan.add(
            ExtractionAttempt(
                label = "Téléchargement YouTube Audio",
                url = primaryUrl
            )
        )
        plan.add(
            ExtractionAttempt(
                label = "Reprise multi-clients IPv4",
                url = primaryUrl,
                extraArgs = listOf(
                    "--extractor-args" to downtifyClients,
                    "--force-ipv4" to null
                )
            )
        )

        val secondCandidate = ytCandidates.getOrNull(1)
        if (!secondCandidate.isNullOrBlank() && secondCandidate != primaryUrl) {
            plan.add(
                ExtractionAttempt(
                    label = "Source YouTube alternative",
                    url = secondCandidate,
                    extraArgs = listOf("--force-ipv4" to null)
                )
            )
        }

        val scCandidate = findSoundCloudFallbackUrl(
            artist = task.artist,
            title = task.title,
            expectedDurationSec = task.durationSec
        )
        if (!scCandidate.isNullOrBlank()) {
            plan.add(
                ExtractionAttempt(
                    label = "Source de secours SoundCloud",
                    url = scCandidate
                )
            )
        }

        return plan
    }

    private fun findRankedYoutubeCandidates(
        artist: String,
        title: String,
        expectedDurationSec: Int
    ): List<String> {
        val primaryArtist = artist.substringBefore(",").trim()
        val query = "$primaryArtist - $title"
        val wantsLive = title.contains("live", ignoreCase = true)
        val wantsKaraoke = title.contains("karaoke", ignoreCase = true) ||
            title.contains("instrumental", ignoreCase = true)

        return runCatching {
            val req = YoutubeDLRequest("ytsearch5:$query official audio").apply {
                addOption("--flat-playlist")
                addOption("--dump-json")
                addOption("--no-check-certificates")
                addOption("--cache-dir", ytdlpCacheDir.absolutePath)
            }
            val resp = YoutubeDL.getInstance().execute(req)
            val candidates = resp.out.lineSequence()
                .filter { it.trim().startsWith("{") }
                .mapNotNull { line ->
                    runCatching { HttpClients.json.parseToJsonElement(line).jsonObject }.getOrNull()
                }
                .toList()

            candidates
                .sortedBy { obj ->
                    val candTitle = obj["title"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    val channel = obj["channel"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    val candDur = obj["duration"]?.jsonPrimitive?.intOrNull ?: 0

                    var score = 0
                    if (!wantsLive && (" live" in candTitle || "(live" in candTitle)) score += 90
                    if (!wantsKaraoke && ("karaoke" in candTitle || "instrumental" in candTitle || "8d audio" in candTitle || "slowed" in candTitle)) {
                        score += 150
                    }
                    // Prefer Topic & Official Audio uploads over Official Music Videos (which may have skits or age-gates)
                    if (channel.endsWith("- topic") || "official audio" in candTitle || "[audio]" in candTitle || "(audio)" in candTitle) {
                        score -= 30
                    } else if ("music video" in candTitle || "official video" in candTitle) {
                        score += 12
                    }
                    val durDiff = if (expectedDurationSec > 0 && candDur > 0) {
                        abs(candDur - expectedDurationSec)
                    } else {
                        15
                    }
                    score + durDiff
                }
                .mapNotNull { obj ->
                    val videoId = obj["id"]?.jsonPrimitive?.content.orEmpty()
                    videoId.takeIf { it.isNotBlank() }?.let { "https://www.youtube.com/watch?v=$it" }
                }
                .distinct()
                .take(3)
        }.getOrDefault(emptyList())
    }

    private fun findSoundCloudFallbackUrl(
        artist: String,
        title: String,
        expectedDurationSec: Int
    ): String? = runCatching {
        val primaryArtist = artist.substringBefore(",").trim()
        val req = YoutubeDLRequest("scsearch5:$primaryArtist $title").apply {
            addOption("--flat-playlist")
            addOption("--dump-json")
            addOption("--no-check-certificates")
            addOption("--cache-dir", ytdlpCacheDir.absolutePath)
        }
        val resp = YoutubeDL.getInstance().execute(req)
        val hits = resp.out.lineSequence()
            .filter { it.trim().startsWith("{") }
            .mapNotNull { line ->
                runCatching { HttpClients.json.parseToJsonElement(line).jsonObject }.getOrNull()
            }
            .filter { obj ->
                val dur = obj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                // Skip 30-second SoundCloud Go+ preview stubs
                dur > 45.0
            }
            .toList()

        val best = hits.minByOrNull { obj ->
            val dur = (obj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toInt()
            if (expectedDurationSec > 0 && dur > 0) abs(dur - expectedDurationSec) else 20
        }
        best?.get("url")?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
    }.getOrNull()

    private fun formatReadableError(raw: String?): String {
        if (raw.isNullOrBlank()) return "Échec du téléchargement"
        val errorLines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("ERROR:", ignoreCase = true) }
            .toList()
        val best = errorLines.lastOrNull()
            ?: raw.lineSequence().map { it.trim() }.lastOrNull { it.isNotBlank() }
            ?: "Échec du téléchargement"
        return best.removePrefix("ERROR:").trim().take(220)
    }

    private fun downloadCoverIfAvailable(coverUrl: String, target: File): File? {
        if (coverUrl.isBlank()) return null
        return runCatching {
            val req = Request.Builder()
                .url(coverUrl)
                .header("User-Agent", HttpClients.BROWSER_UA)
                .build()
            HttpClients.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.size < 512) return null
                target.writeBytes(bytes)
                target
            }
        }.getOrNull()
    }

    private fun remuxWithMetadataAndCover(
        inputAudio: File,
        coverFile: File?,
        outputAudio: File,
        format: AudioFormat,
        task: DownloadTaskEntity,
        lyricsText: String
    ) {
        val binDir = File(appContext.applicationInfo.nativeLibraryDir)
        val ffmpegBin = File(binDir, "libffmpeg.so")
        val ffmpegLibDir = File(
            appContext.noBackupFilesDir,
            "youtubedl-android/packages/ffmpeg/usr/lib"
        )

        if (!ffmpegBin.exists()) {
            inputAudio.copyTo(outputAudio, overwrite = true)
            return
        }

        val canAttachCover = coverFile != null && coverFile.exists() &&
            format in setOf(AudioFormat.MP3, AudioFormat.M4A, AudioFormat.FLAC)

        val args = mutableListOf(
            ffmpegBin.absolutePath,
            "-y",
            "-i",
            inputAudio.absolutePath
        )
        if (canAttachCover && coverFile != null) {
            args.addAll(listOf("-i", coverFile.absolutePath))
            args.addAll(listOf("-map", "0:a:0", "-map", "1:v:0"))
            args.addAll(listOf("-c:a", "copy", "-c:v", "mjpeg"))
            args.addAll(listOf("-disposition:v:0", "attached_pic"))
            if (format == AudioFormat.MP3) {
                args.addAll(listOf("-id3v2_version", "3"))
            }
        } else {
            args.addAll(listOf("-c:a", "copy"))
        }

        args.addAll(listOf("-metadata", "title=${task.title}"))
        args.addAll(listOf("-metadata", "artist=${task.artist}"))
        args.addAll(listOf("-metadata", "album=${task.album}"))
        args.addAll(listOf("-metadata", "album_artist=${task.albumArtist}"))
        if (task.trackNumber > 0) {
            args.addAll(listOf("-metadata", "track=${task.trackNumber}"))
        }
        if (task.releaseYear.isNotBlank()) {
            args.addAll(listOf("-metadata", "date=${task.releaseYear}"))
        }
        if (lyricsText.isNotBlank()) {
            args.addAll(listOf("-metadata", "lyrics=$lyricsText"))
        }
        args.add(outputAudio.absolutePath)

        val ok = runCatching {
            val pb = ProcessBuilder(args)
            pb.environment()["LD_LIBRARY_PATH"] = ffmpegLibDir.absolutePath
            val proc = pb.start()
            proc.inputStream.bufferedReader().readText()
            proc.errorStream.bufferedReader().readText()
            proc.waitFor() == 0 && outputAudio.exists() && outputAudio.length() > 0L
        }.getOrDefault(false)

        if (!ok) {
            inputAudio.copyTo(outputAudio, overwrite = true)
        }
    }

    private fun probeDurationSec(file: File): Int = runCatching {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durMs = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
            (durMs / 1000L).toInt()
        } finally {
            retriever.release()
        }
    }.getOrDefault(0)

    private fun exportToPublicMusicFolder(
        sourceFile: File,
        task: DownloadTaskEntity,
        format: AudioFormat
    ): String = runCatching {
        val displayName = sanitizeFileName("${task.artist} - ${task.title}") + ".${format.extension}"
        val mime = when (format) {
            AudioFormat.MP3 -> "audio/mpeg"
            AudioFormat.M4A -> "audio/mp4"
            AudioFormat.OPUS -> "audio/ogg"
            AudioFormat.FLAC -> "audio/flac"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.TITLE, task.title)
                put(MediaStore.Audio.Media.ARTIST, task.artist)
                put(MediaStore.Audio.Media.ALBUM, task.album)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Loadtify")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching ""
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            val ready = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, ready, null, null)
            uri.toString()
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                "Loadtify"
            ).apply { mkdirs() }
            val dest = File(dir, displayName)
            sourceFile.copyTo(dest, overwrite = true)
            MediaScannerConnection.scanFile(appContext, arrayOf(dest.absolutePath), arrayOf(mime), null)
            dest.absolutePath
        }
    }.getOrDefault("")

    /**
     * Port of Downtify's `spotify.enrich_track_from_spotify_if_sparse` + `cover_sources.py`:
     * Resolves a song's genuine individual release cover (up to 1000x1000) and real album metadata
     * so individual songs downloaded from playlists NEVER receive the playlist cover.
     */
    private suspend fun enrichTaskArtworkAndRelease(task: DownloadTaskEntity): DownloadTaskEntity {
        val isIntentionalAlbumCompilation = task.albumArtist.equals("Various Artists", ignoreCase = true) &&
            task.album.isNotBlank() && task.coverUrl.isNotBlank()
        if (isIntentionalAlbumCompilation) return task

        var current = task

        // 1. If Spotify track and cover or album is missing/playlist-mosaic, enrich from Spotify track embed + OG
        val isSpotify = current.source.equals("spotify", ignoreCase = true) ||
            current.sourceUrl.contains("spotify.com/track/")
        if (isSpotify && (
                current.coverUrl.isBlank() ||
                    SpotifyResolver.isPlaylistOrMosaicCoverUrl(current.coverUrl) ||
                    current.album.isBlank()
                )
        ) {
            val enriched = SpotifyResolver.enrichTrackIfSparse(
                ResolvedTrack(
                    id = "",
                    source = "spotify",
                    title = current.title,
                    artist = current.artist,
                    album = current.album,
                    albumArtist = current.albumArtist,
                    durationSec = current.durationSec,
                    trackNumber = current.trackNumber,
                    releaseYear = current.releaseYear,
                    coverUrl = current.coverUrl,
                    explicit = current.explicit,
                    sourceUrl = current.sourceUrl
                )
            )
            current = current.copy(
                album = current.album.ifBlank { enriched.album },
                albumArtist = if (current.albumArtist.isBlank() || current.albumArtist == current.artist) {
                    enriched.albumArtist.ifBlank { current.albumArtist }
                } else current.albumArtist,
                trackNumber = if (current.trackNumber > 0) current.trackNumber else enriched.trackNumber,
                releaseYear = current.releaseYear.ifBlank { enriched.releaseYear },
                coverUrl = if (current.coverUrl.isBlank() ||
                    SpotifyResolver.isPlaylistOrMosaicCoverUrl(current.coverUrl)
                ) {
                    enriched.coverUrl
                } else {
                    SpotifyResolver.upgradeCoverUrl(current.coverUrl)
                }
            )
        }

        // 2. Query iTunes Search (1000x1000 square release cover + genuine album metadata)
        val isYoutubeThumb = current.coverUrl.contains("ytimg.com", ignoreCase = true)
        val needsSquareReleaseCover = current.coverUrl.isBlank() ||
            SpotifyResolver.isPlaylistOrMosaicCoverUrl(current.coverUrl) ||
            isYoutubeThumb
        val needsAlbumMeta = current.album.isBlank() || current.releaseYear.isBlank()

        if (needsSquareReleaseCover || needsAlbumMeta || isSpotify) {
            val itunesMatch = ItunesCoverClient.findTrackRelease(current.artist, current.title)
            if (itunesMatch != null) {
                current = current.copy(
                    // Upgrade to 1000x1000 square release cover (with Spotify fallback in executeTask)
                    coverUrl = itunesMatch.coverUrl.ifBlank { current.coverUrl },
                    album = current.album.ifBlank { itunesMatch.albumName },
                    albumArtist = if (current.albumArtist.isBlank() || current.albumArtist == current.artist) {
                        itunesMatch.albumArtist.ifBlank { current.albumArtist }
                    } else current.albumArtist,
                    trackNumber = if (current.trackNumber > 0) current.trackNumber else itunesMatch.trackNumber,
                    releaseYear = current.releaseYear.ifBlank { itunesMatch.releaseYear }
                )
            }
        }

        return current.copy(
            album = current.album.ifBlank { current.title },
            albumArtist = current.albumArtist.ifBlank { current.artist }
        )
    }

    /**
     * Automatically repairs any previously downloaded track that received a Spotify playlist
     * cover (`ab67706f` / `mosaic.scdn.co`) in an earlier build, replacing its cover on disk
     * with the song's genuine individual album cover!
     */
    private suspend fun repairAnyPlaylistCoversInLibrary() {
        val all = dao.observeAllTracks().first()
        for (track in all) {
            val badCover = SpotifyResolver.isPlaylistOrMosaicCoverUrl(track.coverUrl) ||
                (track.coverPath.isBlank() || !File(track.coverPath).exists())
            if (badCover) {
                runCatching { repairTrackCoverAndTags(track) }
            }
        }
    }

    suspend fun repairTrackCoverAndTags(track: TrackEntity): Result<TrackEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dummyTask = DownloadTaskEntity(
                    taskId = "repair_${track.id}",
                    title = track.title,
                    artist = track.artist,
                    album = if (track.album == track.title) "" else track.album,
                    albumArtist = track.albumArtist,
                    coverUrl = "", // Force fresh genuine track cover lookup!
                    durationSec = track.durationSec,
                    trackNumber = track.trackNumber,
                    releaseYear = track.releaseYear,
                    explicit = track.explicit,
                    source = if (track.sourceUrl.contains("spotify")) "spotify" else "",
                    sourceUrl = track.sourceUrl,
                    directMediaUrl = "",
                    format = track.format
                )
                val enriched = enrichTaskArtworkAndRelease(dummyTask)
                if (enriched.coverUrl.isBlank()) {
                    throw IllegalStateException("Aucune pochette officielle trouvée pour « ${track.title} »")
                }
                val coversDir = File(appContext.filesDir, "covers").apply { mkdirs() }
                val newCoverFile = File(coversDir, "${track.id}_${System.currentTimeMillis() % 10000}.jpg")
                val downloaded = downloadCoverIfAvailable(enriched.coverUrl, newCoverFile)
                    ?: throw IllegalStateException("Échec du téléchargement de la nouvelle pochette")

                if (track.coverPath.isNotBlank() && track.coverPath != downloaded.absolutePath) {
                    runCatching { File(track.coverPath).delete() }
                }

                val updated = track.copy(
                    album = enriched.album.ifBlank { track.album },
                    albumArtist = enriched.albumArtist.ifBlank { track.albumArtist },
                    releaseYear = enriched.releaseYear.ifBlank { track.releaseYear },
                    trackNumber = if (enriched.trackNumber > 0) enriched.trackNumber else track.trackNumber,
                    coverPath = downloaded.absolutePath,
                    coverUrl = enriched.coverUrl
                )
                dao.upsertTrack(updated)
                updated
            }
        }

    companion object {
        fun sanitizeFileName(raw: String): String =
            raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(120)
                .ifBlank { "track" }
    }
}
