package com.metrolist.music.plus.sync

import android.content.Context
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.extensions.isSyncEnabled
import com.metrolist.music.playback.DownloadUtil
import com.metrolist.music.plus.library.PlusKeptDownloads
import com.metrolist.music.plus.library.PlusPlaylistAddTimes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/** Metrolist Plus: trabajo que corre mientras la app está abierta (lo arranca MainActivity). */
object PlusBackground {
    // Deja pasar el arranque y la sincronización inicial del original antes de pedir cosas a YouTube.
    private const val SYNC_DELAY_MS = 30_000L

    fun start(context: Context, scope: CoroutineScope, database: MusicDatabase, downloadUtil: DownloadUtil) {
        val appContext = context.applicationContext
        PlusKeptDownloads.init(appContext)
        PlusPlaylistAddTimes.init(appContext)
        scope.launch(Dispatchers.IO) {
            PlusKeptDownloads.seedOnce(appContext, database, downloadUtil)
            PlusKeptDownloads.watch(database, downloadUtil)
        }
        scope.launch(Dispatchers.IO) {
            delay(SYNC_DELAY_MS)
            if (!appContext.isSyncEnabled()) return@launch
            try {
                PlusPendingLikes.retry(appContext, database)
                PlusYouTubeSync.autoComplete(appContext, database)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Plus background sync failed")
            }
        }
    }
}
