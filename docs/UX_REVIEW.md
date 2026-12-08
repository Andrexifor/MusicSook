# Revisión UX — 2026-12-07

> Hecha por un agente con el encargo de diseñador UX, después de la primera prueba en el teléfono. El usuario reportó que la app "no es intuitiva" y que las playlists "funcionan raro".

## Problemas principales (de mayor a menor impacto)

1. **Agregar canciones a una playlist no tiene salida desde la propia playlist.** La playlist vacía manda al usuario a otra pestaña y a un menú ⋮.
2. **Crear una playlist no lleva a ningún lado.** Tampoco se ve cuántas canciones tiene cada playlist.
3. **El diálogo "Agregar a playlist" no da respuesta.** No confirma, no deja crear una playlist ahí mismo y permite agregar la misma canción dos veces.
4. **Solo se puede agregar de a una canción** (3 toques cada una).
5. **Reordenar es lento y la lista "salta".** Las keys cambian al mover y no hay animación.
6. **Borrar no pide confirmación ni deja deshacer.**
7. **Algunos toques no hacen nada.** Hay filas desactivadas sin explicación y "Reproducir todo" es un ícono pequeño. No hay aleatorio.
8. **No hay búsqueda, orden ni agrupación.**
9. **Dos de las cuatro pestañas están vacías** (Descargar y Spotify).
10. **El reproductor es una ruta de navegación.** No se cierra deslizando y no muestra la cola. El permiso de notificaciones aparece sin explicar para qué es.
11. **`NameDialog`:** el campo no toma el foco solo, Enter no guarda y no sugiere un nombre.

## Arquitectura propuesta

- **Barra inferior:** Biblioteca · Playlists. Descargar y Spotify se ocultan hasta que funcionen.
- **Biblioteca:** búsqueda arriba, pestañas Canciones / Artistas / Álbumes, botones Reproducir y Aleatorio, selector de orden.
- **Playlist:** encabezado con mosaico de portadas, "N canciones · duración" y botones [Reproducir] [Aleatorio] [+ Agregar canciones]. Se reordena arrastrando y se quita deslizando, con opción de deshacer.
- **Selector "Agregar canciones":** pantalla completa con búsqueda, casillas, las que ya están marcadas como "ya agregada" y un botón "Agregar (n)".
- **Varias canciones desde Biblioteca:** pulsación larga → modo selección → hoja inferior para elegir playlist, con "+ Nueva playlist".
- **Reproductor:** se abre por encima de la app y se cierra deslizando hacia abajo, con la cola y la opción de agregar a playlist.

## Estado de implementación

| Cambio | Estado |
|--------|--------|
| Ocultar las pestañas vacías | ✅ |
| Snackbar al agregar y aviso si ya estaba | ✅ |
| "+ Nueva playlist" dentro del diálogo de agregar | ✅ |
| Abrir la playlist recién creada | ✅ |
| Estados vacíos con botón de acción | ✅ |
| Número de canciones y duración en cada playlist | ✅ |
| Deshacer al quitar o eliminar, y confirmar antes de eliminar una playlist | ✅ |
| Keys estables (sin repetidos en una playlist) | ✅ |
| Encabezado con Reproducir y Aleatorio | ✅ |
| Diálogo de nombre con foco automático, Enter para guardar y nombre sugerido | ✅ |
| Búsqueda en Biblioteca | ✅ |
| Selector "Agregar canciones" con casillas | ✅ |
| Deslizar para quitar | ✅ |
| Pestañas Artistas / Álbumes, con detalle | ✅ |
| Selección múltiple con pulsación larga | ✅ |
| Reordenar arrastrando | ✅ |
| Reproductor que se abre desde abajo y se cierra deslizando | ✅ |
| Cola "A continuación" en el reproductor (saltar y quitar) | ✅ |
| Reproducir a continuación y agregar a la cola (menú y selección múltiple) | ✅ |
| Íconos de estado solo cuando aportan (descargada, solo online, no disponible) | ✅ |
