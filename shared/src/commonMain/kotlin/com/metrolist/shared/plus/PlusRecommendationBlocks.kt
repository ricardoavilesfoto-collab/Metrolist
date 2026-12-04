/*
 * Metrolist Plus — "No recomendar": canciones y artistas que Aleatorio Plus y "Para ti" nunca deben sugerir.
 * Se guardan en la preferencia "plusNoRecommend" como líneas "s:<id de canción>" o "a:<nombre del artista>".
 */
package com.metrolist.shared.plus

import androidx.compose.runtime.Composable
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_no_recommend_artist
import com.metrolist.shared.generated.resources.plus_no_recommend_song
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.components.PlayerMenuAction
import kotlin.concurrent.Volatile
import org.jetbrains.compose.resources.stringResource

object PlusRecommendationBlocks {
    @Volatile
    private var cache: Set<String>? = null

    fun entries(): Set<String> =
        cache ?: Settings.shared.plusNoRecommend
            .split('\n')
            .filter(String::isNotBlank)
            .toSet()
            .also { cache = it }

    val blockedSongIds: Set<String> get() = entries().filter { it.startsWith("s:") }.mapTo(HashSet()) { it.removePrefix("s:") }

    val blockedArtistNames: Set<String> get() = entries().filter { it.startsWith("a:") }.mapTo(HashSet()) { it.removePrefix("a:") }

    fun blockSong(id: String) = add("s:$id")

    fun blockArtist(name: String) = add("a:${name.trim()}")

    private fun add(entry: String) {
        val next = entries() + entry
        cache = next
        Settings.shared.plusNoRecommend = next.joinToString("\n")
    }
}

/** Acciones del menú de una canción: "No recomendar esta canción" y "No recomendar a <artista>". */
@Composable
internal fun rememberPlusNoRecommendActions(
    song: SongItem,
    onDismiss: () -> Unit,
): List<PlayerMenuAction> {
    if (song.isLocal || song.podcastId != null) return emptyList()
    val songTitle = stringResource(Res.string.plus_no_recommend_song)
    val artistAction =
        song.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() }?.let { name ->
            PlayerMenuAction(
                icon = MetrolistIcons.Outlined.Block,
                title = stringResource(Res.string.plus_no_recommend_artist, name),
                onClick = {
                    PlusRecommendationBlocks.blockArtist(name)
                    onDismiss()
                },
            )
        }
    return listOfNotNull(
        PlayerMenuAction(
            icon = MetrolistIcons.Outlined.ThumbDown,
            title = songTitle,
            onClick = {
                PlusRecommendationBlocks.blockSong(song.id)
                onDismiss()
            },
        ),
        artistAction,
    )
}
