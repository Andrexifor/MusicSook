package com.andrexifor.musicsook.data.catalog

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Prueba real contra Internet Archive (requiere internet en el dispositivo). */
@RunWith(AndroidJUnit4::class)
class ArchiveLiveTest {
    @Test fun searchFindsDownloadableCcMusic() = runTest {
        val http = OkHttpClient()
        val source = ArchiveSource(http, Json { ignoreUnknownKeys = true }, Dispatchers.IO)
        val results = source.search("jazz", DownloadQuality.NORMAL, maxItems = 4)
        assertTrue("Sin resultados", results.isNotEmpty())
        assertTrue(results.all { it.licenseUrl != null && it.downloadUrl.endsWith(".mp3") })

        // El primer archivo responde y es audio.
        val first = results.first()
        val ok = kotlinx.coroutines.withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(first.downloadUrl).header("Range", "bytes=0-1023").build()).execute().use {
                it.isSuccessful && (it.header("Content-Type")?.startsWith("audio") == true || it.code == 206)
            }
        }
        assertTrue("No se pudo descargar ${first.downloadUrl}", ok)
        println("OK: ${results.size} pistas, ej. ${first.title} — ${first.artist} (${first.licenseLabel})")
    }
}
