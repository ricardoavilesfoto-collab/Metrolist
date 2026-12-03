/**
 * Metrolist Plus — que lo que hay en el teléfono quede de verdad en YouTube Music.
 *
 * El original deja "pendiente" (fila de playlist_song_map con setVideoId nulo) toda canción agregada a una playlist
 * sincronizada cuyo envío a YouTube falló, y cada sincronización la conserva en el teléfono, pero nadie la vuelve a
 * mandar. Aquí se completan esas playlists, se suben a YouTube las playlists que solo existen en el teléfono y se
 * mandan los "Me gusta" que nunca llegaron.
 */

package com.metrolist.music.plus.sync

import android.content.Context
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.utils.completed
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.PlaylistEntity
import com.metrolist.music.db.entities.PlaylistSongMap
import com.metrolist.music.utils.preservedLocalSongs
import com.metrolist.music.utils.setVideoIdUpdatesForAddedSongs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

object PlusYouTubeSync {
    enum class Step { PLAYLISTS_UPLOAD, PLAYLISTS_COMPLETE, LIKES, DONE }

    data class Report(
        val playlistsUploaded: Int = 0,
        val songsSent: Int = 0,
        val likesSent: Int = 0,
        val failed: Int = 0,
    )

    data class Progress(
        val step: Step,
        val done: Int = 0,
        val total: Int = 0,
        val report: Report = Report(),
        val error: Boolean = false,
    ) {
        val running: Boolean get() = step != Step.DONE
    }

    /** Result of sending one playlist: songs that reached YouTube and songs that are still missing there. */
    data class PlaylistResult(val sent: Int, val missing: Int)

    private const val TAG = "PlusYouTubeSync"
    private const val ATTEMPTS = 3
    private const val EDIT_PAUSE_MS = 600L
    private const val PREFS = "plus_sync"
    private const val LAST_AUTO_COMPLETE = "last_auto_complete"
    private const val AUTO_COMPLETE_INTERVAL_MS = 6 * 60 * 60 * 1000L

    private val specialPlaylistIds = setOf(
        PlaylistEntity.LIKED_PLAYLIST_ID,
        PlaylistEntity.DOWNLOADED_PLAYLIST_ID,
        PlaylistEntity.WEEKLY_MOST_PLAYLIST_ID,
        PlaylistEntity.MONTHLY_MOST_PLAYLIST_ID,
    )

    // Vive mientras viva la app: salir de la pantalla no corta el envío.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    private val _uploading = MutableStateFlow<Set<String>>(emptySet())
    val uploading: StateFlow<Set<String>> = _uploading.asStateFlow()

    fun canUpload(playlist: PlaylistEntity): Boolean =
        playlist.browseId == null && playlist.isEditable && playlist.id !in specialPlaylistIds

    /** "Sincronizar todo con YouTube Music": playlists del teléfono, playlists a medias y "Me gusta". */
    fun syncAll(database: MusicDatabase) {
        if (_progress.value?.running == true) return
        _progress.value = Progress(Step.PLAYLISTS_UPLOAD)
        scope.launch {
            mutex.withLock {
                var report = Report()
                try {
                    val local = database.playlistsByNameAsc().first()
                        .map { it.playlist }
                        .filter { canUpload(it) && it.bookmarkedAt != null }
                    local.forEachIndexed { index, playlist ->
                        _progress.value = Progress(Step.PLAYLISTS_UPLOAD, index, local.size, report)
                        runCatching { uploadPlaylistLocked(database, playlist.id) }
                            .onSuccess {
                                report = report.copy(
                                    playlistsUploaded = report.playlistsUploaded + 1,
                                    songsSent = report.songsSent + it.sent,
                                    failed = report.failed + it.missing,
                                )
                            }.onFailure {
                                if (it is CancellationException) throw it
                                Timber.tag(TAG).e(it, "Could not upload playlist ${playlist.id}")
                                report = report.copy(failed = report.failed + 1)
                            }
                    }

                    val pending = playlistsWithPendingSongs(database)
                    pending.forEachIndexed { index, (playlistId, browseId) ->
                        _progress.value = Progress(Step.PLAYLISTS_COMPLETE, index, pending.size, report)
                        runCatching { completePlaylist(database, playlistId, browseId) }
                            .onSuccess {
                                report = report.copy(songsSent = report.songsSent + it.sent, failed = report.failed + it.missing)
                            }.onFailure {
                                if (it is CancellationException) throw it
                                Timber.tag(TAG).e(it, "Could not complete playlist $playlistId")
                                report = report.copy(failed = report.failed + 1)
                            }
                    }

                    _progress.value = Progress(Step.LIKES, 0, 0, report)
                    val likes = pushLocalLikes(database) { done, total ->
                        _progress.value = Progress(Step.LIKES, done, total, report)
                    }
                    report = report.copy(likesSent = likes.sent, failed = report.failed + likes.missing)
                    _progress.value = Progress(Step.DONE, report = report)
                } catch (e: CancellationException) {
                    _progress.value = null
                    throw e
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Sync all failed")
                    _progress.value = Progress(Step.DONE, report = report, error = true)
                }
            }
        }
    }

    fun clearReport() {
        if (_progress.value?.running != true) _progress.value = null
    }

    /** Sube una sola playlist (menú de la Biblioteca). [onResult] corre en el hilo principal. */
    fun uploadPlaylist(
        database: MusicDatabase,
        playlistId: String,
        onResult: (Result<PlaylistResult>) -> Unit,
    ) {
        if (playlistId in _uploading.value) return
        _uploading.value = _uploading.value + playlistId
        scope.launch {
            val result = runCatching { mutex.withLock { uploadPlaylistLocked(database, playlistId) } }
                .onFailure { if (it is CancellationException) throw it }
            _uploading.value = _uploading.value - playlistId
            withContext(Dispatchers.Main) { onResult(result) }
        }
    }

    /**
     * Al abrir la app, como mucho cada 6 horas: completa en YouTube las playlists que se quedaron a medias.
     * Solo revisa las que tienen canciones pendientes, así que normalmente no hace ninguna petición.
     */
    suspend fun autoComplete(context: Context, database: MusicDatabase) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(LAST_AUTO_COMPLETE, 0L) < AUTO_COMPLETE_INTERVAL_MS) return
        if (_progress.value?.running == true) return
        mutex.withLock {
            prefs.edit().putLong(LAST_AUTO_COMPLETE, now).apply()
            playlistsWithPendingSongs(database).forEach { (playlistId, browseId) ->
                runCatching { completePlaylist(database, playlistId, browseId) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        Timber.tag(TAG).w(it, "Auto complete failed for $playlistId")
                    }
            }
        }
    }

    private suspend fun uploadPlaylistLocked(database: MusicDatabase, playlistId: String): PlaylistResult {
        val entity = checkNotNull(database.playlist(playlistId).first()?.playlist) { "Playlist not found" }
        check(canUpload(entity)) { "Playlist is already on YouTube Music" }
        val browseId = YouTube.createPlaylist(entity.name).takeIf { it.isNotBlank() }
            ?: error("YouTube did not return a playlist id")
        // Con browseId puesto desde ahora, si algo se corta las canciones quedan pendientes y el siguiente
        // intento (o el automático al abrir la app) termina la misma playlist en vez de crear otra.
        database.withTransaction {
            update(entity.copy(browseId = browseId, isEditable = true, isAutoSync = true, isLocal = false))
        }
        return completePlaylist(database, playlistId, browseId)
    }

    /** Manda a YouTube las canciones pendientes de una playlist sincronizada y guarda sus setVideoId. */
    private suspend fun completePlaylist(database: MusicDatabase, playlistId: String, browseId: String): PlaylistResult {
        val local = withContext(Dispatchers.IO) { database.playlistSongMaps(playlistId, 0) }
        val pending = local.filter { it.setVideoId == null }
        if (pending.isEmpty()) return PlaylistResult(0, 0)

        val remote = YouTube.playlist(browseId).completed().getOrThrow().songs
        val missing = preservedLocalSongs(local, remote.map { it.id }, remote.map { it.setVideoId })
            .filterNot { isLocalFile(database, it.songId) }
            .sortedBy { it.position }

        var sent = 0
        missing.forEach { row ->
            if (sendWithRetries { YouTube.addToPlaylist(browseId, row.songId).isSuccess }) sent++
        }

        // YouTube no confirma por respuesta; se lee la playlist de nuevo para saber qué llegó y guardar setVideoId.
        val refreshed = YouTube.playlist(browseId).completed().getOrThrow().songs
        val currentLocal = withContext(Dispatchers.IO) { database.playlistSongMaps(playlistId, 0) }
        val updates = setVideoIdUpdatesForAddedSongs(
            currentLocal.filter { it.setVideoId == null }.map(PlaylistSongMap::songId),
            refreshed,
            currentLocal,
        )
        if (updates.isNotEmpty()) database.withTransaction { updates.forEach { update(it) } }

        val stillMissing = preservedLocalSongs(
            withContext(Dispatchers.IO) { database.playlistSongMaps(playlistId, 0) },
            refreshed.map { it.id },
            refreshed.map { it.setVideoId },
        ).count { !isLocalFile(database, it.songId) }
        return PlaylistResult(sent = sent, missing = stillMissing)
    }

    private suspend fun pushLocalLikes(
        database: MusicDatabase,
        onProgress: (Int, Int) -> Unit,
    ): PlaylistResult {
        val remote = YouTube.playlist("LM").completed().getOrThrow().songs.map { it.id }.toHashSet()
        val toSend = database.likedSongIds().filter { it !in remote && !isLocalFile(database, it) }
        var sent = 0
        toSend.forEachIndexed { index, songId ->
            onProgress(index, toSend.size)
            if (sendWithRetries { YouTube.likeVideo(songId, true).isSuccess }) {
                sent++
                PlusPendingLikes.resolved(songId)
            }
        }
        return PlaylistResult(sent = sent, missing = toSend.size - sent)
    }

    /** Ids (playlist, browseId) de playlists sincronizadas y editables con canciones sin confirmar en YouTube. */
    private suspend fun playlistsWithPendingSongs(database: MusicDatabase): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val result = mutableListOf<Pair<String, String>>()
            database.openHelper.readableDatabase.query(
                "SELECT DISTINCT p.id, p.browseId FROM playlist p JOIN playlist_song_map m ON m.playlistId = p.id " +
                    "JOIN song s ON s.id = m.songId " +
                    "WHERE p.browseId IS NOT NULL AND p.isEditable = 1 AND m.setVideoId IS NULL AND s.isLocal = 0",
            ).use { cursor ->
                while (cursor.moveToNext()) result += cursor.getString(0) to cursor.getString(1)
            }
            result.filterNot { it.first in specialPlaylistIds }
        }

    private suspend fun isLocalFile(database: MusicDatabase, songId: String): Boolean =
        withContext(Dispatchers.IO) { database.getSongByIdBlocking(songId)?.song?.isLocal == true }

    private suspend fun sendWithRetries(send: suspend () -> Boolean): Boolean {
        repeat(ATTEMPTS) { attempt ->
            val ok = try {
                send()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Send attempt ${attempt + 1} failed")
                false
            }
            delay(EDIT_PAUSE_MS)
            if (ok) return true
            if (attempt < ATTEMPTS - 1) delay((attempt + 1) * 3000L)
        }
        return false
    }
}
