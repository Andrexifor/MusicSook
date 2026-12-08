package com.andrexifor.musicsook.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test

class MessagesTest {
    @Test fun addedMessages() {
        assertEquals("Ya estaba en Gym", addedMessage(0, 1, "Gym"))
        assertEquals("Ya estaban todas en Gym", addedMessage(0, 3, "Gym"))
        assertEquals("1 canción agregada a Gym", addedMessage(1, 3, "Gym"))
        assertEquals("3 canciones agregadas a Gym", addedMessage(3, 3, "Gym"))
    }

    @Test fun queuedMessages() {
        assertEquals("Sonará a continuación", queuedMessage(1, next = true))
        assertEquals("2 canciones agregadas a la cola", queuedMessage(2, next = false))
        assertEquals("Solo se pueden encolar canciones guardadas en el teléfono", queuedMessage(0, next = false))
    }
}
