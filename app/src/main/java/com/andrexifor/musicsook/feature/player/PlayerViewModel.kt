package com.andrexifor.musicsook.feature.player

import androidx.lifecycle.ViewModel
import com.andrexifor.musicsook.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val controller: PlaybackController,
) : ViewModel() {
    val state = controller.state
    fun togglePlayPause() = controller.togglePlayPause()
    fun next() = controller.next()
    fun previous() = controller.previous()
    fun seekTo(ms: Long) = controller.seekTo(ms)
    fun cycleRepeat() = controller.cycleRepeatMode()
    fun toggleShuffle() = controller.toggleShuffle()
    fun skipTo(index: Int) = controller.skipToQueueItem(index)
    fun removeFromQueue(index: Int) = controller.removeFromQueue(index)
}
