package com.andrexifor.musicsook.testing

import com.andrexifor.musicsook.core.model.Track
import com.andrexifor.musicsook.playback.PlaybackController
import com.andrexifor.musicsook.playback.PlayerUiState
import kotlinx.coroutines.flow.MutableStateFlow

class FakePlaybackController : PlaybackController {
    override val state = MutableStateFlow(PlayerUiState())
    var lastQueue: List<Track>? = null
    var lastIndex: Int = -1
    var toggles = 0
    override fun playQueue(tracks: List<Track>, startIndex: Int) { lastQueue = tracks; lastIndex = startIndex }
    var shuffledQueue: List<Track>? = null
    override fun playShuffled(tracks: List<Track>) { shuffledQueue = tracks }
    override fun playPreview(id: String, title: String, artist: String?, artworkUrl: String?, streamUrl: String) {}
    val queued = mutableListOf<Track>()
    var nextUp: List<Track>? = null
    override fun playNext(tracks: List<Track>) { nextUp = tracks }
    override fun addToQueue(tracks: List<Track>) { queued += tracks }
    override fun skipToQueueItem(index: Int) {}
    override fun removeFromQueue(index: Int) {}
    override fun removeTrack(trackId: String) {}
    override fun togglePlayPause() { toggles++ }
    override fun pause() {}
    override fun next() {}
    override fun previous() {}
    override fun seekTo(positionMs: Long) {}
    override fun cycleRepeatMode() {}
    override fun toggleShuffle() {}
}
