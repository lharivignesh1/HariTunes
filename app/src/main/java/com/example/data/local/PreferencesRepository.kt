package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.hariDataStore: DataStore<Preferences> by preferencesDataStore(name = "hari_tunes_prefs_v2")

enum class HariThemeMode {
    DARK_GLASS,
    LIGHT_GLASS,
    SYSTEM;

    companion object {
        fun fromString(raw: String?): HariThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DARK_GLASS
    }
}

data class PlayerSettingsState(
    val themeMode: HariThemeMode = HariThemeMode.DARK_GLASS,
    val preferredQuality: String = "320kbps",
    val preferredLanguage: String = "Tamil",
    val autoplayEnabled: Boolean = true,
    val crossfadeSeconds: Int = 0,
    val gaplessEnabled: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val equalizerPreset: String = "Normal",
    val eqBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
    val recentSearches: List<String> = emptyList()
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val AUTOPLAY = booleanPreferencesKey("autoplay_enabled")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_seconds")
        val GAPLESS = booleanPreferencesKey("gapless_enabled")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands_csv")
        val BASS_BOOST = intPreferencesKey("bass_boost_strength")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_delimited")
        // Legacy migration-compatible reference keys preserved for versioned upgrades
        val LEGACY_PLAYER_SETTINGS = stringPreferencesKey("player_settings")
    }

    val settingsFlow: Flow<PlayerSettingsState> = context.hariDataStore.data.map { prefs ->
        val bands = prefs[Keys.EQ_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0, 0, 0, 0, 0)

        val searches = prefs[Keys.RECENT_SEARCHES]
            ?.split("||")
            ?.filter { it.isNotBlank() }
            ?: emptyList()

        PlayerSettingsState(
            themeMode = HariThemeMode.fromString(prefs[Keys.THEME_MODE]),
            preferredQuality = prefs[Keys.PREFERRED_QUALITY] ?: "320kbps",
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "Tamil",
            autoplayEnabled = prefs[Keys.AUTOPLAY] ?: true,
            crossfadeSeconds = prefs[Keys.CROSSFADE_SEC] ?: 0,
            gaplessEnabled = prefs[Keys.GAPLESS] ?: true,
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            equalizerPreset = prefs[Keys.EQ_PRESET] ?: "Normal",
            eqBands = bands,
            bassBoostStrength = prefs[Keys.BASS_BOOST] ?: 0,
            recentSearches = searches
        )
    }

    suspend fun setThemeMode(mode: HariThemeMode) {
        context.hariDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAudioQuality(quality: String) {
        context.hariDataStore.edit { it[Keys.PREFERRED_QUALITY] = quality }
    }

    suspend fun setPreferredLanguage(language: String) {
        context.hariDataStore.edit { it[Keys.PREFERRED_LANGUAGE] = language }
    }

    suspend fun setAutoplay(enabled: Boolean) {
        context.hariDataStore.edit { it[Keys.AUTOPLAY] = enabled }
    }

    suspend fun setCrossfade(seconds: Int) {
        context.hariDataStore.edit { it[Keys.CROSSFADE_SEC] = seconds.coerceIn(0, 12) }
    }

    suspend fun setGapless(enabled: Boolean) {
        context.hariDataStore.edit { it[Keys.GAPLESS] = enabled }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.hariDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setEqualizer(preset: String, bands: List<Int>, bassBoost: Int) {
        context.hariDataStore.edit {
            it[Keys.EQ_PRESET] = preset
            it[Keys.EQ_BANDS] = bands.take(5).joinToString(",")
            it[Keys.BASS_BOOST] = bassBoost.coerceIn(0, 1000)
        }
    }

    suspend fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        context.hariDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]
                ?.split("||")
                ?.filter { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
                ?: emptyList()
            val updated = (listOf(clean) + current).take(15)
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("||")
        }
    }

    suspend fun removeSearchQuery(query: String) {
        context.hariDataStore.edit { prefs ->
            val updated = prefs[Keys.RECENT_SEARCHES]
                ?.split("||")
                ?.filter { it.isNotBlank() && it != query }
                ?: emptyList()
            prefs[Keys.RECENT_SEARCHES] = updated.joinToString("||")
        }
    }

    suspend fun clearSearchHistory() {
        context.hariDataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
    }
}
