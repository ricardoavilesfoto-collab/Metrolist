# Mis cambios sobre Metrolist v14 (Metrolist Plus 14)

Bitácora de las modificaciones de la rama `plus14` respecto al [original](https://github.com/MetrolistGroup/Metrolist).
Los cambios de Metrolist Plus 13 están en `MIS-CAMBIOS.md` de la rama `ricardo`; se irán pasando aquí uno por uno.

Formato de cada entrada (la más reciente arriba):

```
## AAAA-MM-DD — Título corto
- Qué / Por qué / Archivos / Notas para sincronizar
```

---

## 2026-12-04 — Recomendaciones que aprenden de lo que escuchas y saltas

- Qué:
  - **PlusTaste** (`androidApp/.../plus/reco/PlusTaste.kt`): afinidad por artista con el historial de Plus (lo
    del último mes pesa 3×, lo de 6 meses 1×, lo más viejo 0.2×), saltos por canción y por artista (registro
    `plus_habitos.db`), "No recomendar" y lo recomendado en los últimos 14 días. Caché de 10 min.
  - **Aleatorio Plus** (`plus/PlusShuffle.kt`): semillas por peso (lo que escuchas completo), fuera lo que
    saltas (2+ saltos y más saltos que escuchas; artistas con 4+ saltos y ≥70 %), sin repetir lo recomendado
    en 3 días, ordenadas por afinidad, sin dos seguidas del mismo artista y máximo 2 por artista.
  - **"Para ti"** (`plus/stats/PlusForYou.kt`): ya aparece sin Spotify (con 40+ escuchas en Metrolist) y suma
    "Descubre para ti", "Lo más tuyo esta semana" y "Nuevo de tus artistas" (`plus/reco/PlusDiscover.kt`).
  - **"No recomendar esta canción" / "No recomendar a <artista>"** en el menú de canciones
    (`shared/.../plus/PlusRecommendationBlocks.kt`, preferencia `plusNoRecommend`).
- Por qué: Ricardo quiere recomendaciones que reflejen lo que escucha día a día, no solo sus "Me gusta".
- Archivos del original modificados (marcados `// Metrolist Plus`):
  - `shared/.../ui/menu/MediaMenuModel.kt`: `rememberPlusNoRecommendActions` en el menú de canción.
  - `shared/.../settings/Settings.kt`: preferencia `plusNoRecommend`.
- Archivos de Plus tocados: `PlusListenLog.kt` (`songStats`), `PlusHistoryStore.kt` (`artistWeights`,
  `heardYtIds`, `playCount`), textos en `plus_stats_strings.xml` y `plus_strings.xml`.
- Notas: el Inicio de YouTube sigue siendo de YouTube; esto solo afecta a Aleatorio Plus y "Para ti".

## 2026-12-04 — Otras apps ya no pausan la música

- Qué: opción "Seguir sonando aunque otra app use el audio" (Ajustes → Reproducción, activada por defecto). Con
  ella el reproductor no pide el enfoque de audio de Android; para no sonar encima de una llamada, se pausa al
  entrar en llamada y se reanuda al colgar.
- Por qué: el registro de Ricardo mostró `playbackSuppressionReason=1` (pérdida temporal del enfoque de audio)
  repitiéndose cada segundo con los lentes Bluetooth (A2DP): otra app pedía el audio y la canción se quedaba
  pausada aunque la app creía que seguía sonando.
- Archivo propio: `androidApp/.../plus/PlusAudioFocus.kt`.
- Archivos del original modificados (marcados `// Metrolist Plus`):
  - `androidApp/.../playback/ExoPlaybackPlayer.kt`: `appMayTakeAudioFocus` devuelve false con la opción.
  - `androidApp/.../playback/MusicService.kt`: registra y quita el aviso de llamadas.
  - `shared/.../settings/Settings.kt`: preferencia `plusIgnoreOtherAppsAudio`.
  - `shared/.../ui/settings/PlaybackSettingsRegistration.kt`: interruptor; textos en `plus_strings.xml`.
- Notas: el cambio de la opción se aplica desde la siguiente canción.

## 2026-12-04 — Plus 14 actualizada a Metrolist 14.1.0

- Se integró la etiqueta `v14.1.0` del original (merge sin conflictos). Ningún cambio de Plus se tuvo que tocar;
  el original quitó `PlayerBottomButtons.kt`, que Plus no usa.

## 2026-12-04 — Reproductor con las piezas de Plus 13

- Qué (reproductor moderno de la v14, sin cambiar su diseño):
  - Arriba, "Reproduciendo ahora" y el nombre de la playlist; al tocarlo abre la playlist (antes solo en el
    reproductor clásico). Si el botón Canción/Video está activo, pasa a un ícono a la derecha, junto a Transmitir.
  - Etiqueta verde "✦ Recomendada" sobre el título en las canciones que intercaló "Aleatorio Plus".
  - Botón "Agregar a playlist" junto a Me gusta / Compartir (abre el selector de playlists de Plus).
  - El título sigue abriendo el álbum y el artista su página; la línea del Bluetooth ya estaba.
- Por qué: Ricardo usa el reproductor de Plus 13 para ir a la playlist, ver qué es recomendado y guardar rápido.
- Archivo propio: `shared/.../plus/PlusPlayerUi.kt` (`PlusRecommendedLabel`, `PlusAddToPlaylistButton`).
- Archivos del original modificados (marcados `// Metrolist Plus`):
  - `shared/.../ui/player/PlayerScreen.kt`: parámetro `onPlusAddToPlaylist`, `plusShowPlayingFrom`,
    `plusRecommendedSongId`, encabezado, ícono de video, etiqueta y botón.
  - `shared/.../viewmodels/PlayerViewModel.kt`: `QueueItemUiModel.isPlusRecommended`.
  - `androidApp/.../ui/MetrolistApp.kt`: pasa `onPlusAddToPlaylist` con `addToPlaylist`.
- Notas: con "acciones del reproductor abajo" activado el encabezado no se muestra (igual que el original).

## 2026-12-03 — Canción recién agregada arriba en "Fecha añadida"

- Qué: al agregar una canción a una playlist desde la app, se guarda la hora. Con el orden "Fecha añadida", esas
  canciones van arriba con la flecha hacia arriba y abajo con la flecha hacia abajo, desde el primer momento y
  también después de sincronizar con YouTube.
- Por qué: YouTube no da fechas y siempre pega lo nuevo al final. Las playlists de Ricardo vienen del script de
  Spotify en orden "más reciente primero", así que la canción nueva quedaba hasta abajo.
- Archivo propio: `shared/.../plus/PlusPlaylistAddTimes.kt` (preferencia `plusPlaylistAddTimes`, guarda hasta
  3000 marcas por id de fila `playlist_song_map` y por id de canción).
- Archivos del original modificados (marcados `// Metrolist Plus`):
  - `shared/.../model/PlaylistSongSorting.kt`: `sortedForPlaylist` aplica `withPlusRecentAdds` en `DATE_ADDED`
    (solo playlists, no "Me gusta").
  - `shared/.../playlist/PlaylistMutations.kt`: `addSongToStoredPlaylist` llama `PlusPlaylistAddTimes.record`.
  - `shared/.../db/daos/PlaylistDao.kt`: consulta `plusLatestPlaylistSongMapId` (sin cambiar el esquema).
  - `shared/.../settings/Settings.kt`: preferencia `plusPlaylistAddTimes`.
- Notas: las canciones agregadas desde YouTube Music (fuera de la app) siguen el orden de YouTube.

## 2026-12-03 — Aleatorio Plus, Estadísticas Plus, "Para ti" y Biblioteca sin "Canciones"
- Qué:
  - **Biblioteca sin la pestaña "Canciones"** (como en Plus 13), y "Nueva carpeta" en el menú del botón "Nueva playlist" (`LibraryScreen.kt`).
  - **Ícono de descargado verde Spotify** (círculo verde con flecha negra, como Plus 13) en canciones, cola,
    artistas, Inicio y playlists de la Biblioteca: `ui/icons/SongStatusIcons.kt` (`Downloaded`) y el tinte en
    `LibraryContent.kt` (`DownloadedCollectionIcon`).
  - **Aleatorio Plus**: botón ✨ junto a Reproducir/Aleatorio en playlists y listas automáticas (Me gusta,
    Descargadas…). Intercala una canción de la playlist con una recomendada de la radio de YouTube Music
    (`RDAMVM<id>`) de canciones de la misma playlist: bloques de 8, máximo 3 consultas por bloque, sin repetir ni
    meter canciones que ya están en la playlist. Se intercalan los primeros 6 bloques (48 canciones de la playlist);
    después sigue el resto en aleatorio normal. En la cola, las recomendadas dicen "Recomendada · artista".
  - **Estadísticas Plus** (el mismo código de Plus 13 adaptado): abre en lugar de la pantalla de estadísticas, y la
    original queda en ⋮ → "Estadísticas clásicas". Importar/exportar `historial_metrolist_plus.db` y borrar Spotify,
    gráficas, tops, evolución, hábitos e historial completo día por día. Usa sus propias bases
    `plus_historial.db` y `plus_habitos.db`; del historial de Metrolist solo lee `event`, `song`,
    `song_artist_map` y `artist`.
  - **Registro de hábitos**: cada canción que suena guarda cuánto se escuchó, si se saltó, si estaba en aleatorio y
    la salida de audio. Respeta "Pausar historial".
  - **"Para ti"** hasta arriba del Inicio si se importó Spotify (para esta hora, redescubre, radio de tu artista,
    top de siempre y por año).
- No se pasó: "Enseñarle tu historial a YouTube Music". Plus 14 sincroniza el historial con YouTube y meter
  reproducciones de Spotify en `event` podría subirlas o mezclarse con esa sincronización.
- Ya incluido en la v14 original: transferir música (Integraciones → importar playlists de Spotify, Deezer, Apple
  Music, Amazon, Tidal y CSV) y los ajustes de batería.
- Archivos propios: `shared/.../plus/PlusShuffleButton.kt`, `PlusQueueSource.kt`; `androidApp/.../plus/PlusShuffle.kt`;
  `androidApp/.../plus/stats/` (`PlusHistoryStore`, `PlusStatsViewModel`, `PlusStatsScreen`, `PlusCharts`,
  `PlusHistoryListScreen`, `PlusListenLog`, `PlusForYou`, `PlusMatcher`, `PlusStatsHost`);
  `res/values*/plus_stats_strings.xml` (recursos Android propios; en el código se usan como `PlusR` para que el generador de textos de la v14 no los busque en su catálogo); íconos `res/drawable/plus_ic_*.xml`.
- Archivos del original modificados (marcados `Metrolist Plus`): `ui/screens/LibraryContent.kt` (chips),
  `ui/components/PlaylistHeaderActions.kt` y `ui/screens/PlaylistContent.kt` (parámetro `onPlusShuffle`),
  `viewmodels/PlayerViewModel.kt` (etiqueta "Recomendada"); Android: `ui/screens/PlaylistScreen.kt`,
  `ui/screens/AutoPlaylistScreen.kt`, `ui/screens/HomeScreen.kt` (fila "Para ti"), `ui/MetrolistApp.kt`
  (`PlusStatsHost` en `Screen.Statistics`), `playback/AndroidListeningHistory.kt` y `playback/MusicService.kt`
  (`plusOnListen`), `plus/PlusAudioOutput.kt` (`currentPlusAudioOutput` ahora `internal`).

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

