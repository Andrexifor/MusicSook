package com.andrexifor.musicsook.playback

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.Track

/** Solo para canciones offline (con localUri). */
fun Track.toMediaItem(): MediaItem {
    val uri = requireNotNull(localUri) { "La canción $id no está disponible offline" }.toUri()
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artistLine.ifBlank { null })
                .setAlbumTitle(album)
                .setArtworkUri(artworkUrl?.toUri())
                .setIsPlayable(true)
                .setIsBrowsable(false)
                // Los episodios de podcast recuerdan dónde quedaste (MediaPlaybackController).
                .apply { if (origin == Origin.PODCAST) setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE) }
                .build(),
        )
        .build()
}
