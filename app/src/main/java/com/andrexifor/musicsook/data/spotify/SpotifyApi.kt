package com.andrexifor.musicsook.data.spotify

import com.andrexifor.musicsook.BuildConfig
import com.andrexifor.musicsook.core.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

class SpotifyAuthException(message: String) : IOException(message)
class SpotifyForbiddenException(message: String) : IOException(message)

/** Cliente mínimo de la Web API: solo lectura. */
@Singleton
class SpotifyApi @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    private val tokens: SpotifyTokenStore,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    val clientId: String = BuildConfig.SPOTIFY_CLIENT_ID
    val isConfigured: Boolean get() = clientId.isNotBlank()
    private val refreshLock = Mutex()

    suspend fun exchangeCode(code: String, verifier: String): TokenResponse = tokenRequest(
        FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", SpotifyAuth.REDIRECT_URI)
            .add("client_id", clientId)
            .add("code_verifier", verifier)
            .build(),
    )

    suspend fun me(): SpotifyUser = SpotifyParsers.user(get("$BASE/me"))

    suspend fun myPlaylists(): List<SpotifyPlaylist> =
        paged("$BASE/me/playlists?limit=50") { SpotifyParsers.playlists(it) }

    suspend fun likedCount(): Int? = SpotifyParsers.tracks(get("$BASE/me/tracks?limit=1")).total

    suspend fun playlistTracks(playlistId: String): List<SpotifyTrack> {
        if (playlistId == SpotifyPlaylist.LIKED_ID) return paged("$BASE/me/tracks?limit=50") { SpotifyParsers.tracks(it) }
        return try {
            paged("$BASE/playlists/$playlistId/items?limit=50&additional_types=track") { SpotifyParsers.tracks(it) }
        } catch (e: SpotifyForbiddenException) {
            throw SpotifyForbiddenException("Spotify solo deja leer playlists creadas por ti o en las que colaboras.")
        }
    }

    private suspend fun <T> paged(first: String, parse: (JsonElement) -> Page<T>): List<T> {
        val out = mutableListOf<T>()
        var url: String? = first
        var guard = 0
        while (url != null && guard++ < MAX_PAGES) {
            val page = parse(get(url))
            out += page.items
            url = page.next
        }
        return out
    }

    private suspend fun get(url: String): JsonElement {
        val token = validAccessToken()
        val (code, body) = execute(url, token)
        val (finalCode, finalBody) = if (code == 401) execute(url, refresh()) else code to body
        return when {
            finalCode in 200..299 -> json.parseToJsonElement(finalBody)
            finalCode == 401 -> throw SpotifyAuthException("La sesión de Spotify expiró. Vuelve a conectar.")
            finalCode == 403 -> throw SpotifyForbiddenException(
                "Spotify rechazó el acceso. Revisa que tu cuenta esté en User Management del Dashboard.",
            )
            finalCode == 429 -> throw IOException("Spotify está limitando las consultas. Prueba en un minuto.")
            else -> throw IOException("Spotify respondió HTTP $finalCode")
        }
    }

    private suspend fun execute(url: String, token: String): Pair<Int, String> = withContext(io) {
        http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute()
            .use { it.code to it.body.string() }
    }

    private suspend fun validAccessToken(): String {
        val s = tokens.current() ?: throw SpotifyAuthException("No hay una cuenta de Spotify conectada.")
        return if (System.currentTimeMillis() < s.expiresAt - 60_000) s.accessToken else refresh()
    }

    private suspend fun refresh(): String = refreshLock.withLock {
        val s = tokens.current() ?: throw SpotifyAuthException("No hay una cuenta de Spotify conectada.")
        if (System.currentTimeMillis() < s.expiresAt - 60_000) return s.accessToken // otro hilo ya refrescó
        val refreshToken = s.refreshToken ?: throw SpotifyAuthException("La sesión de Spotify expiró. Vuelve a conectar.")
        val t = tokenRequest(
            FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .add("client_id", clientId)
                .build(),
        )
        tokens.saveTokens(t)
        t.accessToken
    }

    private suspend fun tokenRequest(body: FormBody): TokenResponse = withContext(io) {
        http.newCall(Request.Builder().url(SpotifyAuth.TOKEN_URL).post(body).build()).execute().use { r ->
            val text = r.body.string()
            if (r.code == 400 || r.code == 401) throw SpotifyAuthException("Spotify rechazó el inicio de sesión ($text)")
            if (!r.isSuccessful) throw IOException("Spotify respondió HTTP ${r.code}")
            SpotifyParsers.token(json.parseToJsonElement(text))
        }
    }

    private companion object {
        const val BASE = "https://api.spotify.com/v1"
        const val MAX_PAGES = 100 // 5000 canciones por playlist
    }
}
