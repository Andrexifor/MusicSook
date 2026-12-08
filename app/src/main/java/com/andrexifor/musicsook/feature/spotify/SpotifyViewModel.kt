package com.andrexifor.musicsook.feature.spotify

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import com.andrexifor.musicsook.data.spotify.ImportedPlaylist
import com.andrexifor.musicsook.data.spotify.SpotifyExportParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    @ApplicationContext private val context: Context,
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

    // --- Importar desde archivo (exportación de datos de Spotify) o texto, sin API ni Premium ---
    private val _filePreview = MutableStateFlow<List<ImportedPlaylist>?>(null)
    /** Playlists encontradas en los archivos elegidos, a la espera de confirmar. */
    val filePreview: StateFlow<List<ImportedPlaylist>?> = _filePreview.asStateFlow()

    private val _fileBusy = MutableStateFlow(false)
    val fileBusy: StateFlow<Boolean> = _fileBusy.asStateFlow()

    fun readFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _fileBusy.value = true
        viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    SpotifyExportParser.merge(uris.flatMap { readFile(it) })
                }.filter { it.tracks.isNotEmpty() }
                if (found.isEmpty()) {
                    _message.value = ImportMessage(
                        "No encontramos playlists. Elige el .zip de Spotify o los archivos Playlist1.json / YourLibrary.json.", null,
                    )
                } else {
                    _filePreview.value = found
                }
            } catch (e: Exception) {
                _message.value = ImportMessage("No se pudo leer el archivo: ${e.message}", null)
            } finally {
                _fileBusy.value = false
            }
        }
    }

    private fun readFile(uri: Uri): List<ImportedPlaylist> {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }.orEmpty()
        val mime = resolver.getType(uri).orEmpty()
        val input = resolver.openInputStream(uri) ?: return emptyList()
        return input.use { stream ->
            when {
                name.endsWith(".zip", true) || mime.contains("zip") -> SpotifyExportParser.parseZip(stream)
                name.endsWith(".json", true) || mime.contains("json") ->
                    SpotifyExportParser.parseJson(stream.readBytes().toString(Charsets.UTF_8))
                else -> listOf(
                    SpotifyExportParser.parseText(
                        name.substringBeforeLast('.').ifBlank { "Lista importada" },
                        stream.readBytes().toString(Charsets.UTF_8),
                    ),
                )
            }
        }
    }

    fun dismissPreview() { _filePreview.value = null }

    fun importFromFile(selected: List<ImportedPlaylist>) {
        _filePreview.value = null
        if (selected.isEmpty()) return
        _fileBusy.value = true
        viewModelScope.launch {
            try {
                val results = selected.map { repository.importFromFile(it) }
                _message.value = if (results.size == 1) {
                    ImportMessage(importSummary(results.first()), results.first().playlistId)
                } else {
                    ImportMessage(multiSummary(results), null)
                }
            } catch (e: Exception) {
                _message.value = ImportMessage("No se pudo importar: ${e.message}", null)
            } finally {
                _fileBusy.value = false
            }
        }
    }

    fun importText(name: String, text: String) {
        val playlist = SpotifyExportParser.parseText(name.trim().ifBlank { "Lista importada" }, text)
        if (playlist.tracks.isEmpty()) {
            _message.value = ImportMessage("No encontramos canciones en el texto.", null)
            return
        }
        importFromFile(listOf(playlist))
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

internal fun multiSummary(results: List<ImportResult>): String {
    val total = results.sumOf { it.total }
    val onDevice = results.sumOf { it.onDevice }
    return "${results.size} playlists importadas: $total canciones, $onDevice en tu teléfono"
}
