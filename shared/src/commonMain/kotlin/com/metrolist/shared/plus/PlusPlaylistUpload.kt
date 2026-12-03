package com.metrolist.shared.plus

import com.metrolist.shared.api.PlaylistSongAlreadyPresentException
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.auth.YouTubeSyncState
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.PlaylistEntity
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.db.refreshStoredPlaylist
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.playlist.PlaylistChanges
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.storage.DownloadedPlaylists
import com.metrolist.shared.utils.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

/**
 * Metrolist Plus: sube a YouTube Music una playlist que solo existe en el teléfono.
 *
 * La playlist local se convierte en sincronizada solo cuando todas sus canciones llegaron a YouTube.
 * Si alguna falla, la playlist sigue local, el id remoto queda guardado y el siguiente intento
 * completa la misma playlist de YouTube en lugar de crear otra.
 */
object PlusPlaylistUpload {
    data class Progress(
        val name: String,
        val done: Int,
        val total: Int,
        val failed: Int = 0,
        val skippedLocalFiles: Int = 0,
        val finished: Boolean = false,
    )

    private val running = MutableStateFlow<Map<String, Progress>>(emptyMap())
    val progress: StateFlow<Map<String, Progress>> = running.asStateFlow()

    private const val MAX_ATTEMPTS = 3
    private const val VERIFY_ATTEMPTS = 3

    fun canUpload(playlist: PlaylistItem): Boolean =
        playlist.isLocal && playlist.isEditable && playlist.id.startsWith("LP") &&
            playlist.id !in specialPlaylistIds && GlobalYouTubeRepository.instance.canManagePlaylists()

    private val specialPlaylistIds =
        setOf(
            PlaylistEntity.LIKED_PLAYLIST_ID,
            PlaylistEntity.DOWNLOADED_PLAYLIST_ID,
            PlaylistEntity.WEEKLY_MOST_PLAYLIST_ID,
            PlaylistEntity.MONTHLY_MOST_PLAYLIST_ID,
        )

    // Vive mientras viva la app: cerrar el menú o la pantalla no corta la subida.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun start(
        database: MusicDatabase,
        playlistId: String,
        repository: YouTubeRepository = GlobalYouTubeRepository.instance,
    ) {
        if (playlistId in running.value) return
        running.update { it + (playlistId to Progress(name = "", done = 0, total = 0)) }
        scope.launch {
            try {
                upload(database, repository, playlistId)
            } catch (error: CancellationException) {
                running.update { it - playlistId }
                throw error
            } catch (error: Exception) {
                Logger.w("PlusPlaylistUpload", "Upload failed", error)
                running.update { it - playlistId }
                YouTubeSyncState.failed("plus-upload:$playlistId") { start(database, playlistId, repository) }
            }
        }
    }

    fun dismiss(playlistId: String) {
        running.update { it - playlistId }
    }

    private suspend fun upload(
        database: MusicDatabase,
        repository: YouTubeRepository,
        playlistId: String,
    ) {
        val dao = database.dao()
        val entity = checkNotNull(dao.findPlaylistEntity(playlistId))
        check(entity.browseId == null) { "Playlist is already on YouTube Music" }
        check(repository.canManagePlaylists()) { "YouTube Music sign-in is required" }

        val songs = dao.playlistSongs(entity.id).first().map { it.toSongItem() }
        // YouTube guarda cada canción una vez por playlist cuando no se piden duplicados.
        val uploadable = songs.filterNot { it.isLocal }.distinctBy { it.id }
        running.update { it + (playlistId to Progress(entity.name, 0, uploadable.size)) }

        val remoteId =
            pendingRemoteId(entity.id)
                ?: repository.createPlaylist(entity.name).getOrThrow().removePrefix("VL").also {
                    savePendingRemoteId(entity.id, it)
                }

        var failed = 0
        uploadable.forEachIndexed { index, song ->
            if (!addWithRetries(repository, remoteId, song.id)) failed++
            running.update { it + (playlistId to Progress(entity.name, index + 1, uploadable.size, failed)) }
        }

        if (failed > 0) {
            running.update { it - playlistId }
            YouTubeSyncState.failed("plus-upload:$playlistId") {
                start(database, playlistId, repository)
            }
            return
        }

        convertToRemote(database, repository, entity, remoteId, uploadable.size)
        clearPendingRemoteId(entity.id)
        YouTubeSyncState.succeeded("plus-upload:$playlistId")
        val skipped = songs.count { it.isLocal }
        running.update {
            it + (playlistId to Progress(entity.name, uploadable.size, uploadable.size, skippedLocalFiles = skipped, finished = true))
        }
    }

    private suspend fun addWithRetries(
        repository: YouTubeRepository,
        remoteId: String,
        songId: String,
    ): Boolean {
        repeat(MAX_ATTEMPTS) { attempt ->
            // allowDuplicate = false: un reintento no repite canciones que ya llegaron.
            val result = repository.addToPlaylist(remoteId, songId, allowDuplicate = false, notifyChange = false)
            val error = result.exceptionOrNull()
            if (error == null || error is PlaylistSongAlreadyPresentException) return true
            Logger.w("PlusPlaylistUpload", "Add attempt ${attempt + 1} failed", error)
            if (attempt < MAX_ATTEMPTS - 1) delay(((attempt + 1) * 3).seconds)
        }
        return false
    }

    private suspend fun convertToRemote(
        database: MusicDatabase,
        repository: YouTubeRepository,
        entity: PlaylistEntity,
        remoteId: String,
        expectedCount: Int,
    ) {
        val dao = database.dao()
        // La sincronización de la biblioteca pudo haber traído la playlist nueva por su cuenta.
        dao.allPlaylists().first()
            .filter { it.id != entity.id && it.browseId?.removePrefix("VL") == remoteId }
            .forEach {
                dao.clearPlaylist(it.id)
                dao.delete(it)
            }
        val current = checkNotNull(dao.findPlaylistEntity(entity.id))
        dao.update(
            current.copy(
                browseId = remoteId,
                isLocal = false,
                isEditable = true,
                isAutoSync = true,
                remoteHeader = null,
            ),
        )
        if (DownloadedPlaylists.contains(entity.id)) {
            DownloadedPlaylists.track(remoteId)
            DownloadedPlaylists.stop(entity.id)
        }
        // YouTube puede tardar unos segundos en mostrar las últimas canciones agregadas.
        for (attempt in 1..VERIFY_ATTEMPTS) {
            val refreshed =
                runCatching { database.refreshStoredPlaylist(repository, entity.id) }
                    .onFailure { if (it is CancellationException) throw it }
                    .isSuccess
            if (refreshed && dao.localPlaylistSongCount(entity.id) >= expectedCount) break
            if (attempt < VERIFY_ATTEMPTS) delay(5.seconds)
        }
        PlaylistChanges.notifyChanged(remoteId)
    }

    private fun pendingMap(): Map<String, String> =
        runCatching { Json.decodeFromString<Map<String, String>>(Settings.shared.plusPendingPlaylistUploadsJson) }
            .getOrDefault(emptyMap())

    private fun pendingRemoteId(localId: String): String? = pendingMap()[localId]

    private fun savePendingRemoteId(
        localId: String,
        remoteId: String,
    ) {
        Settings.shared.plusPendingPlaylistUploadsJson = Json.encodeToString(pendingMap() + (localId to remoteId))
    }

    private fun clearPendingRemoteId(localId: String) {
        Settings.shared.plusPendingPlaylistUploadsJson = Json.encodeToString(pendingMap() - localId)
    }
}
