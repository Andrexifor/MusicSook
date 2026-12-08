package com.andrexifor.musicsook.data.catalog

import com.andrexifor.musicsook.core.model.Origin

enum class CatalogSource(val label: String, val origin: Origin) {
    JAMENDO("Jamendo", Origin.JAMENDO),
    ARCHIVE("Internet Archive", Origin.ARCHIVE),
}

/** Preferencia de calidad para las descargas. */
enum class DownloadQuality(val label: String, val description: String) {
    SAVER("Ahorro", "~64–96 kbps · ≈0,6 MB por minuto"),
    NORMAL("Normal", "~128 kbps · ≈1 MB por minuto"),
}

/** Canción encontrada en una fuente legal (aún no descargada). */
data class CatalogTrack(
    val source: CatalogSource,
    /** Id estable en la fuente (se guarda como Track.originId). */
    val sourceId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    val artworkUrl: String?,
    /** URL para escuchar online antes de descargar. */
    val streamUrl: String,
    /** URL del archivo a descargar. */
    val downloadUrl: String,
    val licenseUrl: String?,
    val sizeBytes: Long? = null,
) {
    val key: String get() = "${source.name}:$sourceId"
    val licenseLabel: String? get() = licenseUrl?.let(::licenseLabel)
}

/** "https://creativecommons.org/licenses/by-nc-sa/4.0/" -> "CC BY-NC-SA". */
fun licenseLabel(url: String): String {
    val u = url.lowercase()
    return when {
        "publicdomain/zero" in u -> "CC0"
        "publicdomain" in u -> "Dominio público"
        "creativecommons.org/licenses/" in u ->
            "CC " + u.substringAfter("/licenses/").substringBefore('/').uppercase()
        else -> "Licencia libre"
    }
}

data class SearchResult(
    val tracks: List<CatalogTrack>,
    /** Fuentes que fallaron (sin red, error del servidor...). */
    val failedSources: Set<CatalogSource> = emptySet(),
)
