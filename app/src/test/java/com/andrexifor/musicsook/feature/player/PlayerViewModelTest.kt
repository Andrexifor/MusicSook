package com.andrexifor.musicsook.feature.player

import app.cash.turbine.test
import com.andrexifor.musicsook.playback.PlayerUiState
import com.andrexifor.musicsook.testing.FakePlaybackController
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerViewModelTest {
    @Test fun exposesControllerStateAndForwardsActions() = runTest {
        val fake = FakePlaybackController()
        val vm = PlayerViewModel(fake)
        vm.state.test {
            assertEquals(PlayerUiState(), awaitItem())
            fake.state.value = PlayerUiState(currentTrackId = "a", title = "Canción", isPlaying = true)
            assertEquals("Canción", awaitItem().title)
        }
        vm.togglePlayPause()
        assertEquals(1, fake.toggles)
    }
}
