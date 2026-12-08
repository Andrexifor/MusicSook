package com.andrexifor.musicsook.data.catalog

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatalogRepository @Inject constructor(
    private val jamendo: JamendoSource,
    private val archive: ArchiveSource,
) {
    val availableSources: List<CatalogSource>
        get() = buildList {
            if (jamendo.isConfigured) add(CatalogSource.JAMENDO)
            add(CatalogSource.ARCHIVE)
        }

    /** Busca en todas las fuentes en paralelo; si una falla, se devuelven las demás. */
    suspend fun search(query: String, quality: DownloadQuality): SearchResult = coroutineScope {
        val j = async { runCatching { jamendo.search(query, quality) } }
        val a = async { runCatching { archive.search(query, quality) } }
        val jr = j.await()
        val ar = a.await()
        SearchResult(
            // Intercalar resultados para que ninguna fuente tape a la otra.
            tracks = interleave(jr.getOrDefault(emptyList()), ar.getOrDefault(emptyList())),
            failedSources = buildSet {
                if (jr.isFailure) add(CatalogSource.JAMENDO)
                if (ar.isFailure) add(CatalogSource.ARCHIVE)
            },
        )
    }

    private fun <T> interleave(a: List<T>, b: List<T>): List<T> = buildList {
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            a.getOrNull(i)?.let(::add)
            b.getOrNull(i)?.let(::add)
        }
    }
}
