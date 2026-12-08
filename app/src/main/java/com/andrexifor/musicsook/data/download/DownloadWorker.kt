package com.andrexifor.musicsook.data.download

import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.data.youtube.YouTubeStreamResolver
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
    private val youTubeResolver: YouTubeStreamResolver,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val trackId = inputData.getString(KEY_TRACK_ID) ?: return@withContext Result.failure()
        var url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        var userAgent = inputData.getString(KEY_USER_AGENT)
        val youtubeId = inputData.getString(KEY_YOUTUBE_ID)
        var extension = inputData.getString(KEY_EXTENSION) ?: "mp3"
        val localFiles = db.localFileDao()
        localFiles.setState(trackId, DownloadState.RUNNING)

        val dir = File(applicationContext.filesDir, "music").apply { mkdirs() }
        var part = File(dir, "$trackId.$extension.part")
        var target = File(dir, "$trackId.$extension")
        try {
            // Las URLs de YouTube caducan (~6 h) y pueden dar 403: en cada reintento se pide una nueva.
            // Sin URL (canciones de una playlist encoladas de golpe) se obtiene aquí la primera vez.
            if (youtubeId != null && (runAttemptCount > 0 || url.isBlank())) {
                val fresh = youTubeResolver.resolve(youtubeId)
                url = fresh.url
                userAgent = fresh.userAgent
                part.delete() // la URL nueva puede ser de otro formato: no se mezcla con lo ya bajado
                if (fresh.extension != extension) {
                    extension = fresh.extension
                    part = File(dir, "$trackId.$extension.part")
                    target = File(dir, "$trackId.$extension")
                    localFiles.setPath(trackId, Uri.fromFile(target).toString())
                }
            }
            download(url, part, userAgent, alwaysRange = youtubeId != null)
            if (target.exists()) target.delete()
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

    private suspend fun download(url: String, part: File, userAgent: String?, alwaysRange: Boolean) {
        val already = part.length()
        val request = Request.Builder().url(url).apply {
            // googlevideo.com corta las descargas sin Range: para YouTube se pide siempre ("bytes=0-").
            if (already > 0 || alwaysRange) header("Range", "bytes=$already-")
            userAgent?.let { header("User-Agent", it) }
        }.build()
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
        const val KEY_USER_AGENT = "userAgent"
        const val KEY_YOUTUBE_ID = "youtubeId"
        const val KEY_EXTENSION = "extension"
        private const val MAX_ATTEMPTS = 3
    }
}
