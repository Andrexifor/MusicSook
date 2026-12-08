package com.andrexifor.musicsook.feature.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.data.catalog.CatalogRepository
import com.andrexifor.musicsook.data.catalog.CatalogSource
import com.andrexifor.musicsook.data.catalog.CatalogTrack
import com.andrexifor.musicsook.data.download.DownloadRepository
import com.andrexifor.musicsook.data.download.DownloadStatus
import com.andrexifor.musicsook.data.download.EnqueueResult
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.data.youtube.YouTubeItem
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import com.andrexifor.musicsook.data.youtube.YouTubeRepository
import com.andrexifor.musicsook.data.youtube.YouTubeVideo
import com.andrexifor.musicsook.playback.PlaybackController
import com.andrexifor.musicsook.playback.PlayerUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchMode { FREE, YOUTUBE }

data class YouTubeUiState(
    val searching: Boolean = false,
    /** Última búsqueda hecha (para no gastar cuota repitiéndola). */
    val searchedQuery: String? = null,
    val results: List<YouTubeVideo> = emptyList(),
    val error: String? = null,
)

data class DownloadUiState(
    val searching: Boolean = false,
    val searched: Boolean = false,
    val results: List<CatalogTrack> = emptyList(),
    val failedSources: Set<CatalogSource> = emptySet(),
)

@HiltViewModel
class DownloadViewModel @Inject constructor(
    private val catalog: CatalogRepository,
    private val downloads: DownloadRepository,
    private val playback: PlaybackController,
    private val preferences: UserPreferencesRepository,
    private val youtube: YouTubeRepository,
    private val youtubePlayer: YouTubePlayerLauncher,
    private val playlists: PlaylistRepository,
) : ViewModel() {

    val youtubeConfigured: Boolean = youtube.isConfigured

    private val _mode = MutableStateFlow(SearchMode.FREE)
    val mode: StateFlow<SearchMode> = _mode.asStateFlow()

    private val _yt = MutableStateFlow(YouTubeUiState())
    val yt: StateFlow<YouTubeUiState> = _yt.asStateFlow()

    val savedVideos: StateFlow<Set<String>> = youtube.savedVideoIds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val allPlaylists: StateFlow<List<Playlist>> = playlists.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setMode(m: SearchMode) {
        _mode.value = m
        val q = _query.value.trim()
        // Al cambiar de modo se busca lo mismo, sin repetir búsquedas de YouTube ya hechas.
        when (m) {
            SearchMode.FREE -> if (q.length >= 2 && freeQuery != q) search()
            SearchMode.YOUTUBE -> if (q.length >= 2 && _yt.value.searchedQuery != q) search()
        }
    }

    private fun searchYouTube(q: String) {
        if (!youtube.isConfigured) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _yt.value = _yt.value.copy(searching = true, error = null)
            _yt.value = try {
                YouTubeUiState(searchedQuery = q, results = youtube.search(q))
            } catch (e: Exception) {
                YouTubeUiState(searchedQuery = null, results = _yt.value.results, error = e.message ?: "No se pudo buscar en YouTube")
            }
        }
    }

    fun playYouTube(index: Int) {
        youtubePlayer.play(_yt.value.results.map(YouTubeItem::from), index)
    }

    fun toggleSaved(video: YouTubeVideo) {
        viewModelScope.launch {
            if (video.id in savedVideos.value) {
                youtube.remove(video.id)
                _message.value = "Quitada de tu biblioteca"
            } else {
                youtube.save(video)
                _message.value = "Guardada en tu biblioteca · suena con internet"
            }
        }
    }

    fun addToPlaylist(video: YouTubeVideo, playlist: Playlist) {
        viewModelScope.launch {
            val added = playlists.addTrack(playlist.id, youtube.save(video))
            _message.value = if (added) "Agregada a ${playlist.name}" else "Ya estaba en ${playlist.name}"
        }
    }

    fun createPlaylistAndAdd(video: YouTubeVideo, name: String) {
        viewModelScope.launch {
            val id = playlists.create(name)
            playlists.addTrack(id, youtube.save(video))
            _message.value = "Agregada a ${name.trim()}"
        }
    }

    val sources: List<CatalogSource> = catalog.availableSources

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _state = MutableStateFlow(DownloadUiState())
    val state: StateFlow<DownloadUiState> = _state.asStateFlow()

    val statuses: StateFlow<Map<String, DownloadStatus>> = downloads.observeStatuses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val player: StateFlow<PlayerUiState> = playback.state

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(q: String) { _query.value = q }

    /** Consulta de la última búsqueda de música libre. */
    private var freeQuery: String? = null

    fun search() {
        val q = _query.value.trim()
        if (q.length < 2) return
        if (_mode.value == SearchMode.YOUTUBE) return searchYouTube(q)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.value = _state.value.copy(searching = true)
            val quality = preferences.preferences.first().downloadQuality
            val result = catalog.search(q, quality)
            freeQuery = q
            _state.value = DownloadUiState(
                searching = false, searched = true,
                results = result.tracks, failedSources = result.failedSources,
            )
        }
    }

    fun download(track: CatalogTrack) {
        viewModelScope.launch {
            _message.value = when (val r = downloads.enqueue(track)) {
                EnqueueResult.Started -> "Descargando \"${track.title}\""
                EnqueueResult.AlreadyDownloaded -> "Ya está en tu biblioteca"
                is EnqueueResult.NotEnoughSpace -> "Alcanzaste el límite de ${r.limitGb} GB. Puedes cambiarlo en Ajustes."
            }
        }
    }

    fun cancel(status: DownloadStatus) {
        viewModelScope.launch { downloads.delete(status.trackId) }
    }

    fun preview(track: CatalogTrack) {
        val id = previewId(track)
        val p = player.value
        if (p.currentTrackId == id) playback.togglePlayPause()
        else playback.playPreview(id, track.title, track.artist, track.artworkUrl, track.streamUrl)
    }

    fun messageShown() { _message.value = null }

    companion object {
        fun previewId(track: CatalogTrack) = "preview:${track.key}"
    }
}
