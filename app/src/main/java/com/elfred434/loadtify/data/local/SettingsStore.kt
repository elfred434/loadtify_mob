package com.elfred434.loadtify.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.elfred434.loadtify.model.AudioFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "loadtify_settings")

data class UserSettings(
    val audioFormat: AudioFormat = AudioFormat.M4A,
    val autoFetchLyrics: Boolean = true,
    val lyricsSyncedOnly: Boolean = false,
    val geniusAccessToken: String = "",
    val exportToPublicMusic: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val blockedDiscoverArtists: Set<String> = emptySet()
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val AUDIO_FORMAT = stringPreferencesKey("audio_format")
        val AUTO_LYRICS = booleanPreferencesKey("auto_lyrics")
        val LYRICS_SYNCED_ONLY = booleanPreferencesKey("lyrics_synced_only")
        val GENIUS_ACCESS_TOKEN = stringPreferencesKey("genius_access_token")
        val EXPORT_PUBLIC_MUSIC = booleanPreferencesKey("export_public_music")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val BLOCKED_DISCOVER_ARTISTS = stringSetPreferencesKey("blocked_discover_artists")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            audioFormat = AudioFormat.fromId(prefs[Keys.AUDIO_FORMAT]),
            autoFetchLyrics = prefs[Keys.AUTO_LYRICS] ?: true,
            lyricsSyncedOnly = prefs[Keys.LYRICS_SYNCED_ONLY] ?: false,
            geniusAccessToken = prefs[Keys.GENIUS_ACCESS_TOKEN].orEmpty(),
            exportToPublicMusic = prefs[Keys.EXPORT_PUBLIC_MUSIC] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            blockedDiscoverArtists = prefs[Keys.BLOCKED_DISCOVER_ARTISTS] ?: emptySet()
        )
    }

    suspend fun setAudioFormat(format: AudioFormat) {
        context.dataStore.edit { it[Keys.AUDIO_FORMAT] = format.id }
    }

    suspend fun setAutoFetchLyrics(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_LYRICS] = enabled }
    }

    suspend fun setLyricsSyncedOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LYRICS_SYNCED_ONLY] = enabled }
    }

    suspend fun setGeniusAccessToken(token: String) {
        context.dataStore.edit { it[Keys.GENIUS_ACCESS_TOKEN] = token.trim() }
    }

    suspend fun setExportToPublicMusic(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EXPORT_PUBLIC_MUSIC] = enabled }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun blockDiscoverArtist(artistName: String) {
        val clean = artistName.trim().lowercase()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.BLOCKED_DISCOVER_ARTISTS] ?: emptySet()
            prefs[Keys.BLOCKED_DISCOVER_ARTISTS] = current + clean
        }
    }

    suspend fun unblockDiscoverArtist(artistName: String) {
        val clean = artistName.trim().lowercase()
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.BLOCKED_DISCOVER_ARTISTS] ?: emptySet()
            prefs[Keys.BLOCKED_DISCOVER_ARTISTS] = current.filterNot {
                it.trim().lowercase() == clean
            }.toSet()
        }
    }
}
