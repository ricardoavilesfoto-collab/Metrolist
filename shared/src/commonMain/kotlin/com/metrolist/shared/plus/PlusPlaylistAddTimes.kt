/*
 * Metrolist Plus: recuerda cuándo se agregó una canción a una playlist desde la app.
 * YouTube no da fechas y siempre pega las canciones nuevas al final, así que en playlists que
 * están "más reciente primero" (las importadas de Spotify) la nueva quedaba abajo. Con esta marca,
 * el orden "Fecha añadida" la pone arriba con la flecha hacia arriba y abajo con la flecha hacia abajo.
 */
package com.metrolist.shared.plus

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.SortDirection
import com.metrolist.shared.settings.Settings
import kotlin.concurrent.Volatile
import kotlin.time.Clock

object PlusPlaylistAddTimes {
    private const val MAX_ENTRIES = 3000

    @Volatile
    private var snapshot: Map<String, Long>? = null

    private fun times(): Map<String, Long> =
        snapshot ?: parse(Settings.shared.plusPlaylistAddTimes).also { snapshot = it }

    fun record(
        mappingId: Int?,
        songId: String,
    ) {
        val now = Clock.System.now().toEpochMilliseconds()
        val updated = LinkedHashMap(times())
        mappingId?.let { updated["m$it"] = now }
        updated["s$songId"] = now
        while (updated.size > MAX_ENTRIES) updated.remove(updated.keys.first())
        snapshot = updated
        Settings.shared.plusPlaylistAddTimes = updated.entries.joinToString(";") { "${it.key}=${it.value}" }
    }

    fun timeOf(song: SongItem): Long? {
        val times = times()
        if (times.isEmpty()) return null
        song.playlistLocalMappingId?.let { return times["m$it"] }
        // Sin fila local (lista leída de YouTube): solo canciones de playlist, no de álbumes.
        if (song.playlistSetVideoId == null) return null
        return times["s${song.id}"]
    }

    private fun parse(raw: String): Map<String, Long> {
        if (raw.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, Long>()
        raw.split(';').forEach { entry ->
            val separator = entry.lastIndexOf('=')
            if (separator > 0) entry.substring(separator + 1).toLongOrNull()?.let { result[entry.substring(0, separator)] = it }
        }
        return result
    }
}

/** Pone las canciones agregadas desde la app como las más recientes: arriba en ASCENDING, abajo en DESCENDING. */
internal fun List<SongItem>.withPlusRecentAdds(direction: SortDirection): List<SongItem> {
    val stamped = mapIndexedNotNull { index, song -> PlusPlaylistAddTimes.timeOf(song)?.let { Triple(index, song, it) } }
    if (stamped.isEmpty()) return this
    val stampedIndexes = stamped.mapTo(HashSet()) { it.first }
    val rest = filterIndexed { index, _ -> index !in stampedIndexes }
    val newestFirst = stamped.sortedByDescending { it.third }.map { it.second }
    return if (direction == SortDirection.ASCENDING) newestFirst + rest else rest + newestFirst.asReversed()
}
