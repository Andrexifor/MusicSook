# Reglas de R8 para MusicSook (release).

# Puente JavaScript del reproductor de YouTube (WebView): R8 no ve que se llama desde JS.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Rutas de navegación type-safe (@Serializable): se resuelven por nombre de clase.
-keep @kotlinx.serialization.Serializable class com.andrexifor.musicsook.navigation.** { *; }

# Modelos guardados en Room: tipos de los convertidores (se leen por nombre del enum).
-keep enum com.andrexifor.musicsook.core.model.** { *; }

# Trazas legibles en los informes de errores.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
