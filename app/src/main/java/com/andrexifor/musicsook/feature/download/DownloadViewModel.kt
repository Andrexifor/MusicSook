package com.andrexifor.musicsook.feature.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.Playlist
import com.andrexifor.musicsook.data.catalog.CatalogRepository
import com.andrexifor.musicsook.data.catalog.CatalogSource
import com.andrexifor.musicsook.data.catalog.CatalogTrack
import com.andrexifor.musicsook.data.download.DownloadRepository
import com.andrexifor.musicsook.data.download.DownloadStatus
import com.andrexifor.musicsook.data.download.EnqueueResult
import com.andrexifor.musicsook.data.playlist.PlaylistRepository
import com.andrexifor.musicsook.data.spotify.SpotifyRepository
import com.andrexifor.musicsook.data.spotify.SpotifyTrack
import com.andrexifor.musicsook.data.youtube.YouTubeItem
import com.andrexifor.musicsook.data.youtube.YouTubeParsers
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import com.andrexifor.musicsook.data.youtube.YouTubePlaylist
import com.andrexifor.musicsook.data.youtube.YouTubePlaylistSummary
import com.andrexifor.musicsook.data.youtube.YouTubeRepository
import com.andrexifor.musicsook.data.youtube.YouTubeVideo
import com.andrexifor.musicsook.playback.PlaybackController
import com.andrexifor.musicsook.playback.PlayerUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchMode { FREE, SPOTIFY, PODCAST }

data class YouTubeUiState(
    val searching: Boolean = false,
    val searchedQuery: String? = null,
    val results: List<YouTubeVideo> = emptyList(),
    val error: String? = null,
    /** Playlists que coinciden con la búsqueda de texto. */
    val playlists: List<YouTubePlaylistSummary> = emptyList(),
)

/** Playlist de YouTube abierta en Descargar (por enlace o desde la búsqueda). */
data class PlaylistUiState(
    val id: String,
    val title: String,
    val loading: Boolean = true,
    val playlist: YouTubePlaylist? = null,
    val error: String? = null,
    /** Encolando todas sus canciones. */
    val enqueuing: Boolean = false,
)

data class SpotifyUiState(
    val searching: Boolean = false,
    val searchedQuery: String? = null,
    val results: List<SpotifyTrack> = emptyList(),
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
    private val spotify: SpotifyRepository,
) : ViewModel() {

    val youtubeConfigured: Boolean = youtube.isConfigured

    private val _mode = MutableStateFlow(SearchMode.FREE)
    val mode: StateFlow<SearchMode> = _mode.asStateFlow()

    private val _yt = MutableStateFlow(YouTubeUiState())
    val yt: StateFlow<YouTubeUiState> = _yt.asStateFlow()

    private val _spotify = MutableStateFlow(SpotifyUiState())
    val spotifyState: StateFlow<SpotifyUiState> = _spotify.asStateFlow()

    val allPlaylists: StateFlow<List<Playlist>> = playlists.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setMode(m: SearchMode) {
        _mode.value = m
        val q = _query.value.trim()
        when (m) {
            SearchMode.FREE -> if (q.length >= 2 && freeQuery != q) search()
            SearchMode.SPOTIFY -> if (q.length >= 2 && _spotify.value.searchedQuery != q) search()
            SearchMode.PODCAST -> Unit // la búsqueda de podcasts la maneja PodcastViewModel
        }
    }

    private fun searchSpotify(q: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _spotify.value = _spotify.value.copy(searching = true, error = null)
            _spotify.value = try {
                SpotifyUiState(searchedQuery = q, results = spotify.search(q))
            } catch (e: Exception) {
                SpotifyUiState(searchedQuery = null, results = _spotify.value.results, error = e.message ?: "No se pudo buscar en Spotify")
            }
        }
    }

    fun playYouTube(index: Int) {
        youtubePlayer.play(_yt.value.results.map(YouTubeItem::from), index)
    }

    // ---------- Playlists de YouTube ----------

    private val _playlist = MutableStateFlow<PlaylistUiState?>(null)
    val playlist: StateFlow<PlaylistUiState?> = _playlist.asStateFlow()
    private var playlistJob: Job? = null

    fun openPlaylist(id: String, title: String = "Playlist de YouTube") {
        playlistJob?.cancel()
        _playlist.value = PlaylistUiState(id = id, title = title)
        playlistJob = viewModelScope.launch {
            _playlist.value = try {
                val pl = youtube.getPlaylist(id)
                PlaylistUiState(id = id, title = pl.title.ifBlank { title }, loading = false, playlist = pl)
            } catch (e: Exception) {
                PlaylistUiState(id = id, title = title, loading = false, error = e.message ?: "No se pudo abrir la playlist")
            }
        }
    }

    fun closePlaylist() {
        playlistJob?.cancel()
        _playlist.value = null
    }

    fun retryPlaylist() {
        _playlist.value?.let { openPlaylist(it.id, it.title) }
    }

    fun playPlaylist(index: Int) {
        val videos = _playlist.value?.playlist?.videos ?: return
        youtubePlayer.play(videos.map(YouTubeItem::from), index)
    }

    /**
     * Encola todas las canciones de la playlist que aún no estén descargadas ni en cola.
     * La URL del audio de cada una la obtiene el worker cuando le toca, así que esto es instantáneo.
     */
    fun downloadAllFromPlaylist() {
        val current = _playlist.value ?: return
        val videos = current.playlist?.videos ?: return
        if (current.enqueuing) return
        _playlist.value = current.copy(enqueuing = true)
        viewModelScope.launch {
            var started = 0
            var skipped = 0
            var noSpace: Int? = null
            for (video in videos) {
                val state = statuses.value[video.id]?.state
                if (state == DownloadState.COMPLETED || state == DownloadState.QUEUED || state == DownloadState.RUNNING) {
                    skipped++
                    continue
                }
                when (val r = runCatching { downloads.enqueueYouTube(video, stream = null) }.getOrNull()) {
                    EnqueueResult.Started -> started++
                    EnqueueResult.AlreadyDownloaded, EnqueueResult.InProgress -> skipped++
                    is EnqueueResult.NotEnoughSpace -> { noSpace = r.limitGb; break }
                    null -> Unit
                }
            }
            _playlist.update { it?.copy(enqueuing = false) }
            _message.value = buildString {
                append(if (started > 0) "Descargando $started canciones" else "No hay canciones nuevas para descargar")
                if (skipped > 0) append(" · $skipped ya estaban")
                noSpace?.let { append(" · alcanzaste el límite de $it GB") }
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

    private val _extractingYouTubeIds = MutableStateFlow<Set<String>>(emptySet())
    val extractingYouTubeIds: StateFlow<Set<String>> = _extractingYouTubeIds.asStateFlow()

    fun downloadYouTube(video: YouTubeVideo) {
        if (_extractingYouTubeIds.value.contains(video.id)) return
        if (alreadyHandled(video.id)) return
        viewModelScope.launch {
            _extractingYouTubeIds.update { it + video.id }
            try {
                val stream = youtube.fetchAudioStream(video.id)
                _message.value = when (val r = downloads.enqueueYouTube(video, stream)) {
                    EnqueueResult.Started -> "Descargando \"${video.title}\""
                    EnqueueResult.AlreadyDownloaded -> "Ya está descargada en tu biblioteca"
                    EnqueueResult.InProgress -> "Ya se está descargando"
                    is EnqueueResult.NotEnoughSpace -> "Alcanzaste el límite de ${r.limitGb} GB."
                }
            } catch (e: Exception) {
                _message.value = e.message ?: "No se pudo obtener el audio de la canción"
            } finally {
                _extractingYouTubeIds.update { it - video.id }
            }
        }
    }

    fun cancelYouTube(status: DownloadStatus) {
        viewModelScope.launch { downloads.delete(status.trackId) }
    }

    private val _extractingSpotifyIds = MutableStateFlow<Set<String>>(emptySet())
    val extractingSpotifyIds: StateFlow<Set<String>> = _extractingSpotifyIds.asStateFlow()

    fun downloadSpotify(track: SpotifyTrack) {
        if (_extractingSpotifyIds.value.contains(track.id)) return
        if (alreadyHandled(track.id)) return
        viewModelScope.launch {
            _extractingSpotifyIds.update { it + track.id }
            try {
                val stream = spotify.fetchAudioStream(track)
                _message.value = when (val r = downloads.enqueueSpotify(track, stream)) {
                    EnqueueResult.Started -> "Descargando \"${track.title}\""
                    EnqueueResult.AlreadyDownloaded -> "Ya está descargada en tu biblioteca"
                    EnqueueResult.InProgress -> "Ya se está descargando"
                    is EnqueueResult.NotEnoughSpace -> "Alcanzaste el límite de ${r.limitGb} GB."
                }
            } catch (e: Exception) {
                _message.value = e.message ?: "No se pudo obtener el audio de la canción"
            } finally {
                _extractingSpotifyIds.update { it - track.id }
            }
        }
    }

    fun cancelSpotify(status: DownloadStatus) {
        viewModelScope.launch { downloads.delete(status.trackId) }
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

    /** Consulta de la última búsqueda. */
    private var freeQuery: String? = null

    fun search() {
        val q = _query.value.trim()
        if (q.length < 2) return
        if (YouTubeParsers.extractYouTubePlaylistId(q) == null) closePlaylist()

        // Detectar enlace de Spotify
        val spotifyTrackId = SpotifyRepository.extractSpotifyTrackId(q)
        if (spotifyTrackId != null) {
            _mode.value = SearchMode.SPOTIFY
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                _spotify.value = _spotify.value.copy(searching = true, error = null)
                val track = spotify.getByTrackId(spotifyTrackId)
                if (track != null) {
                    _spotify.value = SpotifyUiState(searchedQuery = q, results = listOf(track))
                } else {
                    _spotify.value = SpotifyUiState(searchedQuery = q, error = "No se encontró la canción de Spotify con ese enlace")
                }
            }
            return
        }

        // Enlace de playlist de YouTube (también "watch?v=…&list=…": se abre la lista completa)
        val youtubePlaylistId = YouTubeParsers.extractYouTubePlaylistId(q)
        if (youtubePlaylistId != null) {
            _mode.value = SearchMode.FREE
            openPlaylist(youtubePlaylistId)
            return
        }

        // Detectar enlace de YouTube
        val youtubeVideoId = YouTubeParsers.extractYouTubeVideoId(q)
        if (youtubeVideoId != null) {
            _mode.value = SearchMode.FREE
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                _yt.value = _yt.value.copy(searching = true, error = null)
                val video = youtube.getByVideoId(youtubeVideoId)
                if (video != null) {
                    _yt.value = YouTubeUiState(searchedQuery = q, results = listOf(video))
                } else {
                    _yt.value = YouTubeUiState(searchedQuery = q, error = "No se encontró el video de YouTube con ese enlace")
                }
            }
            return
        }

        // Búsqueda normal por texto
        if (_mode.value == SearchMode.SPOTIFY) return searchSpotify(q)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.value = _state.value.copy(searching = true)
            _yt.value = _yt.value.copy(searching = true, error = null)
            val quality = preferences.preferences.first().downloadQuality
            val playlistsAsync = async { runCatching { youtube.searchPlaylists(q) }.getOrDefault(emptyList()) }
            val result = catalog.search(q, quality)
            val ytResult = runCatching { youtube.search(q) }.getOrDefault(emptyList())
            freeQuery = q
            _yt.value = YouTubeUiState(searchedQuery = q, results = ytResult, playlists = playlistsAsync.await())
            _state.value = DownloadUiState(
                searching = false, searched = true,
                results = result.tracks, failedSources = result.failedSources,
            )
        }
    }

    fun download(track: CatalogTrack) {
        if (alreadyHandled(track.key)) return
        viewModelScope.launch {
            _message.value = when (val r = downloads.enqueue(track)) {
                EnqueueResult.Started -> "Descargando \"${track.title}\""
                EnqueueResult.AlreadyDownloaded -> "Ya está en tu biblioteca"
                EnqueueResult.InProgress -> "Ya se está descargando"
                is EnqueueResult.NotEnoughSpace -> "Alcanzaste el límite de ${r.limitGb} GB. Puedes cambiarlo en Ajustes."
            }
        }
    }

    fun cancel(status: DownloadStatus) {
        viewModelScope.launch { downloads.delete(status.trackId) }
    }

    /** Evita bajar dos veces: si ya está descargada o en cola, solo avisa (y no gasta una extracción). */
    private fun alreadyHandled(key: String): Boolean {
        val message = when (statuses.value[key]?.state) {
            DownloadState.COMPLETED -> "Ya está descargada en tu biblioteca"
            DownloadState.QUEUED, DownloadState.RUNNING -> "Ya se está descargando"
            else -> return false
        }
        _message.value = message
        return true
    }

    fun preview(track: CatalogTrack) {
        val id = previewId(track)
        val p = player.value
        if (p.currentTrackId == id) playback.togglePlayPause()
        else playback.playPreview(id, track.title, track.artist, track.artworkUrl, track.streamUrl)
    }

    fun messageShown() { _message.value = null }

    fun showMessage(text: String) { _message.value = text }

    companion object {
        fun previewId(track: CatalogTrack) = "preview:${track.key}"
    }
}
