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
import com.andrexifor.musicsook.playback.PodcastProgressStore
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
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

/** Artista o álbum con sus canciones. */
data class TrackGroup(val name: String, val count: Int, val artworkUrl: String?)

enum class GroupKind { ARTIST, ALBUM }

/** Un programa de podcast en la Biblioteca con sus episodios descargados. */
data class PodcastShowGroup(val name: String, val artworkUrl: String?, val episodes: List<Track>)

/** Mensaje para el snackbar; [playlistId] permite ofrecer "Ver". */
data class UiMessage(val text: String, val playlistId: String? = null)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val playlists: PlaylistRepository,
    private val playback: PlaybackController,
    private val youtubePlayer: YouTubePlayerLauncher,
    private val preferences: UserPreferencesRepository,
    private val downloads: DownloadRepository,
    private val podcastProgress: PodcastProgressStore,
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

    /** Canciones (sin los episodios de podcast, que van en su propia pestaña). */
    val tracks: StateFlow<List<Track>> = combine(allTracks, _query) { list, q -> filter(list.filterNot { it.origin == Origin.PODCAST }, q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Episodios de podcast descargados, agrupados por programa. */
    val podcastShows: StateFlow<List<PodcastShowGroup>> = combine(allTracks, _query) { list, q ->
        filter(list.filter { it.origin == Origin.PODCAST }, q)
            .groupBy { it.album ?: it.artistLine }
            .map { (show, episodes) -> PodcastShowGroup(show, episodes.firstNotNullOfOrNull { it.artworkUrl }, episodes) }
            .sortedBy { it.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** trackId -> dónde quedó cada episodio. */
    val podcastPositions: StateFlow<Map<String, Long>> = podcastProgress.positions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val artists: StateFlow<List<TrackGroup>> = tracks.map { groups(it, GroupKind.ARTIST) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val albums: StateFlow<List<TrackGroup>> = tracks.map { groups(it, GroupKind.ALBUM) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selection = MutableStateFlow<Set<String>>(emptySet())
    val selection: StateFlow<Set<String>> = _selection.asStateFlow()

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
        if (track.isOnlineOnly) return youtubePlayer.playTracks(tracks.value, track)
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

    /** Reproduce un episodio; la cola son los demás episodios de su programa. Retoma donde quedó. */
    fun playEpisode(episode: Track) {
        if (!episode.isOffline) {
            _message.value = UiMessage("Este episodio todavía no termina de descargarse")
            return
        }
        val show = podcastShows.value.firstOrNull { g -> g.episodes.any { it.id == episode.id } }?.episodes ?: listOf(episode)
        playback.playQueue(show, show.indexOfFirst { it.id == episode.id }.coerceAtLeast(0))
    }

    /** Olvida dónde quedó: la próxima vez empieza desde el principio. */
    fun markEpisodeFinished(episode: Track) {
        viewModelScope.launch {
            podcastProgress.clear(episode.id)
            _message.value = UiMessage("Marcado como escuchado: ${episode.title}")
        }
    }

    fun addToPlaylist(trackIds: List<String>, playlist: Playlist) {
        viewModelScope.launch {
            val added = playlists.addTracks(playlist.id, trackIds)
            _message.value = UiMessage(addedMessage(added, trackIds.size, playlist.name), playlist.id)
            clearSelection()
        }
    }

    fun createPlaylistAndAdd(name: String, trackIds: List<String>) {
        viewModelScope.launch {
            val id = playlists.create(name)
            val added = playlists.addTracks(id, trackIds)
            _message.value = UiMessage(addedMessage(added, trackIds.size, name.trim()), id)
            clearSelection()
        }
    }

    // --- Selección múltiple ---
    fun toggleSelection(trackId: String) {
        _selection.value = _selection.value.let { if (trackId in it) it - trackId else it + trackId }
    }

    fun selectAll() { _selection.value = tracks.value.map { it.id }.toSet() }
    fun clearSelection() { _selection.value = emptySet() }

    fun playNext(tracks: List<Track>) {
        playback.playNext(tracks)
        _message.value = UiMessage(queuedMessage(tracks.count { it.isOffline }, next = true))
        clearSelection()
    }

    fun addToQueue(tracks: List<Track>) {
        playback.addToQueue(tracks)
        _message.value = UiMessage(queuedMessage(tracks.count { it.isOffline }, next = false))
        clearSelection()
    }

    fun selectedTracks(): List<Track> = tracks.value.filter { it.id in _selection.value }

    fun playSelection() {
        val selected = tracks.value.filter { it.id in _selection.value }
        if (selected.isNotEmpty()) playback.playQueue(selected, 0)
        clearSelection()
    }

    fun deleteDownload(track: Track) {
        // Primero sale de la cola: si no, el reproductor sigue tocando el archivo que ya tenía abierto.
        playback.removeTrack(track.id)
        viewModelScope.launch {
            if (track.origin == Origin.PODCAST) podcastProgress.clear(track.id)
            downloads.delete(track.id)
            _message.value = UiMessage(
                if (track.isOnlineOnly) "Quitada de tu biblioteca: ${track.title}" else "Descarga eliminada: ${track.title}",
            )
        }
    }

    fun messageShown() { _message.value = null }

    private fun groups(list: List<Track>, kind: GroupKind): List<TrackGroup> =
        list.groupBy { if (kind == GroupKind.ARTIST) it.artistLine.ifBlank { UNKNOWN_ARTIST } else it.album ?: "" }
            .filterKeys { it.isNotBlank() }
            .map { (name, items) -> TrackGroup(name, items.size, items.firstNotNullOfOrNull { it.artworkUrl }) }
            .sortedWith(compareBy<TrackGroup> { it.name == UNKNOWN_ARTIST }.thenBy { it.name.lowercase() })

    private fun filter(list: List<Track>, q: String): List<Track> {
        val needle = AudioClassifier.normalize(q)
        if (needle.isBlank()) return list
        return list.filter { t ->
            AudioClassifier.normalize("${t.title} ${t.artistLine} ${t.album.orEmpty()}").contains(needle)
        }
    }
}

const val UNKNOWN_ARTIST = "Artista desconocido"

internal fun addedMessage(added: Int, requested: Int, playlistName: String): String = when {
    added == 0 && requested == 1 -> "Ya estaba en $playlistName"
    added == 0 -> "Ya estaban todas en $playlistName"
    added == 1 -> "1 canción agregada a $playlistName"
    else -> "$added canciones agregadas a $playlistName"
}

internal fun queuedMessage(count: Int, next: Boolean): String = when {
    count == 0 -> "Solo se pueden encolar canciones guardadas en el teléfono"
    next && count == 1 -> "Sonará a continuación"
    next -> "$count canciones sonarán a continuación"
    count == 1 -> "Agregada a la cola"
    else -> "$count canciones agregadas a la cola"
}
