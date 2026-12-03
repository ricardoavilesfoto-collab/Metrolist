# Mis cambios sobre Metrolist v14 (Metrolist Plus 14)

Bitácora de las modificaciones de la rama `plus14` respecto al [original](https://github.com/MetrolistGroup/Metrolist).
Los cambios de Metrolist Plus 13 están en `MIS-CAMBIOS.md` de la rama `ricardo`; se irán pasando aquí uno por uno.

Formato de cada entrada (la más reciente arriba):

```
## AAAA-MM-DD — Título corto
- Qué / Por qué / Archivos / Notas para sincronizar
```

---

## 2026-12-03 — Funciones de Plus 13 que Ricardo más usa
- Qué:
  - **Carpetas y playlists fijadas** en la Biblioteca (pestañas Todo y Playlists, sin buscador ni orden manual):
    fijar playlists y carpetas arriba (ícono de chincheta), crear, renombrar y eliminar carpetas, mover y sacar
    playlists. Tocar una carpeta la abre en la misma lista, con encabezado "‹ Nombre"; el botón atrás regresa.
    Se guarda en el ajuste `plusLibraryOrganization`, con el mismo nombre y formato JSON de Plus 13.
  - **Agregar a playlist**: el original ya permite marcar varias; se agregó buscador y secciones "Usadas
    recientemente", "Fijadas", "Carpetas" (se abren al tocarlas) y "Todas". Recientes en `plusRecentAddToPlaylist`.
  - **Eliminar descargas** de una playlist no borra las canciones que también están en otra playlist que se
    mantiene descargada (ni en "Me gusta" si se mantiene descargada).
  - **Guardar como archivo .m4a** en el menú de una canción descargada (Música/Metrolist, Media3 Transformer).
  - **"Reproduciendo desde…"** en el reproductor (diseño clásico) se puede tocar: abre la lista automática, la
    playlist con ese nombre o el álbum de la canción.
  - **Cola estilo Spotify**: "Agregar a la cola" pone la canción después de lo que ya agregó el usuario y antes del
    resto de la playlist; la cola muestra "Siguiente en la cola" y "Siguiente desde: …". Deslizar canciones viene
    activado y al revés que el original: derecha = agregar a la cola, izquierda = reproducir a continuación.
- Ya incluido en la v14 original: ahorro de batería con *audio offload* automático y Discord apagado por defecto;
  temporizador de apagado en el reproductor.
- Archivos propios: `shared/.../plus/PlusLibraryOrganization.kt`, `PlusLibraryUi.kt`, `PlusPlaylistPicker.kt`,
  `PlusSharedDownloads.kt`, `PlusPlayingFrom.kt`; `androidApp/.../plus/PlusAudioSaver.kt`; textos en `plus_strings.xml`.
- Archivos del original modificados (marcados `Metrolist Plus`): `ui/screens/LibraryContent.kt`,
  `ui/mobile/MobileItemMenu.kt`, `ui/components/PlaylistChooser.kt`, `ui/components/SwipeGestureHandler.kt`,
  `ui/player/PlayerScreen.kt`, `ui/player/QueueScreen.kt`, `viewmodels/PlayerViewModel.kt`, `settings/Settings.kt`,
  `constants/PreferenceKeys.kt`; Android: `ui/menu/PlaylistMenu.kt`, `ui/menu/SongMenu.kt`,
  `ui/menu/MediaDownloadAction.kt`, `ui/MetrolistApp.kt`, `playback/QueueEnqueue.kt`, `build.gradle.kts` y
  `gradle/libs.versions.toml` (media3-transformer).
- **Salida de audio** (Reproductor Plus): debajo de los controles se ve dónde suena (teléfono, audífonos o el nombre del Bluetooth); al tocarla abre el selector de salida del sistema. Android registra la pieza en `PlusPlayerSlots` al arrancar (`androidApp/.../plus/PlusAudioOutput.kt`).
- La v14 ya trae temporizador, letra y cola en la barra de abajo del reproductor; por eso no se pasó la tarjeta de letra de Plus 13.

## 2026-12-03 — Base de Metrolist Plus 14, subir playlists a YouTube Music y marca de playlist descargada
- Qué:
  - **Subir a YouTube Music**: opción en el menú de las playlists que solo existen en el teléfono. Crea la
    playlist en la cuenta y sube las canciones en orden (3 intentos por canción, sin duplicar). Solo cuando
    todas llegaron, la playlist local se convierte en la de YouTube (misma playlist en la app, ahora sincronizada)
    y se verifica contra YouTube. Si alguna falla, la playlist sigue local, sale el aviso "Reintentar" del original
    y el reintento completa la misma playlist de YouTube (el id queda guardado en la preferencia
    `plusPendingPlaylistUploadsJson`). Si la playlist estaba marcada para mantenerse descargada, la marca pasa a
    la versión de YouTube. Los archivos de audio locales no se pueden subir y se avisa cuántos se quedaron fuera.
  - **Marca de playlist descargada** en la Biblioteca: las playlists que se descargaron con "Descargar" llevan el
    ícono aunque todavía estén bajando canciones nuevas (el original solo lo ponía con todas descargadas).
  - Compilación propia: paquete `com.metrolist.music.plus14`, nombre "Metrolist Plus 14", variante `izzy`.
- Ya incluido en la v14 original (no se tocó): las canciones nuevas de una playlist descargada se descargan
  solas; agregar a una playlist de YouTube avisa si falla y, sin internet, queda pendiente y se reenvía; los
  "Me gusta" pendientes se guardan y se reintentan; las playlists nuevas se crean en YouTube Music si hay sesión.
- Por qué: Ricardo veía playlists a medias o ausentes en YouTube Music y quería que sus playlists descargadas
  se distingan y se mantengan al día, como en Spotify.
- Archivos propios: `shared/.../plus/PlusPlaylistUpload.kt`, `shared/.../plus/PlusPlaylistUi.kt`,
  `composeResources/values/plus_strings.xml`, `composeResources/values-es/plus_strings.xml`,
  `.github/workflows/metrolist-plus14.yml`, `CLAUDE.md` (en el original es un enlace a AGENTS.md), `MIS-CAMBIOS.md`.
- Archivos del original modificados (marcados `// Metrolist Plus`):
  - `shared/.../ui/menu/MediaMenuModel.kt`: acción `rememberPlusUploadAction` junto a "Sincronizar playlist".
  - `shared/.../ui/screens/LibraryContent.kt`: `isDownloaded` también con `DownloadedPlaylists.contains`.
  - `androidApp/.../ui/MetrolistApp.kt`: `PlusUploadSnackbar(snackbarHostState)`.
  - `shared/.../constants/PreferenceKeys.kt` y `shared/.../settings/Settings.kt`: preferencia
    `plusPendingPlaylistUploadsJson`.
  - `androidApp/build.gradle.kts`: `applicationId` y nombre de la variante `izzy` desde las variables
    `METROLIST_APPLICATION_ID` y `METROLIST_APP_NAME` (sin ellas queda igual que el original).
- Notas para sincronizar: si el original cambia `cacheRemotePlaylist`/`refreshStoredPlaylist` o el modelo de
  playlists locales (`isLocal`, `browseId`), revisar `PlusPlaylistUpload.convertToRemote`.
