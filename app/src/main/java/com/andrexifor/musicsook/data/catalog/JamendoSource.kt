package com.andrexifor.musicsook.data.catalog

import com.andrexifor.musicsook.BuildConfig
import com.andrexifor.musicsook.core.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Jamendo: música Creative Commons; solo se ofrecen pistas con descarga permitida. */
@Singleton
class JamendoSource @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val clientId: String = BuildConfig.JAMENDO_CLIENT_ID
    val isConfigured: Boolean get() = clientId.isNotBlank()

    suspend fun search(query: String, quality: DownloadQuality, limit: Int = 30): List<CatalogTrack> = withContext(io) {
        if (!isConfigured) return@withContext emptyList()
        val url = "https://api.jamendo.com/v3.0/tracks/".toHttpUrl().newBuilder()
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("format", "json")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("search", query)
            .addQueryParameter("audioformat", audioFormat(quality))
            .addQueryParameter("audiodlformat", audioFormat(quality))
            .addQueryParameter("order", "popularity_total")
            .build()
        val body = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body.string()
        }
        parse(json.parseToJsonElement(body))
    }

    companion object {
        /** mp31 ≈ 96 kbps, mp32 = VBR de mejor calidad. */
        fun audioFormat(quality: DownloadQuality) = when (quality) {
            DownloadQuality.SAVER -> "mp31"
            DownloadQuality.NORMAL -> "mp32"
        }

        fun parse(root: JsonElement): List<CatalogTrack> {
            val o = root.jsonObject
            val status = o.obj("headers")?.str("status")
            if (status != null && status != "success") throw IOException("Jamendo: ${o.obj("headers")?.str("error_message")}")
            return o.arr("results")?.mapNotNull { el ->
                val t = el.jsonObject
                val allowed = t.str("audiodownload_allowed")?.toBooleanStrictOrNull() ?: false
                val download = t.str("audiodownload")
                val stream = t.str("audio")
                val id = t.str("id")
                if (!allowed || download == null || stream == null || id == null) return@mapNotNull null
                CatalogTrack(
                    source = CatalogSource.JAMENDO,
                    sourceId = id,
                    title = t.str("name") ?: return@mapNotNull null,
                    artist = t.str("artist_name"),
                    album = t.str("album_name"),
                    durationMs = t.str("duration")?.toLongOrNull()?.times(1000),
                    artworkUrl = t.str("album_image") ?: t.str("image"),
                    streamUrl = stream,
                    downloadUrl = download,
                    licenseUrl = t.str("license_ccurl"),
                )
            }.orEmpty()
        }
    }
}
