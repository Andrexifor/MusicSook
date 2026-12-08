package com.andrexifor.musicsook.core.model

/** Modelo de dominio que consume la UI. */
data class Track(
    val id: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long?,
    val artworkUrl: String?,
    val origin: Origin,
    /** URI local reproducible offline (null si no está descargada/importada o no está disponible). */
    val localUri: String?,
    /** El archivo local existía pero ya no se puede leer (borrado o permiso revocado). */
    val localUnavailable: Boolean = false,
    /** Video de YouTube emparejado (null si no hay match). */
    val youtubeVideoId: String? = null,
    /** Descargada por la app desde Spotify (se guarda con origen LOCAL, pero es una descarga). */
    val isSpotifyDownload: Boolean = false,
) {
    /** Canción que bajó o guardó la app (no un archivo propio del teléfono): se puede eliminar. */
    val isAppManaged: Boolean get() = origin != Origin.LOCAL || isSpotifyDownload
    val isOffline: Boolean get() = localUri != null
    val isOnlineOnly: Boolean get() = localUri == null && youtubeVideoId != null
    val artistLine: String get() = artists.joinToString()
}

data class Playlist(
    val id: String,
    val name: String,
    val origin: PlaylistOrigin,
    val trackCount: Int = 0,
    val totalDurationMs: Long = 0,
    val coverUrl: String? = null,
)
