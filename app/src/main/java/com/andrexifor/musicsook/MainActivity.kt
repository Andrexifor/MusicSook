package com.andrexifor.musicsook

import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
}
