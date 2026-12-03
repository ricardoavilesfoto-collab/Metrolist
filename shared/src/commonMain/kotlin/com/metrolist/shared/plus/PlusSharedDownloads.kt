/**
 * Metrolist Plus — "Eliminar descargas" de una playlist sin borrar las canciones que también están en otra
 * playlist que se mantiene descargada (o en "Me gusta" si esa se mantiene descargada).
 */

package com.metrolist.shared.plus

import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.storage.DownloadedPlaylists
import com.metrolist.shared.storage.trackedDownloadPlaylistId
import com.metrolist.shared.utils.Logger
import kotlinx.coroutines.CancellationException

object PlusSharedDownloads {
    suspend fun withoutShared(
        database: MusicDatabase,
        playlistId: String,
        songIds: Collection<String>,
    ): Set<String> {
        val own = trackedDownloadPlaylistId(playlistId)
        val others = DownloadedPlaylists.ids() - setOfNotNull(own)
        if (others.isEmpty()) return songIds.toSet()
        val keep = HashSet<String>()
        others.forEach { other ->
            try {
                if (other == "LM") {
                    SongLikeState.likedSongs.value.mapTo(keep) { it.id }
                } else {
                    keep += database.dao().playlistDownloadIds(other)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w("PlusSharedDownloads", "Could not read downloads of $other", e)
            }
        }
        return songIds.filterTo(HashSet()) { it !in keep }
    }
}
