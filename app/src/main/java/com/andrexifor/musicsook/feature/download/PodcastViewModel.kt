package com.andrexifor.musicsook.feature.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.data.download.DownloadRepository
import com.andrexifor.musicsook.data.download.DownloadStatus
import com.andrexifor.musicsook.data.download.EnqueueResult
import com.andrexifor.musicsook.data.podcast.Podcast
import com.andrexifor.musicsook.data.podcast.PodcastEpisode
import com.andrexifor.musicsook.data.podcast.PodcastRepository
import com.andrexifor.musicsook.data.podcast.SpotifyPodcastLink
import com.andrexifor.musicsook.data.podcast.SpotifyPodcastResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PodcastSearchState(
    val searching: Boolean = false,
    val searchedQuery: String? = null,
    val shows: List<Podcast> = emptyList(),
    val error: String? = null,
)

/** Programa abierto en Descargar › Podcasts. */
data class PodcastShowState(
    val podcast: Podcast,
    val loading: Boolean = true,
    val episodes: List<PodcastEpisode> = emptyList(),
    val error: String? = null,
    /** Episodio que vino de un enlace de Spotify: se muestra arriba, destacado. */
    val highlighted: PodcastEpisode? = null,
    /** El programa no tiene feed público: solo se puede bajar [highlighted] (desde YouTube). */
    val noFeed: Boolean = false,
    val visibleCount: Int = PAGE,
    val enqueuing: Boolean = false,
) {
    companion object { const val PAGE = 50 }
}

@HiltViewModel
class PodcastViewModel @Inject constructor(
    private val podcasts: PodcastRepository,
    private val downloads: DownloadRepository,
) : ViewModel() {

    private val _search = MutableStateFlow(PodcastSearchState())
    val search: StateFlow<PodcastSearchState> = _search.asStateFlow()

    private val _show = MutableStateFlow<PodcastShowState?>(null)
    val show: StateFlow<PodcastShowState?> = _show.asStateFlow()

    /** Mensaje para la barra inferior (la pantalla lo muestra y llama a [messageShown]). */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val statuses: StateFlow<Map<String, DownloadStatus>> = downloads.observeStatuses()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var job: Job? = null

    /** Texto o enlace de Spotify (show o episodio). */
    fun submit(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val link = SpotifyPodcastLink.parse(q)
        if (link != null) return openSpotify(link)
        _show.value = null
        job?.cancel()
        job = viewModelScope.launch {
            _search.value = _search.value.copy(searching = true, error = null)
            _search.value = try {
                PodcastSearchState(searchedQuery = q, shows = podcasts.searchShows(q))
            } catch (e: Exception) {
                PodcastSearchState(searchedQuery = q, error = e.message ?: "No se pudo buscar podcasts")
            }
        }
    }

    private fun openSpotify(link: SpotifyPodcastLink) {
        job?.cancel()
        _show.value = PodcastShowState(Podcast(feedUrl = "", title = "Abriendo enlace de Spotify…", author = "", artworkUrl = null))
        job = viewModelScope.launch {
            _show.value = try {
                when (val r = podcasts.resolveSpotify(link)) {
                    is SpotifyPodcastResult.Show -> PodcastShowState(r.feed.podcast, loading = false, episodes = r.feed.episodes)
                    is SpotifyPodcastResult.Episode -> PodcastShowState(
                        podcast = r.podcast,
                        loading = false,
                        episodes = r.feed?.episodes.orEmpty(),
                        highlighted = r.episode,
                        noFeed = r.feed == null,
                    )
                }
            } catch (e: Exception) {
                PodcastShowState(
                    Podcast(feedUrl = "", title = "Enlace de Spotify", author = "", artworkUrl = null),
                    loading = false,
                    error = e.message ?: "No se pudo abrir el enlace",
                )
            }
        }
    }

    fun openShow(podcast: Podcast) {
        job?.cancel()
        _show.value = PodcastShowState(podcast)
        job = viewModelScope.launch {
            _show.value = try {
                val feed = podcasts.loadFeed(podcast.feedUrl, podcast)
                PodcastShowState(feed.podcast, loading = false, episodes = feed.episodes)
            } catch (e: Exception) {
                PodcastShowState(podcast, loading = false, error = e.message ?: "No se pudo leer el podcast")
            }
        }
    }

    fun retry() {
        val s = _show.value ?: return
        if (s.podcast.feedUrl.startsWith("http")) openShow(s.podcast)
    }

    fun closeShow() {
        job?.cancel()
        _show.value = null
    }

    fun showMore() = _show.update { it?.copy(visibleCount = it.visibleCount + PodcastShowState.PAGE) }

    /** Clave con la que DownloadRepository informa el estado de un episodio. */
    fun statusKey(podcast: Podcast, episode: PodcastEpisode) = "PODCAST:" + episode.key(podcast.feedUrl)

    fun download(episode: PodcastEpisode) {
        val s = _show.value ?: return
        viewModelScope.launch {
            _message.value = when (val r = downloads.enqueuePodcast(s.podcast, episode)) {
                EnqueueResult.Started -> "Descargando \"${episode.title}\""
                EnqueueResult.AlreadyDownloaded -> "Ya está descargado en tu Biblioteca › Podcasts"
                EnqueueResult.InProgress -> "Ya se está descargando"
                is EnqueueResult.NotEnoughSpace -> "Alcanzaste el límite de ${r.limitGb} GB. Puedes cambiarlo en Ajustes."
            }
        }
    }

    fun cancel(status: DownloadStatus) {
        viewModelScope.launch { downloads.delete(status.trackId) }
    }

    /** Encola los [count] episodios más nuevos que falten (null = todos). */
    fun downloadLatest(count: Int?) {
        val s = _show.value ?: return
        if (s.enqueuing) return
        val pending = s.episodes.filter { ep ->
            val st = statuses.value[statusKey(s.podcast, ep)]?.state
            st != DownloadState.COMPLETED && st != DownloadState.QUEUED && st != DownloadState.RUNNING
        }.let { if (count != null) it.take(count) else it }
        if (pending.isEmpty()) {
            _message.value = "Ya tienes esos episodios"
            return
        }
        _show.value = s.copy(enqueuing = true)
        viewModelScope.launch {
            var started = 0
            var noSpace: Int? = null
            for (ep in pending) {
                when (val r = runCatching { downloads.enqueuePodcast(s.podcast, ep) }.getOrNull()) {
                    EnqueueResult.Started -> started++
                    is EnqueueResult.NotEnoughSpace -> { noSpace = r.limitGb; break }
                    else -> Unit
                }
            }
            _show.update { it?.copy(enqueuing = false) }
            _message.value = buildString {
                append(if (started == 1) "Descargando 1 episodio" else "Descargando $started episodios")
                noSpace?.let { append(" · alcanzaste el límite de $it GB") }
            }
        }
    }

    fun messageShown() { _message.value = null }
}
