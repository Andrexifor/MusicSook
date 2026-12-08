package com.andrexifor.musicsook.data.catalog

import com.andrexifor.musicsook.core.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Internet Archive: solo items de audio con licencia Creative Commons o dominio público
 * y con MP3 derivados disponibles.
 */
@Singleton
class ArchiveSource @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun search(query: String, quality: DownloadQuality, maxItems: Int = 8): List<CatalogTrack> = withContext(io) {
        val url = "https://archive.org/advancedsearch.php".toHttpUrl().newBuilder()
            .addQueryParameter("q", buildQuery(query))
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("sort[]", "downloads desc")
            .addQueryParameter("rows", maxItems.toString())
            .addQueryParameter("output", "json")
            .build()
        val ids = parseSearchIds(json.parseToJsonElement(get(url.toString())))
        coroutineScope {
            ids.map { id ->
                async {
                    runCatching {
                        parseItem(id, json.parseToJsonElement(get("https://archive.org/metadata/$id")), quality)
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
    }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body.string()
        }

    companion object {
        private const val MIN_MS = 30_000L
        private const val MAX_MS = 15 * 60_000L

        fun buildQuery(query: String): String {
            val q = query.replace(Regex("""[^\p{L}\p{N}\s'-]"""), " ").trim()
            return "($q) AND mediatype:audio AND format:\"VBR MP3\" " +
                "AND (licenseurl:*creativecommons.org* OR licenseurl:*publicdomain*)"
        }

        fun parseSearchIds(root: JsonElement): List<String> =
            root.obj("response")?.arr("docs")?.mapNotNull { it.jsonObject.str("identifier") }.orEmpty()

        /** Formatos preferidos según la calidad (de más a menos preferido). */
        private fun formatRank(quality: DownloadQuality): List<String> = when (quality) {
            DownloadQuality.SAVER -> listOf("64Kbps MP3", "128Kbps MP3", "VBR MP3")
            DownloadQuality.NORMAL -> listOf("128Kbps MP3", "VBR MP3", "64Kbps MP3")
        }

        fun parseItem(id: String, root: JsonElement, quality: DownloadQuality): List<CatalogTrack> {
            val o = root.jsonObject
            val meta = o.obj("metadata") ?: return emptyList()
            val license = meta.str("licenseurl") ?: return emptyList()
            val itemTitle = meta.str("title")
            val itemCreator = meta.str("creator")
            val files = o.arr("files")?.map { it.jsonObject }.orEmpty()
            val rank = formatRank(quality)
            val mp3s = files.filter { it.str("format") in rank }
            // Un MP3 por pista original: el formato más preferido.
            val best = mp3s.groupBy { it.str("original") ?: it.str("name") }
                .mapNotNull { (_, variants) -> variants.minByOrNull { rank.indexOf(it.str("format")) } }
            val cover = files.firstOrNull { it.str("format") in setOf("JPEG Thumb", "Item Tile") }?.str("name")
                ?.let { "https://archive.org/download/$id/${encodePath(it)}" }
                ?: "https://archive.org/services/img/$id"

            return best.mapNotNull { f ->
                val name = f.str("name") ?: return@mapNotNull null
                val durationMs = f.str("length")?.toLengthMs()
                if (durationMs != null && (durationMs < MIN_MS || durationMs > MAX_MS)) return@mapNotNull null
                val url = "https://archive.org/download/$id/${encodePath(name)}"
                CatalogTrack(
                    source = CatalogSource.ARCHIVE,
                    sourceId = "$id/$name",
                    title = f.str("title")
                        ?: itemTitle.takeIf { best.size == 1 && it != null }
                        ?: prettyFileName(name),
                    artist = f.str("creator") ?: f.str("artist") ?: itemCreator,
                    album = f.str("album")?.takeUnless { it.startsWith("http") } ?: itemTitle,
                    durationMs = durationMs,
                    artworkUrl = cover,
                    streamUrl = url,
                    downloadUrl = url,
                    licenseUrl = license,
                    sizeBytes = f.str("size")?.toLongOrNull(),
                )
            }.sortedBy { it.sourceId }
        }

        /** "03_mi-cancion_64kb.mp3" -> "mi cancion". */
        internal fun prettyFileName(name: String): String =
            name.substringAfterLast('/').substringBeforeLast('.')
                .replace(Regex("""_(64|128|vbr)kb$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""^\d{1,3}[\s._-]+"""), "")
                .replace('_', ' ').replace('-', ' ')
                .replace(Regex("""\s+"""), " ").trim()
                .ifBlank { name }

        private fun encodePath(path: String) =
            path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

        /** "215.3" (segundos) o "3:35" / "1:02:03". */
        internal fun String.toLengthMs(): Long? {
            toDoubleOrNull()?.let { return (it * 1000).toLong() }
            val parts = split(':').map { it.toIntOrNull() ?: return null }
            return parts.fold(0L) { acc, p -> acc * 60 + p } * 1000
        }
    }
}

// --- helpers JSON tolerantes (los campos de IA pueden ser string o lista) ---
internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonElement.obj(key: String): JsonObject? = (this as? JsonObject)?.obj(key)
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
internal fun JsonObject.str(key: String): String? = when (val v = this[key]) {
    is JsonPrimitive -> v.content.takeIf { it.isNotBlank() && it != "null" }
    is JsonArray -> (v.firstOrNull() as? JsonPrimitive)?.content
    else -> null
}
