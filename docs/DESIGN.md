# MusicSook — Diseño del sistema

> Estado: borrador v1 · 2026-12-07
> Proyecto base: Android, Kotlin, plantilla "Empty Views" (AGP 9.5, minSdk 24, targetSdk 37)

---

## 1. Requisitos

### 1.1 Funcionales

| # | Requisito | Prioridad |
|---|-----------|-----------|
| F1 | Vincular cuenta de Spotify (con permiso del usuario) y leer sus playlists y canciones guardadas | Alta |
| F2 | Para cada canción de Spotify, buscar su equivalente en YouTube ("match") sin salir de la app | Alta |
| F3 | Reproducir el match de YouTube dentro de la app (requiere internet) | Alta |
| F4 | Buscar y descargar música de fuentes legales (Jamendo, Internet Archive) | Alta |
| F5 | Importar archivos de audio propios del dispositivo | Media |
| F6 | Reproducir lo descargado/importado **sin internet**, en segundo plano, con controles en notificación y pantalla de bloqueo | Alta |
| F7 | Biblioteca unificada: playlists que mezclan canciones online (YouTube) y offline (descargadas) | Media |
| F8 | Calidad "decente pero ligera" (~96–128 kbps) y límite de espacio configurable | Alta |

### 1.2 No funcionales

- **Offline-first**: la biblioteca, playlists y descargas funcionan sin red. La red solo se usa para vincular, sincronizar, hacer match, buscar, descargar y reproducir YouTube.
- **Espacio**: ~1 MB por minuto de audio (128 kbps). 500 canciones ≈ 2 GB. Límite por defecto 2 GB, ajustable.
- **Batería**: las descargas corren en WorkManager (con restricciones: Wi-Fi opcional, batería no baja).
- **Seguridad**: los tokens de Spotify se guardan cifrados (Android Keystore). Nada de secretos en el APK salvo los client IDs públicos.
- **Escala**: app de un solo usuario. No hay backend propio (ver ADR-004).

### 1.3 Restricciones legales (definen el diseño)

| Fuente | Qué SÍ se puede | Qué NO se puede |
|--------|-----------------|-----------------|
| Spotify Web API | Leer playlists/canciones guardadas con OAuth del usuario; mostrar metadatos y portadas con atribución a Spotify | Descargar/extraer audio (DRM). Revisar en la Developer Policy vigente si aplica alguna cláusula sobre usar metadatos con otros servicios. El modo desarrollo limita la app a pocos usuarios registrados. |
| YouTube Data API v3 | Buscar videos (`search.list`) | Descargar o separar el audio |
| YouTube IFrame Player | Reproducir **embebido y visible** dentro de la app | Reproducir en segundo plano con la pantalla apagada, ocultar el reproductor, bloquear anuncios |
| Jamendo API | Buscar y descargar (licencias Creative Commons); `audiodownload` cuando el artista lo permite | Uso comercial sin licencia |
| Internet Archive | Buscar y descargar audio de dominio público / CC | — |
| Archivos propios | Importar vía Storage Access Framework | — |

> Free Music Archive se descarta: su API pública ya no está disponible.

**Consecuencia clave:** hay dos tipos de canción en la app:
- **Online (YouTube):** se reproduce solo con internet y con el reproductor visible.
- **Offline (descargada o importada):** se reproduce en cualquier momento, también en segundo plano.

---

## 2. Diseño de alto nivel

### 2.1 Componentes

```
┌──────────────────────────────── UI (Jetpack Compose) ────────────────────────────────┐
│  Biblioteca │ Playlists │ Spotify (vincular/importar) │ Buscar/Descargar │ Reproductor │
└───────┬──────────────┬───────────────┬────────────────────┬──────────────────┬───────┘
        │ ViewModels (StateFlow)       │                    │                  │
┌───────▼──────────────▼───────────────▼────────────────────▼──────────────────▼───────┐
│                                  Capa de dominio                                     │
│  LibraryRepository · PlaylistRepository · SpotifySyncUseCase · MatchUseCase          │
│  DownloadRepository · PlaybackController                                             │
└───┬───────────────┬───────────────┬────────────────┬───────────────┬─────────────────┘
    │               │               │                │               │
┌───▼────┐   ┌──────▼──────┐  ┌─────▼──────┐  ┌──────▼──────┐  ┌─────▼─────────────────┐
│ Room   │   │ Spotify     │  │ YouTube    │  │ Catálogos   │  │ Reproducción          │
│ (SQL)  │   │ Web API +   │  │ Data API   │  │ legales     │  │ • Media3 ExoPlayer +  │
│        │   │ OAuth PKCE  │  │ (search)   │  │ Jamendo, IA │  │   MediaSessionService │
└────────┘   └─────────────┘  └────────────┘  └──────┬──────┘  │   (offline)           │
                                                     │         │ • YouTube IFrame      │
                                              ┌──────▼──────┐  │   embebido (online)   │
                                              │ WorkManager │  └───────────────────────┘
                                              │ Descargas → │
                                              │ almacenamiento interno de la app  │
                                              └─────────────┘
```

### 2.2 Flujos principales

**A. Vincular Spotify e importar playlists**
1. Usuario toca "Vincular Spotify" → Custom Tab con OAuth (Authorization Code + PKCE, scopes `playlist-read-private playlist-read-collaborative user-library-read`).
2. Redirect `musicsook://callback` → se intercambia el código por tokens → se guardan cifrados.
3. `SpotifySyncUseCase` pagina `/me/playlists` y los ítems de cada playlist → guarda en Room `Track(source=SPOTIFY_REF)` con ISRC, título, artistas, duración, portada.
4. Sincronización incremental con `snapshot_id` de cada playlist (si no cambió, no se vuelve a descargar).

**B. Match con YouTube (bajo demanda)**
1. Al reproducir (o al tocar "Buscar en YouTube") una canción sin match → `MatchUseCase`.
2. Consulta `"{artista} - {título}"` (más "audio" o "official audio") a `search.list` con `type=video&videoCategoryId=10&maxResults=5`.
3. Puntúa candidatos: similitud del título, nombre del canal (prefiere "- Topic" / VEVO / canal oficial), diferencia de duración (requiere `videos.list`, 1 unidad), penaliza "live", "cover", "remix" si el original no lo dice.
4. Guarda el mejor en `TrackMatch` con su puntaje; si el puntaje es bajo, se marca "revisar" y el usuario elige entre los 5 candidatos.
5. **Cache permanente**: cada canción se busca una sola vez.

> ⚠️ **Cuota:** YouTube Data API da 10.000 unidades/día por proyecto y `search.list` cuesta 100 → **~100 búsquedas/día**. Por eso el match es bajo demanda y se guarda en cache, nunca masivo al importar. Opción "match en lote" limitada a N por día con WorkManager.

**C. Descarga legal**
1. Usuario busca en la pestaña "Descargar" → consulta Jamendo / Internet Archive en paralelo y une los resultados.
2. Al tocar descargar → `DownloadWorker` (WorkManager, foreground, reanudable con HTTP Range).
3. Selección de formato para quedar en ~96–128 kbps:
   - Jamendo: `audioformat=mp31` (~96 kbps) por defecto, `mp32` (VBR, mejor calidad) si el usuario elige "alta".
   - Internet Archive: preferir derivados `64Kbps MP3` / `128Kbps MP3` / `VBR MP3` antes que FLAC/WAV.
4. Archivo → `filesDir/music/{trackId}.mp3`; se verifica el tamaño y se marca `DownloadState=COMPLETED`.
5. Antes de encolar se revisa la cuota de espacio; si se excede se avisa al usuario (o se aplica LRU si lo activó).

**D. Reproducción**
- `PlaybackController` decide según la canción:
  - **Offline** → `MediaSessionService` + ExoPlayer: segundo plano, notificación, Bluetooth, pantalla de bloqueo.
  - **Online (YouTube)** → pantalla de reproductor con el IFrame visible; al terminar, pasa a la siguiente. Si la app pasa a segundo plano, el video se pausa (lo exige el ToS).
- Cola mixta: si la siguiente canción es YouTube y no hay red, se salta y se avisa.

---

## 3. Detalle

### 3.1 Modelo de datos (Room)

```
Track
  id              TEXT PK   (uuid)
  title           TEXT
  artists         TEXT      (JSON array)
  album           TEXT?
  durationMs      INTEGER?
  artworkUrl      TEXT?
  isrc            TEXT?     (de Spotify; ayuda al match)
  origin          TEXT      SPOTIFY | JAMENDO | ARCHIVE | LOCAL
  originId        TEXT?     (id en la fuente)
  license         TEXT?     (CC-BY, etc. para atribución)
  UNIQUE(origin, originId)

TrackMatch                       -- solo para canciones de Spotify
  trackId         TEXT PK FK→Track
  youtubeVideoId  TEXT?
  score           REAL
  status          TEXT      AUTO | NEEDS_REVIEW | USER_CONFIRMED | NOT_FOUND
  candidatesJson  TEXT?     (top 5 para revisión manual)
  matchedAt       INTEGER

LocalFile                        -- existe = disponible offline
  trackId         TEXT PK FK→Track
  path            TEXT      (o content:// URI si es importado)
  sizeBytes       INTEGER
  bitrateKbps     INTEGER?
  downloadState   TEXT      QUEUED | RUNNING | COMPLETED | FAILED
  lastPlayedAt    INTEGER?  (para LRU)

Playlist
  id              TEXT PK
  name            TEXT
  origin          TEXT      LOCAL | SPOTIFY
  spotifyId       TEXT?
  snapshotId      TEXT?     (sync incremental)
  artworkUrl      TEXT?

PlaylistTrack
  playlistId FK, trackId FK, position INTEGER
  PK(playlistId, position)
```

La disponibilidad se deriva: `offline = LocalFile COMPLETED`, `online = TrackMatch.youtubeVideoId != null`.

### 3.2 Integraciones externas

| API | Auth | Endpoints usados | Límite |
|-----|------|------------------|--------|
| Spotify Web API | OAuth 2 PKCE (sin client secret en el APK) | `GET /me`, `/me/playlists`, ítems de playlist, `/me/tracks` | Rate limit dinámico → respetar `Retry-After` en 429 |
| YouTube Data API v3 | API key restringida a la app (paquete + SHA-1) | `search.list` (100 u), `videos.list` (1 u) | 10.000 u/día |
| Jamendo API v3 | `client_id` | `/tracks?search=…&audioformat=mp31` | Generoso para uso no comercial |
| Internet Archive | Ninguna | `advancedsearch.php`, `/metadata/{id}` | Sin límite formal; ser cortés |

### 3.3 Errores y reintentos

- **Red**: Retrofit/OkHttp con timeouts; WorkManager con backoff exponencial para descargas y sync.
- **Token Spotify expirado**: un `Authenticator` de OkHttp lo refresca; si el refresh falla → estado "desvinculado", se mantienen los datos ya importados.
- **Cuota YouTube agotada (403 quotaExceeded)**: se pausa el match hasta la medianoche, hora del Pacífico; la UI lo muestra.
- **Descarga interrumpida**: se reanuda con `Range`; archivos parciales con extensión `.part`.
- **Video de YouTube no embebible / eliminado**: `TrackMatch.status = NEEDS_REVIEW` y se ofrece el siguiente candidato.

### 3.4 Stack recomendado

| Área | Elección |
|------|----------|
| UI | Jetpack Compose + Material 3 (el proyecto se migra desde Views; está vacío, el costo es mínimo) |
| Arquitectura | MVVM + repositorios, un solo módulo `:app` al inicio, con paquetes por feature |
| DI | Hilt |
| Concurrencia | Coroutines + Flow |
| BD | Room |
| Preferencias | DataStore |
| Red | Retrofit + OkHttp + kotlinx.serialization |
| Imágenes | Coil |
| Reproducción offline | Media3 (ExoPlayer, MediaSessionService) |
| Reproducción YouTube | `android-youtube-player` (envuelve el IFrame oficial) |
| Descargas | WorkManager |
| OAuth | AppAuth-Android o Spotify Android Auth library |
| Cifrado de tokens | Tink + Android Keystore |

---

## 4. Escala y confiabilidad

- **Sin backend** → nada que escalar del lado del servidor. Los límites reales son las cuotas de terceros:
  - Spotify (modo desarrollo): solo los usuarios registrados en el dashboard. Para publicar abiertamente hay que pedir *extended quota*, y hoy Spotify la da casi solo a empresas. **Para uso personal o familiar está bien.**
  - YouTube: ~100 matches/día por proyecto, compartidos entre **todos** los usuarios de la app. Con muchos usuarios esto obliga a pedir más cuota a Google o a usar un backend con cache compartida (ver §6).
- **Monitoreo**: logs locales + Crashlytics opcional (decidir más adelante).

---

## 5. Decisiones de arquitectura (ADR resumidas)

**ADR-001 · No extraer audio de Spotify ni de YouTube**
- *Contexto*: el usuario quiere tener offline su música de Spotify/YouTube.
- *Decisión*: Spotify solo como fuente de metadatos; YouTube solo para reproducir embebido. Offline solo con fuentes legales y archivos propios.
- *Consecuencias*: (+) publicable, no se rompe con cambios de las plataformas, sin riesgo legal. (−) las canciones de Spotify no quedan offline salvo que existan en fuentes legales o el usuario tenga el archivo.

**ADR-002 · Match bajo demanda con cache permanente**
- *Alternativas*: match masivo al importar; scraping de YouTube sin API.
- *Decisión*: bajo demanda, con cache y revisión manual si el puntaje es bajo.
- *Consecuencias*: (+) respeta la cuota y el ToS. (−) el primer play de cada canción tarda ~1 s más.

**ADR-003 · Dos motores de reproducción (ExoPlayer + IFrame) detrás de un único `PlaybackController`**
- *Consecuencias*: (+) cumple con el ToS de YouTube. (−) la experiencia no es idéntica: YouTube no suena en segundo plano. La UI lo deja claro con un ícono de "online" u "offline" en cada canción.

**ADR-004 · Sin backend propio en la v1**
- *Consecuencias*: (+) costo cero, más simple. (−) la cuota de YouTube queda en el cliente y la API key va en el APK (restringida por paquete y firma).

**ADR-005 · Compose en lugar de Views**
- *Consecuencias*: (+) UI moderna, menos código, el proyecto está vacío. (−) hay que cambiar las dependencias de la plantilla.

---

## 6. Qué revisar cuando crezca

1. **Backend ligero** (p. ej. Cloud Run/Firebase) para compartir la cache de matches entre usuarios y proteger la API key → resuelve la cuota de YouTube.
2. **Más fuentes legales**: SoundCloud (solo pistas descargables), Bandcamp (compras del usuario), podcasts por RSS.
3. **Transcodificación local** con Media3 Transformer a AAC 128 kbps si una fuente solo ofrece alta calidad.
4. **Match por ISRC** si aparece una fuente legal que lo soporte (más preciso que buscar por texto).
5. **Modularización** (`:core:data`, `:feature:*`) cuando el equipo o el código crezcan.

---

## 7. Fases de entrega (propuesta)

| Fase | Contenido | Resultado |
|------|-----------|-----------|
| 0 ✅ | Migrar a Compose, Hilt, Room, navegación, tema | App vacía con pestañas |
| 1 ✅ | Escaneo automático de canciones del dispositivo + reproductor offline (Media3) | **Ya funciona sin internet** |
| 2 ✅ | Búsqueda y descarga Jamendo / Internet Archive + gestión de espacio | Descargas legales offline |
| 3 ❌ | ~~Vincular Spotify + importar playlists~~ — **descartada (dic. 2026)**: desde feb. 2026 Spotify exige Premium a la cuenta dueña de la app y solo deja leer playlists propias. Se probó también la importación por archivo; el usuario prefirió quitarla | — |
| 4 🟡 | Búsqueda en YouTube (pestaña Descargar → YouTube) + reproductor embebido (IFrame API en WebView) + guardar en biblioteca/playlists como "solo con internet". Código listo y reproductor probado en el teléfono; falta la API key para buscar | Escuchar cualquier canción con internet dentro de la app |
| 5 | Pulido: revisión de matches, ajustes de calidad/espacio, pruebas | v1 |

## 8. Pendientes / supuestos a validar

- [ ] Crear el proyecto en Google Cloud y la API key de YouTube Data API v3, restringida a Android (paquete `com.andrexifor.musicsook` + SHA1 del certificado), y ponerla en `local.properties` como `youtube.apiKey=...`. Cuota gratuita: 10 000 unidades/día ≈ 100 búsquedas.
- [ ] Obtener el `client_id` de Jamendo y ponerlo en `local.properties` como `jamendo.clientId=...` (sin él, solo se usa Internet Archive).
- [ ] Revisar los términos de YouTube API vigentes antes de publicar (video visible, sin reproducción en segundo plano, sin descargar).
- [x] `applicationId` = `com.andrexifor.musicsook`.
