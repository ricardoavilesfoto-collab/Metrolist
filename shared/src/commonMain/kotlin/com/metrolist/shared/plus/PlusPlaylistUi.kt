package com.metrolist.shared.plus

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_upload_done
import com.metrolist.shared.generated.resources.plus_upload_done_skipped
import com.metrolist.shared.generated.resources.plus_upload_started
import com.metrolist.shared.generated.resources.plus_upload_to_youtube
import com.metrolist.shared.generated.resources.plus_uploading_playlist
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform

/** Metrolist Plus: "Subir a YouTube Music" en el menú de una playlist que solo existe en el teléfono. */
@Composable
internal fun rememberPlusUploadAction(
    playlist: PlaylistItem,
    onDismiss: () -> Unit,
): PlayerMenuAction? {
    if (!PlusPlaylistUpload.canUpload(playlist)) return null
    val uploads by PlusPlaylistUpload.progress.collectAsState()
    val current = uploads[playlist.id]
    val title =
        if (current != null && !current.finished) {
            stringResource(Res.string.plus_uploading_playlist, current.done, current.total)
        } else {
            stringResource(Res.string.plus_upload_to_youtube)
        }
    return PlayerMenuAction(
        icon = MetrolistIcons.Outlined.CloudUpload,
        title = title,
        isLoading = current != null && !current.finished,
        enabled = current == null,
        onClick = {
            PlusPlaylistUpload.start(KoinPlatform.getKoin().get<MusicDatabase>(), playlist.id)
            onDismiss()
        },
    )
}

/** Avisa cuando empieza y cuando termina una subida. Los errores los muestra el aviso de sincronización del original. */
@Composable
fun PlusUploadSnackbar(snackbarHostState: SnackbarHostState) {
    LaunchedEffect(snackbarHostState) {
        val announced = mutableSetOf<String>()
        PlusPlaylistUpload.progress
            .collect { uploads ->
                uploads.forEach { (id, progress) ->
                    when {
                        progress.finished -> {
                            PlusPlaylistUpload.dismiss(id)
                            announced -= id
                            val message =
                                if (progress.skippedLocalFiles > 0) {
                                    getString(Res.string.plus_upload_done_skipped, progress.name, progress.skippedLocalFiles)
                                } else {
                                    getString(Res.string.plus_upload_done, progress.name)
                                }
                            snackbarHostState.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
                        }

                        progress.total > 0 && announced.add(id) -> {
                            snackbarHostState.showSnackbar(
                                getString(Res.string.plus_upload_started, progress.name, progress.total),
                                duration = SnackbarDuration.Short,
                            )
                        }
                    }
                }
                announced.retainAll(uploads.keys)
            }
    }
}
