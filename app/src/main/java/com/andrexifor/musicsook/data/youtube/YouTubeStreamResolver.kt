package com.andrexifor.musicsook.data.youtube

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse

/**
 * URL directa de un stream de audio y el User-Agent que exige YouTube para bajarla
 * (null = el User-Agent por defecto de la app).
 */
data class ResolvedStream(
    val url: String,
    val userAgent: String? = null,
    val videoId: String? = null,
    /** Extensión real del archivo: "m4a" (AAC) o "webm" (Opus). */
    val extension: String = YouTubeStreamResolver.extensionFromUrl(url),
)

/**
 * Obtiene la URL real del audio de un video de YouTube con NewPipeExtractor, que se encarga de
 * descifrar firmas, el parámetro `n` y elegir un cliente que YouTube no bloquee.
 */
@Singleton
class YouTubeStreamResolver @Inject constructor(private val http: OkHttpClient) {

    @Volatile private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(OkHttpNewPipeDownloader(http), LOCALIZATION)
                initialized = true
            }
        }
    }

    /** Videos de una playlist (hasta [maxVideos]). Bloqueante: llamar desde un hilo de IO. */
    fun fetchPlaylist(playlistId: String, maxVideos: Int): YouTubePlaylist {
        ensureInit()
        return wrap("la playlist") { NewPipePlaylists.fetch(playlistId, maxVideos) }
    }

    /** Playlists que coinciden con una búsqueda de texto. Bloqueante. */
    fun searchPlaylists(query: String, max: Int): List<YouTubePlaylistSummary> {
        ensureInit()
        return wrap("las playlists") { NewPipePlaylists.search(query, max) }
    }

    private inline fun <T> wrap(what: String, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException("No se pudo leer $what de YouTube: ${e.message}", e)
    }

    /** Bloqueante: llamar desde un hilo de IO. */
    fun resolve(videoId: String): ResolvedStream {
        ensureInit()
        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("NewPipe no pudo leer el video: ${e.message}", e)
        }
        val best = pickBest(info.audioStreams)
            ?: throw IOException("El video no tiene un stream de audio descargable")
        val ext = best.format?.suffix?.takeIf { it.isNotBlank() } ?: extensionFromUrl(best.content)
        return ResolvedStream(best.content, userAgentFor(best.content), videoId, ext)
    }

    companion object {
        private val LOCALIZATION = Localization("es", "ES")

        /** Stream progresivo (un solo archivo) con URL; prefiere M4A (AAC) y luego mayor bitrate. */
        internal fun pickBest(streams: List<AudioStream>): AudioStream? = streams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
            .sortedWith(
                compareByDescending<AudioStream> { it.format == MediaFormat.M4A }
                    .thenByDescending { it.averageBitrate.takeIf { b -> b > 0 } ?: it.bitrate },
            )
            .firstOrNull()

        /** Las URLs del cliente visionOS solo se pueden bajar con su User-Agent; las web, con uno de navegador. */
        fun userAgentFor(url: String): String? = when {
            YoutubeParsingHelper.isVisionOsStreamingUrl(url) -> YoutubeParsingHelper.getVisionOsUserAgent(LOCALIZATION)
            YoutubeParsingHelper.isWebStreamingUrl(url) -> BROWSER_USER_AGENT
            else -> null
        }

        /** Las URLs de googlevideo llevan el tipo en el parámetro mime ("audio/webm", "audio/mp4"). */
        fun extensionFromUrl(url: String): String {
            val mime = Regex("[?&]mime=([^&]+)").find(url)?.groupValues?.get(1)
                ?.let { java.net.URLDecoder.decode(it, "UTF-8") }.orEmpty()
            return if (mime.contains("webm", ignoreCase = true)) "webm" else "m4a"
        }

        const val BROWSER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    }
}

/** Adaptador para que NewPipeExtractor haga sus peticiones con el OkHttpClient de la app. */
private class OkHttpNewPipeDownloader(private val http: OkHttpClient) : Downloader() {
    override fun execute(request: NpRequest): NpResponse {
        val body = request.dataToSend()?.toRequestBody()
            ?: if (request.httpMethod() == "POST") ByteArray(0).toRequestBody() else null
        val builder = Request.Builder().url(request.url()).method(request.httpMethod(), body)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        if (request.headers().keys.none { it.equals("User-Agent", ignoreCase = true) }) {
            builder.header("User-Agent", YouTubeStreamResolver.BROWSER_USER_AGENT)
        }
        http.newCall(builder.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("YouTube pidió verificación (reCaptcha)", request.url())
            return NpResponse(r.code, r.message, r.headers.toMultimap(), r.body.string(), r.request.url.toString())
        }
    }
}
