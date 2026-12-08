package com.andrexifor.musicsook.data.download

import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.model.DownloadState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Descarga un archivo de audio de forma reanudable (HTTP Range) a filesDir/music. */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val http: OkHttpClient,
    private val db: MusicSookDatabase,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val trackId = inputData.getString(KEY_TRACK_ID) ?: return@withContext Result.failure()
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val localFiles = db.localFileDao()
        localFiles.setState(trackId, DownloadState.RUNNING)

        val dir = File(applicationContext.filesDir, "music").apply { mkdirs() }
        val part = File(dir, "$trackId.mp3.part")
        val target = File(dir, "$trackId.mp3")
        try {
            download(url, part)
            if (!part.renameTo(target)) throw IOException("No se pudo mover el archivo")
            val durationMs = db.trackDao().getById(trackId)?.track?.durationMs
            val kbps = durationMs?.takeIf { it > 0 }?.let { (target.length() * 8 / it).toInt() }
            localFiles.complete(trackId, target.length(), kbps)
            inputData.getString(KEY_ARTWORK)?.let { saveArtwork(trackId, it) }
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) {
                localFiles.setState(trackId, DownloadState.QUEUED)
                Result.retry()
            } else {
                localFiles.setState(trackId, DownloadState.FAILED)
                Result.failure()
            }
        }
    }

    private suspend fun download(url: String, part: File) {
        val already = part.length()
        val request = Request.Builder().url(url).apply { if (already > 0) header("Range", "bytes=$already-") }.build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val resumed = response.code == 206
            val body = response.body
            val total = body.contentLength().takeIf { it > 0 }?.let { if (resumed) it + already else it }
            var written = if (resumed) already else 0L
            var lastReported = -1
            FileOutputStream(part, resumed).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isStopped) throw IOException("Cancelado")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        if (total != null) {
                            val pct = (written * 100 / total).toInt()
                            if (pct != lastReported) {
                                lastReported = pct
                                setProgress(workDataOf(DownloadRepository.KEY_PROGRESS to written.toFloat() / total))
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun saveArtwork(trackId: String, url: String) {
        runCatching {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return
                val dir = File(applicationContext.filesDir, "artwork").apply { mkdirs() }
                val file = File(dir, "$trackId.jpg")
                file.outputStream().use { r.body.byteStream().copyTo(it) }
                db.trackDao().setArtwork(trackId, Uri.fromFile(file).toString())
            }
        }
    }

    companion object {
        const val KEY_TRACK_ID = "trackId"
        const val KEY_URL = "url"
        const val KEY_ARTWORK = "artwork"
        private const val MAX_ATTEMPTS = 3
    }
}
