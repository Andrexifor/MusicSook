# Plan de implementación: Fase 0 y Fase 1

> Basado en `docs/DESIGN.md`. Generado por el agente Plan · 2026-12-07

## Riesgos de compatibilidad (leer antes de empezar)

1. **Kotlin integrado de AGP 9**: no se agrega `org.jetbrains.kotlin.android`. Los plugins `kotlin.plugin.compose` y `kotlin.plugin.serialization` deben tener **exactamente** la versión de KGP que trae AGP. Se confirma con `./gradlew buildEnvironment | grep kotlin-gradle-plugin` (probablemente 2.4.21).
2. **KSP**: usar KSP2 con la numeración nueva (2.3.x o posterior). Las versiones viejas fallan con "kotlin.sourceSets ... disallowed".
3. **Hilt ≥ 2.59** (soporta el DSL nuevo de AGP 9). Siempre con `ksp(...)`, nunca con kapt.
4. **`hiltViewModel()`** ahora está en `androidx.hilt:hilt-lifecycle-viewmodel-compose` (≥ 1.3.0).
5. **Room 2.8.x** con el plugin `androidx.room` (esquema exportado).
6. **targetSdk 37**: edge-to-edge obligatorio; `POST_NOTIFICATIONS` se pide en tiempo de ejecución (API 33+); el servicio necesita `foregroundServiceType="mediaPlayback"`.
7. **Límite de URIs persistidos en SAF** (128 o 512 según la versión de Android): ofrecer también "importar carpeta" (`OpenDocumentTree`).

Al implementar se usa la última versión estable de cada librería que respete estos mínimos.

---

## FASE 0: Base de la app

| Paso | Qué | Archivos |
|------|-----|----------|
| 0.1 | Confirmar la versión de KGP | — |
| 0.2 | Catálogo: quitar appcompat, material, constraintlayout y activity-ktx; agregar compose-bom, material3, activity-compose, lifecycle, navigation-compose, hilt, androidx-hilt, room, datastore, coroutines, serialization, media3, coil3, documentfile, turbine. Plugins: kotlin-compose, kotlin-serialization, ksp, hilt, room | `gradle/libs.versions.toml` |
| 0.3 | Plugins con `apply false` en la raíz | `build.gradle.kts` |
| 0.4 | Aplicar plugins, `buildFeatures.compose = true`, `room { schemaDirectory("$projectDir/schemas") }`, dependencias | `app/build.gradle.kts` |
| 0.5 | Borrar `activity_main.xml`; el tema XML pasa a heredar de `android:Theme.Material.*.NoActionBar`; `android:name=".MusicSookApp"` en el manifiesto | `res/`, `AndroidManifest.xml` |
| 0.6 | Estructura de paquetes (ver abajo) | — |
| 0.7 | Rutas tipadas `@Serializable`, `TopLevelDestination`, `Scaffold` con `NavigationBar` de 4 pestañas que guardan y restauran su estado; `enableEdgeToEdge()` | `navigation/` |
| 0.8 | `MusicSookDatabase` v1 con todas las entidades (incluida `TrackMatch`, para evitar una migración futura) + DataStore | `core/database/`, `core/datastore/`, `core/di/` |

```
com/example/musicsook/
  MusicSookApp.kt  MainActivity.kt
  core/designsystem/theme/   core/model/   core/database/{entity,dao,relation}/
  core/datastore/   core/di/
  navigation/
  feature/{library,playlists,download,spotify,player}/
  data/library/   playback/
```

**Verificación**: `./gradlew :app:assembleDebug` compila y genera `app/schemas/.../1.json`; pasan los tests unitarios; las 4 pestañas funcionan; `assembleRelease` compila con R8.

---

## FASE 1: Archivos propios y reproducción offline

### 1.1 Room
- Entidades según DESIGN §3.1, más `Converters` para enums y `List<String>` ↔ JSON.
- Al importar: `origin = LOCAL`, `originId = uri.toString()`. El índice UNIQUE evita duplicados (`@Insert(onConflict = IGNORE)`).
- Como `PlaylistTrack` usa `PK(playlistId, position)`, al reordenar o borrar se renumera dentro de una transacción (primero posiciones negativas temporales, luego las definitivas).

### 1.2 Repositorios (`data/library/`)
- `LibraryRepository`: `observeOfflineTracks`, `importUris`, `importTree`, `delete` (libera el permiso persistido), `validateLocalFiles`.
- `PlaylistRepository`: crear, renombrar, borrar, agregar, quitar, mover.

### 1.3 Importación con SAF (`feature/library/importer/`)
- `OpenMultipleDocuments(arrayOf("audio/*"))` y `OpenDocumentTree()`, con `takePersistableUriPermission`.
- Metadatos con `MediaMetadataRetriever`: título, artista, álbum, duración, bitrate y portada (se guarda en `filesDir/artwork/`). Si no hay título, se usa el nombre del archivo.
- **No hace falta ningún permiso de almacenamiento.**
- `validateLocalFiles()` al iniciar: si el archivo ya no existe, se marca `FAILED` y se muestra atenuado.

### 1.4 Reproducción (`playback/`)
- `PlaybackService : MediaSessionService` con ExoPlayer (audio focus, pausa al desconectar auriculares, wake lock) y `DefaultMediaNotificationProvider` con un `ic_notification` monocromo.
- `onAddMediaItems` reconstruye los MediaItem desde Room, para que funcionen los controles de Bluetooth y del sistema.
- `PlaybackController` (`@Singleton`) es el punto único de reproducción (ADR-003). Usa `MediaController` en el hilo principal y expone `StateFlow<PlayerUiState>`. Acciones: `playQueue`, `togglePlayPause`, `next`, `previous`, `seekTo`, `setRepeat`, `setShuffle`.

### 1.5 Manifiesto
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<service android:name=".playback.PlaybackService" android:exported="true"
    android:foregroundServiceType="mediaPlayback">
  <intent-filter><action android:name="androidx.media3.session.MediaSessionService" /></intent-filter>
</service>
```

### 1.6 Interfaz del reproductor (`feature/player/`)
- `PlayerViewModel` compartido, con alcance de la actividad.
- `MiniPlayer` encima del `NavigationBar`; `PlayerScreen` con portada, slider, controles, repeat y shuffle.

### 1.7 Biblioteca y playlists
- `LibraryScreen`: lista con ícono offline, estado vacío con botón de importar, menú por canción.
- `PlaylistsScreen` y `PlaylistDetailScreen`: crear, abrir, reproducir todo, quitar canciones.

### Verificación de la Fase 1
- **Tests unitarios**: `ConvertersTest`, `LibraryViewModelTest`, `PlayerViewModelTest` (con fakes + Turbine), `MetadataFallbackTest`.
- **Tests instrumentados**: `PlaylistDaoTest` (posiciones, renumeración, cascada), `TrackDaoTest` (sin duplicados).
- **Prueba manual en modo avión**: importar, forzar cierre y reabrir (las canciones siguen y suenan); pantalla bloqueada con controles; Bluetooth; desconectar auriculares pausa; quitar la app de recientes; archivo borrado → "no disponible" sin crash.

## Orden de trabajo
1. Catálogo + plugins → **compilar** (aquí salen los problemas de KSP, Hilt y AGP).
2. Compose + tema + pestañas → ejecutar.
3. Room + DataStore → tests de DAO.
4. Repositorios + importación.
5. Servicio + manifiesto + reproductor → prueba offline.
6. Playlists + tests finales + `assembleRelease`.
