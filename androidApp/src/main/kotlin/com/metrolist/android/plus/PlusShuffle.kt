/**
 * Metrolist Plus — "Aleatorio Plus" (como en Plus 13): una canción de la playlist, una recomendada, y así.
 *
 * Las recomendadas salen de la radio de YouTube Music ("RDAMVM<id>") de canciones de la misma playlist. Se trabaja en
 * bloques de 8 canciones con máximo 3 peticiones por bloque, sin repetir canciones ni meter las que ya están en la
 * playlist. Solo los primeros bloques se intercalan; después sigue el resto de la playlist en aleatorio normal.
 */

package com.metrolist.android.plus

import android.content.Context
import android.widget.Toast
import com.metrolist.android.playback.PlayerConnection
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
                val queue = build(playable.shuffled())
                connection.playQueue(queue, 0, title, finite = true, shuffleModeEnabled = false)
            }
    }

    private suspend fun build(shuffled: List<SongItem>): List<SongItem> {
        val blocks = shuffled.chunked(BLOCK_SIZE)
        val interleavedBlocks = blocks.take(INTERLEAVED_BLOCKS)
        val playlistIds = shuffled.mapTo(HashSet()) { it.id }
        val candidates = coroutineScope { interleavedBlocks.map { async { candidatesFor(it, playlistIds) } }.awaitAll() }
        val used = HashSet<String>()
        return buildList {
            interleavedBlocks.forEachIndexed { index, block ->
                val recommendations = candidates[index].filter { used.add(it.id) }.iterator()
                block.forEach { song ->
                    add(song)
                    if (recommendations.hasNext()) add(recommendations.next().copy(queueSourceTitle = QUEUE_SOURCE_PLUS_RECOMMENDED))
                }
            }
            blocks.drop(INTERLEAVED_BLOCKS).forEach(::addAll)
        }
    }

    private suspend fun candidatesFor(
        block: List<SongItem>,
        playlistIds: Set<String>,
    ): List<SongItem> {
        val found = LinkedHashMap<String, SongItem>()
        for (seed in block.shuffled().take(MAX_REQUESTS_PER_BLOCK)) {
            val radio =
                try {
                    GlobalYouTubeRepository.instance.startRadioQueue(seed.id, classic = false).songs
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            radio
                .filter { it.id !in playlistIds && !it.isUnavailable }
                .shuffled()
                .forEach { found.putIfAbsent(it.id, it) }
            if (found.size >= block.size * 2) break
        }
        return found.values.toList()
    }
}
