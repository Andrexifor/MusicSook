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
) : ViewModel() {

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

    fun search() {
        val q = _query.value.trim()
        if (q.length < 2) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.value = _state.value.copy(searching = true)
            val quality = preferences.preferences.first().downloadQuality
            val result = catalog.search(q, quality)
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
