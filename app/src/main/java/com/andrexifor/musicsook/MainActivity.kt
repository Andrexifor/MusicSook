package com.andrexifor.musicsook

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.andrexifor.musicsook.core.designsystem.theme.MusicSookTheme
import com.andrexifor.musicsook.navigation.MusicSookAppScaffold
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicSookTheme {
                MusicSookAppScaffold()
            }
        }
    }
}
