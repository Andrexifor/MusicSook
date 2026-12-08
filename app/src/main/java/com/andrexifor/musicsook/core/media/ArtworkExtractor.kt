package com.andrexifor.musicsook.core.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Extrae la portada incrustada en el archivo y la guarda en filesDir/artwork. */
class ArtworkExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val dir: File get() = File(context.filesDir, "artwork")

    fun extract(trackId: String, audioUri: String): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(audioUri))
            val bytes = retriever.embeddedPicture ?: return null
            dir.mkdirs()
            val file = File(dir, "$trackId.jpg")
            file.writeBytes(bytes)
            Uri.fromFile(file).toString()
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
