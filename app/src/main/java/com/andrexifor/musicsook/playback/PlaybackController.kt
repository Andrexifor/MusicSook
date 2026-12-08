package com.andrexifor.musicsook.playback

import com.andrexifor.musicsook.core.model.Track
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { OFF, ALL, ONE }

/** Elemento de la cola; [index] es su posición en el reproductor (para saltar o quitar). */
data class QueueEntry(
    val index: Int,
    val mediaId: String,
    val title: String,
    val artist: String,
    val artworkUri: String?,
)

data class PlayerUiState(
    val currentTrackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val error: String? = null,
    /** Cola en orden de reproducción: el primero es el que suena. */
    val queue: List<QueueEntry> = emptyList(),
)

/**
 * Punto único de reproducción (ADR-003). En la Fase 4 se suma el motor de YouTube
 * detrás de esta misma interfaz.
 */
interface PlaybackController {
    val state: StateFlow<PlayerUiState>
    /** Reproduce las canciones offline de [tracks] empezando por [startIndex]. Ignora las no disponibles. */
    fun playQueue(tracks: List<Track>, startIndex: Int)
    /** Reproduce en orden aleatorio todas las canciones offline de [tracks]. */
    fun playShuffled(tracks: List<Track>)
    /** Escucha online una canción del catálogo antes de descargarla. */
    fun playPreview(id: String, title: String, artist: String?, artworkUrl: String?, streamUrl: String)
    /** Inserta [tracks] (offline) justo después de la canción actual. */
    fun playNext(tracks: List<Track>)
    /** Agrega [tracks] (offline) al final de la cola. */
    fun addToQueue(tracks: List<Track>)
    fun skipToQueueItem(index: Int)
    fun removeFromQueue(index: Int)
    /** Quita de la cola todas las apariciones de una canción (también la que suena: pasa a la siguiente). */
    fun removeTrack(trackId: String)
    fun togglePlayPause()
    fun pause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun cycleRepeatMode()
    fun toggleShuffle()
}
