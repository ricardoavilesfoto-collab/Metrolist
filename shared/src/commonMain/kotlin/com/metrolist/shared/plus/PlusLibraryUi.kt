package com.metrolist.shared.plus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_back_to_library
import com.metrolist.shared.generated.resources.plus_cancel
import com.metrolist.shared.generated.resources.plus_create
import com.metrolist.shared.generated.resources.plus_delete
import com.metrolist.shared.generated.resources.plus_delete_folder
import com.metrolist.shared.generated.resources.plus_delete_folder_message
import com.metrolist.shared.generated.resources.plus_folder_name
import com.metrolist.shared.generated.resources.plus_move_to_folder
import com.metrolist.shared.generated.resources.plus_new_folder
import com.metrolist.shared.generated.resources.plus_pin_in_library
import com.metrolist.shared.generated.resources.plus_remove_from_folder
import com.metrolist.shared.generated.resources.plus_rename_folder
import com.metrolist.shared.generated.resources.plus_save
import com.metrolist.shared.generated.resources.plus_unpin_from_library
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.ui.components.AlertDialog
import com.metrolist.shared.ui.components.ModalBottomSheet
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.components.PlayerMenuActionGroup
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.NavigationBackHandler
import com.metrolist.shared.ui.theme.ComponentShapes
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource
import com.metrolist.shared.ui.components.rememberModalSheetState as rememberBottomSheetState

/** Diálogos de carpetas. Los pide el menú (que se cierra al tocar) y los muestra la Biblioteca. */
sealed interface PlusLibraryDialog {
    data class MoveToFolder(val playlistKey: String) : PlusLibraryDialog

    data class NewFolder(val playlistKey: String?) : PlusLibraryDialog

    data class RenameFolder(val folderId: String, val name: String) : PlusLibraryDialog

    data class DeleteFolder(val folderId: String, val name: String) : PlusLibraryDialog
}

object PlusLibraryDialogs {
    val request = MutableStateFlow<PlusLibraryDialog?>(null)
}

/** Acciones de organización en el menú de una playlist de la Biblioteca. */
@Composable
fun rememberPlusOrganizeActions(
    playlist: PlaylistItem,
    onDismiss: () -> Unit,
): List<PlayerMenuAction> {
    if (!PlusLibrary.canOrganize(playlist)) return emptyList()
    val organization = PlusLibrary.organization
    val key = PlusLibrary.playlistKey(playlist)
    val isPinned = organization.isPinned(key)
    val folder = organization.folderOf(key)
    val pinLabel = stringResource(if (isPinned) Res.string.plus_unpin_from_library else Res.string.plus_pin_in_library)
    val moveLabel = stringResource(Res.string.plus_move_to_folder)
    val removeLabel = folder?.let { stringResource(Res.string.plus_remove_from_folder, it.name) }
    return listOfNotNull(
        PlayerMenuAction(icon = MetrolistIcons.Filled.PushPin, title = pinLabel) {
            PlusLibrary.setPinned(key, !isPinned)
            onDismiss()
        },
        PlayerMenuAction(icon = MetrolistIcons.Outlined.LibraryAdd, title = moveLabel) {
            onDismiss()
            PlusLibraryDialogs.request.value =
                if (organization.folders.isEmpty()) PlusLibraryDialog.NewFolder(key) else PlusLibraryDialog.MoveToFolder(key)
        },
        removeLabel?.let {
            PlayerMenuAction(icon = MetrolistIcons.Outlined.LibraryMusic, title = it) {
                PlusLibrary.removeFromFolders(key)
                onDismiss()
            }
        },
    )
}

/** Menú al mantener presionada una carpeta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusFolderMenu(
    item: PlaylistItem,
    onDismiss: () -> Unit,
) {
    val folderId = PlusLibrary.folderIdOf(item) ?: return
    val folder = PlusLibrary.organization.folder(folderId) ?: return
    val folderKey = PlusLibrary.folderKey(folderId)
    val isPinned = PlusLibrary.organization.isPinned(folderKey)
    val sheetState = rememberBottomSheetState(SheetValue.Hidden)
    val actions =
        listOf(
            PlayerMenuAction(
                icon = MetrolistIcons.Filled.PushPin,
                title = stringResource(if (isPinned) Res.string.plus_unpin_from_library else Res.string.plus_pin_in_library),
            ) {
                PlusLibrary.setPinned(folderKey, !isPinned)
                onDismiss()
            },
            PlayerMenuAction(icon = MetrolistIcons.Outlined.Edit, title = stringResource(Res.string.plus_rename_folder)) {
                onDismiss()
                PlusLibraryDialogs.request.value = PlusLibraryDialog.RenameFolder(folder.id, folder.name)
            },
            PlayerMenuAction(icon = MetrolistIcons.Outlined.Delete, title = stringResource(Res.string.plus_delete_folder)) {
                onDismiss()
                PlusLibraryDialogs.request.value = PlusLibraryDialog.DeleteFolder(folder.id, folder.name)
            },
        )
    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss,
        shape = ComponentShapes.BottomSheetShape,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                folder.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            PlayerMenuActionGroup(actions)
        }
    }
}

/** Encabezado dentro de una carpeta: "‹ Nombre". */
@Composable
fun PlusFolderHeader(
    name: String,
    onBack: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onBack)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(MetrolistIcons.Filled.ChevronLeft, contentDescription = stringResource(Res.string.plus_back_to_library))
        Text(
            name,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Botón "Nueva carpeta" arriba de la pestaña Playlists. */
@Composable
fun PlusNewFolderButton() {
    TextButton(onClick = { PlusLibraryDialogs.request.value = PlusLibraryDialog.NewFolder(null) }) {
        Icon(MetrolistIcons.Outlined.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(Res.string.plus_new_folder), modifier = Modifier.padding(start = 8.dp))
    }
}

/** Con una carpeta abierta, el botón atrás del sistema regresa a la Biblioteca. */
@Composable
fun PlusFolderBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    NavigationBackHandler(enabled = enabled, onBack = onBack)
}

@Composable
fun PlusPinnedIcon(modifier: Modifier = Modifier) {
    Icon(
        MetrolistIcons.Filled.PushPin,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.size(16.dp),
    )
}

@Composable
fun PlusLibraryDialogHost() {
    val dialog by PlusLibraryDialogs.request.collectAsState()
    val close = { PlusLibraryDialogs.request.value = null }
    when (val current = dialog) {
        null -> {
            Unit
        }

        is PlusLibraryDialog.MoveToFolder -> {
            val folders = PlusLibrary.organization.folders.sortedBy { it.name.lowercase() }
            AlertDialog(
                onDismissRequest = close,
                title = { Text(stringResource(Res.string.plus_move_to_folder)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        folders.forEach { folder ->
                            Text(
                                folder.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            PlusLibrary.moveToFolder(current.playlistKey, folder.id)
                                            close()
                                        }.padding(vertical = 14.dp),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { PlusLibraryDialogs.request.value = PlusLibraryDialog.NewFolder(current.playlistKey) }) {
                        Text(stringResource(Res.string.plus_new_folder))
                    }
                },
                dismissButton = { TextButton(onClick = close) { Text(stringResource(Res.string.plus_cancel)) } },
            )
        }

        is PlusLibraryDialog.NewFolder -> {
            FolderNameDialog(
                title = stringResource(Res.string.plus_new_folder),
                initial = "",
                confirmLabel = stringResource(Res.string.plus_create),
                onDismiss = close,
            ) { name ->
                PlusLibrary.createFolder(name, current.playlistKey)
                close()
            }
        }

        is PlusLibraryDialog.RenameFolder -> {
            FolderNameDialog(
                title = stringResource(Res.string.plus_rename_folder),
                initial = current.name,
                confirmLabel = stringResource(Res.string.plus_save),
                onDismiss = close,
            ) { name ->
                PlusLibrary.renameFolder(current.folderId, name)
                close()
            }
        }

        is PlusLibraryDialog.DeleteFolder -> {
            AlertDialog(
                onDismissRequest = close,
                title = { Text(stringResource(Res.string.plus_delete_folder)) },
                text = { Text(stringResource(Res.string.plus_delete_folder_message, current.name)) },
                confirmButton = {
                    TextButton(onClick = {
                        PlusLibrary.deleteFolder(current.folderId)
                        close()
                    }) { Text(stringResource(Res.string.plus_delete)) }
                },
                dismissButton = { TextButton(onClick = close) { Text(stringResource(Res.string.plus_cancel)) } },
            )
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(Res.string.plus_folder_name)) },
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.plus_cancel)) } },
    )
}
