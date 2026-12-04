/**
 * Metrolist Plus — listas de "Para ti" que se arman al tocarlas:
 *  - "Descubre para ti": radios de YouTube de lo que más escuchas este mes, sin lo que ya escuchaste,
 *    sin lo que sueles saltar, ordenadas por afinidad y sin dos seguidas del mismo artista.
 *  - "Nuevo de tus artistas": discos y sencillos de este año (o del pasado, si va empezando el año) de los
 *    artistas que más escuchas.
 */

package com.metrolist.android.plus.reco

import android.content.Context
import com.metrolist.android.plus.stats.PlusHistoryStore
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.state.GlobalYouTubeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate

object PlusDiscover {
    private const val DISCOVER_SIZE = 40
    private const val SEEDS = 4

    suspend fun discover(
        context: Context,
        database: MusicDatabase,
        seedIds: List<String>,
    ): List<SongItem> {
        val taste = PlusTaste.snapshot(context, database)
        val heard = runCatching { PlusHistoryStore.get(context).heardYtIds() }.getOrDefault(emptySet())
        val seeds = seedIds.distinct().take(SEEDS)
        val radios =
            coroutineScope {
                seeds.map { seed -> async { safe { GlobalYouTubeRepository.instance.startRadioQueue(seed, classic = false).songs } } }
                    .awaitAll()
            }
        val candidates =
            radios
                .filterNotNull()
                .flatten()
                .distinctBy { it.id }
                .filter { it.id !in heard && it.id !in seeds && !it.isUnavailable && !taste.excluded(it) }
        val fresh = candidates.filterNot { taste.recommendedRecently(it, 3) }.let { if (it.size >= 15) it else candidates }
        val ranked = fresh.sortedByDescending { taste.score(it) }
        val list = spreadArtists(ranked, taste).take(DISCOVER_SIZE)
        PlusTaste.rememberRecommended(context, list.map { it.id })
        return list
    }

    suspend fun newReleases(
        context: Context,
        database: MusicDatabase,
        artistIds: List<String>,
    ): List<SongItem> {
        val taste = PlusTaste.snapshot(context, database)
        val today = LocalDate.now()
        // En enero y febrero todavía cuenta lo del año pasado.
        val minYear = if (today.monthValue <= 2) today.year - 1 else today.year
        val semaphore = Semaphore(3)
        val perArtist =
            coroutineScope {
                artistIds.distinct().map { artistId ->
                    async {
                        semaphore.withPermit {
                            val page = safe { GlobalYouTubeRepository.instance.getArtist(artistId) } ?: return@withPermit emptyList()
                            val releases =
                                page.sections.values
                                    .flatten()
                                    .filterIsInstance<AlbumItem>()
                                    .distinctBy { it.id }
                                    .filter { (it.year?.toIntOrNull() ?: 0) >= minYear }
                                    .sortedByDescending { it.year?.toIntOrNull() ?: 0 }
                                    .take(2)
                            releases.flatMap { album ->
                                safe { GlobalYouTubeRepository.instance.getAlbum(album.id, loadAllPages = false)?.songs }
                                    .orEmpty()
                                    .filter { !it.isUnavailable && !taste.excluded(it) }
                                    .take(if (releases.size == 1) 5 else 3)
                            }
                        }
                    }
                }.awaitAll()
            }
        // Intercala artistas: el primero de cada uno, luego el segundo, etc.
        val maxLength = perArtist.maxOfOrNull { it.size } ?: 0
        return (0 until maxLength).flatMap { index -> perArtist.mapNotNull { it.getOrNull(index) } }.distinctBy { it.id }
    }

    private fun spreadArtists(
        songs: List<SongItem>,
        taste: PlusTasteSnapshot,
    ): List<SongItem> {
        val pending = songs.toMutableList()
        val counts = HashMap<String, Int>()
        val result = ArrayList<SongItem>()
        while (pending.isNotEmpty()) {
            val previous = result.lastOrNull()?.let { taste.artistKey(it) }
            val next =
                pending.firstOrNull { song ->
                    val artist = taste.artistKey(song).orEmpty()
                    artist != previous && (counts[artist] ?: 0) < 3
                } ?: break
            pending.remove(next)
            val artist = taste.artistKey(next).orEmpty()
            counts[artist] = (counts[artist] ?: 0) + 1
            result += next
        }
        return result
    }

    private suspend fun <T> safe(block: suspend () -> T): T? =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
}
