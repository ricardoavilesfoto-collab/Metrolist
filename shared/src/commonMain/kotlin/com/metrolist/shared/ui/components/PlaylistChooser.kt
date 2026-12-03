/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.shared.db.entities.Playlist
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.add
import com.metrolist.shared.generated.resources.add_to_playlist
import com.metrolist.shared.generated.resources.already_in_playlist
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.create_playlist
import com.metrolist.shared.generated.resources.done
import com.metrolist.shared.generated.resources.playlist_update_failed
import com.metrolist.shared.generated.resources.song_count
import com.metrolist.shared.model.sortedForPlaylistPicker
import com.metrolist.shared.settings.LibraryFilterType
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.ComponentShapes
import com.metrolist.shared.ui.utils.DragScrollableColumn
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.shared.generated.resources.plus_all_playlists
import com.metrolist.shared.generated.resources.plus_folder_playlists
import com.metrolist.shared.generated.resources.plus_folders
import com.metrolist.shared.generated.resources.plus_pinned_playlists
import com.metrolist.shared.generated.resources.plus_recent_playlists
import com.metrolist.shared.generated.resources.plus_search_playlists
import com.metrolist.shared.plus.PlusLibrary
import com.metrolist.shared.plus.PlusPlaylistPicker
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaylistChooser(
    playlists: List<Playlist>,
    playtimes: Map<String, Long?>,
    membership: Set<String>,
    onDismiss: () -> Unit,
    onChoosePlaylist: (Playlist) -> Unit,
    selectedIds: Set<String>,
    completedIds: Set<String>,
    failedIds: Set<String>,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    onCreatePlaylist: (() -> Unit)? = null,
    busy: Boolean = false,
    failed: Boolean = false,
    sheet: Boolean = false,
    readOnlyPlaylists: List<Playlist> = emptyList(),
) {
    val sort = Settings.shared.playlistPickerSort
    val direction = Settings.shared.playlistPickerSortDirection
    val librarySorting = Settings.shared.librarySorting(LibraryFilterType.PLAYLISTS)
    val manualOrder = Settings.shared.libraryManualOrder
    val inPickerOrder: (List<Playlist>) -> List<Playlist> = { list ->
        list.sortedForPlaylistPicker(
            sort,
            direction,
            name = { it.title },
            addedAt = { it.playlist.bookmarkedAt ?: it.playlist.createdAt },
            lastUpdated = { it.playlist.lastUpdateTime },
            songCount = { it.songCount },
            id = { it.playlist.browseId ?: it.id },
            librarySorting = librarySorting,
            manualOrder = manualOrder,
            playtime = { playtimes[it.id] },
        )
    }
    // Read-only rows follow every selectable playlist, each group in the picker's order.
    val sortedPlaylists =
        remember(playlists, readOnlyPlaylists, sort, direction, librarySorting, manualOrder, playtimes) {
            inPickerOrder(playlists) + inPickerOrder(readOnlyPlaylists)
        }
    // Metrolist Plus: buscador, recientes, fijadas y carpetas.
    var plusQuery by remember { mutableStateOf("") }
    var plusOpenFolders by remember { mutableStateOf(emptySet<String>()) }
    val plusOrganization = PlusLibrary.organization
    val plusRecents = PlusPlaylistPicker.recents()
    val plusLabels =
        PlusPlaylistPicker.Labels(
            recent = stringResource(Res.string.plus_recent_playlists),
            pinned = stringResource(Res.string.plus_pinned_playlists),
            folders = stringResource(Res.string.plus_folders),
            all = stringResource(Res.string.plus_all_playlists),
        )
    val plusKeyOf: (Playlist) -> String = { it.playlist.browseId ?: it.id }
    val plusEntries =
        remember(sortedPlaylists, plusQuery, plusOrganization, plusRecents, plusOpenFolders, plusLabels) {
            PlusPlaylistPicker.arrange(
                sortedPlaylists,
                plusQuery,
                plusKeyOf,
                { it.title },
                plusOrganization,
                plusRecents,
                plusOpenFolders,
                plusLabels,
            )
        }
    PlaylistChooserContent(
        playlists =
            plusEntries.map { entry ->
                val playlist = entry.playlist
                if (playlist == null) {
                    PlaylistChoice(
                        id = entry.key,
                        title = entry.title,
                        artwork = null,
                        songCount = entry.count,
                        key = entry.key,
                        plusKind = entry.kind,
                        plusOpen = entry.open,
                    )
                } else {
                    PlaylistChoice(
                        id = playlist.id,
                        title = playlist.title,
                        artwork = libraryArtwork(playlist.id, playlist.thumbnailUrl, playlist.playlist.customThumbnailUrl),
                        songCount = playlist.songCount,
                        key = entry.key,
                    )
                }
            },
        membership = membership,
        onDismiss = onDismiss,
        onChoosePlaylist = { id ->
            val folderId = id.takeIf { it.startsWith(PlusPlaylistPicker.FOLDER_PREFIX) }?.removePrefix(PlusPlaylistPicker.FOLDER_PREFIX)
            if (folderId != null) {
                plusOpenFolders = if (folderId in plusOpenFolders) plusOpenFolders - folderId else plusOpenFolders + folderId
            } else {
                playlists.firstOrNull { it.id == id }?.let(onChoosePlaylist)
            }
        },
        selectedIds = selectedIds,
        completedIds = completedIds,
        failedIds = failedIds,
        onAdd = {
            PlusPlaylistPicker.rememberUsed(
                playlists.filter { it.id in selectedIds && it.id !in completedIds }.map(plusKeyOf),
            )
            onAdd()
        },
        searchContent = {
            OutlinedTextField(
                value = plusQuery,
                onValueChange = { plusQuery = it },
                singleLine = true,
                placeholder = { Text(stringResource(Res.string.plus_search_playlists)) },
                leadingIcon = { Icon(MetrolistIcons.Outlined.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        },
        modifier = modifier,
        onCreatePlaylist = onCreatePlaylist,
        busy = busy,
        failed = failed,
        sheet = sheet,
        readOnlyIds = remember(readOnlyPlaylists) { readOnlyPlaylists.mapTo(mutableSetOf()) { it.id } },
    )
}

data class PlaylistChoice(
    val id: String,
    val title: String,
    val artwork: String?,
    val songCount: Int?,
    val author: String? = null,
    // Metrolist Plus: una playlist puede salir en varias secciones, así que la fila lleva su propia llave.
    val key: String = id,
    val plusKind: PlusPlaylistPicker.Kind = PlusPlaylistPicker.Kind.PLAYLIST,
    val plusOpen: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistChooserContent(
    playlists: List<PlaylistChoice>,
    membership: Set<String>,
    onDismiss: () -> Unit,
    onChoosePlaylist: (String) -> Unit,
    selectedIds: Set<String>,
    completedIds: Set<String>,
    failedIds: Set<String>,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    onCreatePlaylist: (() -> Unit)? = null,
    busy: Boolean = false,
    failed: Boolean = false,
    disabledIds: Set<String> = emptySet(),
    // Shown for membership only: greyed out and never selectable.
    readOnlyIds: Set<String> = emptySet(),
    onCancel: (() -> Unit)? = null,
    statusContent: @Composable () -> Unit = {},
    searchContent: @Composable () -> Unit = {}, // Metrolist Plus
    // A bottom sheet dismisses by drag, back or scrim, so it drops the close button and fills its full height.
    sheet: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = if (sheet) 4.dp else 8.dp, bottom = if (sheet) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.add_to_playlist),
                style = if (sheet) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier =
                    Modifier
                        .weight(1f)
                        .semantics { heading() },
            )
            if (!sheet) {
                FilledTonalIconButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Outlined.Close,
                        contentDescription = stringResource(Res.string.close),
                    )
                }
            }
        }

        if (busy) {
            LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        }

        if (failed) {
            Text(
                text = stringResource(Res.string.playlist_update_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(ComponentShapes.CardShape)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        statusContent()

        PlaylistPickerOrderControls(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        searchContent() // Metrolist Plus

        DragScrollableColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = sheet),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (onCreatePlaylist != null) {
                item {
                    Material3MenuGroup(
                        items =
                            listOf(
                                Material3MenuItemData(
                                    title = { Text(stringResource(Res.string.create_playlist)) },
                                    icon = {
                                        Icon(
                                            imageVector = MetrolistIcons.AutoMirrored.Outlined.PlaylistAdd,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = if (busy) null else onCreatePlaylist,
                                    cardColors =
                                        CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                ),
                            ),
                    )
                }
            }

            itemsIndexed(playlists, key = { _, playlist -> playlist.key }) { index, playlist ->
                // Metrolist Plus: encabezados de sección y carpetas.
                if (playlist.plusKind == PlusPlaylistPicker.Kind.HEADER) {
                    Text(
                        playlist.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
                    )
                    return@itemsIndexed
                }
                if (playlist.plusKind == PlusPlaylistPicker.Kind.FOLDER) {
                    val count = playlist.songCount ?: 0
                    Material3MenuGroupItem(
                        item =
                            Material3MenuItemData(
                                icon = { Icon(MetrolistIcons.Outlined.LibraryMusic, contentDescription = null) },
                                title = { Text(playlist.title) },
                                description = { Text(pluralStringResource(Res.plurals.plus_folder_playlists, count, count)) },
                                onClick = { onChoosePlaylist(playlist.id) },
                                trailingContent = {
                                    Icon(
                                        if (playlist.plusOpen) {
                                            MetrolistIcons.Outlined.KeyboardArrowUp
                                        } else {
                                            MetrolistIcons.Outlined.KeyboardArrowDown
                                        },
                                        contentDescription = null,
                                    )
                                },
                            ),
                        index = index,
                        count = playlists.size,
                    )
                    return@itemsIndexed
                }
                val containsSongs = playlist.id in membership
                val readOnly = playlist.id in readOnlyIds
                val contentModifier = if (readOnly) Modifier.alpha(READ_ONLY_CONTENT_ALPHA) else Modifier
                Material3MenuGroupItem(
                    item =
                        Material3MenuItemData(
                            icon = {
                                PlaylistCoverImage(
                                    url = playlist.artwork,
                                    modifier =
                                        contentModifier
                                            .size(40.dp)
                                            .clip(ComponentShapes.SmallThumbnailShape),
                                )
                            },
                            title = { Text(playlist.title, modifier = contentModifier) },
                            description = {
                                val description =
                                    when (playlist.id) {
                                        in failedIds -> {
                                            stringResource(Res.string.playlist_update_failed)
                                        }

                                        in completedIds -> {
                                            stringResource(Res.string.done)
                                        }

                                        else -> {
                                            playlist.songCount?.let { pluralStringResource(Res.plurals.song_count, it, it) }
                                                ?: playlist.author
                                        }
                                    }
                                Column(contentModifier) {
                                    if (description != null) Text(description)
                                    if (containsSongs) {
                                        Text(stringResource(Res.string.already_in_playlist))
                                    }
                                }
                            },
                            cardColors =
                                if (containsSongs) {
                                    CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                } else {
                                    null
                                },
                            onClick =
                                if (busy || readOnly || playlist.id in completedIds || playlist.id in disabledIds) {
                                    null
                                } else {
                                    { onChoosePlaylist(playlist.id) }
                                },
                            trailingContent = {
                                Checkbox(
                                    checked = playlist.id in selectedIds,
                                    enabled = !busy && !readOnly && playlist.id !in completedIds && playlist.id !in disabledIds,
                                    onCheckedChange = { onChoosePlaylist(playlist.id) },
                                    modifier = Modifier.semantics { contentDescription = playlist.title },
                                )
                            },
                        ),
                    index = index,
                    count = playlists.size,
                )
            }
        }
        Button(
            onClick = onAdd,
            enabled = !busy && selectedIds.any { it !in completedIds },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(Res.string.add))
        }
        if (busy && onCancel != null) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.align(Alignment.End).padding(horizontal = 16.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(Res.string.cancel))
            }
        }
    }
}

// Material's opacity for disabled content.
private const val READ_ONLY_CONTENT_ALPHA = 0.38f
