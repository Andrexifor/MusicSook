package com.andrexifor.musicsook.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class TopLevelDestinationTest {
    @Test
    fun tabsHaveDistinctRoutes() {
        val entries = TopLevelDestination.entries
        assertEquals(5, entries.size)
        assertEquals(5, entries.map { it.routeClass }.toSet().size)
        entries.forEach { assertEquals(it.routeClass, it.route::class) }
        // Solo se muestran las pestañas implementadas.
        assertEquals(listOf(TopLevelDestination.LIBRARY, TopLevelDestination.PLAYLISTS, TopLevelDestination.DOWNLOAD, TopLevelDestination.SETTINGS), entries.filter { it.visible })
    }
}
