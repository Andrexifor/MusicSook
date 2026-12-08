package com.andrexifor.musicsook.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.andrexifor.musicsook.core.model.AccentColor

/** Tonos Material (40/90/10 para claro, 80/30/90 para oscuro) de cada acento. */
private data class AccentTones(
    val primaryLight: Long, val containerLight: Long, val onContainerLight: Long,
    val primaryDark: Long, val containerDark: Long, val onContainerDark: Long,
    val tertiaryLight: Long, val tertiaryDark: Long,
)

private fun AccentColor.tones(): AccentTones = when (this) {
    AccentColor.TEAL -> AccentTones(0xFF006B5F, 0xFF9EF2E1, 0xFF00201C, 0xFF82D5C5, 0xFF005047, 0xFF9EF2E1, 0xFF9A4524, 0xFFFFB59D)
    AccentColor.BLUE -> AccentTones(0xFF1F5FA6, 0xFFD5E3FF, 0xFF001C3B, 0xFFA7C8FF, 0xFF004786, 0xFFD5E3FF, 0xFF6C5677, 0xFFD8BDE3)
    AccentColor.PURPLE -> AccentTones(0xFF6B4FA8, 0xFFEBDDFF, 0xFF250059, 0xFFD3BBFF, 0xFF52378E, 0xFFEBDDFF, 0xFF7E525E, 0xFFF0B8C6)
    AccentColor.PINK -> AccentTones(0xFFA0306B, 0xFFFFD8E7, 0xFF3D0023, 0xFFFFB0CF, 0xFF810F53, 0xFFFFD8E7, 0xFF7B5733, 0xFFEEBE92)
    AccentColor.RED -> AccentTones(0xFFB3261E, 0xFFFFDAD6, 0xFF410002, 0xFFFFB4AB, 0xFF8C1D18, 0xFFFFDAD6, 0xFF775A2F, 0xFFE7C18C)
    AccentColor.ORANGE -> AccentTones(0xFF9A4600, 0xFFFFDBC8, 0xFF321300, 0xFFFFB68A, 0xFF753400, 0xFFFFDBC8, 0xFF5D6136, 0xFFC6CA95)
    AccentColor.GREEN -> AccentTones(0xFF2E6C1F, 0xFFAFF696, 0xFF032100, 0xFF94D97D, 0xFF155309, 0xFFAFF696, 0xFF386568, 0xFFA0CFD1)
}

/** Color de muestra para el selector de acento. */
fun AccentColor.swatch(dark: Boolean): Color = tones().let { Color(if (dark) it.primaryDark else it.primaryLight) }

fun accentScheme(accent: AccentColor, dark: Boolean): ColorScheme {
    val t = accent.tones()
    return if (dark) {
        darkColorScheme(
            primary = Color(t.primaryDark),
            onPrimary = Color(t.onContainerLight),
            primaryContainer = Color(t.containerDark),
            onPrimaryContainer = Color(t.onContainerDark),
            secondaryContainer = Color(t.containerDark).copy(alpha = 0.6f).compositeOverBlack(),
            onSecondaryContainer = Color(t.onContainerDark),
            tertiary = Color(t.tertiaryDark),
        )
    } else {
        lightColorScheme(
            primary = Color(t.primaryLight),
            onPrimary = Color.White,
            primaryContainer = Color(t.containerLight),
            onPrimaryContainer = Color(t.onContainerLight),
            secondaryContainer = Color(t.containerLight),
            onSecondaryContainer = Color(t.onContainerLight),
            tertiary = Color(t.tertiaryLight),
        )
    }
}

private fun Color.compositeOverBlack(): Color =
    Color(red = red * alpha, green = green * alpha, blue = blue * alpha, alpha = 1f)
