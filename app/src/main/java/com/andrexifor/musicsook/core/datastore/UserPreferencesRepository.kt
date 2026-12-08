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
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            repeatMode = prefs[REPEAT_MODE] ?: 0,
            shuffleEnabled = prefs[SHUFFLE] ?: false,
        )
    }

    suspend fun setRepeatMode(mode: Int) {
        dataStore.edit { it[REPEAT_MODE] = mode }
    }

    suspend fun setShuffle(enabled: Boolean) {
        dataStore.edit { it[SHUFFLE] = enabled }
    }

    private companion object {
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val SHUFFLE = booleanPreferencesKey("shuffle_enabled")
    }
}
