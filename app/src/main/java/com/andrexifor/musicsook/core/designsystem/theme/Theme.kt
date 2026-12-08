package com.andrexifor.musicsook.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.andrexifor.musicsook.core.datastore.UserPreferences
import com.andrexifor.musicsook.core.model.ThemeMode

val supportsDynamicColor: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun UserPreferences.isDark(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun MusicSookTheme(
    preferences: UserPreferences = UserPreferences(),
    content: @Composable () -> Unit,
) {
    val dark = preferences.isDark()
    var scheme = if (preferences.dynamicColor && supportsDynamicColor) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        accentScheme(preferences.accent, dark)
    }
    if (dark && preferences.pureBlack) scheme = scheme.pureBlack()
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}

private fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111),
)
