package com.andrexifor.musicsook.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.andrexifor.musicsook.core.model.AccentColor
import com.andrexifor.musicsook.core.model.ThemeMode
import com.andrexifor.musicsook.data.catalog.DownloadQuality
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class UserPreferences(
    val repeatMode: Int = 0,
    val shuffleEnabled: Boolean = false,
    /** Incluir audios recibidos por WhatsApp/Telegram en la biblioteca. */
    val includeMessagingAudio: Boolean = false,
    // Apariencia
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Colores del fondo de pantalla (Android 12+). Si está activo, se ignora [accent]. */
    val dynamicColor: Boolean = true,
    val accent: AccentColor = AccentColor.TEAL,
    /** Fondo negro puro en modo oscuro (ahorra batería en pantallas OLED). */
    val pureBlack: Boolean = false,
    // Descargas
    val downloadQuality: DownloadQuality = DownloadQuality.NORMAL,
    val downloadOnlyOnWifi: Boolean = false,
    /** Espacio máximo para descargas, en GB. */
    val storageLimitGb: Int = 2,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { p ->
        UserPreferences(
            repeatMode = p[REPEAT_MODE] ?: 0,
            shuffleEnabled = p[SHUFFLE] ?: false,
            includeMessagingAudio = p[INCLUDE_MESSAGING] ?: false,
            themeMode = p[THEME_MODE].toEnum(ThemeMode.SYSTEM),
            dynamicColor = p[DYNAMIC_COLOR] ?: true,
            accent = p[ACCENT].toEnum(AccentColor.TEAL),
            pureBlack = p[PURE_BLACK] ?: false,
            downloadQuality = p[DL_QUALITY].toEnum(DownloadQuality.NORMAL),
            downloadOnlyOnWifi = p[DL_WIFI] ?: false,
            storageLimitGb = p[DL_LIMIT] ?: 2,
        )
    }

    suspend fun setRepeatMode(mode: Int) { dataStore.edit { it[REPEAT_MODE] = mode } }
    suspend fun setShuffle(enabled: Boolean) { dataStore.edit { it[SHUFFLE] = enabled } }
    suspend fun setIncludeMessagingAudio(enabled: Boolean) { dataStore.edit { it[INCLUDE_MESSAGING] = enabled } }
    suspend fun setThemeMode(mode: ThemeMode) { dataStore.edit { it[THEME_MODE] = mode.name } }
    suspend fun setDynamicColor(enabled: Boolean) { dataStore.edit { it[DYNAMIC_COLOR] = enabled } }
    suspend fun setAccent(accent: AccentColor) { dataStore.edit { it[ACCENT] = accent.name } }
    suspend fun setPureBlack(enabled: Boolean) { dataStore.edit { it[PURE_BLACK] = enabled } }

    suspend fun setDownloadQuality(q: DownloadQuality) { dataStore.edit { it[DL_QUALITY] = q.name } }
    suspend fun setDownloadOnlyOnWifi(enabled: Boolean) { dataStore.edit { it[DL_WIFI] = enabled } }
    suspend fun setStorageLimitGb(gb: Int) { dataStore.edit { it[DL_LIMIT] = gb } }

    private companion object {
        val DL_QUALITY = stringPreferencesKey("download_quality")
        val DL_WIFI = booleanPreferencesKey("download_wifi_only")
        val DL_LIMIT = intPreferencesKey("storage_limit_gb")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val SHUFFLE = booleanPreferencesKey("shuffle_enabled")
        val INCLUDE_MESSAGING = booleanPreferencesKey("include_messaging_audio")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT = stringPreferencesKey("accent_color")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
    }
}

private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
    this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
