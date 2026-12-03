package com.metrolist.music.plus.sync

import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalDownloadUtil
import com.metrolist.music.R
import com.metrolist.music.db.entities.Playlist
import com.metrolist.music.extensions.isSyncEnabled
import com.metrolist.music.plus.library.PlusKeptDownloads
import com.metrolist.music.ui.component.Icon as ItemIcon
import com.metrolist.music.ui.component.Material3SettingsItem
import com.metrolist.music.ui.component.NewAction
import kotlinx.coroutines.flow.map

/** Ajustes → Cuenta: "Sincronizar todo con YouTube Music". El texto de abajo muestra el avance y el resultado. */
@Composable
fun plusSyncAllAccountItem(): Material3SettingsItem {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val progress by PlusYouTubeSync.progress.collectAsStateWithLifecycle()
    val notSignedIn = stringResource(R.string.not_logged_in_youtube)
    return Material3SettingsItem(
        icon = painterResource(R.drawable.sync),
        title = { Text(stringResource(R.string.plus_sync_all_title)) },
        description = { Text(plusSyncAllDescription(progress)) },
        trailingContent = {
            if (progress?.running == true) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        },
        enabled = progress?.running != true,
        onClick = {
            if (context.isSyncEnabled()) {
                PlusYouTubeSync.syncAll(database)
            } else {
                Toast.makeText(context, notSignedIn, Toast.LENGTH_LONG).show()
            }
        },
    )
}

@Composable
private fun plusSyncAllDescription(progress: PlusYouTubeSync.Progress?): String {
    if (progress == null) return stringResource(R.string.plus_sync_all_description)
    val step = when (progress.step) {
        PlusYouTubeSync.Step.PLAYLISTS_UPLOAD -> R.string.plus_sync_step_upload
        PlusYouTubeSync.Step.PLAYLISTS_COMPLETE -> R.string.plus_sync_step_complete
        PlusYouTubeSync.Step.LIKES -> R.string.plus_sync_step_likes
        PlusYouTubeSync.Step.DONE -> null
    }
    if (step != null) return stringResource(step, progress.done, progress.total)
    val report = progress.report
    return buildString {
        append(
            stringResource(
                R.string.plus_sync_report,
                report.playlistsUploaded,
                report.songsSent,
                report.likesSent,
            ),
        )
        if (report.failed > 0) append(' ').append(pluralStringResource(R.plurals.plus_sync_failed, report.failed, report.failed))
        if (progress.error) append(' ').append(stringResource(R.string.plus_sync_error))
    }
}

/** Biblioteca → menú de una playlist que solo está en el teléfono: "Subir a YouTube Music". */
@Composable
fun plusUploadPlaylistAction(playlist: Playlist, onDismiss: () -> Unit): NewAction? {
    if (!PlusYouTubeSync.canUpload(playlist.playlist)) return null
    val context = LocalContext.current
    val database = LocalDatabase.current
    val uploading by PlusYouTubeSync.uploading.collectAsStateWithLifecycle()
    val isUploading = playlist.id in uploading
    val startedText = stringResource(R.string.plus_upload_started, playlist.playlist.name)
    val notSignedIn = stringResource(R.string.not_logged_in_youtube)
    return NewAction(
        icon = {
            if (isUploading) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    painter = painterResource(R.drawable.upload),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = stringResource(if (isUploading) R.string.plus_uploading else R.string.plus_upload_to_youtube),
        enabled = !isUploading,
        onClick = {
            if (!context.isSyncEnabled()) {
                Toast.makeText(context, notSignedIn, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, startedText, Toast.LENGTH_SHORT).show()
                val name = playlist.playlist.name
                PlusYouTubeSync.uploadPlaylist(database, playlist.id) { result ->
                    val message = result.fold(
                        onSuccess = {
                            if (it.missing == 0) {
                                context.getString(R.string.plus_upload_done, name)
                            } else {
                                context.resources.getQuantityString(R.plurals.plus_upload_partial, it.missing, name, it.missing)
                            }
                        },
                        onFailure = { context.getString(R.string.plus_upload_failed, name) },
                    )
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }
            onDismiss()
        },
    )
}

/**
 * Marca de playlist descargada en la Biblioteca. Devuelve false si la playlist no se mantiene descargada,
 * para que el original muestre su propio indicador.
 */
@Composable
fun plusKeptDownloadBadge(playlistId: String): Boolean {
    val kept by PlusKeptDownloads.kept.collectAsStateWithLifecycle()
    if (playlistId !in kept) return false
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val songIds by produceState(emptyList<String>(), playlistId) {
        database.playlistSongs(playlistId)
            .map { rows -> rows.filterNot { it.song.song.isLocal }.map { it.song.id } }
            .collect { value = it }
    }
    val downloads by downloadUtil.downloads.collectAsStateWithLifecycle()
    val inProgress = remember(songIds, downloads) {
        songIds.any { downloads[it]?.state in listOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING) }
    }
    ItemIcon.Download(if (inProgress) Download.STATE_DOWNLOADING else Download.STATE_COMPLETED)
    return true
}
