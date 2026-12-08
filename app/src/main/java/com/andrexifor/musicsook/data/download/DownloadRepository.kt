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
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.di.IoDispatcher
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.data.catalog.CatalogTrack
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

    /** Estado por clave de catálogo ("JAMENDO:123", "ARCHIVE:item/file.mp3"). */
    fun observeStatuses(): Flow<Map<String, DownloadStatus>> = combine(
        trackDao.observeByOrigins(listOf(Origin.JAMENDO, Origin.ARCHIVE)),
        workManager.getWorkInfosByTagFlow(TAG),
    ) { tracks, infos ->
        val progressById = infos
            .filter { it.state == WorkInfo.State.RUNNING }
            .associate { info -> info.tags.first { it.startsWith(TRACK_TAG) }.removePrefix(TRACK_TAG) to info.progress.getFloat(KEY_PROGRESS, 0f) }
        tracks.mapNotNull { t ->
            val file = t.localFile ?: return@mapNotNull null
            "${t.track.origin.name}:${t.track.originId}" to
                DownloadStatus(t.track.id, file.downloadState, progressById[t.track.id])
        }.toMap()
    }

    suspend fun enqueue(track: CatalogTrack): EnqueueResult = withContext(io) {
        val prefs = preferences.preferences.first()
        val existingId = trackDao.findId(track.source.origin, track.sourceId)
        val existingFile = existingId?.let { localFileDao.get(it) }
        if (existingFile?.downloadState == DownloadState.COMPLETED) return@withContext EnqueueResult.AlreadyDownloaded

        val limit = prefs.storageLimitGb * 1_000_000_000L
        if (localFileDao.downloadedBytes() + estimateBytes(track) > limit) {
            return@withContext EnqueueResult.NotEnoughSpace(prefs.storageLimitGb)
        }

        val trackId = existingId ?: UUID.randomUUID().toString()
        val file = File(musicDir, "$trackId.mp3")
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

    /** Cancela (si está en curso) y borra la descarga y su canción de la biblioteca. */
    suspend fun delete(trackId: String) = withContext(io) {
        workManager.cancelUniqueWork(workName(trackId))
        File(musicDir, "$trackId.mp3").delete()
        File(musicDir, "$trackId.mp3.part").delete()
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

        /** Si la fuente no da el tamaño, se estima a 128 kbps (o 4 MB si tampoco hay duración). */
        fun estimateBytes(track: CatalogTrack): Long =
            track.sizeBytes ?: track.durationMs?.let { it * 128 / 8 } ?: 4_000_000L
    }
}
