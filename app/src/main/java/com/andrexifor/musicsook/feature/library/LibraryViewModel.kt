package com.andrexifor.musicsook.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.media.AudioClassifier
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.core.model.Track
import com.andrexifor.musicsook.data.library.LibraryRepository
import com.andrexifor.musicsook.data.library.ScanState
import com.andrexifor.musicsook.data.download.DownloadRepository
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.playback.PlaybackController
import com.andrexifor.musicsook.playback.PlayerUiState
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

/** Mensaje para el snackbar; [playlistId] permite ofrecer "Ver". */
data class UiMessage(val text: String, val playlistId: String? = null)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val playback: PlaybackController,
    private val preferences: UserPreferencesRepository,
    private val downloads: DownloadRepository,
) : ViewModel() {

    val permission: String = library.permission
    private val _hasPermission = MutableStateFlow(library.hasPermission())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val allTracks = library.observeTracks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalCount: StateFlow<Int> = allTracks.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val tracks: StateFlow<List<Track>> = combine(allTracks, _query) { list, q -> filter(list, q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scanState: StateFlow<ScanState> = library.scanState
    val player: StateFlow<PlayerUiState> = playback.state
    val allPlaylists: StateFlow<List<Playlist>> = playlists.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val includeMessaging: StateFlow<Boolean> = preferences.preferences.map { it.includeMessagingAudio }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    fun onQueryChange(q: String) { _query.value = q }

    /** Se llama al volver a la pantalla (p. ej. desde Ajustes) y tras pedir el permiso. */
    fun refreshPermission() {
        val granted = library.hasPermission()
        val newlyGranted = granted && !_hasPermission.value
        _hasPermission.value = granted
        if (newlyGranted) refresh()
    }

    fun refresh() {
        viewModelScope.launch { library.sync() }
    }

    fun setIncludeMessaging(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setIncludeMessagingAudio(enabled)
            library.sync()
        }
    }

    fun play(track: Track) {
        if (!track.isOffline) {
            _message.value = UiMessage("Este archivo ya no está en el teléfono")
            return
        }
        val list = tracks.value
        playback.playQueue(list, list.indexOfFirst { it.id == track.id })
    }

    fun playAll() {
        val list = tracks.value
        val first = list.indexOfFirst { it.isOffline }
        if (first >= 0) playback.playQueue(list, first)
    }

    fun shuffleAll() = playback.playShuffled(tracks.value)

    fun addToPlaylist(trackId: String, playlist: Playlist) {
        viewModelScope.launch {
            val added = playlists.addTrack(playlist.id, trackId)
            _message.value = UiMessage(
                if (added) "Agregada a ${playlist.name}" else "Ya estaba en ${playlist.name}",
                playlist.id,
            )
        }
    }

    fun createPlaylistAndAdd(name: String, trackId: String) {
        viewModelScope.launch {
            val id = playlists.create(name)
            playlists.addTrack(id, trackId)
            _message.value = UiMessage("Agregada a ${name.trim()}", id)
        }
    }

    fun deleteDownload(track: Track) {
        viewModelScope.launch {
            downloads.delete(track.id)
            _message.value = UiMessage("Descarga eliminada: ${track.title}")
        }
    }

    fun messageShown() { _message.value = null }

    private fun filter(list: List<Track>, q: String): List<Track> {
        val needle = AudioClassifier.normalize(q)
        if (needle.isBlank()) return list
        return list.filter { t ->
            AudioClassifier.normalize("${t.title} ${t.artistLine} ${t.album.orEmpty()}").contains(needle)
        }
    }
}
