package com.andrexifor.musicsook.data.download

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.database.entity.LocalFileEntity
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.database.entity.TrackMatchEntity
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.di.IoDispatcher
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.MatchStatus
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.data.catalog.CatalogTrack
import com.andrexifor.musicsook.data.podcast.Podcast
import com.andrexifor.musicsook.data.podcast.PodcastEpisode
import com.andrexifor.musicsook.data.spotify.SpotifyTrack
import com.andrexifor.musicsook.data.youtube.ResolvedStream
import com.andrexifor.musicsook.data.youtube.YouTubeVideo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Estado de descarga de una canción del catálogo. */
data class DownloadStatus(val trackId: String, val state: DownloadState, val progress: Float? = null)

sealed interface EnqueueResult {
    data object Started : EnqueueResult
    data object AlreadyDownloaded : EnqueueResult
    data object InProgress : EnqueueResult
    data class NotEnoughSpace(val limitGb: Int) : EnqueueResult
}

@Singleton
class DownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: MusicSookDatabase,
    private val preferences: UserPreferencesRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val workManager get() = WorkManager.getInstance(context)
    private val trackDao = db.trackDao()
    private val localFileDao = db.localFileDao()

    val musicDir: File get() = File(context.filesDir, "music")

    val downloadedBytes: Flow<Long> = localFileDao.observeDownloadedBytes()

    /** Estado por clave de catálogo ("JAMENDO:123", "ARCHIVE:item/file.mp3", "videoId", "spotifyId"). */
    fun observeStatuses(): Flow<Map<String, DownloadStatus>> = combine(
        trackDao.observeAll(),
        workManager.getWorkInfosByTagFlow(TAG),
    ) { tracks, infos ->
        val progressById = infos
            .filter { it.state == WorkInfo.State.RUNNING }
            .mapNotNull { info ->
                val id = info.tags.firstOrNull { it.startsWith(TRACK_TAG) }?.removePrefix(TRACK_TAG) ?: return@mapNotNull null
                id to info.progress.getFloat(KEY_PROGRESS, 0f)
            }
            .toMap()
        tracks.flatMap { t ->
            val file = t.localFile ?: return@flatMap emptyList()
            val originId = t.track.originId
            val key = when {
                t.track.origin == Origin.YOUTUBE -> originId ?: t.track.id
                originId != null && originId.startsWith("SPOTIFY:") -> originId.removePrefix("SPOTIFY:")
                else -> "${t.track.origin.name}:${originId}"
            }
            val status = DownloadStatus(t.track.id, file.downloadState, progressById[t.track.id])
            // Una canción bajada desde Spotify también marca como descargado el video de YouTube que se usó.
            val matchedVideo = t.match?.youtubeVideoId?.takeIf { it != key }
            listOfNotNull(key to status, matchedVideo?.let { it to status })
        }.toMap()
    }

    suspend fun enqueueSpotify(track: SpotifyTrack, stream: ResolvedStream): EnqueueResult = withContext(io) {
        val prefs = preferences.preferences.first()
        val spotifyOriginId = "SPOTIFY:${track.id}"
        val existingId = trackDao.findId(Origin.LOCAL, spotifyOriginId)
        val existingFile = existingId?.let { localFileDao.get(it) }
        when (existingFile?.downloadState) {
            DownloadState.COMPLETED -> return@withContext EnqueueResult.AlreadyDownloaded
            DownloadState.QUEUED, DownloadState.RUNNING -> return@withContext EnqueueResult.InProgress
            else -> Unit
        }
        // ¿Ya está ese mismo audio, bajado desde YouTube o desde otra canción de Spotify?
        if (stream.videoId != null && trackDao.findDownloadedByVideoId(stream.videoId).let { it != null && it != existingId }) {
            return@withContext EnqueueResult.AlreadyDownloaded
        }

        val limit = prefs.storageLimitGb * 1_000_000_000L
        val estimated = track.durationMs?.let { it * 128 / 8 } ?: 4_000_000L
        if (localFileDao.downloadedBytes() + estimated > limit) {
            return@withContext EnqueueResult.NotEnoughSpace(prefs.storageLimitGb)
        }

        val trackId = existingId ?: UUID.randomUUID().toString()
        val file = File(musicDir, "$trackId.${stream.extension}")
        db.withTransaction {
            if (existingId == null) {
                trackDao.insert(
                    TrackEntity(
                        id = trackId,
                        title = track.title,
                        artists = listOf(track.artist),
                        album = track.album,
                        durationMs = track.durationMs,
                        artworkUrl = track.artworkUrl,
                        origin = Origin.LOCAL,
                        originId = spotifyOriginId,
                    ),
                )
            }
            // Se recuerda qué video se usó: sirve para detectar duplicados con YouTube.
            stream.videoId?.let { videoId ->
                trackDao.upsertMatch(
                    TrackMatchEntity(
                        trackId = trackId, youtubeVideoId = videoId, score = 1.0,
                        status = MatchStatus.AUTO, matchedAt = System.currentTimeMillis(),
                    ),
                )
            }
            localFileDao.upsert(
                LocalFileEntity(trackId = trackId, path = Uri.fromFile(file).toString(), sizeBytes = 0, downloadState = DownloadState.QUEUED),
            )
        }

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_TRACK_ID to trackId,
                    DownloadWorker.KEY_URL to stream.url,
                    DownloadWorker.KEY_USER_AGENT to stream.userAgent,
                    DownloadWorker.KEY_YOUTUBE_ID to stream.videoId,
                    DownloadWorker.KEY_EXTENSION to stream.extension,
                    DownloadWorker.KEY_ARTWORK to track.artworkUrl,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (prefs.downloadOnlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TRACK_TAG + trackId)
            .build()
        workManager.enqueueUniqueWork(workName(trackId), ExistingWorkPolicy.REPLACE, request)
        EnqueueResult.Started
    }

    /**
     * Encola un video de YouTube. Con [stream] = null la URL del audio la obtiene el worker cuando le toca
     * (así una playlist entera entra a la cola al instante).
     */
    suspend fun enqueueYouTube(video: YouTubeVideo, stream: ResolvedStream?): EnqueueResult = withContext(io) {
        val prefs = preferences.preferences.first()
        val existingId = trackDao.findId(Origin.YOUTUBE, video.id)
        val existingFile = existingId?.let { localFileDao.get(it) }
        when (existingFile?.downloadState) {
            DownloadState.COMPLETED -> return@withContext EnqueueResult.AlreadyDownloaded
            DownloadState.QUEUED, DownloadState.RUNNING -> return@withContext EnqueueResult.InProgress
            else -> Unit
        }
        // ¿Ya se bajó este video al descargar una canción de Spotify?
        if (trackDao.findDownloadedByVideoId(video.id).let { it != null && it != existingId }) {
            return@withContext EnqueueResult.AlreadyDownloaded
        }

        val limit = prefs.storageLimitGb * 1_000_000_000L
        val estimated = video.durationMs?.let { it * 128 / 8 } ?: 4_000_000L
        if (localFileDao.downloadedBytes() + estimated > limit) {
            return@withContext EnqueueResult.NotEnoughSpace(prefs.storageLimitGb)
        }

        val trackId = existingId ?: UUID.randomUUID().toString()
        val extension = stream?.extension ?: "m4a"
        val file = File(musicDir, "$trackId.$extension")
        db.withTransaction {
            if (existingId == null) {
                trackDao.insert(
                    TrackEntity(
                        id = trackId,
                        title = video.title,
                        artists = listOfNotNull(video.artist.ifBlank { null }),
                        durationMs = video.durationMs,
                        artworkUrl = video.thumbnailUrl,
                        origin = Origin.YOUTUBE,
                        originId = video.id,
                    ),
                )
                trackDao.upsertMatch(
                    TrackMatchEntity(
                        trackId = trackId,
                        youtubeVideoId = video.id,
                        score = 1.0,
                        status = MatchStatus.USER_CONFIRMED,
                        matchedAt = System.currentTimeMillis(),
                    ),
                )
            }
            localFileDao.upsert(
                LocalFileEntity(trackId = trackId, path = Uri.fromFile(file).toString(), sizeBytes = 0, downloadState = DownloadState.QUEUED),
            )
        }

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_TRACK_ID to trackId,
                    DownloadWorker.KEY_URL to stream?.url.orEmpty(),
                    DownloadWorker.KEY_USER_AGENT to stream?.userAgent,
                    DownloadWorker.KEY_YOUTUBE_ID to video.id,
                    DownloadWorker.KEY_EXTENSION to extension,
                    DownloadWorker.KEY_ARTWORK to video.thumbnailUrl,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (prefs.downloadOnlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TRACK_TAG + trackId)
            .build()
        workManager.enqueueUniqueWork(workName(trackId), ExistingWorkPolicy.REPLACE, request)
        EnqueueResult.Started
    }

    suspend fun enqueue(track: CatalogTrack): EnqueueResult = withContext(io) {
        val prefs = preferences.preferences.first()
        val existingId = trackDao.findId(track.source.origin, track.sourceId)
        val existingFile = existingId?.let { localFileDao.get(it) }
        when (existingFile?.downloadState) {
            DownloadState.COMPLETED -> return@withContext EnqueueResult.AlreadyDownloaded
            DownloadState.QUEUED, DownloadState.RUNNING -> return@withContext EnqueueResult.InProgress
            else -> Unit
        }

        val limit = prefs.storageLimitGb * 1_000_000_000L
        if (localFileDao.downloadedBytes() + estimateBytes(track) > limit) {
            return@withContext EnqueueResult.NotEnoughSpace(prefs.storageLimitGb)
        }

        val trackId = existingId ?: UUID.randomUUID().toString()
        val file = File(musicDir, "$trackId.${catalogExtension(track.downloadUrl)}")
        db.withTransaction {
            if (existingId == null) {
                trackDao.insert(
                    TrackEntity(
                        id = trackId,
                        title = track.title,
                        artists = listOfNotNull(track.artist),
                        album = track.album,
                        durationMs = track.durationMs,
                        origin = track.source.origin,
                        originId = track.sourceId,
                        license = track.licenseUrl,
                    ),
                )
            }
            localFileDao.upsert(
                LocalFileEntity(trackId = trackId, path = Uri.fromFile(file).toString(), sizeBytes = 0, downloadState = DownloadState.QUEUED),
            )
        }

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_TRACK_ID to trackId,
                    DownloadWorker.KEY_URL to track.downloadUrl,
                    DownloadWorker.KEY_EXTENSION to catalogExtension(track.downloadUrl),
                    DownloadWorker.KEY_ARTWORK to track.artworkUrl,
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (prefs.downloadOnlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TRACK_TAG + trackId)
            .build()
        workManager.enqueueUniqueWork(workName(trackId), ExistingWorkPolicy.REPLACE, request)
        EnqueueResult.Started
    }

    /**
     * Encola un episodio de podcast: del feed RSS (URL directa) o, si vino de YouTube, con su videoId
     * (el worker obtiene la URL del audio). Se guarda con origen PODCAST: va a su propia sección.
     */
    suspend fun enqueuePodcast(podcast: Podcast, episode: PodcastEpisode): EnqueueResult = withContext(io) {
        val prefs = preferences.preferences.first()
        val originId = episode.key(podcast.feedUrl)
        val existingId = trackDao.findId(Origin.PODCAST, originId)
        when (existingId?.let { localFileDao.get(it) }?.downloadState) {
            DownloadState.COMPLETED -> return@withContext EnqueueResult.AlreadyDownloaded
            DownloadState.QUEUED, DownloadState.RUNNING -> return@withContext EnqueueResult.InProgress
            else -> Unit
        }
        val limit = prefs.storageLimitGb * 1_000_000_000L
        // Los podcasts suelen ir a 64–128 kbps: se estima a 96 kbps si el feed no da el tamaño.
        val estimated = episode.sizeBytes ?: episode.durationMs?.let { it * 96 / 8 } ?: 30_000_000L
        if (localFileDao.downloadedBytes() + estimated > limit) {
            return@withContext EnqueueResult.NotEnoughSpace(prefs.storageLimitGb)
        }

        val trackId = existingId ?: UUID.randomUUID().toString()
        val fromYouTube = episode.youtubeVideoId != null
        val extension = if (fromYouTube) "m4a" else catalogExtension(episode.audioUrl)
        val file = File(musicDir, "$trackId.$extension")
        db.withTransaction {
            if (existingId == null) {
                trackDao.insert(
                    TrackEntity(
                        id = trackId,
                        title = episode.title,
                        artists = listOf(podcast.title),
                        album = podcast.title,
                        durationMs = episode.durationMs,
                        artworkUrl = episode.artworkUrl ?: podcast.artworkUrl,
                        origin = Origin.PODCAST,
                        originId = originId,
                    ),
                )
            }
            localFileDao.upsert(
                LocalFileEntity(trackId = trackId, path = Uri.fromFile(file).toString(), sizeBytes = 0, downloadState = DownloadState.QUEUED),
            )
        }

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_TRACK_ID to trackId,
                    DownloadWorker.KEY_URL to episode.audioUrl,
                    DownloadWorker.KEY_YOUTUBE_ID to episode.youtubeVideoId,
                    DownloadWorker.KEY_EXTENSION to extension,
                    DownloadWorker.KEY_ARTWORK to (episode.artworkUrl ?: podcast.artworkUrl),
                ),
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (prefs.downloadOnlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag(TAG)
            .addTag(TRACK_TAG + trackId)
            .build()
        workManager.enqueueUniqueWork(workName(trackId), ExistingWorkPolicy.REPLACE, request)
        EnqueueResult.Started
    }

    /** Cancela (si está en curso) y borra la descarga y su canción de la biblioteca. */
    suspend fun delete(trackId: String) = withContext(io) {
        workManager.cancelUniqueWork(workName(trackId))
        // Cualquier extensión (.mp3, .m4a, .webm) y su .part a medio bajar.
        musicDir.listFiles { f -> f.name.startsWith("$trackId.") }?.forEach { it.delete() }
        trackDao.getById(trackId)?.track?.artworkUrl?.let { url ->
            runCatching { File(java.net.URI(url)).takeIf { it.path.startsWith(context.filesDir.path) }?.delete() }
        }
        trackDao.delete(trackId)
    }

    companion object {
        const val TAG = "download"
        const val TRACK_TAG = "track:"
        const val KEY_PROGRESS = "progress"
        fun workName(trackId: String) = "download-$trackId"

        private val AUDIO_EXTENSIONS = setOf("mp3", "ogg", "oga", "opus", "flac", "m4a", "aac", "wav")

        /** Extensión del archivo del catálogo libre según su URL ("…/cancion.ogg" -> "ogg"); mp3 si no se sabe. */
        fun catalogExtension(url: String): String =
            url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
                .takeIf { it in AUDIO_EXTENSIONS } ?: "mp3"

        /** Si la fuente no da el tamaño, se estima a 128 kbps (o 4 MB si tampoco hay duración). */
        fun estimateBytes(track: CatalogTrack): Long =
            track.sizeBytes ?: track.durationMs?.let { it * 128 / 8 } ?: 4_000_000L
    }
}
