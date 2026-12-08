package com.andrexifor.musicsook.data.podcast

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/**
 * Lee un feed RSS de podcast (RSS 2.0 + etiquetas de iTunes). Usa SAX de Java para que funcione igual en
 * Android y en los tests de JVM, y para no cargar en memoria feeds de varios MB como árbol.
 */
object PodcastFeedParser {

    fun parse(input: InputStream, feedUrl: String, maxEpisodes: Int = 5000): PodcastFeed {
        val handler = Handler(maxEpisodes)
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = false }
        // Sin entidades externas (XXE).
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        try {
            factory.newSAXParser().parse(InputSource(input), handler)
        } catch (_: StopParsing) {
            // Se alcanzó maxEpisodes.
        }
        val podcast = Podcast(
            feedUrl = feedUrl,
            title = handler.channelTitle.trim().ifBlank { "Podcast" },
            author = handler.channelAuthor.trim(),
            artworkUrl = handler.channelImage,
        )
        val episodes = handler.episodes.map { it.copy(artworkUrl = it.artworkUrl ?: handler.channelImage) }
            .sortedByDescending { it.publishedAtMs ?: 0L }
        return PodcastFeed(podcast, episodes)
    }

    /** "01:02:03", "62:03", "3723" o "3723.5" -> milisegundos. */
    fun parseDuration(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        val parts = s.split(':')
        return runCatching {
            val seconds = parts.fold(0.0) { acc, p -> acc * 60 + p.trim().toDouble() }
            (seconds * 1000).toLong().takeIf { it > 0 }
        }.getOrNull()
    }

    private val DATE_FORMATS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
        "EEE, dd MMM yyyy",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
    )

    /** Fechas RFC 822 de los feeds (con variantes comunes). */
    fun parseDate(raw: String?): Long? {
        val s = raw?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        if (s.isEmpty()) return null
        for (f in DATE_FORMATS) {
            val parsed = runCatching { SimpleDateFormat(f, Locale.US).apply { isLenient = true }.parse(s)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private class StopParsing : RuntimeException()

    private class Handler(private val maxEpisodes: Int) : DefaultHandler() {
        var channelTitle = ""
        var channelAuthor = ""
        var channelImage: String? = null
        val episodes = mutableListOf<PodcastEpisode>()

        private val text = StringBuilder()
        private var inItem = false
        private var inChannelImage = false

        private var title = ""
        private var guid = ""
        private var pubDate: String? = null
        private var duration: String? = null
        private var enclosureUrl: String? = null
        private var enclosureType: String? = null
        private var enclosureLength: Long? = null
        private var itemImage: String? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attrs: Attributes) {
            text.setLength(0)
            when (qName.lowercase()) {
                "item", "entry" -> {
                    inItem = true
                    title = ""; guid = ""; pubDate = null; duration = null
                    enclosureUrl = null; enclosureType = null; enclosureLength = null; itemImage = null
                }
                "enclosure" -> if (inItem) {
                    val type = attrs.getValue("type")
                    // Si hay varios enclosures, se queda con el primero de audio.
                    if (enclosureUrl == null || (enclosureType?.startsWith("audio") != true && type?.startsWith("audio") == true)) {
                        enclosureUrl = attrs.getValue("url")
                        enclosureType = type
                        enclosureLength = attrs.getValue("length")?.toLongOrNull()?.takeIf { it > 0 }
                    }
                }
                "itunes:image" -> {
                    val href = attrs.getValue("href")
                    // La portada de iTunes suele ser la de mayor resolución: gana sobre <image><url>.
                    if (inItem) itemImage = href else if (!href.isNullOrBlank()) channelImage = href
                }
                "image" -> if (!inItem) inChannelImage = true
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.appendRange(ch, start, start + length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val value = text.toString().trim()
            when (qName.lowercase()) {
                "title" -> when {
                    inItem -> title = value
                    inChannelImage -> Unit
                    channelTitle.isEmpty() -> channelTitle = value
                }
                "itunes:author" -> if (!inItem && channelAuthor.isEmpty()) channelAuthor = value
                "url" -> if (inChannelImage && channelImage == null) channelImage = value
                "image" -> inChannelImage = false
                "guid" -> if (inItem) guid = value
                "pubdate" -> if (inItem) pubDate = value
                "itunes:duration" -> if (inItem) duration = value
                "item", "entry" -> {
                    inItem = false
                    val url = enclosureUrl
                    val isAudio = enclosureType?.startsWith("audio") ?: true
                    if (!url.isNullOrBlank() && isAudio) {
                        episodes += PodcastEpisode(
                            guid = guid.ifBlank { url },
                            title = title.ifBlank { "Episodio" },
                            publishedAtMs = parseDate(pubDate),
                            durationMs = parseDuration(duration),
                            audioUrl = url,
                            sizeBytes = enclosureLength,
                            artworkUrl = itemImage,
                        )
                        if (episodes.size >= maxEpisodes) throw StopParsing()
                    }
                }
            }
            text.setLength(0)
        }
    }
}
