/**
 * Metrolist Plus — fila "Para ti" del Inicio: listas armadas con el historial completo
 * (Spotify + Metrolist). Aparece con el historial de Spotify o con al menos 40 escuchas en Metrolist.
 */

package com.metrolist.android.plus.stats

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.metrolist.android.R as PlusR
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.android.plus.reco.PlusDiscover
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.flow.first
import org.koin.compose.koinInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalDateTime

/** How many unmatched songs to look up on YouTube before starting a list. */
private const val MIN_READY = 15
private const val LIST_SIZE = 50
private const val MIN_HISTORY_PLAYS = 40L

private fun hasHistoryHint(context: Context) =
    context.getSharedPreferences("plus_stats", Context.MODE_PRIVATE).getBoolean("has_history", false)

private fun rememberHistoryHint(context: Context, value: Boolean) {
    val prefs = context.getSharedPreferences("plus_stats", Context.MODE_PRIVATE)
    if (prefs.getBoolean("has_history", false) != value) prefs.edit().putBoolean("has_history", value).apply()
}

enum class ForYouKind { HOUR, DISCOVER, WEEK, NEW_RELEASES, REDISCOVER, RADIO, ALL_TIME, YEAR }

data class ForYouCard(
    val kind: ForYouKind,
    val year: Int? = null,
    val weekend: Boolean = false,
    val artist: String? = null,
    val tracks: List<PickTrack>,
    val artistIds: List<String> = emptyList(), // NEW_RELEASES: canales de YouTube de los artistas
) {
    val thumbs: List<String> get() = tracks.mapNotNull { it.thumb?.takeIf(String::isNotEmpty) }.distinct().take(4)
}

class PlusForYouViewModel(
    private val context: Context,
    val database: MusicDatabase,
) : ViewModel() {
    private val store by lazy { PlusHistoryStore.get(context) }

    /** Starts from a remembered flag so Home can reserve the row's space without opening the database. */
    private val _visible = MutableStateFlow(PlusHistoryStore.hasSpotifyHint(context) || hasHistoryHint(context))
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    private val _cards = MutableStateFlow<List<ForYouCard>>(emptyList())
    val cards: StateFlow<List<ForYouCard>> = _cards.asStateFlow()

    private var loadedHour = -1

    init {
        viewModelScope.launch {
            // Metrolist Plus: también sin Spotify, en cuanto haya suficiente historial de Metrolist.
            val (spotify, enough) =
                withContext(Dispatchers.IO) {
                    runCatching { store.syncMetrolist(database) }.onFailure { Timber.w(it, "Para ti: sync failed") }
                    val spotify = runCatching { store.hasSpotify() }.getOrDefault(false)
                    spotify to (spotify || runCatching { store.playCount() >= MIN_HISTORY_PLAYS }.getOrDefault(false))
                }
            store.rememberHasSpotify(spotify)
            rememberHistoryHint(context, enough)
            _visible.value = enough
            if (enough) refresh()
        }
    }

    /** Recomputes the lists; "Para esta hora" changes every hour. */
    fun refreshIfHourChanged() {
        if (_visible.value && loadedHour != -1 && LocalDateTime.now().hour != loadedHour) refresh()
    }

    private fun refresh() {
        val now = LocalDateTime.now()
        loadedHour = now.hour
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { buildCards(now) { _cards.value = it } }.onFailure { Timber.e(it, "Could not build Para ti") }
        }
    }

    /** Publishes the cards as they are ready; "Redescubre" scans the whole history, so it goes last. */
    private fun buildCards(now: LocalDateTime, publish: (List<ForYouCard>) -> Unit) {
        val today = now.toLocalDate()
        val weekend = now.dayOfWeek.value >= 6
        val all = HistoryFilter(0, Long.MAX_VALUE, null)
        val cards = mutableListOf<ForYouCard>()
        fun add(card: ForYouCard) {
            cards += card
            publish(cards.sortedWith(compareBy<ForYouCard> { it.kind.ordinal }.thenByDescending { it.year ?: 0 }))
        }

        store.forHour(now.hour, weekend, today.minusYears(3).atStartOfDay().toStoredMillis(), 80)
            .takeIf { it.size >= 10 }
            ?.let { add(ForYouCard(ForYouKind.HOUR, weekend = weekend, tracks = it.shuffled().take(LIST_SIZE))) }

        // Metrolist Plus: "Descubre para ti", "Lo más tuyo esta semana" y "Nuevo de tus artistas".
        val month = HistoryFilter(today.minusDays(30).atStartOfDay().toStoredMillis(), Long.MAX_VALUE, null)
        store.topPicks(month, 30).filter { it.ytId != null }.takeIf { it.size >= 3 }
            ?.let { add(ForYouCard(ForYouKind.DISCOVER, tracks = it.shuffled().take(6))) }

        val week = HistoryFilter(today.minusDays(7).atStartOfDay().toStoredMillis(), Long.MAX_VALUE, null)
        store.topPicks(week, LIST_SIZE).takeIf { it.size >= 8 }
            ?.let { add(ForYouCard(ForYouKind.WEEK, tracks = it)) }

        val quarter = HistoryFilter(today.minusDays(90).atStartOfDay().toStoredMillis(), Long.MAX_VALUE, null)
        store.topArtists(quarter, 12).filter { it.ytId != null }.take(8).takeIf { it.size >= 2 }?.let { artists ->
            add(
                ForYouCard(
                    ForYouKind.NEW_RELEASES,
                    tracks = artists.map { PickTrack(0, it.title, it.title, null, it.thumb) },
                    artistIds = artists.mapNotNull { it.ytId },
                ),
            )
        }

        val recent = HistoryFilter(today.minusDays(90).atStartOfDay().toStoredMillis(), Long.MAX_VALUE, null)
        (store.radioSeed(recent) ?: store.radioSeed(all))?.let { (artist, track) ->
            add(ForYouCard(ForYouKind.RADIO, artist = artist, tracks = listOf(track)))
        }

        store.topPicks(all, LIST_SIZE).takeIf { it.isNotEmpty() }
            ?.let { add(ForYouCard(ForYouKind.ALL_TIME, tracks = it)) }

        val firstYear = store.bounds(null)?.let { storedMillisToDate(it.first).year }
        if (firstYear != null) {
            for (year in today.year downTo firstYear) {
                val filter = HistoryFilter(
                    LocalDate.of(year, 1, 1).atStartOfDay().toStoredMillis(),
                    LocalDate.of(year + 1, 1, 1).atStartOfDay().toStoredMillis(),
                    null,
                )
                store.topPicks(filter, LIST_SIZE).takeIf { it.size >= 10 }
                    ?.let { add(ForYouCard(ForYouKind.YEAR, year = year, tracks = it)) }
            }
        }

        store.rediscover(
            oldBefore = today.minusYears(2).atStartOfDay().toStoredMillis(),
            notSince = today.minusMonths(9).atStartOfDay().toStoredMillis(),
            limit = 100,
        ).takeIf { it.size >= 10 }
            ?.let { add(ForYouCard(ForYouKind.REDISCOVER, tracks = it.shuffled().take(LIST_SIZE))) }
    }

    fun play(context: Context, playerConnection: PlayerConnection?, card: ForYouCard, title: String) {
        if (playerConnection == null) return
        viewModelScope.launch {
            if (card.kind == ForYouKind.DISCOVER || card.kind == ForYouKind.NEW_RELEASES) {
                Toast.makeText(context, PlusR.string.plus_foryou_preparing, Toast.LENGTH_SHORT).show()
                val items =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            if (card.kind == ForYouKind.DISCOVER) {
                                PlusDiscover.discover(context, database, card.tracks.mapNotNull { it.ytId })
                            } else {
                                PlusDiscover.newReleases(context, database, card.artistIds)
                            }
                        }.onFailure { Timber.e(it, "Para ti: could not build ${card.kind}") }.getOrDefault(emptyList())
                    }
                if (items.isEmpty()) {
                    Toast.makeText(
                        context,
                        if (card.kind == ForYouKind.NEW_RELEASES) PlusR.string.plus_foryou_nothing_new else PlusR.string.plus_stats_not_found,
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@launch
                }
                playerConnection.playQueue(items, 0, title, finite = true)
                return@launch
            }
            if (card.kind == ForYouKind.RADIO) {
                val seed = card.tracks.first()
                val resolved = resolve(seed) ?: run {
                    Toast.makeText(context, PlusR.string.plus_stats_not_found, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                playerConnection.startRadio(resolved)
                return@launch
            }

            val missing = card.tracks.count { it.ytId == null }
            if (missing > 0 && card.tracks.size - missing < MIN_READY) {
                Toast.makeText(context, PlusR.string.plus_foryou_preparing, Toast.LENGTH_SHORT).show()
            }
            val items = withContext(Dispatchers.IO) { readyItems(card.tracks) }
            if (items.isEmpty()) {
                Toast.makeText(context, PlusR.string.plus_stats_not_found, Toast.LENGTH_SHORT).show()
                return@launch
            }
            playerConnection.playQueue(items, 0, title, finite = true)
        }
    }

    /**
     * Songs already found on YouTube, plus a few looked up now if there are too few.
     * The rest are skipped so nothing is appended to the queue after it starts.
     */
    private suspend fun readyItems(tracks: List<PickTrack>): List<SongItem> {
        val ready = tracks.count { it.ytId != null }
        var budget = (MIN_READY - ready).coerceAtLeast(0)
        val toLookUp = tracks.filter { it.ytId == null && budget-- > 0 }.map { it.trackId }.toSet()
        val semaphore = Semaphore(3)
        return kotlinx.coroutines.coroutineScope {
            tracks.map { track ->
                async {
                    when {
                        track.ytId != null -> metadataFor(track, track.ytId)
                        track.trackId in toLookUp -> semaphore.withPermit { resolve(track) }
                        else -> null
                    }
                }
            }.awaitAll().filterNotNull().distinctBy { it.id }
        }
    }

    private suspend fun resolve(track: PickTrack): SongItem? {
        if (track.ytId != null) return metadataFor(track, track.ytId)
        val resolved = runCatching { store.resolve(track.trackId, database) }.getOrNull() ?: return null
        return resolved.item ?: metadataFor(track, resolved.ytId)
    }

    private suspend fun metadataFor(
        track: PickTrack,
        ytId: String,
    ): SongItem =
        withContext(Dispatchers.IO) {
            runCatching { database.dao().song(ytId).first()?.toSongItem() }.getOrNull()
                ?: SongItem(
                    id = ytId,
                    title = track.title,
                    thumbnail = track.thumb,
                    artists = listOf(ArtistTiny(id = null, name = track.artist)),
                    album = null,
                )
        }
}

@Composable
fun PlusForYouRow() {
    val context = LocalContext.current
    val database: MusicDatabase = koinInject()
    val viewModel: PlusForYouViewModel = viewModel { PlusForYouViewModel(context.applicationContext, database) }
    val visible by viewModel.visible.collectAsStateWithLifecycle()
    if (!visible) return
    val playerConnection = LocalPlayerConnection.current
    val cards by viewModel.cards.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refreshIfHourChanged()
            delay(60_000)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(PlusR.string.plus_foryou_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            // Fixed height so Home doesn't jump while the lists load.
            modifier = Modifier.height(222.dp),
        ) {
            items(cards, key = { "${it.kind}-${it.year}" }) { card ->
                val title = cardTitle(card)
                ForYouCardView(card, title, cardSubtitle(card)) {
                    viewModel.play(context, playerConnection, card, title)
                }
            }
        }
    }
}

@Composable
private fun cardTitle(card: ForYouCard): String = when (card.kind) {
    ForYouKind.HOUR -> stringResource(PlusR.string.plus_foryou_hour)
    ForYouKind.DISCOVER -> stringResource(PlusR.string.plus_foryou_discover)
    ForYouKind.WEEK -> stringResource(PlusR.string.plus_foryou_week)
    ForYouKind.NEW_RELEASES -> stringResource(PlusR.string.plus_foryou_new)
    ForYouKind.REDISCOVER -> stringResource(PlusR.string.plus_foryou_rediscover)
    ForYouKind.RADIO -> stringResource(PlusR.string.plus_foryou_radio, card.artist.orEmpty())
    ForYouKind.ALL_TIME -> stringResource(PlusR.string.plus_foryou_all_time)
    ForYouKind.YEAR -> stringResource(PlusR.string.plus_foryou_year, card.year.toString())
}

@Composable
private fun cardSubtitle(card: ForYouCard): String = when (card.kind) {
    ForYouKind.HOUR -> stringResource(
        if (card.weekend) PlusR.string.plus_foryou_hour_weekend else PlusR.string.plus_foryou_hour_weekday,
    )
    ForYouKind.REDISCOVER -> stringResource(PlusR.string.plus_foryou_rediscover_description)
    ForYouKind.DISCOVER -> stringResource(PlusR.string.plus_foryou_discover_description)
    ForYouKind.WEEK -> stringResource(PlusR.string.plus_foryou_week_description)
    ForYouKind.NEW_RELEASES -> stringResource(PlusR.string.plus_foryou_new_description)
    ForYouKind.RADIO -> stringResource(PlusR.string.plus_foryou_radio_description)
    ForYouKind.ALL_TIME -> stringResource(PlusR.string.plus_foryou_all_time_description)
    ForYouKind.YEAR -> stringResource(PlusR.string.plus_foryou_year_description, card.year.toString())
}

@Composable
private fun ForYouCardView(card: ForYouCard, title: String, subtitle: String, onClick: () -> Unit) {
    val colors = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
    )
    Column(
        Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .size(150.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(colors)),
        ) {
            val thumbs = card.thumbs
            when {
                thumbs.size >= 4 -> Column {
                    thumbs.chunked(2).forEach { row ->
                        Row {
                            row.forEach { thumb ->
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(75.dp),
                                )
                            }
                        }
                    }
                }
                thumbs.isNotEmpty() -> AsyncImage(
                    model = thumbs.first(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))),
            )
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(
                        when (card.kind) {
                            ForYouKind.HOUR -> PlusR.drawable.plus_ic_history
                            ForYouKind.RADIO -> PlusR.drawable.plus_ic_radio
                            else -> PlusR.drawable.plus_ic_play
                        },
                    ),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
