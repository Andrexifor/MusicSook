package com.andrexifor.musicsook.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Casos tomados del índice real del teléfono de pruebas. */
class AudioClassifierTest {
    private var nextId = 1L
    private fun audio(
        name: String, path: String, duration: Long = 200_000, size: Long = nextId * 1000,
        title: String? = name.substringBeforeLast('.'), artist: String? = "<unknown>",
        ringtone: Boolean = false, recording: Boolean = false,
    ) = DeviceAudio(
        mediaId = nextId++, uri = "content://media/external/audio/media/$nextId", displayName = name,
        title = title, artist = artist, album = null, durationMs = duration, sizeBytes = size,
        relativePath = path, isRingtone = ringtone, isRecording = recording,
    )

    @Test fun classifiesByFolderAndType() {
        assertEquals(AudioKind.MUSIC, AudioClassifier.classify(audio("a.mp3", "Music/")))
        assertEquals(AudioKind.MUSIC, AudioClassifier.classify(audio("b.m4a", "Download/Music/")))
        assertEquals(AudioKind.RECORDING, AudioClassifier.classify(audio("Rec 1.mp3", "Music/recordings/")))
        assertEquals(AudioKind.RECORDING, AudioClassifier.classify(audio("Grabación estándar 1.mp3", "Music/recordings/Standard Recordings/", recording = true)))
        assertEquals(AudioKind.SYSTEM_SOUND, AudioClassifier.classify(audio("Shout Out.mp3", "Ringtones/ThemeManager/", ringtone = true)))
        assertEquals(AudioKind.SYSTEM_SOUND, AudioClassifier.classify(audio("Cha-Ching.ogg", "Notifications/", duration = 1515)))
        assertEquals(AudioKind.MESSAGING, AudioClassifier.classify(audio("AUD-20220701-WA0003.m4a", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/")))
        assertEquals(AudioKind.TOO_SHORT, AudioClassifier.classify(audio("x.opus", "Music/", duration = 7_660)))
    }

    @Test fun cleansNoiseFromTitles() {
        assertEquals("Perdida de tiempo", AudioClassifier.cleanTitle("Perdida de tiempo(Letra)"))
        assertEquals("No Llores Mas", AudioClassifier.cleanTitle("No Llores Mas Con Letra (192  kbps) (ytmp3s.me)"))
        assertEquals("Lejos", AudioClassifier.cleanTitle("Lejos - Video Oficial"))
        assertEquals("Eres Todo Para Mi", AudioClassifier.cleanTitle("Eres Todo Para Mi-"))
        assertEquals("Espina De Rosas", AudioClassifier.cleanTitle("Espina De Rosas (Video Oficial)"))
        assertEquals("Staring (DRUM TRACK)", AudioClassifier.cleanTitle("Staring (DRUM TRACK)"))
        assertEquals("Katya Lel - My Marmolada russian", AudioClassifier.cleanTitle("Katya Lel - My Marmolada russian| letra en español"))
        assertEquals("Blanco | Negro", AudioClassifier.cleanTitle("Blanco | Negro"))
    }

    @Test fun resolvesArtistUsingFrequencyAcrossLibrary() {
        val songs = AudioClassifier.buildLibrary(
            listOf(
                audio("6 Voltios - Eres Todo Para Mi-.mp3", "Music/"),
                audio("6 Voltios - Nunca te quise fallar.mp3", "Music/"),
                audio("6 Voltios - Perdida de tiempo(Letra).mp3", "Music/"),
                audio("6 voltios-sonreir.mp3", "Music/"),
                audio("Por tu culpa - 6 voltios.mp3", "Music/"),
                audio("una triste sonrisa-6 voltios [letra].mp3", "Music/"),
                audio("Hizteria - No Llores Mas Con Letra (192  kbps) (ytmp3s.me).mp3", "Music/"),
                audio("Rayos Laser  Se Borró (Audio).m4a", "Download/Music/",
                    title = "Rayos Laser - Se Borró (Audio)", artist = "Rayos Laser - Se Borró (Audio)"),
                audio("Dayglow.m4a", "Download/Music/", title = "Can I Call You Tonight?", artist = "Dayglow"),
            ),
            includeMessaging = false,
        ).associate { it.title to it.artist }

        assertEquals("6 Voltios", songs["Eres Todo Para Mi"])
        assertEquals("6 Voltios", songs["Perdida de tiempo"])
        assertEquals("6 Voltios", songs["sonreir"])
        assertEquals("6 Voltios", songs["Por tu culpa"])
        assertEquals("6 Voltios", songs["una triste sonrisa"])
        assertEquals("Hizteria", songs["No Llores Mas"])
        assertEquals("Rayos Laser", songs["Se Borró"])
        assertEquals("Dayglow", songs["Can I Call You Tonight?"])
    }

    @Test fun removesDuplicatesAndFiltersNonMusic() {
        val songs = AudioClassifier.buildLibrary(
            listOf(
                audio("Cancion andre prueba 1.mp3", "Download/", duration = 214_177, size = 8_567_064),
                audio("Cancion andre prueba 2.mp3", "Download/", duration = 214_177, size = 8_567_064),
                audio("Nunca te quise fallar.mp3", "Music/", duration = 211_994, size = 5_088_000, artist = "6 Voltios"),
                audio("AUD-1-WA0001.mp3", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/",
                    duration = 212_500, size = 3_000_000, title = "Nunca te quise fallar", artist = "6 voltios"),
                audio("Rec 1.mp3", "Music/recordings/"),
                audio("Shout Out.mp3", "Ringtones/ThemeManager/", ringtone = true),
            ),
            includeMessaging = true,
        )
        assertEquals(2, songs.size)
        // De la canción repetida se conserva la copia de Music/, no la de WhatsApp.
        assertEquals("Music/", songs.first { it.title == "Nunca te quise fallar" }.audio.relativePath)
    }

    @Test fun messagingExcludedByDefault() {
        val songs = AudioClassifier.buildLibrary(
            listOf(audio("AUD-20220701-WA0003.m4a", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/")),
            includeMessaging = false,
        )
        assertEquals(0, songs.size)
    }

    @Test fun noArtistWhenUnknown() {
        val s = AudioClassifier.buildLibrary(listOf(audio("Demo final.mp3", "Music/")), false).single()
        assertEquals("Demo final", s.title)
        assertNull(s.artist)
    }
}
