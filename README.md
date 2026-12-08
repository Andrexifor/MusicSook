<p align="center">
  <img src="docs/icon.png" width="128" alt="Ícono de MusicSook">
</p>

<h1 align="center">MusicSook</h1>

<p align="center">
  Reproductor de música para Android que descarga audio de YouTube, canciones de Spotify y podcasts para escucharlos sin internet.
</p>

<p align="center">
  <a href="https://github.com/Andrexifor/MusicSook/releases/latest">Descargar la última versión</a> · Versión actual: <b>1.0.1</b>
</p>

---

## Funciones

### Descargar
- **YouTube:** busca por nombre o pega un enlace de video. También acepta **playlists**: muestra sus videos y permite bajarlos todos.
- **Spotify:** pega el enlace de una canción, álbum o playlist. MusicSook lee los datos (título, artista, duración) y busca el audio equivalente en YouTube, eligiendo el resultado que mejor coincide.
- **Podcasts:** busca programas por nombre o pega el enlace de un programa o episodio de Spotify. Los episodios se bajan de su feed RSS público ("Últimos 10" o "Todos"); si un episodio no está en el feed, se busca en YouTube.
- **Búsqueda por voz** con el botón del micrófono.
- Las canciones ya descargadas se marcan y no se pueden bajar dos veces.
- Las descargas siguen aunque cierres la app y respetan el límite de almacenamiento que configures.

### Biblioteca
- Pestañas de **Canciones**, **Artistas**, **Álbumes** y **Podcasts**.
- Los podcasts se agrupan por programa y **recuerdan dónde quedaste** ("Quedaste en 12:30 de 45:00"), incluso tras cerrar la app.
- Los archivos se guardan con su extensión real (`.m4a`, `.webm`, `.mp3`); el botón ⓘ explica cada formato.
- Al eliminar una canción se borra el archivo y se quita de la cola de reproducción.

### Reproducción
- Reproductor en segundo plano con notificación y controles multimedia.
- Playlists propias.

## Instalación

1. Descarga `MusicSook-v1.0.1.apk` desde [Releases](https://github.com/Andrexifor/MusicSook/releases).
2. Ábrelo en el teléfono y permite instalar apps de **orígenes desconocidos** si te lo pide.

Requiere **Android 7.0 (API 24)** o superior.

> El APK publicado es una compilación *debug* firmada con la clave de depuración. Para actualizar a una versión nueva basta con instalarla encima.

## Compilar desde el código

```bash
git clone https://github.com/Andrexifor/MusicSook.git
cd MusicSook
./gradlew assembleDebug        # APK en app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # tests unitarios
```

Necesitas JDK 17 o superior y el SDK de Android (o abrir el proyecto en Android Studio).

## Tecnologías

| Área | Librerías |
|---|---|
| UI | Kotlin, Jetpack Compose, Material 3 |
| Arquitectura | Hilt, ViewModel, Coroutines/Flow |
| Datos | Room, DataStore, kotlinx.serialization, OkHttp |
| Descargas | WorkManager |
| Reproducción | Media3 (ExoPlayer + MediaSession) |
| YouTube | [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) |
| Podcasts | Directorio de podcasts de Apple (búsqueda) + feeds RSS públicos |

### Estructura

```
app/src/main/java/com/andrexifor/musicsook/
├── core/        modelo, base de datos y componentes de diseño
├── data/        repositorios: youtube, spotify, podcast, download, library, playlist, catalog
├── feature/     pantallas: library, download, playlists, player, settings
├── playback/    servicio y controlador de Media3, progreso de podcasts
└── navigation/  navegación entre pantallas
```

## Limitaciones

- Spotify no permite descargar su audio: las canciones se obtienen de YouTube, así que en algún caso la versión puede no ser exactamente la misma.
- Los podcasts **exclusivos o de pago** de Spotify no se pueden descargar (no tienen feed público).
- YouTube cambia su funcionamiento con frecuencia; si las descargas dejan de funcionar, suele bastar con actualizar NewPipeExtractor.

## Aviso

MusicSook es un proyecto personal. Descarga solo contenido que tengas derecho a guardar y respeta los términos de cada servicio.
NewPipeExtractor se distribuye bajo licencia GPL-3.0.
