package com.elfred434.loadtify.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.elfred434.loadtify.model.ArtworkPreference
import com.elfred434.loadtify.model.AudioFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.loadtifyDataStore by preferencesDataStore(name = "loadtify_v3_settings")

data class UserSettings(
    val audioFormat: AudioFormat = AudioFormat.MP3,
    val artworkPreference: ArtworkPreference = ArtworkPreference.HIGHEST,
    val maxTrackDurationMinutes: Int = 10, // 0 = unlimited (Downtify MAX_TRACK_DURATION_SECONDS = 600)
    val saveSyncedLrcSidecar: Boolean = true,
    val exportPublicMusicFolder: Boolean = true,
    val concurrentDownloads: Int = 3,
    val countryCode: String = "FR",
    val youtubeCookies: String = "",
    val customGeniusToken: String = ""
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val AUDIO_FORMAT = stringPreferencesKey("audio_format")
        val ARTWORK_PREF = stringPreferencesKey("artwork_preference")
        val MAX_DURATION_MIN = intPreferencesKey("max_duration_minutes")
        val SAVE_LRC_SIDECAR = booleanPreferencesKey("save_lrc_sidecar")
        val EXPORT_PUBLIC_MUSIC = booleanPreferencesKey("export_public_music")
        val CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
        val COUNTRY_CODE = stringPreferencesKey("country_code")
        val YOUTUBE_COOKIES = stringPreferencesKey("youtube_cookies")
        val CUSTOM_GENIUS_TOKEN = stringPreferencesKey("custom_genius_token")
    }

    val settingsFlow: Flow<UserSettings> = context.loadtifyDataStore.data.map { prefs ->
        UserSettings(
            audioFormat = AudioFormat.fromName(prefs[Keys.AUDIO_FORMAT]),
            artworkPreference = ArtworkPreference.fromId(prefs[Keys.ARTWORK_PREF]),
            maxTrackDurationMinutes = prefs[Keys.MAX_DURATION_MIN] ?: 10,
            saveSyncedLrcSidecar = prefs[Keys.SAVE_LRC_SIDECAR] ?: true,
            exportPublicMusicFolder = prefs[Keys.EXPORT_PUBLIC_MUSIC] ?: true,
            concurrentDownloads = (prefs[Keys.CONCURRENT_DOWNLOADS] ?: 3).coerceIn(1, 4),
            countryCode = prefs[Keys.COUNTRY_CODE]?.ifBlank { "FR" } ?: "FR",
            youtubeCookies = prefs[Keys.YOUTUBE_COOKIES].orEmpty(),
            customGeniusToken = prefs[Keys.CUSTOM_GENIUS_TOKEN].orEmpty()
        )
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
}
