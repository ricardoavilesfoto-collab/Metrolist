package com.metrolist.android.playback

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.MusicQueue
import com.metrolist.shared.playback.QUEUE_SOURCE_ADDED_MANUALLY
import com.metrolist.shared.playback.isRecommendationGeneratedQueueSource

internal fun enqueueSongs(
    queue: MusicQueue,
    songs: List<SongItem>,
    playNext: Boolean,
    preventDuplicates: Boolean,
) {
    val additions = if (preventDuplicates && !playNext) songs.asReversed().distinctBy { it.id }.asReversed() else songs
    val prepared =
        additions.map { song ->
            if (playNext && song.queueSourceTitle.isRecommendationGeneratedQueueSource()) {
                song.copy(queueSourceTitle = QUEUE_SOURCE_ADDED_MANUALLY)
            } else if (!song.queueSourceTitle.isRecommendationGeneratedQueueSource()) {
                // Metrolist Plus: todo lo que agrega el usuario queda marcado para la sección "Siguiente en la cola".
                song.copy(queueSourceTitle = QUEUE_SOURCE_ADDED_MANUALLY)
            } else {
                song
            }
        }
    if (playNext) {
        queue.playNext(prepared, preventDuplicates)
    } else {
        val (recommended, manual) = prepared.partition { it.queueSourceTitle.isRecommendationGeneratedQueueSource() }
        if (preventDuplicates) queue.removeSongs(prepared.mapTo(mutableSetOf()) { it.id }, keepCurrent = true)
        // Metrolist Plus: cola estilo Spotify. Lo agregado suena justo después de lo que ya estaba en la cola
        // del usuario ("Siguiente en la cola") y antes del resto de la playlist.
        val items = queue.items.value
        var userQueueEnd = queue.currentIndex.value + 1
        while (userQueueEnd in items.indices && items[userQueueEnd].queueSourceTitle == QUEUE_SOURCE_ADDED_MANUALLY) userQueueEnd++
        val insertIndex = userQueueEnd.takeIf { it in items.indices }
        queue.addToQueue(manual, preventDuplicates, insertIndex)
        queue.addToQueue(recommended, preventDuplicates)
    }
}
