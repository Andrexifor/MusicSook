package com.andrexifor.musicsook.data.spotify

import com.andrexifor.musicsook.core.media.AudioClassifier
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

data class SpotifyUser(val id: String, val displayName: String)

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val ownerId: String?,
    val ownerName: String?,
    val imageUrl: String?,
    val trackCount: Int?,
    val snapshotId: String?,
    val collaborative: Boolean,
) {
    /** Desde feb. 2026, en modo desarrollo solo se leen playlists propias o colaborativas. */
    fun readableBy(userId: String?): Boolean = id == LIKED_ID || collaborative || ownerId == userId

    companion object {
        const val LIKED_ID = "liked"
        fun liked(count: Int?) = SpotifyPlaylist(LIKED_ID, "Canciones que te gustan", null, null, null, count, null, false)
    }
}

data class SpotifyTrack(
    val id: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long?,
    val artworkUrl: String?,
    val isrc: String?,
)

data class TokenResponse(val accessToken: String, val refreshToken: String?, val expiresInSec: Long)

data class Page<T>(val items: List<T>, val next: String?, val total: Int?)

/** Parsers puros (testeables) de las respuestas de la Web API. */
object SpotifyParsers {
    fun token(e: JsonElement): TokenResponse {
        val o = e.obj()!!
        return TokenResponse(
            accessToken = o.s("access_token") ?: error("Sin access_token"),
            refreshToken = o.s("refresh_token"),
            expiresInSec = o.l("expires_in") ?: 3600,
        )
    }

    fun user(e: JsonElement): SpotifyUser {
        val o = e.obj()!!
        val id = o.s("id") ?: error("Sin id de usuario")
        return SpotifyUser(id, o.s("display_name")?.takeIf { it.isNotBlank() } ?: id)
    }

    fun playlists(e: JsonElement): Page<SpotifyPlaylist> {
        val o = e.obj()!!
        val items = o.arr("items").mapNotNull { it.obj() }.mapNotNull { p ->
            val id = p.s("id") ?: return@mapNotNull null
            val owner = p["owner"].obj()
            // Feb. 2026: "tracks" pasó a llamarse "items"; se aceptan ambos.
            val countObj = (p["items"] ?: p["tracks"]).obj()
            SpotifyPlaylist(
                id = id,
                name = p.s("name").orEmpty(),
                ownerId = owner?.s("id"),
                ownerName = owner?.s("display_name"),
                imageUrl = p.arr("images").firstOrNull()?.obj()?.s("url"),
                trackCount = countObj?.i("total"),
                snapshotId = p.s("snapshot_id"),
                collaborative = p.b("collaborative") ?: false,
            )
        }
        return Page(items, o.s("next"), o.i("total"))
    }

    /** Sirve para /playlists/{id}/items ("item") y /me/tracks ("track"). Ignora episodios y archivos locales. */
    fun tracks(e: JsonElement): Page<SpotifyTrack> {
        val o = e.obj()!!
        val items = o.arr("items").mapNotNull { it.obj() }.mapNotNull { entry ->
            val t = (entry["item"] ?: entry["track"]).obj() ?: return@mapNotNull null
            if (t.s("type").let { it != null && it != "track" }) return@mapNotNull null
            if (t.b("is_local") == true) return@mapNotNull null
            val id = t.s("id") ?: return@mapNotNull null
            val album = t["album"].obj()
            SpotifyTrack(
                id = id,
                title = t.s("name").orEmpty(),
                artists = t.arr("artists").mapNotNull { it.obj()?.s("name") },
                album = album?.s("name"),
                durationMs = t.l("duration_ms"),
                artworkUrl = album?.arr("images")?.firstOrNull()?.obj()?.s("url"),
                isrc = t["external_ids"].obj()?.s("isrc"),
            )
        }
        return Page(items, o.s("next"), o.i("total"))
    }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()
    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.i(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.l(k: String): Long? = (this[k] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.b(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
}

/**
 * Busca la canción de Spotify entre las del teléfono para que la playlist importada
 * suene sin internet desde el primer momento.
 */
object SpotifyMatcher {
    data class Candidate(val id: String, val title: String, val artistLine: String, val durationMs: Long?)

    /** "Song - Remastered 2011" / "Song (feat. X)" -> "song". */
    fun titleKey(title: String): String {
        val base = AudioClassifier.cleanTitle(title)
            .substringBefore(" - ")
            .replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "")
        return AudioClassifier.normalize(base)
    }

    fun find(track: SpotifyTrack, candidates: List<Candidate>): Candidate? {
        val key = titleKey(track.title)
        if (key.isBlank()) return null
        val artists = track.artists.map(AudioClassifier::normalize).filter { it.isNotBlank() }
        return candidates.asSequence()
            .filter { c ->
                // El título del archivo puede ser "Artista - Canción".
                val ck = titleKey(c.title)
                ck == key || AudioClassifier.normalize(c.title).endsWith(" $key")
            }
            .filter { c ->
                val line = AudioClassifier.normalize(c.artistLine + " " + c.title)
                artists.isEmpty() || artists.any { line.contains(it) } || c.artistLine.isBlank()
            }
            .filter { c ->
                val a = track.durationMs; val b = c.durationMs
                a == null || b == null || abs(a - b) <= 4_000
            }
            .minByOrNull { c -> abs((track.durationMs ?: 0) - (c.durationMs ?: 0)) }
    }
}
