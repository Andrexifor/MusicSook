package com.andrexifor.musicsook.data.spotify

import android.net.Uri
import androidx.room.withTransaction
import com.andrexifor.musicsook.core.database.MusicSookDatabase
import com.andrexifor.musicsook.core.database.dao.PlaylistDao
import com.andrexifor.musicsook.core.database.dao.TrackDao
import com.andrexifor.musicsook.core.database.entity.PlaylistEntity
import com.andrexifor.musicsook.core.database.entity.PlaylistTrackEntity
import com.andrexifor.musicsook.core.database.entity.TrackEntity
import com.andrexifor.musicsook.core.model.Origin
import com.andrexifor.musicsook.core.model.PlaylistOrigin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SpotifyState {
    /** Falta spotify.clientId en local.properties. */
    data object NotConfigured : SpotifyState
    data object Disconnected : SpotifyState
    data class Connected(val userId: String?, val displayName: String) : SpotifyState
}

data class ImportResult(val playlistId: String, val name: String, val total: Int, val onDevice: Int)

@Singleton
class SpotifyRepository @Inject constructor(
    private val api: SpotifyApi,
    private val tokens: SpotifyTokenStore,
    private val db: MusicSookDatabase,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
) {
    val state: Flow<SpotifyState> = tokens.session.map { s ->
        when {
            !api.isConfigured -> SpotifyState.NotConfigured
            s == null -> SpotifyState.Disconnected
            else -> SpotifyState.Connected(s.userId, s.displayName ?: "Spotify")
        }
    }

    /** spotifyId -> id de la playlist local ya importada. */
    val importedLinks: Flow<Map<String, String>> =
        playlistDao.observeSpotifyLinks().map { links -> links.associate { it.spotifyId to it.id } }

    suspend fun loginUrl(): String {
        val verifier = SpotifyAuth.newVerifier()
        val state = SpotifyAuth.randomString(24)
        tokens.savePending(verifier, state)
        return SpotifyAuth.authorizeUrl(api.clientId, SpotifyAuth.challenge(verifier), state)
    }

    /** Procesa musicsook://callback?code=...&state=... */
    suspend fun handleRedirect(uri: Uri) {
        uri.getQueryParameter("error")?.let { err ->
            tokens.takePending(null)
            throw SpotifyAuthException(if (err == "access_denied") "Cancelaste la conexión con Spotify." else "Spotify: $err")
        }
        val code = uri.getQueryParameter("code") ?: throw SpotifyAuthException("Spotify no devolvió un código.")
        val verifier = tokens.takePending(uri.getQueryParameter("state"))
            ?: throw SpotifyAuthException("La conexión no coincide con la solicitada. Inténtalo de nuevo.")
        tokens.saveTokens(api.exchangeCode(code, verifier))
        tokens.saveUser(api.me())
    }

    suspend fun disconnect() = tokens.clear()

    private val _connectError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** Error al volver del navegador (la pantalla lo muestra y lo limpia). */
    val connectError: kotlinx.coroutines.flow.StateFlow<String?> = _connectError
    fun reportConnectError(message: String?) { _connectError.value = message }

    /** "Canciones que te gustan" primero, luego tus playlists. */
    suspend fun playlists(): List<SpotifyPlaylist> {
        if (tokens.current()?.userId == null) tokens.saveUser(api.me())
        val liked = runCatching { api.likedCount() }.getOrNull()
        return listOf(SpotifyPlaylist.liked(liked)) + api.myPlaylists()
    }

    /**
     * Crea o actualiza la playlist local. Cada canción se enlaza a la del teléfono si existe
     * (suena sin internet); si no, queda como canción de Spotify pendiente de audio.
     */
    suspend fun import(playlist: SpotifyPlaylist): ImportResult {
        val remote = api.playlistTracks(playlist.id)
        return save(
            key = playlist.id, name = playlist.name, tracks = remote, origin = PlaylistOrigin.SPOTIFY,
            snapshotId = playlist.snapshotId, artwork = playlist.imageUrl,
        )
    }

    /** Importa playlists leídas de la exportación de datos de Spotify o de texto pegado (sin API ni Premium). */
    suspend fun importFromFile(playlist: ImportedPlaylist): ImportResult = save(
        key = playlist.key.takeUnless { it.startsWith("text:") },
        name = playlist.name,
        tracks = playlist.tracks,
        origin = if (playlist.key.startsWith("text:")) PlaylistOrigin.LOCAL else PlaylistOrigin.SPOTIFY,
        snapshotId = null,
        artwork = null,
    )

    /**
     * Crea o actualiza la playlist local. Cada canción se enlaza a la del teléfono si existe
     * (suena sin internet); si no, queda como canción solo con datos, pendiente de audio (Fase 4).
     * [key] identifica la playlist de origen para actualizarla al reimportar (null = siempre nueva).
     */
    private suspend fun save(
        key: String?,
        name: String,
        tracks: List<SpotifyTrack>,
        origin: PlaylistOrigin,
        snapshotId: String?,
        artwork: String?,
    ): ImportResult {
        val candidates = trackDao.getByOrigin(Origin.LOCAL).map {
            val t = it.track
            SpotifyMatcher.Candidate(t.id, t.title, t.artists.joinToString(", "), t.durationMs)
        }
        return db.withTransaction {
            var onDevice = 0
            val ids = tracks.map { sp ->
                val local = SpotifyMatcher.find(sp, candidates)
                if (local != null) {
                    onDevice++
                    local.id
                } else {
                    trackDao.findId(Origin.SPOTIFY, sp.id) ?: UUID.randomUUID().toString().also { id ->
                        trackDao.insert(
                            TrackEntity(
                                id = id, title = sp.title, artists = sp.artists, album = sp.album,
                                durationMs = sp.durationMs, artworkUrl = sp.artworkUrl, isrc = sp.isrc,
                                origin = Origin.SPOTIFY, originId = sp.id,
                            ),
                        )
                    }
                }
            }.distinct()

            val cover = artwork ?: tracks.firstNotNullOfOrNull { it.artworkUrl }
            val existing = key?.let { playlistDao.findBySpotifyId(it) }
            val playlistId = if (existing != null) {
                playlistDao.updateSpotifyMeta(existing.id, name, snapshotId, cover ?: existing.artworkUrl)
                existing.id
            } else {
                UUID.randomUUID().toString().also {
                    playlistDao.insertPlaylist(PlaylistEntity(it, name, origin, key, snapshotId, cover))
                }
            }
            playlistDao.clearEntries(playlistId)
            playlistDao.insertEntries(ids.mapIndexed { i, id -> PlaylistTrackEntity(playlistId, id, i) })
            ImportResult(playlistId, name, ids.size, onDevice)
        }
    }
}
