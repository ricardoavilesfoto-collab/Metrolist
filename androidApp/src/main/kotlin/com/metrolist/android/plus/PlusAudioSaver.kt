/**
 * Metrolist Plus — guardar una canción descargada como archivo .m4a en Música/Metrolist.
 *
 * Las descargas pueden ser webm/opus, que muchos editores de video no abren. Transformer convierte el archivo a un
 * mp4 normal con AAC: si ya era AAC solo se re-empaqueta (sin pérdida); si era opus se re-codifica.
 */

package com.metrolist.android.plus

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.KIND_DOWNLOAD
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_save_audio
import com.metrolist.shared.generated.resources.plus_save_audio_desc
import com.metrolist.shared.generated.resources.plus_save_audio_done
import com.metrolist.shared.generated.resources.plus_save_audio_error
import com.metrolist.shared.generated.resources.plus_save_audio_started
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import timber.log.Timber
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val AAC_BITRATE = 256_000

/** "Guardar como archivo .m4a" en el menú de una canción descargada. */
@Composable
fun rememberPlusSaveAudioAction(
    song: SongItem,
    isDownloaded: Boolean,
    onDismiss: () -> Unit,
): PlayerMenuAction? {
    if (!isDownloaded || song.isLocal || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val context = LocalContext.current
    val database: MusicDatabase = koinInject()
    return PlayerMenuAction(
        icon = MetrolistIcons.Outlined.MusicNote,
        title = stringResource(Res.string.plus_save_audio),
        description = stringResource(Res.string.plus_save_audio_desc),
    ) {
        onDismiss()
        PlusAudioSaver.save(context, database, song)
    }
}

object PlusAudioSaver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @RequiresApi(Build.VERSION_CODES.Q)
    fun save(
        context: Context,
        database: MusicDatabase,
        song: SongItem,
    ) {
        val appContext = context.applicationContext
        val title = song.title
        val artists = song.artists.joinToString { it.name }
        val fileName =
            listOf(artists, title)
                .filter { it.isNotBlank() }
                .joinToString(" - ")
                .replace(Regex("""[\\/:*?"<>|]"""), "")
                .trim()
                .ifEmpty { song.id }

        scope.launch {
            toast(appContext, getString(Res.string.plus_save_audio_started, title))
            val workDir = File(appContext.cacheDir, "plus_audio_export").apply { mkdirs() }
            val output = File(workDir, "${song.id}.m4a")
            try {
                val stored =
                    database.dao().cachedAudio(song.id)?.takeIf { it.kind == KIND_DOWNLOAD && it.fileSize > 0 }
                        ?: throw IOException("${song.id} is not downloaded")
                val source =
                    if (stored.filePath.startsWith("content://")) Uri.parse(stored.filePath) else Uri.fromFile(File(stored.filePath))
                convertToM4a(appContext, source, output)
                saveToMusic(appContext, output, fileName, title, artists)
                toast(appContext, getString(Res.string.plus_save_audio_done, "$fileName.m4a"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Could not save audio of ${song.id}")
                toast(appContext, getString(Res.string.plus_save_audio_error))
            } finally {
                output.delete()
            }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun convertToM4a(
        context: Context,
        source: Uri,
        output: File,
    ) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val transformer =
                Transformer
                    .Builder(context)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(
                        DefaultEncoderFactory
                            .Builder(context)
                            .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(AAC_BITRATE).build())
                            .build(),
                    ).addListener(
                        object : Transformer.Listener {
                            override fun onCompleted(
                                composition: Composition,
                                exportResult: ExportResult,
                            ) {
                                if (continuation.isActive) continuation.resume(Unit)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException,
                            ) {
                                if (continuation.isActive) continuation.resumeWithException(exportException)
                            }
                        },
                    ).build()
            val item = EditedMediaItem.Builder(MediaItem.fromUri(source)).setRemoveVideo(true).build()
            transformer.start(item, output.absolutePath)
            continuation.invokeOnCancellation { transformer.cancel() }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMusic(
        context: Context,
        file: File,
        fileName: String,
        title: String,
        artists: String,
    ) {
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$fileName.m4a")
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Metrolist")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, artists)
            }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore did not create the file")
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IOException("Could not write to MediaStore")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private suspend fun toast(
        context: Context,
        text: String,
    ) = withContext(Dispatchers.Main) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
}
