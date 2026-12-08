package com.andrexifor.musicsook.data.spotify

import com.andrexifor.musicsook.core.media.AudioClassifier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Playlist leída de un archivo (sin API). [key] permite actualizarla al reimportar. */
data class ImportedPlaylist(val key: String, val name: String, val tracks: List<SpotifyTrack>)

/**
 * Lee la exportación de "Descargar tus datos" de Spotify (spotify.com/account/privacy):
 * - Playlist1.json, Playlist2.json…: {"playlists":[{"name", "items":[{"track":{"trackName","artistName","albumName","trackUri"}}]}]}
 * - YourLibrary.json: {"tracks":[{"artist","album","track","uri"}]}  -> "Canciones que te gustan"
 * También acepta el .zip completo y listas de texto "Artista - Canción".
 */
object SpotifyExportParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val MAX_ENTRY_BYTES = 50L * 1024 * 1024

    fun isRelevantName(name: String): Boolean {
        val file = name.substringAfterLast('/').lowercase()
        return Regex("""playlist\d*\.json""").matches(file) || file == "yourlibrary.json"
    }

    /** Extrae y parsea los JSON relevantes de un .zip. */
    fun parseZip(input: InputStream): List<ImportedPlaylist> {
        val out = mutableListOf<ImportedPlaylist>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && isRelevantName(entry.name)) {
                    val bytes = zip.readBounded(MAX_ENTRY_BYTES)
                    out += parseJson(bytes.toString(Charsets.UTF_8))
                }
            }
        }
        return merge(out)
    }

    fun parseJson(text: String): List<ImportedPlaylist> {
        val root = runCatching { json.parseToJsonElement(text.removePrefix("﻿")) }.getOrNull() as? JsonObject
            ?: return emptyList()
        val result = mutableListOf<ImportedPlaylist>()
        (root["playlists"] as? JsonArray)?.forEach { p ->
            val o = p as? JsonObject ?: return@forEach
            val name = o.s("name")?.takeIf { it.isNotBlank() } ?: return@forEach
            val tracks = (o["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                val t = (item as? JsonObject)?.get("track") as? JsonObject ?: return@mapNotNull null
                track(t.s("trackName"), t.s("artistName"), t.s("albumName"), t.s("trackUri"))
            }
            result += ImportedPlaylist("export:${AudioClassifier.normalize(name)}", name, tracks)
        }
        (root["tracks"] as? JsonArray)?.let { arr ->
            val liked = arr.mapNotNull { e ->
                val t = e as? JsonObject ?: return@mapNotNull null
                track(t.s("track"), t.s("artist"), t.s("album"), t.s("uri"))
            }
            if (liked.isNotEmpty()) result += ImportedPlaylist("export:liked", "Canciones que te gustan", liked)
        }
        return result
    }

    /** Una canción por línea: "Artista - Canción". Sin guion se toma como título. */
    fun parseText(name: String, text: String): ImportedPlaylist {
        val tracks = text.lineSequence()
            .map { it.trim().removePrefix("•").removePrefix("-").trim() }
            .map { it.replace(Regex("""^\d{1,3}[.)]\s*"""), "") }
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val sep = listOf(" - ", " – ", " — ").firstOrNull { line.contains(it) }
                if (sep == null) track(line, null, null, null)
                else track(line.substringAfter(sep).trim(), line.substringBefore(sep).trim(), null, null)
            }
            .toList()
        return ImportedPlaylist("text:${System.currentTimeMillis()}", name, tracks)
    }

    /** Si la misma playlist aparece en varios archivos, se queda la versión con más canciones. */
    fun merge(lists: List<ImportedPlaylist>): List<ImportedPlaylist> =
        lists.groupBy { it.key }.values.map { group -> group.maxBy { it.tracks.size } }

    private fun track(title: String?, artist: String?, album: String?, uri: String?): SpotifyTrack? {
        val t = title?.trim().orEmpty()
        if (t.isBlank()) return null
        val artists = artist?.split(Regex(""",\s*"""))?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        val id = uri?.takeIf { it.startsWith("spotify:track:") }?.removePrefix("spotify:track:")
            ?: ("x:" + AudioClassifier.normalize(artists.joinToString(" ")) + "|" + AudioClassifier.normalize(t))
        return SpotifyTrack(id, t, artists, album?.takeIf { it.isNotBlank() }, null, null, null)
    }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

    private fun InputStream.readBounded(max: Long): ByteArray {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = read(chunk)
            if (n < 0) break
            total += n
            if (total > max) throw java.io.IOException("Archivo demasiado grande")
            buf.write(chunk, 0, n)
        }
        return buf.toByteArray()
    }
}
