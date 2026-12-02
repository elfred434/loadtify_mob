package com.elfred434.loadtify.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.elfred434.loadtify.model.AppThemeMode
import com.elfred434.loadtify.model.ArtworkPreference
import com.elfred434.loadtify.model.AudioFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.loadtifyDataStore by preferencesDataStore(name = "loadtify_v3_settings")

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val audioFormat: AudioFormat = AudioFormat.MP3,
    val artworkPreference: ArtworkPreference = ArtworkPreference.HIGHEST,
    val maxTrackDurationMinutes: Int = 15, // 0 = up to 6h ceiling (`_MAX_SONG_SECONDS = 6 * 3600`, PR #705)
    val saveSyncedLrcSidecar: Boolean = true,
    val exportPublicMusicFolder: Boolean = true,
    val concurrentDownloads: Int = 3,
    val countryCode: String = "FR",
    val youtubeCookies: String = "",
    val customGeniusToken: String = "",
    // v3.1 Downtify parity settings
    val verifyAudioIntegrity: Boolean = true, // PR #751 decode every downloaded file once
    val keepBetterAudioOnly: Boolean = true, // PR #755 `overwrite_keep_better`
    val writeReplayGainTags: Boolean = true, // PR #752 ReplayGain 2.0 / R128 tags
    val normalizePlaybackLoudness: Boolean = true, // EBU R128 player volume normalization
    val autoUpdateYtDlp: Boolean = true, // PR #733 daily yt-dlp self-update
    val minFreeDiskMb: Int = 500, // PR #736 `disk_guard.py` (0 = disabled)
    val autoSyncWatchesOnStart: Boolean = true, // Scheduled / startup watch check
    val lastYtDlpCheckMs: Long = 0L
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUDIO_FORMAT = stringPreferencesKey("audio_format")
        val ARTWORK_PREF = stringPreferencesKey("artwork_preference")
        val MAX_DURATION_MIN = intPreferencesKey("max_duration_minutes")
        val SAVE_LRC_SIDECAR = booleanPreferencesKey("save_lrc_sidecar")
        val EXPORT_PUBLIC_MUSIC = booleanPreferencesKey("export_public_music")
        val CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
        val COUNTRY_CODE = stringPreferencesKey("country_code")
        val YOUTUBE_COOKIES = stringPreferencesKey("youtube_cookies")
        val CUSTOM_GENIUS_TOKEN = stringPreferencesKey("custom_genius_token")
        val VERIFY_AUDIO = booleanPreferencesKey("verify_audio_integrity")
        val KEEP_BETTER_AUDIO = booleanPreferencesKey("keep_better_audio_only")
        val WRITE_REPLAYGAIN = booleanPreferencesKey("write_replaygain_tags")
        val NORMALIZE_LOUDNESS = booleanPreferencesKey("normalize_playback_loudness")
        val AUTO_UPDATE_YTDLP = booleanPreferencesKey("auto_update_ytdlp")
        val MIN_FREE_DISK_MB = intPreferencesKey("min_free_disk_mb")
        val AUTO_SYNC_WATCHES = booleanPreferencesKey("auto_sync_watches_on_start")
        val LAST_YTDLP_CHECK_MS = longPreferencesKey("last_ytdlp_check_ms")
    }

    val settingsFlow: Flow<UserSettings> = context.loadtifyDataStore.data.map { prefs ->
        UserSettings(
            themeMode = AppThemeMode.fromId(prefs[Keys.THEME_MODE]),
            audioFormat = AudioFormat.fromName(prefs[Keys.AUDIO_FORMAT]),
            artworkPreference = ArtworkPreference.fromId(prefs[Keys.ARTWORK_PREF]),
            maxTrackDurationMinutes = prefs[Keys.MAX_DURATION_MIN] ?: 15,
            saveSyncedLrcSidecar = prefs[Keys.SAVE_LRC_SIDECAR] ?: true,
            exportPublicMusicFolder = prefs[Keys.EXPORT_PUBLIC_MUSIC] ?: true,
            concurrentDownloads = (prefs[Keys.CONCURRENT_DOWNLOADS] ?: 3).coerceIn(1, 4),
            countryCode = prefs[Keys.COUNTRY_CODE]?.ifBlank { "FR" } ?: "FR",
            youtubeCookies = prefs[Keys.YOUTUBE_COOKIES].orEmpty(),
            customGeniusToken = prefs[Keys.CUSTOM_GENIUS_TOKEN].orEmpty(),
            verifyAudioIntegrity = prefs[Keys.VERIFY_AUDIO] ?: true,
            keepBetterAudioOnly = prefs[Keys.KEEP_BETTER_AUDIO] ?: true,
            writeReplayGainTags = prefs[Keys.WRITE_REPLAYGAIN] ?: true,
            normalizePlaybackLoudness = prefs[Keys.NORMALIZE_LOUDNESS] ?: true,
            autoUpdateYtDlp = prefs[Keys.AUTO_UPDATE_YTDLP] ?: true,
            minFreeDiskMb = (prefs[Keys.MIN_FREE_DISK_MB] ?: 500).coerceAtLeast(0),
            autoSyncWatchesOnStart = prefs[Keys.AUTO_SYNC_WATCHES] ?: true,
            lastYtDlpCheckMs = prefs[Keys.LAST_YTDLP_CHECK_MS] ?: 0L
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.loadtifyDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun setAudioFormat(format: AudioFormat) {
        context.loadtifyDataStore.edit { it[Keys.AUDIO_FORMAT] = format.name }
    }

    suspend fun setArtworkPreference(pref: ArtworkPreference) {
        context.loadtifyDataStore.edit { it[Keys.ARTWORK_PREF] = pref.id }
    }

    suspend fun setMaxTrackDurationMinutes(minutes: Int) {
        context.loadtifyDataStore.edit { it[Keys.MAX_DURATION_MIN] = minutes.coerceAtLeast(0) }
    }

    suspend fun setSaveSyncedLrcSidecar(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.SAVE_LRC_SIDECAR] = enabled }
    }

    suspend fun setExportPublicMusicFolder(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.EXPORT_PUBLIC_MUSIC] = enabled }
    }

    suspend fun setConcurrentDownloads(count: Int) {
        context.loadtifyDataStore.edit { it[Keys.CONCURRENT_DOWNLOADS] = count.coerceIn(1, 4) }
    }

    suspend fun setCountryCode(code: String) {
        context.loadtifyDataStore.edit { it[Keys.COUNTRY_CODE] = code.uppercase().trim().ifBlank { "FR" } }
    }

    suspend fun setYoutubeCookies(cookiesTxt: String) {
        context.loadtifyDataStore.edit { it[Keys.YOUTUBE_COOKIES] = cookiesTxt.trim() }
    }

    suspend fun setCustomGeniusToken(token: String) {
        context.loadtifyDataStore.edit { it[Keys.CUSTOM_GENIUS_TOKEN] = token.trim() }
    }

    suspend fun setVerifyAudioIntegrity(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.VERIFY_AUDIO] = enabled }
    }

    suspend fun setKeepBetterAudioOnly(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.KEEP_BETTER_AUDIO] = enabled }
    }

    suspend fun setWriteReplayGainTags(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.WRITE_REPLAYGAIN] = enabled }
    }

    suspend fun setNormalizePlaybackLoudness(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.NORMALIZE_LOUDNESS] = enabled }
    }

    suspend fun setAutoUpdateYtDlp(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.AUTO_UPDATE_YTDLP] = enabled }
    }

    suspend fun setMinFreeDiskMb(mb: Int) {
        context.loadtifyDataStore.edit { it[Keys.MIN_FREE_DISK_MB] = mb.coerceAtLeast(0) }
    }

    suspend fun setAutoSyncWatchesOnStart(enabled: Boolean) {
        context.loadtifyDataStore.edit { it[Keys.AUTO_SYNC_WATCHES] = enabled }
    }

    suspend fun markYtDlpChecked(nowMs: Long = System.currentTimeMillis()) {
        context.loadtifyDataStore.edit { it[Keys.LAST_YTDLP_CHECK_MS] = nowMs }
    }
}
