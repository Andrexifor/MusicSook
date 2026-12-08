package com.andrexifor.musicsook.data.youtube

import com.andrexifor.musicsook.core.model.Track
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Elemento de la cola del reproductor de YouTube. */
data class YouTubeItem(
    val videoId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long?,
) {
    companion object {
        fun from(v: YouTubeVideo) = YouTubeItem(v.id, v.title, v.artist, v.thumbnailUrl, v.durationMs)
        fun from(t: Track): YouTubeItem? = t.youtubeVideoId?.let { YouTubeItem(it, t.title, t.artistLine, t.artworkUrl, t.durationMs) }
    }
}

data class YouTubeQueueState(val items: List<YouTubeItem> = emptyList(), val startIndex: Int = 0)

/** Cualquier pantalla pide reproducir; la navegación abre el reproductor de YouTube. */
@Singleton
class YouTubePlayerLauncher @Inject constructor() {
    private val _queue = MutableStateFlow(YouTubeQueueState())
    val queue: StateFlow<YouTubeQueueState> = _queue.asStateFlow()

    private val _openRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openRequests: SharedFlow<Unit> = _openRequests.asSharedFlow()

    fun play(items: List<YouTubeItem>, startIndex: Int) {
        if (items.isEmpty()) return
        _queue.value = YouTubeQueueState(items, startIndex.coerceIn(0, items.lastIndex))
        _openRequests.tryEmit(Unit)
    }

    /** Reproduce [track] con las demás canciones "solo con internet" de [list] como cola. */
    fun playTracks(list: List<Track>, track: Track) {
        val online = list.filter { it.isOnlineOnly }
        val items = online.mapNotNull(YouTubeItem::from)
        play(items, online.indexOfFirst { it.id == track.id }.coerceAtLeast(0))
    }
}
