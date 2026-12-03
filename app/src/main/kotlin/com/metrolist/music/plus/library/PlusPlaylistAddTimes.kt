/**
 * Metrolist Plus — recuerda cuándo se agregó una canción a una playlist desde la app.
 *
 * YouTube no da fechas y siempre pega lo nuevo al final; las playlists importadas de Spotify están "más reciente
 * primero", así que con "Fecha añadida" la canción nueva quedaba hasta abajo. Con esta marca va arriba con la
 * flecha hacia arriba y abajo con la flecha hacia abajo, desde el primer momento.
 */

package com.metrolist.music.plus.library

import android.content.Context
import android.content.SharedPreferences
import com.metrolist.music.db.entities.PlaylistSong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PlusPlaylistAddTimes {
    private const val PREFS = "plus_playlist_add_times"
    private const val KEY = "times"
    private const val MAX_ENTRIES = 3000

    @Volatile
    private var prefs: SharedPreferences? = null
    private val _times = MutableStateFlow<Map<String, Long>>(emptyMap())
    val times: StateFlow<Map<String, Long>> = _times.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _times.value = parse(store.getString(KEY, null).orEmpty())
            prefs = store
        }
    }

    fun record(playlistId: String, songIds: List<String>) {
        if (songIds.isEmpty()) return
        synchronized(this) {
            val now = System.currentTimeMillis()
            val next = LinkedHashMap(_times.value)
            // Varias canciones a la vez: la primera queda como la más reciente, igual que en la lista que se agregó.
            songIds.forEachIndexed { index, id -> next[key(playlistId, id)] = now - index }
            while (next.size > MAX_ENTRIES) next.remove(next.keys.first())
            _times.value = next
            prefs?.edit()?.putString(KEY, next.entries.joinToString(";") { "${it.key}=${it.value}" })?.apply()
        }
    }

    /** Pone las canciones agregadas desde la app como las más recientes: arriba si [newestOnTop], si no abajo. */
    fun apply(
        songs: List<PlaylistSong>,
        playlistId: String,
        times: Map<String, Long>,
        newestOnTop: Boolean,
    ): List<PlaylistSong> {
        if (times.isEmpty()) return songs
        val stamped = songs.mapIndexedNotNull { index, song -> times[key(playlistId, song.map.songId)]?.let { Triple(index, song, it) } }
        if (stamped.isEmpty()) return songs
        val stampedIndexes = stamped.mapTo(HashSet()) { it.first }
        val rest = songs.filterIndexed { index, _ -> index !in stampedIndexes }
        val newestFirst = stamped.sortedByDescending { it.third }.map { it.second }
        return if (newestOnTop) newestFirst + rest else rest + newestFirst.asReversed()
    }

    private fun key(playlistId: String, songId: String) = "$playlistId|$songId"

    private fun parse(raw: String): Map<String, Long> {
        val result = LinkedHashMap<String, Long>()
        raw.split(';').forEach { entry ->
            val separator = entry.lastIndexOf('=')
            if (separator > 0) entry.substring(separator + 1).toLongOrNull()?.let { result[entry.substring(0, separator)] = it }
        }
        return result
    }
}
