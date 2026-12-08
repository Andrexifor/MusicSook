package com.andrexifor.musicsook.data.youtube

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.room.withTransaction
import com.andrexifor.musicsook.BuildConfig
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.database.dao.TrackDao
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.database.entity.TrackMatchEntity
import com.andrexifor.musicsook.core.di.IoDispatcher
import com.andrexifor.musicsook.core.model.MatchStatus
import com.andrexifor.musicsook.core.model.Origin
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class YouTubeQuotaException : IOException("Se acabaron las búsquedas de YouTube por hoy (unas 100 al día). Vuelve mañana.")

/**
 * Búsqueda con YouTube Data API v3 y videos guardados como canciones "solo con internet".
 * El audio nunca se descarga ni se extrae (ADR-001): se reproduce en el reproductor oficial embebido.
 */
@Singleton
class YouTubeRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val json: Json,
    private val db: MusicSookDatabase,
    private val trackDao: TrackDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val apiKey: String = BuildConfig.YOUTUBE_API_KEY
    val isConfigured: Boolean get() = apiKey.isNotBlank()

    /** Huella del certificado: permite restringir la API key a esta app en Google Cloud. */
    private val certSha1: String? by lazy { signingSha1(context) }

    suspend fun search(query: String, maxResults: Int = 20): List<YouTubeVideo> = withContext(io) {
        val url = "https://www.googleapis.com/youtube/v3/search".toHttpUrl().newBuilder()
            .addQueryParameter("part", "snippet")
            .addQueryParameter("type", "video")
            .addQueryParameter("videoCategoryId", "10") // Música
            .addQueryParameter("videoEmbeddable", "true")
            .addQueryParameter("videoSyndicated", "true")
            .addQueryParameter("maxResults", maxResults.toString())
            .addQueryParameter("q", query)
            .addQueryParameter("key", apiKey)
            .build().toString()
        val videos = YouTubeParsers.search(get(url))
        if (videos.isEmpty()) return@withContext emptyList()
        // 1 unidad de cuota: duración y si de verdad se puede insertar.
        val details = runCatching {
            YouTubeParsers.durations(
                get(
                    "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                        .addQueryParameter("part", "contentDetails,status")
                        .addQueryParameter("id", videos.joinToString(",") { it.id })
                        .addQueryParameter("key", apiKey)
                        .build().toString(),
                ),
            )
        }.getOrNull()
        if (details == null) videos else videos.filter { it.id in details }.map { it.copy(durationMs = details[it.id]) }
    }

    /** videoId de los videos ya guardados (para marcar los resultados). */
    val savedVideoIds: Flow<Set<String>> = trackDao.observeByOrigins(listOf(Origin.YOUTUBE))
        .map { list -> list.mapNotNull { it.track.originId }.toSet() }

    suspend fun save(video: YouTubeVideo): String = save(YouTubeItem.from(video))

    /** Guarda el video en la biblioteca y devuelve el id de la canción (idempotente). */
    suspend fun save(item: YouTubeItem): String = db.withTransaction {
        trackDao.findId(Origin.YOUTUBE, item.videoId) ?: UUID.randomUUID().toString().also { id ->
            trackDao.insert(
                TrackEntity(
                    id = id, title = item.title, artists = listOfNotNull(item.artist.ifBlank { null }),
                    durationMs = item.durationMs, artworkUrl = item.artworkUrl,
                    origin = Origin.YOUTUBE, originId = item.videoId,
                ),
            )
            trackDao.upsertMatch(
                TrackMatchEntity(
                    trackId = id, youtubeVideoId = item.videoId, score = 1.0,
                    status = MatchStatus.USER_CONFIRMED, matchedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun remove(videoId: String) {
        trackDao.findId(Origin.YOUTUBE, videoId)?.let { trackDao.delete(it) }
    }

    private fun get(url: String) = http.newCall(
        Request.Builder().url(url)
            .header("X-Android-Package", context.packageName)
            .apply { certSha1?.let { header("X-Android-Cert", it) } }
            .build(),
    ).execute().use { r ->
        val body = r.body.string()
        val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
        if (!r.isSuccessful) {
            val reason = YouTubeParsers.errorReason(parsed)
            when {
                reason == "quotaExceeded" || reason == "dailyLimitExceeded" -> throw YouTubeQuotaException()
                reason == "keyInvalid" || r.code == 400 && reason?.contains("API key", true) == true ->
                    throw IOException("La API key de YouTube no es válida.")
                r.code == 403 -> throw IOException("YouTube rechazó la búsqueda ($reason). Revisa las restricciones de la API key.")
                else -> throw IOException("YouTube respondió HTTP ${r.code}")
            }
        }
        parsed ?: throw IOException("Respuesta inválida de YouTube")
    }

    private companion object {
        @Suppress("DEPRECATION")
        fun signingSha1(context: Context): String? = runCatching {
            val pm = context.packageManager
            val sig = if (Build.VERSION.SDK_INT >= 28) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners?.firstOrNull()
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
            } ?: return null
            MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString("") { "%02X".format(it) }
        }.getOrNull()
    }
}
