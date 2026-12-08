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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import com.andrexifor.musicsook.data.youtube.YouTubeParsers.s
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class YouTubeQuotaException : IOException("Se acabaron las búsquedas de YouTube por hoy (unas 100 al día). Vuelve mañana.")

/**
 * Búsqueda con YouTube Data API v3 y videos guardados como canciones "solo con internet".
 * Para descargar, el audio se extrae con NewPipeExtractor ([YouTubeStreamResolver]) y, si falla,
 * con los métodos de respaldo (Innertube directo, Piped, Cobalt, Invidious).
 */
@Singleton
class YouTubeRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val json: Json,
    private val db: MusicSookDatabase,
    private val trackDao: TrackDao,
    private val streamResolver: YouTubeStreamResolver,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val apiKey: String = BuildConfig.YOUTUBE_API_KEY
    val isConfigured: Boolean get() = true

    /** Huella del certificado: permite restringir la API key a esta app en Google Cloud. */
    private val certSha1: String? by lazy { signingSha1(context) }

    suspend fun search(query: String, maxResults: Int = 20): List<YouTubeVideo> = withContext(io) {
        if (apiKey.isNotBlank()) {
            val apiResults = runCatching {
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
                if (videos.isNotEmpty()) {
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
                } else emptyList()
            }.getOrNull()
            if (!apiResults.isNullOrEmpty()) return@withContext apiResults
        }

        val innertubeResults = runCatching { searchInnertube(query) }.getOrNull()
        if (!innertubeResults.isNullOrEmpty()) return@withContext innertubeResults.take(maxResults)

        emptyList()
    }

    suspend fun getByVideoId(videoId: String): YouTubeVideo? = withContext(io) {
        if (apiKey.isNotBlank()) {
            val apiVideo = runCatching {
                val url = "https://www.googleapis.com/youtube/v3/videos".toHttpUrl().newBuilder()
                    .addQueryParameter("part", "snippet,contentDetails")
                    .addQueryParameter("id", videoId)
                    .addQueryParameter("key", apiKey)
                    .build().toString()
                val parsed = get(url) as? JsonObject
                val items = (parsed?.get("items") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                val item = items.firstOrNull()
                if (item != null) {
                    val sn = item["snippet"] as? JsonObject
                    val title = sn?.s("title").orEmpty()
                    val channel = sn?.s("channelTitle").orEmpty()
                    val thumbs = sn?.get("thumbnails") as? JsonObject
                    val thumbUrl = YouTubeParsers.bestThumbnail(thumbs)
                    val durationIso = (item["contentDetails"] as? JsonObject)?.s("duration")
                    val durationMs = durationIso?.let(YouTubeParsers::isoDurationMs)
                    YouTubeVideo(
                        id = videoId,
                        rawTitle = YouTubeParsers.decodeEntities(title),
                        channel = YouTubeParsers.decodeEntities(channel),
                        thumbnailUrl = thumbUrl,
                        durationMs = durationMs,
                    )
                } else null
            }.getOrNull()
            if (apiVideo != null) return@withContext apiVideo
        }

        runCatching {
            val reqBody = """{
                "context": {
                    "client": {
                        "clientName": "ANDROID",
                        "clientVersion": "20.10.38",
                        "androidSdkVersion": 34,
                        "hl": "es",
                        "gl": "ES"
                    }
                },
                "videoId": "$videoId"
            }"""
            val request = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player")
                .header("Content-Type", "application/json")
                .header("User-Agent", ANDROID_USER_AGENT)
                .post(reqBody.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { r ->
                if (r.isSuccessful) {
                    val parsed = json.parseToJsonElement(r.body.string()) as? JsonObject
                    val videoDetails = parsed?.get("videoDetails") as? JsonObject
                    if (videoDetails != null) {
                        val title = videoDetails.s("title").orEmpty()
                        val author = videoDetails.s("author").orEmpty()
                        val durationSeconds = videoDetails.s("lengthSeconds")?.toLongOrNull()
                        val thumbs = (videoDetails["thumbnail"] as? JsonObject)?.get("thumbnails") as? JsonArray
                        val thumbList = thumbs?.mapNotNull { it as? JsonObject }.orEmpty()
                        val thumbUrl = thumbList.lastOrNull()?.s("url")
                        YouTubeVideo(
                            id = videoId,
                            rawTitle = YouTubeParsers.decodeEntities(title),
                            channel = YouTubeParsers.decodeEntities(author),
                            thumbnailUrl = thumbUrl,
                            durationMs = durationSeconds?.let { it * 1000 },
                        )
                    } else null
                } else null
            }
        }.getOrNull()
    }

    private fun searchInnertube(query: String): List<YouTubeVideo> {
        val reqBody = """{
            "context": {
                "client": {
                    "clientName": "WEB",
                    "clientVersion": "2.20240101.00.00",
                    "hl": "es",
                    "gl": "ES"
                }
            },
            "query": "$query"
        }"""
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/search")
            .header("Content-Type", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .post(reqBody.toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return emptyList()
            val parsed = json.parseToJsonElement(r.body.string())
            YouTubeParsers.parseInnertubeSearch(parsed)
        }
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

    /**
     * Quita un video guardado "solo con internet". Si la canción está descargada (o descargándose) no se toca:
     * borrarla aquí la sacaba de la biblioteca y dejaba el archivo huérfano. Devuelve false en ese caso.
     */
    suspend fun remove(videoId: String): Boolean {
        val id = trackDao.findId(Origin.YOUTUBE, videoId) ?: return true
        if (db.localFileDao().get(id) != null) return false
        trackDao.delete(id)
        return true
    }

    suspend fun getPlaylist(playlistId: String, maxVideos: Int = MAX_PLAYLIST_VIDEOS): YouTubePlaylist =
        withContext(io) { streamResolver.fetchPlaylist(playlistId, maxVideos) }

    suspend fun searchPlaylists(query: String, max: Int = 6): List<YouTubePlaylistSummary> =
        withContext(io) { streamResolver.searchPlaylists(query, max) }

    /** URL del audio + User-Agent con el que hay que bajarla. NewPipeExtractor primero; luego los respaldos. */
    suspend fun fetchAudioStream(videoId: String): ResolvedStream = withContext(io) {
        val newPipe = runCatching { streamResolver.resolve(videoId) }
        newPipe.getOrNull()?.takeIf { isStreamDownloadable(it.url, it.userAgent) }?.let { return@withContext it }
        try {
            ResolvedStream(fetchAudioStreamUrlFallback(videoId), videoId = videoId)
        } catch (e: IOException) {
            val reason = newPipe.exceptionOrNull()?.message ?: throw e
            throw IOException("No se pudo obtener el audio de YouTube ($reason)", e)
        }
    }

    private suspend fun fetchAudioStreamUrlFallback(videoId: String): String = withContext(io) {
        val clients = listOf(
            InnertubeClient("ANDROID_VR", "1.60.19", 32, ANDROID_VR_USER_AGENT),
            InnertubeClient("ANDROID", "20.10.38", 34, ANDROID_USER_AGENT),
            InnertubeClient("ANDROID", "20.10.38", 34, ANDROID_USER_AGENT),
            InnertubeClient("IOS", "20.10.4", null, IOS_USER_AGENT),
        )
        for (client in clients) {
            val urls = runCatching { fetchInnertubePlayerStreams(videoId, client) }.getOrDefault(emptyList())
            val working = urls.firstOrNull { isStreamDownloadable(it) }
            if (!working.isNullOrBlank()) return@withContext working
        }

        val pipedEndpoints = listOf(
            "https://pipedapi.kavin.rocks/streams/$videoId",
            "https://api.piped.video/streams/$videoId",
            "https://pipedapi.mha.fi/streams/$videoId",
        )
        for (endpoint in pipedEndpoints) {
            runCatching {
                val res = getRaw(endpoint)
                val jsonElem = runCatching { json.parseToJsonElement(res) }.getOrNull()
                jsonElem?.let { YouTubeParsers.parsePipedAudioUrl(it) }?.takeIf { it.isNotBlank() && isStreamDownloadable(it) }
            }.getOrNull()?.let { return@withContext it }
        }

        runCatching {
            val reqBody = """{"url":"https://www.youtube.com/watch?v=$videoId","downloadMode":"audio"}"""
            val request = Request.Builder()
                .url("https://api.cobalt.tools/")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .post(reqBody.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { r ->
                if (r.isSuccessful) {
                    val res = r.body.string()
                    val jsonElem = runCatching { json.parseToJsonElement(res) }.getOrNull()
                    jsonElem?.let { YouTubeParsers.parseCobaltAudioUrl(it) }?.takeIf { it.isNotBlank() && isStreamDownloadable(it) }
                } else null
            }
        }.getOrNull()?.let { return@withContext it }

        val invidiousEndpoints = listOf(
            "https://invidious.nerdvpn.de/api/v1/videos/$videoId",
            "https://inv.tux.pizza/api/v1/videos/$videoId",
        )
        for (endpoint in invidiousEndpoints) {
            runCatching {
                val res = getRaw(endpoint)
                val jsonElem = runCatching { json.parseToJsonElement(res) }.getOrNull()
                jsonElem?.let { YouTubeParsers.parseInvidiousAudioUrl(it) }?.takeIf { it.isNotBlank() && isStreamDownloadable(it) }
            }.getOrNull()?.let { return@withContext it }
        }

        throw IOException("No se pudo obtener el audio de YouTube. Inténtalo de nuevo más tarde.")
    }

    private data class InnertubeClient(
        val name: String,
        val version: String,
        val androidSdkVersion: Int?,
        val userAgent: String,
    )

    private fun fetchInnertubePlayerStreams(videoId: String, client: InnertubeClient): List<String> {
        val sdkLine = client.androidSdkVersion?.let { ""","androidSdkVersion": $it""" } ?: ""
        val reqBody = """{
            "context": {
                "client": {
                    "clientName": "${client.name}",
                    "clientVersion": "${client.version}"$sdkLine,
                    "hl": "es",
                    "gl": "ES"
                }
            },
            "videoId": "$videoId"
        }"""
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player")
            .header("Content-Type", "application/json")
            .header("User-Agent", client.userAgent)
            .post(reqBody.toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return emptyList()
            val jsonElem = json.parseToJsonElement(r.body.string())
            YouTubeParsers.parseInnertubePlayerStreamUrls(jsonElem)
        }
    }

    /** Verifica con 1 byte en 512 KB que la URL no devuelva 403 al descargar (YouTube bloquea adaptive sin PO token). */
    private fun isStreamDownloadable(url: String, userAgent: String? = null): Boolean = runCatching {
        val probe512k = Request.Builder()
            .url(url)
            .header("Range", "bytes=524288-524288")
            .apply { userAgent?.let { header("User-Agent", it) } }
            .build()
        http.newCall(probe512k).execute().use { r ->
            if (r.isSuccessful) return@runCatching true
            if (r.code != 416) return@runCatching false
        }
        val probeStart = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-0")
            .apply { userAgent?.let { header("User-Agent", it) } }
            .build()
        http.newCall(probeStart).execute().use { r -> r.isSuccessful }
    }.getOrDefault(false)

    private fun getRaw(url: String): String = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        r.body.string()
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

    companion object {
        /** Máximo de canciones que se cargan de una playlist (las muy largas se cortan). */
        const val MAX_PLAYLIST_VIDEOS = 300
        private const val ANDROID_USER_AGENT = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        private const val ANDROID_VR_USER_AGENT = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val IOS_USER_AGENT = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)"

        @Suppress("DEPRECATION")
        private fun signingSha1(context: Context): String? = runCatching {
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
