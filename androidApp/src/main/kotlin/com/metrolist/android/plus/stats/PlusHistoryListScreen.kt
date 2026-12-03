/**
 * Metrolist Plus — historial completo (Spotify + Metrolist), día por día y con carga por páginas.
 */

package com.metrolist.android.plus.stats

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.IconButton
import com.metrolist.android.LocalMiniPlayerBottomInset
import com.metrolist.android.R as PlusR
import com.metrolist.android.playback.LocalPlayerConnection
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.flow.first
import org.koin.compose.koinInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class PlusHistoryListViewModel(
    context: Context,
    private val database: MusicDatabase,
) : ViewModel() {
    private val store = PlusHistoryStore.get(context)

    private val _rows = MutableStateFlow<List<HistoryRow>>(emptyList())
    val rows: StateFlow<List<HistoryRow>> = _rows.asStateFlow()

    private val _source = MutableStateFlow<Int?>(null)
    val source: StateFlow<Int?> = _source.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    val hasSpotify: Boolean get() = runCatching { store.hasSpotify() }.getOrDefault(false)

    private var endReached = false
    private var generation = 0

    init {
        loadMore()
    }

    fun setSource(source: Int?) {
        if (source == _source.value) return
        generation++
        _source.value = source
        _rows.value = emptyList()
        endReached = false
        _loading.value = false
        loadMore()
    }

    fun loadMore() {
        if (_loading.value || endReached) return
        _loading.value = true
        val current = generation
        viewModelScope.launch {
            try {
                val page = withContext(Dispatchers.IO) { store.history(_source.value, _rows.value.lastOrNull()) }
                if (current != generation) return@launch
                if (page.isEmpty()) endReached = true
                _rows.value = _rows.value + page
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Could not load history page")
                endReached = true
            } finally {
                if (current == generation) _loading.value = false
            }
        }
    }

    suspend fun resolveForPlayback(trackId: Long): SongItem? =
        withContext(Dispatchers.IO) {
            val resolved = runCatching { store.resolve(trackId, database) }.getOrNull() ?: return@withContext null
            resolved.item
                ?: runCatching { database.dao().song(resolved.ytId).first()?.toSongItem() }.getOrNull()
                ?: SongItem(id = resolved.ytId, title = "", thumbnail = null, artists = emptyList(), album = null)
        }
}

private sealed interface HistoryItem {
    data class Header(val day: String) : HistoryItem
    data class Play(val row: HistoryRow) : HistoryItem
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusHistoryListScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val database: MusicDatabase = koinInject()
    val viewModel: PlusHistoryListViewModel = viewModel { PlusHistoryListViewModel(context.applicationContext, database) }
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val source by viewModel.source.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val showSource = remember { viewModel.hasSpotify }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
    val timeFormat = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }

    val items = remember(rows) {
        buildList<HistoryItem> {
            var lastDay: String? = null
            rows.forEach { row ->
                val day = storedMillisToDate(row.ts).toLocalDate().format(dayFormat)
                if (day != lastDay) {
                    add(HistoryItem.Header(day))
                    lastDay = day
                }
                add(HistoryItem.Play(row))
            }
        }
    }

    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 20
        }
    }
    LaunchedEffect(nearEnd, rows.size) {
        if (nearEnd) viewModel.loadMore()
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
    TopAppBar(
        title = { Text(stringResource(PlusR.string.plus_stats_full_history)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(PlusR.drawable.plus_ic_arrow_back), contentDescription = null)
            }
        },
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = LocalMiniPlayerBottomInset.current),
    ) {
        if (showSource) {
            item(key = "source") {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        null to PlusR.string.plus_stats_source_all,
                        SOURCE_SPOTIFY to PlusR.string.plus_stats_source_spotify,
                        SOURCE_METROLIST to PlusR.string.plus_stats_source_metrolist,
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = source == value,
                            onClick = { viewModel.setSource(value) },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }
        }

        items(
            items = items,
            key = { item ->
                when (item) {
                    is HistoryItem.Header -> "h:${item.day}"
                    is HistoryItem.Play -> "p:${item.row.id}"
                }
            },
        ) { item ->
            when (item) {
                is HistoryItem.Header -> Text(
                    item.day.replaceFirstChar { it.titlecase() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
                is HistoryItem.Play -> {
                    val row = item.row
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                playHistoryTrack(context, scope, playerConnection, row.trackId, row.thumb != null, viewModel::resolveForPlayback)
                            }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        ) {
                            if (!row.thumb.isNullOrEmpty()) {
                                AsyncImage(model = row.thumb, contentDescription = null, modifier = Modifier.size(44.dp))
                            }
                        }
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                row.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(72.dp)) {
                            Text(
                                storedMillisToDate(row.ts).toLocalTime().format(timeFormat),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                stringResource(
                                    if (row.source == SOURCE_SPOTIFY) PlusR.string.plus_stats_source_spotify else PlusR.string.plus_stats_source_metrolist,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (loading) {
            item(key = "loading") {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            }
        }
    }

    }
}
