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

    fun parsePipedAudioUrl(e: JsonElement): String? {
        val obj = e as? JsonObject ?: return null
        val streams = obj.arr("audioStreams").mapNotNull { it as? JsonObject }
        val mp4 = streams.firstOrNull {
            it.s("mimeType")?.contains("audio/mp4", true) == true ||
            it.s("format")?.contains("M4A", true) == true
        }
        return (mp4 ?: streams.firstOrNull())?.s("url")
    }

    fun parseCobaltAudioUrl(e: JsonElement): String? {
        val obj = e as? JsonObject ?: return null
        val status = obj.s("status")
        if (status == "error") return null
        return obj.s("url")
    }

    fun parseInvidiousAudioUrl(e: JsonElement): String? {
        val obj = e as? JsonObject ?: return null
        val formats = obj.arr("adaptiveFormats").mapNotNull { it as? JsonObject }
        val audioFormats = formats.filter { it.s("type")?.startsWith("audio/", ignoreCase = true) == true }
        val mp4 = audioFormats.firstOrNull { it.s("type")?.contains("audio/mp4", true) == true }
        return (mp4 ?: audioFormats.firstOrNull())?.s("url")
    }

    fun parseInnertubeSearch(e: JsonElement): List<YouTubeVideo> {
        val results = mutableListOf<YouTubeVideo>()
        val seenIds = mutableSetOf<String>()
        fun findVideoRenderers(elem: JsonElement) {
            when (elem) {
                is JsonObject -> {
                    if (elem.containsKey("videoRenderer")) {
                        val vr = elem["videoRenderer"] as? JsonObject
                        if (vr != null) {
                            val videoId = vr.s("videoId")
                            val titleObj = vr["title"] as? JsonObject
                            val titleText = (titleObj?.arr("runs")?.firstOrNull() as? JsonObject)?.s("text")
                                ?: titleObj?.s("simpleText")
                            val ownerObj = (vr["ownerText"] ?: vr["longBylineText"]) as? JsonObject
                            val channelText = (ownerObj?.arr("runs")?.firstOrNull() as? JsonObject)?.s("text")
                                ?: ownerObj?.s("simpleText") ?: ""
                            val thumbsObj = (vr["thumbnail"] as? JsonObject)?.arr("thumbnails")
                            val thumbUrl = (thumbsObj?.lastOrNull() as? JsonObject)?.s("url")
                            val lengthText = (vr["lengthText"] as? JsonObject)?.s("simpleText")
                            val durationMs = parseDurationTextMs(lengthText)
                            if (!videoId.isNullOrBlank() && !titleText.isNullOrBlank() && seenIds.add(videoId)) {
                                results.add(
                                    YouTubeVideo(
                                        id = videoId,
                                        rawTitle = decodeEntities(titleText),
                                        channel = decodeEntities(channelText),
                                        thumbnailUrl = thumbUrl,
                                        durationMs = durationMs,
                                    ),
                                )
                            }
                        }
                    } else {
                        for ((_, value) in elem) {
                            findVideoRenderers(value)
                        }
                    }
                }
                is JsonArray -> {
                    for (item in elem) {
                        findVideoRenderers(item)
                    }
                }
                else -> {}
            }
        }
        findVideoRenderers(e)
        return results
    }

    fun parseDurationTextMs(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        val parts = text.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000
            3 -> ((parts[0] * 60 + parts[1]) * 60 + parts[2]) * 1000
            else -> null
        }
    }

    fun parseInnertubePlayerAudioUrl(e: JsonElement): String? =
        parseInnertubePlayerStreamUrls(e).firstOrNull()

    fun parseInnertubePlayerStreamUrls(e: JsonElement): List<String> {
        val obj = e as? JsonObject ?: return emptyList()
        val streamingData = obj["streamingData"] as? JsonObject ?: return emptyList()
        val adaptive = streamingData.arr("adaptiveFormats").mapNotNull { it as? JsonObject }
        val progressive = streamingData.arr("formats").mapNotNull { it as? JsonObject }

        val adaptiveAudio = adaptive.filter {
            val mime = it.s("mimeType").orEmpty()
            (mime.startsWith("audio/", ignoreCase = true) || mime.contains("audio", ignoreCase = true)) &&
                !it.s("url").isNullOrBlank()
        }
        val mp4Audio = adaptiveAudio.filter { it.s("mimeType")?.contains("audio/mp4", true) == true }
        val otherAudio = adaptiveAudio.filter { it.s("mimeType")?.contains("audio/mp4", true) != true }

        val progressiveWithAudio = progressive.filter {
            val mime = it.s("mimeType").orEmpty()
            !it.s("url").isNullOrBlank() &&
                (mime.contains("mp4", true) || mime.contains("mp4a", true) || mime.contains("audio", true))
        }

        return (mp4Audio + otherAudio + progressiveWithAudio)
            .mapNotNull { it.s("url") }
            .distinct()
    }

    fun extractYouTubeVideoId(input: String): String? {
        val trimmed = input.trim()
        val regexes = listOf(
            Regex("""(?:https?://)?(?:www\.|music\.)?youtube\.com/watch\?v=([a-zA-Z0-9_-]{11})"""),
            Regex("""(?:https?://)?youtu\.be/([a-zA-Z0-9_-]{11})"""),
            Regex("""(?:https?://)?(?:www\.)?youtube\.com/shorts/([a-zA-Z0-9_-]{11})"""),
            Regex("""^([a-zA-Z0-9_-]{11})$"""),
        )
        for (r in regexes) {
            val match = r.find(trimmed)
            if (match != null) {
                return match.groupValues[1]
            }
        }
        return null
    }

    /**
     * Id de una playlist en un enlace de YouTube o YouTube Music: "youtube.com/playlist?list=PL…",
     * "youtube.com/watch?v=…&list=PL…", "youtu.be/…?list=…". También acepta el id solo ("PL…", "OLAK5uy_…").
     */
    fun extractYouTubePlaylistId(input: String): String? {
        val trimmed = input.trim()
        if (Regex("""(?i)(youtube\.com|youtu\.be)/""").containsMatchIn(trimmed)) {
            return Regex("""[?&]list=([a-zA-Z0-9_-]{10,})""").find(trimmed)?.groupValues?.get(1)
        }
        return Regex("""^((?:PL|OLAK5uy_|UU|FL|RD)[a-zA-Z0-9_-]{10,})$""").find(trimmed)?.groupValues?.get(1)
    }

    fun bestThumbnail(t: JsonObject?): String? =
        listOf("high", "medium", "default").firstNotNullOfOrNull { (t?.get(it) as? JsonObject)?.s("url") }

    fun JsonObject.arr(k: String): List<JsonElement> = (this[k] as? JsonArray)?.toList().orEmpty()
    fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
}
