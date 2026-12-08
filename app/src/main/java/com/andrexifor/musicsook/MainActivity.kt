package com.andrexifor.musicsook

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.andrexifor.musicsook.data.spotify.SpotifyRepository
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
    @Inject lateinit var spotifyRepository: SpotifyRepository

    /** Se incrementa para pedir a la navegación que abra la pantalla de Spotify. */
    private var openSpotifyRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleSpotifyRedirect(intent)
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
                MusicSookAppScaffold(openSpotifyRequest = openSpotifyRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleSpotifyRedirect(intent)
    }

    private fun handleSpotifyRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "musicsook" || uri.host != "callback") return
        setIntent(Intent(intent).setData(null)) // no reprocesar al recrear
        openSpotifyRequest++
        lifecycleScope.launch {
            try {
                spotifyRepository.handleRedirect(uri)
            } catch (e: Exception) {
                spotifyRepository.reportConnectError(e.message ?: "No se pudo conectar con Spotify")
            }
        }
    }
}
