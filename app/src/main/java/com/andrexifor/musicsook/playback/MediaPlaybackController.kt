package com.andrexifor.musicsook.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val podcastProgress: PodcastProgressStore,
) : PlaybackController {

    /** Último episodio de podcast visto sonando, para guardar dónde quedó al cambiar o pausar. */
    private var podcastId: String? = null
    private var podcastPos = 0L
    private var podcastDur = 0L
    private var lastProgressSave = 0L

    // MediaController solo se usa desde el hilo principal.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerUiState())
    override val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val controller: Deferred<MediaController> = scope.async {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        MediaController.Builder(context, token).buildAsync().await().also { c ->
            val prefs = preferences.preferences.first()
            if (c.mediaItemCount == 0) {
                c.repeatMode = prefs.repeatMode
                c.shuffleModeEnabled = prefs.shuffleEnabled
            }
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) onItemChanged(player)
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !player.isPlaying) savePodcastProgress(player)
                    publish(player)
                }
                override fun onPlayerError(error: PlaybackException) {
                    _state.update { it.copy(error = error.message ?: "Error de reproducción") }
                }
            })
            publish(c)
        }
    }

    init {
        // Conecta al iniciar para reflejar una reproducción que siga activa en segundo plano.
        scope.launch {
            val c = controller.await()
            while (isActive) {
                if (c.isPlaying) {
                    _state.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0)) }
                    trackPodcast(c)
                    if (podcastId != null && System.currentTimeMillis() - lastProgressSave > 10_000) savePodcastProgress(c)
                }
                delay(500)
            }
        }
    }

    private fun Player.isPodcastItem(): Boolean =
        currentMediaItem?.mediaMetadata?.mediaType == androidx.media3.common.MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE

    /** Recuerda posición y duración del episodio que suena (para guardarlas aunque ya haya cambiado). */
    private fun trackPodcast(p: Player) {
        if (p.isPodcastItem()) {
            podcastId = p.currentMediaItem?.mediaId
            podcastPos = p.currentPosition.coerceAtLeast(0)
            podcastDur = p.duration.takeIf { it > 0 } ?: podcastDur
        }
    }

    private fun savePodcastProgress(p: Player) {
        trackPodcast(p)
        val id = podcastId ?: return
        val pos = podcastPos
        val dur = podcastDur
        lastProgressSave = System.currentTimeMillis()
        scope.launch { podcastProgress.save(id, pos, dur) }
    }

    /** Al cambiar de elemento: guarda el episodio anterior y, si el nuevo es un podcast empezado, lo retoma. */
    private fun onItemChanged(p: Player) {
        podcastId?.let { prev ->
            if (prev != p.currentMediaItem?.mediaId) {
                val pos = podcastPos
                val dur = podcastDur
                scope.launch { podcastProgress.save(prev, pos, dur) }
            }
        }
        podcastId = null
        podcastDur = 0
        lastProgressSave = System.currentTimeMillis()
        if (!p.isPodcastItem()) return
        val id = p.currentMediaItem?.mediaId ?: return
        scope.launch {
            val saved = podcastProgress.get(id)
            // Solo si sigue en el mismo episodio y no lo adelantaron a mano.
            if (saved > 0 && p.currentMediaItem?.mediaId == id && p.currentPosition < 3_000) p.seekTo(saved)
            trackPodcast(p)
        }
    }

    private fun publish(p: Player) {
        val meta = p.mediaMetadata
        _state.value = PlayerUiState(
            currentTrackId = p.currentMediaItem?.mediaId,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            artworkUri = meta.artworkUri?.toString(),
            isPlaying = p.isPlaying,
            isBuffering = p.playbackState == Player.STATE_BUFFERING,
            positionMs = p.currentPosition.coerceAtLeast(0),
            durationMs = p.duration.takeIf { it > 0 } ?: 0,
            repeatMode = when (p.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
            shuffle = p.shuffleModeEnabled,
            hasNext = p.hasNextMediaItem(),
            hasPrevious = p.hasPreviousMediaItem() || p.currentPosition > 3_000,
            error = p.playerError?.message,
            queue = buildQueue(p),
        )
    }

    /** Recorre la cola desde la canción actual respetando el orden aleatorio. */
    private fun buildQueue(p: Player): List<QueueEntry> {
        val timeline = p.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val out = mutableListOf<QueueEntry>()
        val seen = HashSet<Int>()
        var i = p.currentMediaItemIndex
        while (i != C.INDEX_UNSET && seen.add(i) && out.size < MAX_QUEUE_SHOWN) {
            val item = p.getMediaItemAt(i)
            out += QueueEntry(
                index = i,
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUri = item.mediaMetadata.artworkUri?.toString(),
            )
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        return out
    }

    private fun withController(block: (MediaController) -> Unit) {
        scope.launch { block(controller.await()) }
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int) {
        val start = tracks.getOrNull(startIndex) ?: return
        val playable = tracks.filter { it.isOffline }
        val index = playable.indexOfFirst { it.id == start.id }
        if (index < 0) return
        scope.launch {
            val c = controller.await()
            // Un episodio de podcast empieza donde quedaste.
            val startAt = if (start.origin == Origin.PODCAST) podcastProgress.get(start.id) else 0L
            lastProgressSave = System.currentTimeMillis()
            c.setMediaItems(playable.map { it.toMediaItem() }, index, startAt)
            c.prepare()
            c.play()
        }
    }

    override fun playShuffled(tracks: List<Track>) {
        val playable = tracks.filter { it.isOffline }
        if (playable.isEmpty()) return
        withController { c ->
            c.shuffleModeEnabled = true
            c.setMediaItems(playable.map { it.toMediaItem() }, playable.indices.random(), 0L)
            c.prepare()
            c.play()
            scope.launch { preferences.setShuffle(true) }
        }
    }

    override fun playPreview(id: String, title: String, artist: String?, artworkUrl: String?, streamUrl: String) {
        val uri = android.net.Uri.parse(streamUrl)
        val item = androidx.media3.common.MediaItem.Builder()
            .setMediaId(id)
            .setUri(uri)
            .setRequestMetadata(androidx.media3.common.MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setArtworkUri(artworkUrl?.let(android.net.Uri::parse))
                    .setIsPlayable(true)
                    .build(),
            )
            .build()
        withController { c ->
            c.setMediaItem(item)
            c.prepare()
            c.play()
        }
    }

    override fun playNext(tracks: List<Track>) {
        val items = tracks.filter { it.isOffline }.map { it.toMediaItem() }
        if (items.isEmpty()) return
        withController { c ->
            if (c.mediaItemCount == 0) {
                c.setMediaItems(items); c.prepare(); c.play()
            } else {
                c.addMediaItems(c.currentMediaItemIndex + 1, items)
            }
        }
    }

    override fun addToQueue(tracks: List<Track>) {
        val items = tracks.filter { it.isOffline }.map { it.toMediaItem() }
        if (items.isEmpty()) return
        withController { c ->
            val wasEmpty = c.mediaItemCount == 0
            c.addMediaItems(items)
            if (wasEmpty) { c.prepare(); c.play() }
        }
    }

    override fun skipToQueueItem(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    override fun removeFromQueue(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount && index != c.currentMediaItemIndex) c.removeMediaItem(index)
    }

    override fun removeTrack(trackId: String) = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == trackId) c.removeMediaItem(i)
        }
        if (c.mediaItemCount == 0) c.stop()
    }

    override fun pause() {
        if (controller != null) withController { it.pause() }
    }

    override fun togglePlayPause() = withController { c ->
        when {
            c.isPlaying -> c.pause()
            c.playbackState == Player.STATE_ENDED -> { c.seekToDefaultPosition(0); c.play() }
            c.playbackState == Player.STATE_IDLE -> { c.prepare(); c.play() }
            else -> c.play()
        }
    }

    override fun next() = withController { it.seekToNext() }
    override fun previous() = withController { it.seekToPrevious() }
    override fun seekTo(positionMs: Long) = withController {
        it.seekTo(positionMs)
        _state.update { s -> s.copy(positionMs = positionMs) }
    }

    override fun cycleRepeatMode() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        scope.launch { preferences.setRepeatMode(c.repeatMode) }
    }

    override fun toggleShuffle() = withController { c ->
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        scope.launch { preferences.setShuffle(c.shuffleModeEnabled) }
    }

    private companion object {
        const val MAX_QUEUE_SHOWN = 300
    }
}
