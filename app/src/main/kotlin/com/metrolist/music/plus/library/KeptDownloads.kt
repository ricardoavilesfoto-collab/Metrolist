/**
 * Metrolist Plus — playlists que se mantienen descargadas (como Spotify).
 *
 * El original descarga canción por canción y no recuerda qué playlists descargó el usuario. Aquí se anota la
 * playlist al tocar "Descargar", se quita al cancelar o eliminar sus descargas, y mientras la app está abierta
 * toda canción nueva de esas playlists se descarga sola. La Biblioteca usa la lista para la marca verde.
 */

package com.metrolist.music.plus.library

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.exoplayer.offline.Download
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.playback.DownloadUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

object PlusKeptDownloads {
    private const val PREFS = "plus_kept_downloads"
    private const val KEY = "playlists"
    private const val SEEDED = "seeded"
    private const val SEED_RATIO = 0.9

    private val active = setOf(Download.STATE_COMPLETED, Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)

    @Volatile
    private var prefs: SharedPreferences? = null
    private val _kept = MutableStateFlow<Set<String>>(emptySet())
    val kept: StateFlow<Set<String>> = _kept.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _kept.value = store.getStringSet(KEY, emptySet()).orEmpty().toSet()
        prefs = store
    }

    fun keep(context: Context, playlistId: String) = update(context) { it + playlistId }

    fun forget(context: Context, playlistId: String) = update(context) { it - playlistId }

    private fun update(context: Context, change: (Set<String>) -> Set<String>) {
        init(context)
        synchronized(this) {
            val next = change(_kept.value)
            if (next == _kept.value) return
            _kept.value = next
            prefs?.edit()?.putStringSet(KEY, next)?.apply()
        }
    }

    /**
     * Primera vez: las playlists de la Biblioteca que ya están descargadas (90 % o más) quedan anotadas,
     * para que las descargas que Ricardo ya tenía también se mantengan al día.
     */
    suspend fun seedOnce(context: Context, database: MusicDatabase, downloadUtil: DownloadUtil) = withContext(Dispatchers.IO) {
        init(context)
        val store = prefs ?: return@withContext
        if (store.getBoolean(SEEDED, false)) return@withContext
        val downloaded = downloadUtil.downloads.value.filterValues { it.state == Download.STATE_COMPLETED }.keys
        val songsByPlaylist = HashMap<String, MutableList<String>>()
        try {
            database.openHelper.readableDatabase.query(
                "SELECT m.playlistId, m.songId FROM playlist_song_map m JOIN playlist p ON p.id = m.playlistId " +
                    "JOIN song s ON s.id = m.songId WHERE p.bookmarkedAt IS NOT NULL AND s.isLocal = 0",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    songsByPlaylist.getOrPut(cursor.getString(0)) { mutableListOf() }.add(cursor.getString(1))
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Could not read playlists to seed kept downloads")
            return@withContext
        }
        val seeded = songsByPlaylist
            .filterValues { songs -> songs.isNotEmpty() && songs.count { it in downloaded } >= songs.size * SEED_RATIO }
            .keys
        update(context) { it + seeded }
        store.edit().putBoolean(SEEDED, true).apply()
    }

    /** Mientras corre, descarga las canciones que falten en las playlists anotadas, incluidas las que se agreguen. */
    suspend fun watch(database: MusicDatabase, downloadUtil: DownloadUtil) {
        kept.collectLatest { ids ->
            coroutineScope {
                ids.forEach { playlistId ->
                    launch {
                        database.playlistSongs(playlistId)
                            .map { rows -> rows.map { it.song }.filterNot { it.song.isLocal } }
                            .distinctUntilChanged { old, new -> old.map { it.id } == new.map { it.id } }
                            .collect { songs ->
                                val downloads = downloadUtil.downloads.value
                                songs.filter { downloads[it.id]?.state !in active }.forEach {
                                    try {
                                        downloadUtil.download(it)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Timber.w(e, "Could not queue download for ${it.id}")
                                    }
                                }
                            }
                    }
                }
            }
        }
    }
}
