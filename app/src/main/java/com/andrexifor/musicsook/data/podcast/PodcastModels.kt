package com.andrexifor.musicsook.data.podcast

import java.security.MessageDigest

/** Programa de podcast con feed RSS público. */
data class Podcast(
    val feedUrl: String,
    val title: String,
    val author: String,
    val artworkUrl: String?,
    /** Episodios según el buscador (-1 si no se sabe). */
    val episodeCount: Int = -1,
)

/** Episodio de un feed RSS (o, como respaldo, un video de YouTube). */
data class PodcastEpisode(
    /** guid del feed (o la URL del audio si el feed no trae guid). */
    val guid: String,
    val title: String,
    val publishedAtMs: Long?,
    val durationMs: Long?,
    /** URL directa del audio (enclosure). Vacía si el audio sale de YouTube. */
    val audioUrl: String,
    val sizeBytes: Long?,
    val artworkUrl: String?,
    /** Si el audio sale de YouTube (no se encontró en el feed). */
    val youtubeVideoId: String? = null,
) {
    /** Clave estable del episodio dentro de su programa: se guarda como originId de la canción. */
    fun key(feedUrl: String): String = "ep:" + sha1("$feedUrl|${youtubeVideoId ?: guid}").take(20)
}

/** Programa + sus episodios (del más nuevo al más viejo). */
data class PodcastFeed(
    val podcast: Podcast,
    val episodes: List<PodcastEpisode>,
)

/** Lo que se sabe de un enlace de Spotify (show o episodio) sin usar su API. */
data class SpotifyPodcastRef(
    val showName: String,
    val episodeTitle: String? = null,
    val releaseDateMs: Long? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
)

internal fun sha1(s: String): String =
    MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
