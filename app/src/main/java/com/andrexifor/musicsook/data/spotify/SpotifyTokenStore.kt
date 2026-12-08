package com.andrexifor.musicsook.data.spotify

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class SpotifySession(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAt: Long,
    val userId: String?,
    val displayName: String?,
)

/**
 * Tokens en almacenamiento privado de la app (no accesible por otras apps; excluido del backup).
 * Solo dan acceso de lectura a playlists y se pueden revocar desde la cuenta de Spotify.
 */
@Singleton
class SpotifyTokenStore @Inject constructor(@ApplicationContext context: Context) {
    private val store: DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("spotify") }

    val session: Flow<SpotifySession?> = store.data.map { p ->
        val access = p[ACCESS] ?: return@map null
        SpotifySession(access, p[REFRESH], p[EXPIRES] ?: 0, p[USER_ID], p[USER_NAME])
    }

    suspend fun current(): SpotifySession? = session.first()

    suspend fun saveTokens(t: TokenResponse, now: Long = System.currentTimeMillis()) = store.edit { p ->
        p[ACCESS] = t.accessToken
        t.refreshToken?.let { p[REFRESH] = it } // Spotify a veces no rota el refresh token.
        p[EXPIRES] = now + t.expiresInSec * 1000
    }

    suspend fun saveUser(user: SpotifyUser) = store.edit { p ->
        p[USER_ID] = user.id
        p[USER_NAME] = user.displayName
    }

    suspend fun savePending(verifier: String, state: String) = store.edit { p ->
        p[PENDING_VERIFIER] = verifier
        p[PENDING_STATE] = state
    }

    /** Devuelve y borra el verificador si el state coincide (protección CSRF). */
    suspend fun takePending(state: String?): String? {
        var verifier: String? = null
        store.edit { p ->
            if (state != null && p[PENDING_STATE] == state) verifier = p[PENDING_VERIFIER]
            p.remove(PENDING_STATE); p.remove(PENDING_VERIFIER)
        }
        return verifier
    }

    suspend fun clear() = store.edit { it.clear() }

    private companion object {
        val ACCESS = stringPreferencesKey("access_token")
        val REFRESH = stringPreferencesKey("refresh_token")
        val EXPIRES = longPreferencesKey("expires_at")
        val USER_ID = stringPreferencesKey("user_id")
        val USER_NAME = stringPreferencesKey("user_name")
        val PENDING_VERIFIER = stringPreferencesKey("pending_verifier")
        val PENDING_STATE = stringPreferencesKey("pending_state")
    }
}
