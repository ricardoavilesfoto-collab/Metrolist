/**
 * Metrolist Plus — gustos para recomendar: qué artistas escuchas (más peso a lo reciente), qué canciones o
 * artistas saltas casi siempre, lo marcado como "No recomendar" y lo que ya se recomendó hace poco.
 *
 * Sale de tres lugares: el historial de Plus (Metrolist + Spotify si se importó), el registro de saltos de
 * Plus (plus_habitos.db) y el catálogo de la app para saber el artista de cada canción saltada.
 * Se calcula en segundo plano y se guarda 10 minutos.
 */

package com.metrolist.android.plus.reco

import android.content.Context
import androidx.room3.useReaderConnection
import com.metrolist.android.plus.stats.PlusHistoryStore
import com.metrolist.android.plus.stats.PlusListenLog
import com.metrolist.android.plus.stats.toStoredMillis
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.plus.PlusRecommendationBlocks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

class PlusTasteSnapshot(
    private val artistAffinity: Map<String, Double>,
    private val songStats: Map<String, Pair<Int, Int>>,
    private val artistSkips: Map<String, Pair<Int, Int>>,
    private val blockedSongs: Set<String>,
    private val blockedArtists: Set<String>,
    private val recentRecommendations: Map<String, Long>,
    private val now: Long,
) {
    private fun keys(song: SongItem) = song.artists.map { PlusHistoryStore.keyOf(it.name) }.filter(String::isNotEmpty)

    /** Canciones que nunca se recomiendan: bloqueadas, que casi siempre saltas o de artistas que casi siempre saltas. */
    fun excluded(song: SongItem): Boolean {
        if (song.id in blockedSongs) return true
        songStats[song.id]?.let { (full, skips) -> if (skips >= 2 && skips > full) return true }
        return keys(song).any { key ->
            key in blockedArtists ||
                artistSkips[key]?.let { (full, skips) -> skips >= 4 && skips >= (full + skips) * 0.7 } == true
        }
    }

    fun recommendedRecently(
        song: SongItem,
        days: Int,
    ): Boolean = recentRecommendations[song.id]?.let { now - it < days * DAY_MS } == true

    /** Qué tanto encaja con lo que escuchas: 0 (nada) a ~1.3, con un poco de azar para no repetir siempre lo mismo. */
    fun score(
        song: SongItem,
        random: Random = Random.Default,
    ): Double {
        val affinity = keys(song).maxOfOrNull { artistAffinity[it] ?: 0.0 } ?: 0.0
        val known = songStats[song.id]?.first ?: 0
        val repeatPenalty = if (recommendedRecently(song, 7)) 0.5 else 0.0
        return affinity + (if (known > 0) 0.1 else 0.0) - repeatPenalty + random.nextDouble(0.0, 0.3)
    }

    /** Peso para elegir semillas de radio: lo que escuchas completo pesa más, lo que saltas casi nada. */
    fun seedWeight(song: SongItem): Double {
        val (full, skips) = songStats[song.id] ?: (0 to 0)
        if (skips >= 2 && skips > full) return 0.2
        val affinity = keys(song).maxOfOrNull { artistAffinity[it] ?: 0.0 } ?: 0.0
        return 1.0 + ln(1.0 + full) + affinity
    }

    fun artistKey(song: SongItem): String? = keys(song).firstOrNull()

    companion object {
        const val DAY_MS = 86_400_000L
    }
}

object PlusTaste {
    private const val CACHE_MS = 10 * 60_000L
    private const val PREFS = "plus_reco"
    private const val RECENT = "recent"
    private const val RECENT_DAYS = 14

    private val mutex = Mutex()
    private var cached: Triple<Long, Set<String>, PlusTasteSnapshot>? = null

    suspend fun snapshot(
        context: Context,
        database: MusicDatabase,
    ): PlusTasteSnapshot =
        mutex.withLock {
            val blocks = PlusRecommendationBlocks.entries()
            // Se rehace al marcar algo como "No recomendar", para que cuente de inmediato.
            cached?.takeIf { System.currentTimeMillis() - it.first < CACHE_MS && it.second == blocks }?.third
                ?: withContext(Dispatchers.IO) { build(context.applicationContext, database) }
                    .also { cached = Triple(System.currentTimeMillis(), blocks, it) }
        }

    fun invalidate() {
        cached = null
    }

    private suspend fun build(
        context: Context,
        database: MusicDatabase,
    ): PlusTasteSnapshot {
        val now = LocalDateTime.now().toStoredMillis()
        val store = PlusHistoryStore.get(context)
        runCatching { store.syncMetrolist(database) }.onFailure { Timber.w(it, "Plus taste: history sync failed") }
        val weights = runCatching { store.artistWeights(now) }.getOrDefault(emptyMap())
        val top = weights.values.maxOrNull()?.takeIf { it > 0 }
        // Raíz para que los artistas de "segunda fila" también cuenten.
        val affinity = if (top == null) emptyMap() else weights.mapValues { sqrt(it.value / top) }

        val songStats =
            runCatching { PlusListenLog.songStats(context, now - 120 * PlusTasteSnapshot.DAY_MS) }.getOrDefault(emptyMap())
        val artistOf = artistsOf(database, songStats.keys)
        val artistSkips = HashMap<String, Pair<Int, Int>>()
        songStats.forEach { (songId, stats) ->
            artistOf[songId]?.let { key ->
                val (full, skips) = artistSkips[key] ?: (0 to 0)
                artistSkips[key] = (full + stats.first) to (skips + stats.second)
            }
        }

        return PlusTasteSnapshot(
            artistAffinity = affinity,
            songStats = songStats,
            artistSkips = artistSkips,
            blockedSongs = PlusRecommendationBlocks.blockedSongIds,
            blockedArtists = PlusRecommendationBlocks.blockedArtistNames.mapTo(HashSet()) { PlusHistoryStore.keyOf(it) },
            recentRecommendations = recent(context),
            now = System.currentTimeMillis(),
        )
    }

    /** Artista principal (clave normalizada) de cada canción, desde el catálogo de la app. */
    private suspend fun artistsOf(
        database: MusicDatabase,
        songIds: Collection<String>,
    ): Map<String, String> {
        if (songIds.isEmpty()) return emptyMap()
        val result = HashMap<String, String>()
        runCatching {
            songIds.chunked(500).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                database.useReaderConnection { connection ->
                    connection.usePrepared(
                        "SELECT m.songId, a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId " +
                            "WHERE m.position = 0 AND m.songId IN ($placeholders)",
                    ) { statement ->
                        chunk.forEachIndexed { index, id -> statement.bindText(index + 1, id) }
                        while (statement.step()) {
                            result[statement.getText(0)] = PlusHistoryStore.keyOf(statement.getText(1))
                        }
                    }
                }
            }
        }.onFailure { Timber.w(it, "Plus taste: could not read artists") }
        return result
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun recent(context: Context): Map<String, Long> {
        val limit = System.currentTimeMillis() - RECENT_DAYS * PlusTasteSnapshot.DAY_MS
        return prefs(context).getString(RECENT, null).orEmpty().split(';').mapNotNull { entry ->
            val separator = entry.lastIndexOf('=')
            if (separator <= 0) return@mapNotNull null
            val time = entry.substring(separator + 1).toLongOrNull() ?: return@mapNotNull null
            if (time < limit) null else entry.substring(0, separator) to time
        }.toMap()
    }

    /** Anota lo que se acaba de recomendar, para no repetirlo en los próximos días. */
    fun rememberRecommended(
        context: Context,
        ids: Collection<String>,
    ) {
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        val next = recent(context) + ids.associateWith { now }
        prefs(context).edit().putString(RECENT, next.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
        invalidate()
    }
}
