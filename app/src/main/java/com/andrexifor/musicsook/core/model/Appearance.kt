package com.andrexifor.musicsook.core.model

enum class ThemeMode(val label: String) { SYSTEM("Según el sistema"), LIGHT("Claro"), DARK("Oscuro") }

/** Colores de acento cuando no se usan los colores dinámicos. */
enum class AccentColor(val label: String) {
    TEAL("Turquesa"), BLUE("Azul"), PURPLE("Morado"), PINK("Rosa"), RED("Rojo"), ORANGE("Naranja"), GREEN("Verde")
}
