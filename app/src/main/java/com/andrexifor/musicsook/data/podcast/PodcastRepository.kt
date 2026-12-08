package com.andrexifor.musicsook.data.podcast

import com.andrexifor.musicsook.core.di.IoDispatcher
import com.andrexifor.musicsook.data.youtube.YouTubeMatcher
import com.andrexifor.musicsook.data.youtube.YouTubeRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Resultado de abrir un enlace de podcast de Spotify. */
sealed interface SpotifyPodcastResult {
    /** Enlace a un programa: se abre su feed. */
    data class Show(val feed: PodcastFeed) : SpotifyPodcastResult

    /**
     * Enlace a un episodio. [episode] viene del feed o, si no estaba ahí, de YouTube.
     * [feed] es null si el programa no tiene feed público (exclusivo de Spotify).
     */
    data class Episode(val podcast: Podcast, val feed: PodcastFeed?, val episode: PodcastEpisode) : SpotifyPodcastResult
}

/**
 * Podcasts sin pasar por el audio de Spotify (que tiene DRM): Spotify solo da el nombre; el audio se baja del
 * feed RSS público del programa, que se encuentra con el buscador de podcasts de Apple. Si un episodio no está
 * en ningún feed, se busca en YouTube.
 */
@Singleton
class PodcastRepository @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val youtube: YouTubeRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val feedCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, PodcastFeed>>()

    /** Busca programas por nombre en el directorio de podcasts de Apple (gratis, sin clave). */
    suspend fun searchShows(term: String, limit: Int = 25): List<Podcast> = withContext(io) {
        val country = Locale.getDefault().country.takeIf { it.length == 2 }
        val local = if (country != null) runCatching { itunesSearch(term, limit, country) }.getOrDefault(emptyList()) else emptyList()
        // Si en la tienda del país no aparece, se busca en la global (EE. UU.).
        local.ifEmpty { itunesSearch(term, limit, null) }
    }

    private fun itunesSearch(term: String, limit: Int, country: String?): List<Podcast> {
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("media", "podcast")
            .addQueryParameter("entity", "podcast")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("term", term)
            .apply { country?.let { addQueryParameter("country", it) } }
            .build()
        val body = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("El buscador de podcasts respondió ${r.code}")
            r.body.string()
        }
        val results = (json.parseToJsonElement(body) as? JsonObject)?.get("results") as? JsonArray ?: return emptyList()
        return results.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val feed = o.str("feedUrl") ?: return@mapNotNull null
            Podcast(
                feedUrl = feed,
                title = o.str("collectionName") ?: o.str("trackName") ?: return@mapNotNull null,
                author = o.str("artistName").orEmpty(),
                artworkUrl = o.str("artworkUrl600") ?: o.str("artworkUrl100"),
                episodeCount = (o["trackCount"] as? JsonPrimitive)?.intOrNull ?: -1,
            )
        }.distinctBy { it.feedUrl }
    }

    /** Descarga y lee el feed (cacheado 15 min). */
    suspend fun loadFeed(feedUrl: String, fallback: Podcast? = null): PodcastFeed = withContext(io) {
        feedCache[feedUrl]?.takeIf { System.currentTimeMillis() - it.first < 15 * 60_000 }?.let { return@withContext it.second }
        val request = Request.Builder().url(feedUrl)
            .header("User-Agent", "MusicSook/1.0 (podcast; Android)")
            .header("Accept", "application/rss+xml, application/xml;q=0.9, */*;q=0.8")
            .build()
        val parsed = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("El feed del podcast respondió ${r.code}")
            runCatching { PodcastFeedParser.parse(r.body.byteStream(), feedUrl) }
                .getOrElse { throw IOException("El feed del podcast no se pudo leer", it) }
        }
        // El buscador suele tener mejor portada y autor que el feed.
        val feed = if (fallback == null) parsed else parsed.copy(
            podcast = parsed.podcast.copy(
                title = parsed.podcast.title.takeIf { it != "Podcast" } ?: fallback.title,
                author = parsed.podcast.author.ifBlank { fallback.author },
                artworkUrl = fallback.artworkUrl ?: parsed.podcast.artworkUrl,
                episodeCount = parsed.episodes.size,
            ),
        )
        feedCache[feedUrl] = System.currentTimeMillis() to feed
        feed
    }

    /** Abre un enlace de Spotify (show o episodio) y encuentra el audio fuera de Spotify. */
    suspend fun resolveSpotify(link: SpotifyPodcastLink): SpotifyPodcastResult = withContext(io) {
        val ref = fetchSpotifyRef(link)
            ?: throw IOException("No se pudo leer el enlace de Spotify. Revisa que sea un podcast público.")
        val show = runCatching { PodcastMatcher.pickShow(ref.showName, searchShows(ref.showName)) }.getOrNull()
        val feed = show?.let { runCatching { loadFeed(it.feedUrl, it) }.getOrNull() }

        if (link.type == SpotifyPodcastLink.Type.SHOW) {
            return@withContext SpotifyPodcastResult.Show(
                feed ?: throw IOException(
                    "\"${ref.showName}\" parece exclusivo de Spotify: no tiene un feed público para descargar. " +
                        "Prueba buscando un episodio concreto (se intentará en YouTube).",
                ),
            )
        }
        val fromFeed = feed?.let { PodcastMatcher.pickEpisode(ref, it.episodes) }
        if (fromFeed != null) return@withContext SpotifyPodcastResult.Episode(feed.podcast, feed, fromFeed)

        // Respaldo: el mismo episodio subido a YouTube.
        val fromYouTube = findOnYouTube(ref)
            ?: throw IOException(
                "No encontramos \"${ref.episodeTitle}\" fuera de Spotify (ni en su feed ni en YouTube). " +
                    "Puede ser un episodio exclusivo.",
            )
        val podcast = feed?.podcast ?: Podcast(
            feedUrl = "spotify-show:" + YouTubeMatcher.normalize(ref.showName),
            title = ref.showName,
            author = "",
            artworkUrl = ref.artworkUrl,
        )
        SpotifyPodcastResult.Episode(podcast, feed, fromYouTube)
    }

    /** Busca el episodio en YouTube y lo acepta solo si la duración cuadra (los podcasts son largos). */
    private suspend fun findOnYouTube(ref: SpotifyPodcastRef): PodcastEpisode? {
        val title = ref.episodeTitle ?: return null
        val candidates = runCatching { youtube.search("${ref.showName} $title", maxResults = 8) }.getOrDefault(emptyList())
        val best = YouTubeMatcher.pickBest(title, ref.showName, ref.durationMs, candidates) ?: return null
        val wantedMs = ref.durationMs
        val gotMs = best.durationMs
        if (wantedMs != null && gotMs != null && kotlin.math.abs(wantedMs - gotMs) > maxOf(120_000L, wantedMs / 10)) return null
        return PodcastEpisode(
            guid = "yt:${best.id}",
            title = title,
            publishedAtMs = ref.releaseDateMs,
            durationMs = gotMs ?: wantedMs,
            audioUrl = "",
            sizeBytes = null,
            artworkUrl = ref.artworkUrl ?: best.thumbnailUrl,
            youtubeVideoId = best.id,
        )
    }

    /** Datos públicos de la página "embed" de Spotify (no necesita token ni Premium). */
    private fun fetchSpotifyRef(link: SpotifyPodcastLink): SpotifyPodcastRef? = runCatching {
        val type = if (link.type == SpotifyPodcastLink.Type.SHOW) "show" else "episode"
        val request = Request.Builder()
            .url("https://open.spotify.com/embed/$type/${link.id}")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .build()
        val html = http.newCall(request).execute().use { r -> if (r.isSuccessful) r.body.string() else null } ?: return@runCatching null
        val data = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).find(html)
            ?.groupValues?.get(1) ?: return@runCatching null
        val entity = (json.parseToJsonElement(data) as? JsonObject)
            .obj("props").obj("pageProps").obj("state").obj("data").obj("entity") ?: return@runCatching null
        // En el embed de un show, la entidad es su último episodio: el nombre del programa va en "subtitle".
        val showName = entity.str("subtitle")?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val images = (entity.obj("visualIdentity")?.get("image") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val artwork = images.maxByOrNull { (it["maxWidth"] as? JsonPrimitive)?.longOrNull ?: 0 }?.str("url")
        if (link.type == SpotifyPodcastLink.Type.SHOW) {
            SpotifyPodcastRef(showName = showName, artworkUrl = artwork)
        } else {
            SpotifyPodcastRef(
                showName = showName,
                episodeTitle = entity.str("title") ?: entity.str("name"),
                releaseDateMs = entity.obj("releaseDate")?.str("isoString")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                durationMs = (entity["duration"] as? JsonPrimitive)?.longOrNull,
                artworkUrl = artwork,
            )
        }
    }.getOrNull()

    private fun JsonObject?.obj(key: String): JsonObject? = this?.get(key) as? JsonObject
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}

/** Enlace de Spotify a un programa o a un episodio. */
data class SpotifyPodcastLink(val type: Type, val id: String) {
    enum class Type { SHOW, EPISODE }

    companion object {
        private val URL = Regex("""open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?(show|episode)/([A-Za-z0-9]{22})""")
        private val URI = Regex("""spotify:(show|episode):([A-Za-z0-9]{22})""")

        fun parse(input: String): SpotifyPodcastLink? {
            val m = URL.find(input) ?: URI.find(input) ?: return null
            val type = if (m.groupValues[1] == "show") Type.SHOW else Type.EPISODE
            return SpotifyPodcastLink(type, m.groupValues[2])
        }
    }
}
