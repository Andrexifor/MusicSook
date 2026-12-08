package com.andrexifor.musicsook.core.database

import com.andrexifor.musicsook.core.model.DownloadState
import com.andrexifor.musicsook.core.model.Origin
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {
    private val c = Converters()

    @Test
    fun stringListRoundTrip() {
        listOf(
            emptyList(),
            listOf("Bad Bunny"),
            listOf("Simon & Garfunkel", "Artista \"con\" comillas", "Ñandú – ünicode 🎵"),
        ).forEach { assertEquals(it, c.toStringList(c.fromStringList(it))) }
    }

    @Test
    fun enumRoundTrip() {
        Origin.entries.forEach { assertEquals(it, c.toOrigin(c.fromOrigin(it))) }
        DownloadState.entries.forEach { assertEquals(it, c.toDownloadState(c.fromDownloadState(it))) }
    }
}
