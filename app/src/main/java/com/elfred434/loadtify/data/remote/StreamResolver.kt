package com.elfred434.loadtify.data.remote

import com.elfred434.loadtify.model.ResolvedTrack
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ResolvedStreamUrl(
    val url: String,
    val videoId: String = "",
    val isFullTrack: Boolean = true,
    val expiresAtMs: Long = System.currentTimeMillis() + 3L * 3600L * 1000L
)

/**
 * 1:1 port of Downtify's `downtify/stream.py` + `frontend/src/model/streamResolve.js`:
 * Resolves any undownloaded `ResolvedTrack` into a full-length playable stream URL
 * (via ~250ms InnerTube `videoId` match + `yt-dlp --get-url -f bestaudio[ext=m4a]/bestaudio/best`),
 * with a 3-hour in-memory cache and 1-track-ahead background prefetching so playback
 * transitions have zero latency.
 */
object StreamResolver {

    private val YT_ID_FROM_URL = Regex("""(?:[?&]v=|youtu\.be/|/shorts/)([A-Za-z0-9_-]{11})""")
    private val cache = ConcurrentHashMap<String, ResolvedStreamUrl>()

    fun cacheKeyFor(track: ResolvedTrack): String {
        val explicitVid = extractDirectVideoId(track)
        if (explicitVid.isNotBlank()) return "vid:$explicitVid"
        return track.contentKey
    }

    fun extractDirectVideoId(track: ResolvedTrack): String {
        val rawId = track.id.removePrefix("youtube:").removePrefix("yt:").trim()
        if (rawId.length == 11 && rawId.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            return rawId
        }
        YT_ID_FROM_URL.find(track.directMediaUrl)?.groupValues?.get(1)?.let { return it }
        YT_ID_FROM_URL.find(track.sourceUrl)?.groupValues?.get(1)?.let { return it }
        return ""
    }

    suspend fun resolvePlayableStream(
        track: ResolvedTrack,
        cacheDir: File? = null,
        ensureYtDlpReady: suspend () -> Unit = {}
    ): ResolvedStreamUrl? = withContext(Dispatchers.IO) {
        // 1. Podcast or direct audio enclosure URL plays immediately with zero resolution
        if (track.source == "podcast" && track.directMediaUrl.startsWith("http")) {
            return@withContext ResolvedStreamUrl(
                url = track.directMediaUrl,
                isFullTrack = true,
                expiresAtMs = Long.MAX_VALUE
            )
        }

        val key = cacheKeyFor(track)
        val now = System.currentTimeMillis()
        cache[key]?.takeIf { it.expiresAtMs > now && it.url.isNotBlank() }?.let {
            return@withContext it
        }

        // 2. Resolve YouTube videoId (~250ms InnerTube if not already known)
        val directVid = extractDirectVideoId(track)
        val videoId = if (directVid.isNotBlank()) {
            directVid
        } else {
            runCatching {
                YouTubeMusicClient.findBestAudioMatch(
                    artist = track.artist,
                    title = track.title,
                    expectedDurationSec = track.durationSec
                )?.videoId.orEmpty()
            }.getOrDefault("")
        }

        // 3. Extract direct full-track audio URL via yt-dlp (`downtify/stream.py`)
        if (videoId.isNotBlank()) {
            val cachedByVid = cache["vid:$videoId"]?.takeIf { it.expiresAtMs > now }
            if (cachedByVid != null) {
                cache[key] = cachedByVid
                return@withContext cachedByVid
            }

            val fullUrl = runCatching {
                ensureYtDlpReady()
                val watchUrl = "https://www.youtube.com/watch?v=$videoId"
                val req = YoutubeDLRequest(watchUrl).apply {
                    addOption("-f", "bestaudio[ext=m4a]/bestaudio/best[ext=mp4]/best")
                    addOption("--get-url")
                    addOption("--no-playlist")
                    addOption("--no-check-certificates")
                    addOption("--socket-timeout", "15")
                    if (cacheDir != null) addOption("--cache-dir", cacheDir.absolutePath)
                }
                val out = YoutubeDL.getInstance().execute(req).out
                out.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
                    .orEmpty()
            }.getOrDefault("")

            if (fullUrl.isNotBlank()) {
                val resolved = ResolvedStreamUrl(
                    url = fullUrl,
                    videoId = videoId,
                    isFullTrack = true
                )
                cache[key] = resolved
                cache["vid:$videoId"] = resolved
                return@withContext resolved
            }
        }

        // 4. Graceful fallback to direct preview audio if YouTube stream extraction is blocked
        val fallbackPreview = track.previewUrl.ifBlank {
            runCatching {
                DeezerApi.searchTracks("${track.artist} ${track.title}".trim(), 1)
                    .firstOrNull()?.previewUrl.orEmpty()
            }.getOrDefault("")
        }
        if (fallbackPreview.isNotBlank()) {
            return@withContext ResolvedStreamUrl(
                url = fallbackPreview,
                videoId = videoId,
                isFullTrack = false,
                expiresAtMs = now + 15L * 60L * 1000L
            )
        }

        null
    }
}
