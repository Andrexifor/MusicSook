package com.andrexifor.musicsook.data.spotify

import com.andrexifor.musicsook.core.di.IoDispatcher
import com.andrexifor.musicsook.data.youtube.ResolvedStream
import com.andrexifor.musicsook.data.youtube.YouTubeMatcher
import com.andrexifor.musicsook.data.youtube.YouTubeRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class SpotifyTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String?,
    val artworkUrl: String?,
    val durationMs: Long?,
)

@Singleton
class SpotifyRepository @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val youtube: YouTubeRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private var accessToken: String? = null
    private var tokenExpirationMs: Long = 0

    private suspend fun getAccessToken(): String = withContext(io) {
        val now = System.currentTimeMillis()
        if (accessToken != null && now < tokenExpirationMs - 60_000) {
            return@withContext accessToken!!
        }
        val request = Request.Builder()
            .url("https://open.spotify.com/get_access_token?reason=transport&productType=web_player")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("No se pudo conectar con Spotify")
            val body = r.body.string()
            val parsed = json.parseToJsonElement(body) as? JsonObject
            val token = (parsed?.get("accessToken") as? JsonPrimitive)?.contentOrNull
                ?: throw IOException("Respuesta de Spotify inválida")
            val exp = (parsed["accessTokenExpirationTimestampMs"] as? JsonPrimitive)?.longOrNull
                ?: (now + 3600_000)
            accessToken = token
            tokenExpirationMs = exp
            token
        }
    }

    suspend fun search(query: String, limit: Int = 20): List<SpotifyTrack> = withContext(io) {
        val token = runCatching { getAccessToken() }.getOrNull() ?: return@withContext searchFallback(query)
        val url = "https://api.spotify.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("type", "track")
            .addQueryParameter("limit", limit.toString())
            .build().toString()

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()

        runCatching {
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@runCatching searchFallback(query)
                val parsed = json.parseToJsonElement(r.body.string())
                val tracks = parseSpotifySearch(parsed)
                if (tracks.isEmpty()) searchFallback(query) else tracks
            }
        }.getOrElse { searchFallback(query) }
    }

    suspend fun getByTrackId(trackId: String): SpotifyTrack? = withContext(io) {
        val token = runCatching { getAccessToken() }.getOrNull()
        if (token != null) {
            val url = "https://api.spotify.com/v1/tracks/$trackId"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .build()

            val apiTrack = runCatching {
                http.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return@runCatching null
                    val item = json.parseToJsonElement(r.body.string()) as? JsonObject ?: return@runCatching null
                    val id = item.s("id") ?: trackId
                    val name = item.s("name") ?: return@runCatching null
                    val artistsArr = (item["artists"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.s("name") }.orEmpty()
                    val artistStr = artistsArr.joinToString(", ").ifBlank { "Artista desconocido" }
                    val albumObj = item["album"] as? JsonObject
                    val albumName = albumObj?.s("name")
                    val images = (albumObj?.get("images") as? JsonArray)?.mapNotNull { (it as? JsonObject) }.orEmpty()
                    val artworkUrl = images.firstOrNull()?.s("url")
                    val durationMs = (item["duration_ms"] as? JsonPrimitive)?.longOrNull

                    SpotifyTrack(
                        id = id,
                        title = name,
                        artist = artistStr,
                        album = albumName,
                        artworkUrl = artworkUrl,
                        durationMs = durationMs,
                    )
                }
            }.getOrNull()
            if (apiTrack != null) return@withContext apiTrack
        }

        fetchFromEmbed(trackId)
    }

    private fun fetchFromEmbed(trackId: String): SpotifyTrack? = runCatching {
        val request = Request.Builder()
            .url("https://open.spotify.com/embed/track/$trackId")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .build()
        val html = http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) return@runCatching null
            r.body.string()
        }
        val match = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: return@runCatching null
        val root = json.parseToJsonElement(match.groupValues[1]) as? JsonObject ?: return@runCatching null
        val entity = ((((root["props"] as? JsonObject)
            ?.get("pageProps") as? JsonObject)
            ?.get("state") as? JsonObject)
            ?.get("data") as? JsonObject)
            ?.get("entity") as? JsonObject ?: return@runCatching null

        val title = entity.s("title") ?: entity.s("name") ?: return@runCatching null
        val artistsArr = (entity["artists"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.s("name") }.orEmpty()
        val artistStr = artistsArr.joinToString(", ").ifBlank { "Artista desconocido" }
        val durationMs = (entity["duration"] as? JsonPrimitive)?.longOrNull
        val images = ((entity["visualIdentity"] as? JsonObject)?.get("image") as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            .orEmpty()
        val artworkUrl = images.maxByOrNull { (it["maxWidth"] as? JsonPrimitive)?.longOrNull ?: 0L }?.s("url")
            ?: images.firstOrNull()?.s("url")

        SpotifyTrack(
            id = trackId,
            title = title,
            artist = artistStr,
            album = null,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
        )
    }.getOrNull()

    private suspend fun searchFallback(query: String): List<SpotifyTrack> = withContext(io) {
        // Si la API de Spotify falla, se obtienen los resultados coincidentes de la búsqueda
        val ytTracks = youtube.search(query, maxResults = 20)
        ytTracks.map { yt ->
            SpotifyTrack(
                id = yt.id,
                title = yt.title,
                artist = yt.artist,
                album = "YouTube Single",
                artworkUrl = yt.thumbnailUrl,
                durationMs = yt.durationMs,
            )
        }
    }

    suspend fun fetchAudioStream(track: SpotifyTrack): ResolvedStream = withContext(io) {
        // Si el id es directo de YouTube (fallback)
        if (!track.id.contains("-") && track.id.length in 10..12) {
            runCatching { return@withContext youtube.fetchAudioStream(track.id) }
        }
        val searchQuery = "${track.artist} - ${track.title}"
        val ytMatches = youtube.search(searchQuery, maxResults = 8)
        // No basta con el primer resultado: se compara duración, título, artista y versión (en vivo, remix…).
        val bestMatch = YouTubeMatcher.pickBest(track.title, track.artist, track.durationMs, ytMatches)
            ?: throw IOException("No se encontró audio disponible para \"${track.title}\"")

        youtube.fetchAudioStream(bestMatch.id)
    }

    private fun parseSpotifySearch(e: JsonElement): List<SpotifyTrack> {
        val root = e as? JsonObject ?: return emptyList()
        val tracksObj = root["tracks"] as? JsonObject ?: return emptyList()
        val items = (tracksObj["items"] as? JsonArray)?.mapNotNull { (it as? JsonObject) }.orEmpty()

        return items.mapNotNull { item ->
            val id = item.s("id") ?: return@mapNotNull null
            val name = item.s("name") ?: return@mapNotNull null
            val artistsArr = (item["artists"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.s("name") }.orEmpty()
            val artistStr = artistsArr.joinToString(", ").ifBlank { "Artista desconocido" }
            val albumObj = item["album"] as? JsonObject
            val albumName = albumObj?.s("name")
            val images = (albumObj?.get("images") as? JsonArray)?.mapNotNull { (it as? JsonObject) }.orEmpty()
            val artworkUrl = images.firstOrNull()?.s("url")
            val durationMs = (item["duration_ms"] as? JsonPrimitive)?.longOrNull

            SpotifyTrack(
                id = id,
                title = name,
                artist = artistStr,
                album = albumName,
                artworkUrl = artworkUrl,
                durationMs = durationMs,
            )
        }
    }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull

    companion object {
        fun extractSpotifyTrackId(input: String): String? {
            val trimmed = input.trim()
            val regexes = listOf(
                Regex("""open\.spotify\.com(?:/[a-z]{2}(?:-[a-z]{2})?)?/track/([a-zA-Z0-9]{22})"""),
                Regex("""spotify:track:([a-zA-Z0-9]{22})"""),
            )
            for (r in regexes) {
                val match = r.find(trimmed)
                if (match != null) {
                    return match.groupValues[1]
                }
            }
            return null
        }
    }
}
