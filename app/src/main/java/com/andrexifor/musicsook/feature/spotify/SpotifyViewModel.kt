package com.andrexifor.musicsook.feature.spotify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.data.spotify.ImportResult
import com.andrexifor.musicsook.data.spotify.SpotifyAuthException
import com.andrexifor.musicsook.data.spotify.SpotifyPlaylist
import com.andrexifor.musicsook.data.spotify.SpotifyRepository
import com.andrexifor.musicsook.data.spotify.SpotifyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistsLoad(
    val loading: Boolean = false,
    val playlists: List<SpotifyPlaylist> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class SpotifyViewModel @Inject constructor(
    private val repository: SpotifyRepository,
) : ViewModel() {
    val state: StateFlow<SpotifyState?> = repository.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val imported: StateFlow<Map<String, String>> = repository.importedLinks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val connectError = repository.connectError

    private val _load = MutableStateFlow(PlaylistsLoad())
    val load: StateFlow<PlaylistsLoad> = _load.asStateFlow()

    private val _importing = MutableStateFlow<Set<String>>(emptySet())
    val importing: StateFlow<Set<String>> = _importing.asStateFlow()

    private val _message = MutableStateFlow<ImportMessage?>(null)
    val message: StateFlow<ImportMessage?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            repository.state.distinctUntilChanged().collect { if (it is SpotifyState.Connected) refresh() }
        }
    }

    suspend fun loginUrl(): String = repository.loginUrl()

    fun refresh() {
        if (_load.value.loading) return
        _load.value = _load.value.copy(loading = true, error = null)
        viewModelScope.launch {
            _load.value = try {
                PlaylistsLoad(playlists = repository.playlists())
            } catch (e: SpotifyAuthException) {
                repository.disconnect()
                PlaylistsLoad(error = e.message)
            } catch (e: Exception) {
                PlaylistsLoad(playlists = _load.value.playlists, error = e.message ?: "No se pudo conectar con Spotify")
            }
        }
    }

    fun import(p: SpotifyPlaylist) {
        if (p.id in _importing.value) return
        _importing.value += p.id
        viewModelScope.launch {
            _message.value = try {
                val r = repository.import(p)
                ImportMessage(importSummary(r), r.playlistId)
            } catch (e: Exception) {
                ImportMessage(e.message ?: "No se pudo importar ${p.name}", null)
            } finally {
                _importing.value -= p.id
            }
        }
    }

    fun disconnect() = viewModelScope.launch {
        repository.disconnect()
        _load.value = PlaylistsLoad()
    }

    fun messageShown() { _message.value = null }
    fun connectErrorShown() = repository.reportConnectError(null)
}

data class ImportMessage(val text: String, val playlistId: String?)

internal fun importSummary(r: ImportResult): String = buildString {
    append("\"${r.name}\" importada: ")
    append(if (r.total == 1) "1 canción" else "${r.total} canciones")
    if (r.total > 0) append(if (r.onDevice == r.total) ", todas en tu teléfono" else ", ${r.onDevice} en tu teléfono")
}
