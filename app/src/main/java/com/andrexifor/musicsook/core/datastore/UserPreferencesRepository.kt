package com.andrexifor.musicsook.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class UserPreferences(
    val repeatMode: Int = 0,
    val shuffleEnabled: Boolean = false,
    /** Incluir audios recibidos por WhatsApp/Telegram en la biblioteca. */
    val includeMessagingAudio: Boolean = false,
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            repeatMode = prefs[REPEAT_MODE] ?: 0,
            shuffleEnabled = prefs[SHUFFLE] ?: false,
            includeMessagingAudio = prefs[INCLUDE_MESSAGING] ?: false,
        )
    }

    suspend fun setRepeatMode(mode: Int) {
        dataStore.edit { it[REPEAT_MODE] = mode }
    }

    suspend fun setShuffle(enabled: Boolean) {
        dataStore.edit { it[SHUFFLE] = enabled }
    }

    suspend fun setIncludeMessagingAudio(enabled: Boolean) {
        dataStore.edit { it[INCLUDE_MESSAGING] = enabled }
    }

    private companion object {
        val INCLUDE_MESSAGING = booleanPreferencesKey("include_messaging_audio")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val SHUFFLE = booleanPreferencesKey("shuffle_enabled")
    }
}
