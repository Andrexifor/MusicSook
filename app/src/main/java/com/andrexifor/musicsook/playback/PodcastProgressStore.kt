package com.andrexifor.musicsook.playback

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.podcastProgress: DataStore<Preferences> by preferencesDataStore(name = "podcast_progress")

/** Dónde quedó cada episodio de podcast (ms), para retomarlo. Sin entrada = sin empezar o terminado. */
@Singleton
class PodcastProgressStore @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.podcastProgress

    /** trackId -> posición guardada. */
    val positions: Flow<Map<String, Long>> = store.data.map { prefs ->
        prefs.asMap().mapNotNull { (k, v) -> (v as? Long)?.let { k.name to it } }.toMap()
    }

    suspend fun get(trackId: String): Long = store.data.first()[longPreferencesKey(trackId)] ?: 0L

    /**
     * Guarda la posición. Cerca del final (últimos 30 s) el episodio se da por escuchado y se borra.
     * Cerca del principio (< 10 s) no se toca nada: así, darle play y pausar enseguida (o el primer
     * guardado al empezar a sonar) no borra lo que ya llevabas.
     */
    suspend fun save(trackId: String, positionMs: Long, durationMs: Long) {
        val key = longPreferencesKey(trackId)
        val finished = durationMs > 0 && positionMs >= durationMs - FINISHED_MARGIN_MS
        if (!finished && positionMs < MIN_POSITION_MS) return
        store.edit { prefs -> if (finished) prefs.remove(key) else prefs[key] = positionMs }
    }

    suspend fun clear(trackId: String) {
        store.edit { it.remove(longPreferencesKey(trackId)) }
    }

    companion object {
        const val MIN_POSITION_MS = 10_000L
        const val FINISHED_MARGIN_MS = 30_000L
    }
}
