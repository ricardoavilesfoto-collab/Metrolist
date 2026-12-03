/**
 * Metrolist Plus — Estadísticas Plus ocupa el lugar de la pantalla de estadísticas. La original sigue en el menú ⋮
 * como "Estadísticas clásicas", igual que en Plus 13.
 */

package com.metrolist.android.plus.stats

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

private enum class PlusStatsPage { STATS, HISTORY, CLASSIC }

@Composable
fun PlusStatsHost(
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit,
    classic: @Composable (onBack: () -> Unit) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(PlusStatsPage.STATS) }
    val toStats = { page = PlusStatsPage.STATS }
    BackHandler(enabled = page != PlusStatsPage.STATS, onBack = toStats)
    when (page) {
        PlusStatsPage.STATS ->
            PlusStatsScreen(
                onBack = onBack,
                onOpenHistory = { page = PlusStatsPage.HISTORY },
                onOpenClassic = { page = PlusStatsPage.CLASSIC },
                onOpenArtist = onOpenArtist,
            )

        PlusStatsPage.HISTORY -> PlusHistoryListScreen(onBack = toStats)

        PlusStatsPage.CLASSIC -> classic(toStats)
    }
}
