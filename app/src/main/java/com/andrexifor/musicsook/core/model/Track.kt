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
    /** URI local reproducible offline (null si no está descargada/importada). */
    val localUri: String?,
    /** Video de YouTube emparejado (null si no hay match). */
    val youtubeVideoId: String?,
) {
    val isOffline: Boolean get() = localUri != null
    val isOnlineOnly: Boolean get() = localUri == null && youtubeVideoId != null
}
