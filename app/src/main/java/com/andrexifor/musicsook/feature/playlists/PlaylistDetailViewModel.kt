package com.andrexifor.musicsook.feature.playlists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.core.model.Track
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.navigation.PlaylistDetailRoute
import com.andrexifor.musicsook.playback.PlaybackController
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Canción quitada, con el orden anterior para poder deshacer. */
data class RemovedTrack(val title: String, val previousOrder: List<String>)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: PlaylistRepository,
    private val playback: PlaybackController,
    private val youtubePlayer: YouTubePlayerLauncher,
) : ViewModel() {
    val playlistId = savedStateHandle.toRoute<PlaylistDetailRoute>().playlistId

    val playlist: StateFlow<Playlist?> = repository.observePlaylist(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val tracks: StateFlow<List<Track>> = repository.observeTracks(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playerState = playback.state

    private val _removed = MutableStateFlow<RemovedTrack?>(null)
    val removed: StateFlow<RemovedTrack?> = _removed.asStateFlow()

    fun play(track: Track) {
        val list = tracks.value
        if (track.isOnlineOnly) return youtubePlayer.playTracks(list, track)
        playback.playQueue(list, list.indexOfFirst { it.id == track.id })
    }

    fun playAll() {
        val first = tracks.value.indexOfFirst { it.isOffline }
        if (first >= 0) playback.playQueue(tracks.value, first)
    }

    fun shuffle() = playback.playShuffled(tracks.value)
    fun playNext(t: Track) = playback.playNext(listOf(t))
    fun addToQueue(t: Track) = playback.addToQueue(listOf(t))

    fun remove(track: Track) {
        viewModelScope.launch {
            val before = repository.trackIds(playlistId)
            val index = before.indexOf(track.id)
            if (index < 0) return@launch
            repository.removeAt(playlistId, index)
            _removed.value = RemovedTrack(track.title, before)
        }
    }

    fun undoRemove(removed: RemovedTrack) {
        viewModelScope.launch { repository.setOrder(playlistId, removed.previousOrder) }
    }

    fun removedShown() { _removed.value = null }

    fun setOrder(trackIds: List<String>) {
        viewModelScope.launch { repository.setOrder(playlistId, trackIds) }
    }

    fun move(from: Int, to: Int) {
        viewModelScope.launch { repository.move(playlistId, from, to) }
    }
}
