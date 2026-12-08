package com.andrexifor.musicsook.feature.playlists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.andrexifor.musicsook.core.media.AudioClassifier
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.core.model.Track
import com.andrexifor.musicsook.data.library.LibraryRepository
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.navigation.AddSongsRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SelectableTrack(val track: Track, val alreadyInPlaylist: Boolean)

@HiltViewModel
class AddSongsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    private val playlists: PlaylistRepository,
) : ViewModel() {
    private val playlistId = savedStateHandle.toRoute<AddSongsRoute>().playlistId

    val playlist: StateFlow<Playlist?> = playlists.observePlaylist(playlistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

    val items: StateFlow<List<SelectableTrack>> = combine(
        library.observeTracks(),
        playlists.observeTracks(playlistId).map { list -> list.map { it.id }.toSet() },
        _query,
    ) { all, inPlaylist, q ->
        val needle = AudioClassifier.normalize(q)
        all.filter { it.isOffline }
            .filter { needle.isBlank() || AudioClassifier.normalize("${it.title} ${it.artistLine}").contains(needle) }
            .map { SelectableTrack(it, it.id in inPlaylist) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onQueryChange(q: String) { _query.value = q }

    fun toggle(trackId: String) {
        _selected.value = _selected.value.let { if (trackId in it) it - trackId else it + trackId }
    }

    fun confirm(onDone: (Int) -> Unit) {
        val ids = items.value.map { it.track.id }.filter { it in _selected.value } +
            (_selected.value - items.value.map { it.track.id }.toSet()) // seleccionadas ocultas por la búsqueda
        viewModelScope.launch { onDone(playlists.addTracks(playlistId, ids)) }
    }
}
