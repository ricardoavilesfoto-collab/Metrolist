/**
 * Metrolist Plus — "Aleatorio Plus" (como en Plus 13): una canción de la playlist, una recomendada, y así.
 *
 * Las recomendadas salen de la radio de YouTube Music ("RDAMVM<id>") de canciones de la misma playlist. Se trabaja en
 * bloques de 8 canciones con máximo 3 peticiones por bloque, sin repetir canciones ni meter las que ya están en la
 * playlist. Solo los primeros bloques se intercalan; después sigue el resto de la playlist en aleatorio normal.
 *
 * Con PlusTaste: las semillas se eligen según lo que más escuchas, se quitan las canciones y artistas que sueles
 * saltar o marcaste "No recomendar", se evita repetir lo recomendado en días anteriores y se ordenan por afinidad,
 * sin dos seguidas del mismo artista.
 */

package com.metrolist.android.plus

import android.content.Context
import android.widget.Toast
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.plus.reco.PlusTaste
import com.metrolist.android.plus.reco.PlusTasteSnapshot
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_shuffle_plus_preparing
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.plus.QUEUE_SOURCE_PLUS_RECOMMENDED
import com.metrolist.shared.state.GlobalYouTubeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.mp.KoinPlatform
import timber.log.Timber
import kotlin.random.Random

object PlusShuffle {
    private const val BLOCK_SIZE = 8
    private const val MAX_REQUESTS_PER_BLOCK = 3
    private const val INTERLEAVED_BLOCKS = 6

    private var job: Job? = null

    fun start(
        scope: CoroutineScope,
        context: Context,
        playerConnection: PlayerConnection?,
        songs: List<SongItem>,
        title: String?,
    ) {
        val connection = playerConnection ?: return
        val playable = songs.filterNot { it.isUnavailable }.distinctBy { it.id }
        if (playable.isEmpty()) return
        job?.cancel()
        job =
            scope.launch {
                Toast.makeText(context, getString(Res.string.plus_shuffle_plus_preparing), Toast.LENGTH_SHORT).show()
                val queue = build(context, playable.shuffled())
                connection.playQueue(queue, 0, title, finite = true, shuffleModeEnabled = false)
            }
    }

    private suspend fun build(
        context: Context,
        shuffled: List<SongItem>,
    ): List<SongItem> {
        val taste =
            runCatching { PlusTaste.snapshot(context, KoinPlatform.getKoin().get<MusicDatabase>()) }
                .onFailure { Timber.w(it, "Aleatorio Plus without taste") }
                .getOrNull()
        val blocks = shuffled.chunked(BLOCK_SIZE)
        val interleavedBlocks = blocks.take(INTERLEAVED_BLOCKS)
        val playlistIds = shuffled.mapTo(HashSet()) { it.id }
        val candidates = coroutineScope { interleavedBlocks.map { async { candidatesFor(it, playlistIds, taste) } }.awaitAll() }
        val used = HashSet<String>()
        val perArtist = HashMap<String, Int>()
        val recommended = ArrayList<String>()
        val queue =
            buildList {
                interleavedBlocks.forEachIndexed { index, block ->
                    val pool = candidates[index].toMutableList()
                    block.forEach { song ->
                        add(song)
                        val previousArtist = taste?.artistKey(song) ?: song.artists.firstOrNull()?.name
                        // Mejor puntuada que no sea del mismo artista que la anterior ni tenga ya 2 en la cola.
                        val pick =
                            pool.firstOrNull { candidate ->
                                val artist = taste?.artistKey(candidate) ?: candidate.artists.firstOrNull()?.name
                                candidate.id !in used && artist != previousArtist && (perArtist[artist.orEmpty()] ?: 0) < 2
                            } ?: pool.firstOrNull { it.id !in used }
                        if (pick != null) {
                            pool.remove(pick)
                            used += pick.id
                            val artist = taste?.artistKey(pick) ?: pick.artists.firstOrNull()?.name
                            perArtist[artist.orEmpty()] = (perArtist[artist.orEmpty()] ?: 0) + 1
                            recommended += pick.id
                            add(pick.copy(queueSourceTitle = QUEUE_SOURCE_PLUS_RECOMMENDED))
                        }
                    }
                }
                blocks.drop(INTERLEAVED_BLOCKS).forEach(::addAll)
            }
        PlusTaste.rememberRecommended(context, recommended)
        return queue
    }

    private suspend fun candidatesFor(
        block: List<SongItem>,
        playlistIds: Set<String>,
        taste: PlusTasteSnapshot?,
    ): List<SongItem> {
        val found = LinkedHashMap<String, SongItem>()
        // Semillas: las canciones que más escuchas completas tienen más probabilidad; las que saltas, casi nada.
        for (seed in weightedPick(block, MAX_REQUESTS_PER_BLOCK) { taste?.seedWeight(it) ?: 1.0 }) {
            val radio =
                try {
                    GlobalYouTubeRepository.instance.startRadioQueue(seed.id, classic = false).songs
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            radio
                .filter { it.id !in playlistIds && !it.isUnavailable && taste?.excluded(it) != true }
                .forEach { found.putIfAbsent(it.id, it) }
            if (found.size >= block.size * 3) break
        }
        val all = found.values.toList()
        // Lo recomendado en los últimos 3 días queda fuera, salvo que no haya suficientes.
        val fresh = all.filterNot { taste?.recommendedRecently(it, 3) == true }
        val pool = if (fresh.size >= block.size) fresh else all
        return if (taste == null) pool.shuffled() else pool.sortedByDescending { taste.score(it) }
    }

    private fun weightedPick(
        songs: List<SongItem>,
        count: Int,
        weight: (SongItem) -> Double,
    ): List<SongItem> {
        val remaining = songs.map { it to weight(it).coerceAtLeast(0.01) }.toMutableList()
        return buildList {
            repeat(minOf(count, remaining.size)) {
                var target = Random.nextDouble(remaining.sumOf { it.second })
                val index = remaining.indexOfFirst { (_, w) -> (target - w).also { target = it } < 0 }.takeIf { it >= 0 } ?: remaining.lastIndex
                add(remaining.removeAt(index).first)
            }
        }
    }
}
