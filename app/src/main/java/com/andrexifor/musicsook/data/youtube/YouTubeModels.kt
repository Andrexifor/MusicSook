package com.andrexifor.musicsook.data.youtube

import com.andrexifor.musicsook.core.media.AudioClassifier
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

data class YouTubeVideo(
    val id: String,
    /** Título tal cual lo publica YouTube. */
    val rawTitle: String,
    val channel: String,
    val thumbnailUrl: String?,
    val durationMs: Long? = null,
) {
    /** "Artista - Canción (Video Oficial)" -> ("Canción", "Artista"); si no, el canal como artista. */
    val song: Pair<String, String> get() = YouTubeParsers.splitTitle(rawTitle, channel)
    val title: String get() = song.first
    val artist: String get() = song.second
}

/** Parsers puros de YouTube Data API v3 (testeables). */
object YouTubeParsers {
    /** search.list -> videos con snippet (sin duración). */
    fun search(e: JsonElement): List<YouTubeVideo> =
        (e as? JsonObject)?.arr("items").orEmpty().mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonObject)?.s("videoId") ?: return@mapNotNull null
            val sn = o["snippet"] as? JsonObject ?: return@mapNotNull null
            if (sn.s("liveBroadcastContent").let { it != null && it != "none" }) return@mapNotNull null
            YouTubeVideo(
                id = id,
                rawTitle = decodeEntities(sn.s("title").orEmpty()),
                channel = decodeEntities(sn.s("channelTitle").orEmpty()),
                thumbnailUrl = bestThumbnail(sn["thumbnails"] as? JsonObject),
            )
        }

    /** videos.list(part=contentDetails,status) -> id a duración, solo si se puede insertar. */
    fun durations(e: JsonElement): Map<String, Long?> =
        (e as? JsonObject)?.arr("items").orEmpty().mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val id = o.s("id") ?: return@mapNotNull null
            val embeddable = (o["status"] as? JsonObject)?.let { (it["embeddable"] as? JsonPrimitive)?.booleanOrNull } ?: true
            if (!embeddable) return@mapNotNull null
            id to (o["contentDetails"] as? JsonObject)?.s("duration")?.let(::isoDurationMs)
        }.toMap()

    /** "PT1H2M3S" -> ms. */
    fun isoDurationMs(iso: String): Long? {
        val m = Regex("""P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").matchEntire(iso) ?: return null
        val (d, h, min, s) = m.destructured
        fun n(x: String) = x.toLongOrNull() ?: 0
        val total = ((n(d) * 24 + n(h)) * 60 + n(min)) * 60 + n(s)
        return if (total == 0L) null else total * 1000
    }

    fun splitTitle(rawTitle: String, channel: String): Pair<String, String> {
        val clean = AudioClassifier.cleanTitle(rawTitle)
        val channelArtist = channel.removeSuffix(" - Topic").removeSuffix("VEVO").trim()
        val sep = listOf(" - ", " – ", " — ").firstOrNull { clean.contains(it) }
        return if (sep != null) {
            clean.substringAfter(sep).trim().ifBlank { clean } to clean.substringBefore(sep).trim()
        } else {
            clean to channelArtist
        }
    }

    fun decodeEntities(s: String): String = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("""&#(\d+);""")) { it.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: it.value }

    fun errorReason(e: JsonElement?): String? {
        val err = (e as? JsonObject)?.get("error") as? JsonObject ?: return null
        val reason = err.arr("errors").firstOrNull()?.let { (it as? JsonObject)?.s("reason") }
        return reason ?: err.s("status") ?: err.s("message")
    }

    private fun bestThumbnail(t: JsonObject?): String? =
        listOf("high", "medium", "default").firstNotNullOfOrNull { (t?.get(it) as? JsonObject)?.s("url") }

    private fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray).orEmpty()
    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
}
