package com.andrexifor.musicsook

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.andrexifor.musicsook.data.youtube.YouTubeItem
import com.andrexifor.musicsook.data.youtube.YouTubePlayerLauncher
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrexifor.musicsook.core.datastore.UserPreferences
import com.andrexifor.musicsook.core.datastore.UserPreferencesRepository
import com.andrexifor.musicsook.core.designsystem.theme.MusicSookTheme
import com.andrexifor.musicsook.core.designsystem.theme.isDark
import com.andrexifor.musicsook.navigation.MusicSookAppScaffold
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var youTubeLauncher: YouTubePlayerLauncher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDebugIntent(intent)
        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(UserPreferences())
            val dark = prefs.isDark()
            // Íconos de la barra de estado legibles según el tema elegido (no solo el del sistema).
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            MusicSookTheme(prefs) {
                MusicSookAppScaffold()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDebugIntent(intent)
    }

    /** Solo en debug: `adb shell am start -n .../.MainActivity --es yt_debug VIDEO_ID` abre el reproductor. */
    private fun handleDebugIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        val ids = intent?.getStringExtra("yt_debug")?.split(',')?.filter { it.isNotBlank() } ?: return
        intent.removeExtra("yt_debug")
        lifecycleScope.launch {
            kotlinx.coroutines.delay(800) // espera a que la navegación esté lista
            youTubeLauncher.play(ids.mapIndexed { i, id -> YouTubeItem(id, "Prueba ${i + 1}", "YouTube", null, null) }, 0)
        }
    }
}
