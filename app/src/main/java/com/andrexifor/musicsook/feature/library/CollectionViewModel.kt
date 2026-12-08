package com.andrexifor.musicsook.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.core.model.Track
import com.andrexifor.musicsook.data.library.LibraryRepository
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.navigation.CollectionRoute
import com.andrexifor.musicsook.playback.PlaybackController
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Canciones de un artista o de un álbum. */
@HiltViewModel
class CollectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val playback: PlaybackController,
    private val youtubePlayer: YouTubePlayerLauncher,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<CollectionRoute>()
    val kind: GroupKind = GroupKind.valueOf(route.kind)
    val name: String = route.name

    val tracks: StateFlow<List<Track>> = library.observeTracks()
        .map { all ->
            all.filter {
                when (kind) {
                    GroupKind.ARTIST -> it.artistLine.ifBlank { UNKNOWN_ARTIST } == name
                    GroupKind.ALBUM -> it.album == name
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val player = playback.state
    val allPlaylists: StateFlow<List<Playlist>> = playlists.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    fun play(track: Track) {
        if (track.isOnlineOnly) return youtubePlayer.playTracks(tracks.value, track)
        playback.playQueue(tracks.value, tracks.value.indexOfFirst { it.id == track.id })
    }
    fun playAll() { tracks.value.indexOfFirst { it.isOffline }.takeIf { it >= 0 }?.let { playback.playQueue(tracks.value, it) } }
    fun shuffle() = playback.playShuffled(tracks.value)

    fun addToPlaylist(ids: List<String>, playlist: Playlist) {
        viewModelScope.launch {
            val added = playlists.addTracks(playlist.id, ids)
            _message.value = UiMessage(addedMessage(added, ids.size, playlist.name), playlist.id)
        }
    }

    fun createPlaylistAndAdd(name: String, ids: List<String>) {
        viewModelScope.launch {
            val id = playlists.create(name)
            val added = playlists.addTracks(id, ids)
            _message.value = UiMessage(addedMessage(added, ids.size, name.trim()), id)
        }
    }

    fun playNext(t: Track) { playback.playNext(listOf(t)); _message.value = UiMessage(queuedMessage(if (t.isOffline) 1 else 0, true)) }
    fun addToQueue(t: Track) { playback.addToQueue(listOf(t)); _message.value = UiMessage(queuedMessage(if (t.isOffline) 1 else 0, false)) }

    fun messageShown() { _message.value = null }
}
