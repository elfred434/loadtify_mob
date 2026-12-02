package com.elfred434.loadtify.data.download

import android.media.MediaMetadataRetriever
import android.os.StatFs
import com.elfred434.loadtify.model.AudioFormat
import java.io.File
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

data class ProbedAudioInfo(
    val isReadable: Boolean,
    val codec: String = "",
    val isLossless: Boolean = false,
    val durationMs: Long = 0L,
    val bitrateBps: Long = 0L
) {
    val bitrateKbps: Int
        get() = (bitrateBps / 1000L).toInt().coerceAtLeast(0)
}

data class ReplayGainMeasurement(
    val integratedLufs: Double,
    val truePeakDbtp: Double,
    val trackGainDb: Double,
    val trackPeakRatio: Double,
    val opusR128Q78: Int
) {
    fun formatGainTag(): String = String.format(Locale.US, "%.2f dB", trackGainDb)
    fun formatPeakTag(): String = String.format(Locale.US, "%.6f", trackPeakRatio)

    fun buildFfmpegMetadataArgs(format: AudioFormat): List<String> {
        return when (format) {
            AudioFormat.OPUS -> {
                // RFC 7845 section 5.2.1: Opus uses R128_TRACK_GAIN Q7.8 integer relative to -23 LUFS
                listOf("-metadata:s:a:0", "R128_TRACK_GAIN=$opusR128Q78")
            }
            AudioFormat.M4A -> {
                listOf(
                    "-metadata", "replaygain_track_gain=${formatGainTag()}",
                    "-metadata", "replaygain_track_peak=${formatPeakTag()}"
                )
            }
            AudioFormat.MP3, AudioFormat.FLAC -> {
                listOf(
                    "-metadata", "REPLAYGAIN_TRACK_GAIN=${formatGainTag()}",
                    "-metadata", "REPLAYGAIN_TRACK_PEAK=${formatPeakTag()}"
                )
            }
        }
    }
}

/**
 * Direct Kotlin port of Downtify's:
 * - `downtify/audio_quality.py` (PR #755 `overwrite_keep_better`)
 * - `downtify/replaygain.py` (PR #752 ReplayGain 2.0 / RFC 7845 Opus R128)
 * - `downtify/broken_songs.py` & PR #751 (FFmpeg full-decode audio verification)
 * - `downtify/disk_guard.py` (PR #736 low disk space auto-pause guard)
 */
object AudioProcessor {

    const val REFERENCE_LUFS = -18.0
    const val R128_REFERENCE_LUFS = -23.0
    const val EQUAL_SHARE = 0.90

    private val LOSSLESS_CODECS = setOf(
        "flac", "alac", "wav", "ape", "wv", "tta",
        "pcm_s16le", "pcm_s16be", "pcm_s24le", "pcm_s24be", "pcm_s32le", "pcm_f32le"
    )

    private val AUDIO_CODEC_REGEX = Regex("""Stream #\d+:\d+.*?Audio:\s*([a-zA-Z0-9_]+)""", RegexOption.IGNORE_CASE)
    private val DURATION_REGEX = Regex("""Duration:\s*(\d{2}):(\d{2}):(\d{2})\.(\d{2})""")
    private val BITRATE_REGEX = Regex("""bitrate:\s*(\d+)\s*kb/s""", RegexOption.IGNORE_CASE)
    private val EBUR128_I_REGEX = Regex("""\bI:\s*(-?\d+(?:\.\d+)?)\s*LUFS""")
    private val EBUR128_PEAK_REGEX = Regex("""\bPeak:\s*(-?\d+(?:\.\d+)?)\s*dBFS""")

    fun isLosslessCodec(codecOrFormat: String): Boolean {
        val c = codecOrFormat.trim().lowercase(Locale.US)
        return c in LOSSLESS_CODECS
    }

    /**
     * Exact port of `downtify/audio_quality.py` `first_beats_second(candidate, current)`:
     * Lossless beats lossy; within lossy, candidate replaces existing when >= 90% of existing bitrate.
     */
    fun candidateReplacesExisting(candidate: ProbedAudioInfo, existing: ProbedAudioInfo): Boolean {
        if (!existing.isReadable) return true
        if (!candidate.isReadable) return false
        if (candidate.isLossless != existing.isLossless) return candidate.isLossless
        if (candidate.isLossless) return true
        if (candidate.bitrateBps <= 0L || existing.bitrateBps <= 0L) return true
        return candidate.bitrateBps >= (existing.bitrateBps * EQUAL_SHARE).toLong()
    }

    /**
     * Computes ReplayGain 2.0 (-18 LUFS) and Opus RFC 7845 R128 (-23 LUFS Q7.8) values
     * from an EBU R128 integrated loudness & true peak measurement.
     */
    fun computeReplayGain(integratedLufs: Double, truePeakDbtp: Double): ReplayGainMeasurement? {
        if (!integratedLufs.isFinite() || integratedLufs <= -70.0 || integratedLufs >= 5.0) {
            return null
        }
        val safePeakDb = if (truePeakDbtp.isFinite()) truePeakDbtp else 0.0
        val gainDb = REFERENCE_LUFS - integratedLufs
        val peakRatio = 10.0.pow(safePeakDb / 20.0).coerceAtLeast(0.000001)
        val opusQ78 = ((R128_REFERENCE_LUFS - integratedLufs) * 256.0)
            .roundToInt()
            .coerceIn(-32768, 32767)

        return ReplayGainMeasurement(
            integratedLufs = integratedLufs,
            truePeakDbtp = safePeakDb,
            trackGainDb = gainDb,
            trackPeakRatio = peakRatio,
            opusR128Q78 = opusQ78
        )
    }

    fun parseEbuR128Output(ffmpegOutput: String): ReplayGainMeasurement? {
        val iMatches = EBUR128_I_REGEX.findAll(ffmpegOutput).toList()
        if (iMatches.isEmpty()) return null
        val integratedLufs = iMatches.last().groupValues[1].toDoubleOrNull() ?: return null
        val peakDb = EBUR128_PEAK_REGEX.findAll(ffmpegOutput).lastOrNull()
            ?.groupValues?.get(1)?.toDoubleOrNull()
            ?: 0.0
        return computeReplayGain(integratedLufs, peakDb)
    }

    /**
     * Probes an audio file using FFmpeg stream headers + Android MediaMetadataRetriever fallback
     * (PR #714 unreadable stream detection + PR #755 quality comparison).
     */
    fun probeAudioFile(
        file: File,
        runFfmpegWithOutput: ((List<String>) -> Pair<Int, String>)? = null
    ): ProbedAudioInfo {
        if (!file.exists() || !file.isFile || file.length() < 2048L) {
            return ProbedAudioInfo(isReadable = false)
        }

        var codec = ""
        var durationMs = 0L
        var bitrateBps = 0L

        if (runFfmpegWithOutput != null) {
            val (_, out) = runFfmpegWithOutput(listOf("-hide_banner", "-i", file.absolutePath))
            codec = AUDIO_CODEC_REGEX.find(out)?.groupValues?.get(1)?.lowercase(Locale.US).orEmpty()
            DURATION_REGEX.find(out)?.let { m ->
                val h = m.groupValues[1].toLongOrNull() ?: 0L
                val min = m.groupValues[2].toLongOrNull() ?: 0L
                val s = m.groupValues[3].toLongOrNull() ?: 0L
                val cs = m.groupValues[4].toLongOrNull() ?: 0L
                durationMs = ((h * 3600L + min * 60L + s) * 1000L) + cs * 10L
            }
            BITRATE_REGEX.find(out)?.groupValues?.get(1)?.toLongOrNull()?.let { kbps ->
                bitrateBps = kbps * 1000L
            }
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            if (durationMs <= 0L) {
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            }
            if (bitrateBps <= 0L) {
                bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull() ?: 0L
            }
        } catch (_: Exception) {
            // Handled via durationMs / codec check below
        } finally {
            runCatching { retriever.release() }
        }

        if (codec.isBlank()) {
            val ext = file.extension.lowercase(Locale.US)
            if (ext in setOf("flac", "mp3", "m4a", "opus", "ogg", "wav")) {
                codec = ext
            }
        }
        if (bitrateBps <= 0L && durationMs > 0L) {
            bitrateBps = (file.length() * 8_000L) / durationMs
        }

        val readable = durationMs > 500L && codec.isNotBlank()
        return ProbedAudioInfo(
            isReadable = readable,
            codec = codec,
            isLossless = isLosslessCodec(codec),
            durationMs = durationMs,
            bitrateBps = bitrateBps
        )
    }

    /**
     * Port of Downtify PR #751 & PR #746 (`broken_songs.py`):
     * Decodes the entire audio stream once to `null` via FFmpeg to catch truncated/corrupted frames.
     */
    fun verifyFullAudioDecode(
        file: File,
        runFfmpegWithOutput: (List<String>) -> Pair<Int, String>
    ): Boolean {
        if (!file.exists() || file.length() < 4096L) return false
        val (code, errOut) = runFfmpegWithOutput(
            listOf("-hide_banner", "-v", "error", "-i", file.absolutePath, "-vn", "-f", "null", "-")
        )
        if (code != 0) return false
        val lower = errOut.lowercase(Locale.US)
        return !lower.contains("invalid data found") &&
            !lower.contains("corrupt") &&
            !lower.contains("error while decoding")
    }

    /**
     * Measures EBU R128 loudness & true peak on an audio file via FFmpeg (`downtify/loudness.py` + `replaygain.py`).
     */
    fun measureReplayGain(
        file: File,
        runFfmpegWithOutput: (List<String>) -> Pair<Int, String>
    ): ReplayGainMeasurement? {
        if (!file.exists() || file.length() < 4096L) return null
        val (_, output) = runFfmpegWithOutput(
            listOf(
                "-hide_banner",
                "-nostats",
                "-i",
                file.absolutePath,
                "-vn",
                "-af",
                "ebur128=peak=true",
                "-f",
                "null",
                "-"
            )
        )
        return parseEbuR128Output(output)
    }

    /**
     * Port of Downtify PR #736 (`downtify/disk_guard.py`):
     * Inspects filesystem free & total bytes to auto-pause downloads before storage fills up.
     */
    data class DiskSpaceSnapshot(
        val availableBytes: Long,
        val totalBytes: Long
    ) {
        val availableMb: Long get() = availableBytes / (1024L * 1024L)
    }

    fun inspectDiskSpace(targetDir: File): DiskSpaceSnapshot = runCatching {
        targetDir.mkdirs()
        val stat = StatFs(targetDir.absolutePath)
        DiskSpaceSnapshot(
            availableBytes = stat.availableBytes,
            totalBytes = stat.totalBytes
        )
    }.getOrDefault(DiskSpaceSnapshot(availableBytes = 10L * 1024L * 1024L * 1024L, totalBytes = 64L * 1024L * 1024L * 1024L))
}
