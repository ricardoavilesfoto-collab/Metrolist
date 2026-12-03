/**
 * Metrolist Plus — "Me gusta" que todavía no llegan a YouTube Music.
 *
 * El original manda cada "Me gusta" a YouTube una sola vez y solo en memoria: si falla o la app se cierra antes,
 * se queda únicamente en el teléfono. Aquí se anota antes de enviarse, se borra cuando YouTube lo confirma y lo
 * que quede se reintenta al abrir la app.
 */

package com.metrolist.music.plus.sync

import android.content.Context
import android.content.SharedPreferences
import com.metrolist.innertube.YouTube
import com.metrolist.music.db.MusicDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import timber.log.Timber

object PlusPendingLikes {
    private const val PREFS = "plus_pending_likes"
    private const val PAUSE_MS = 600L

    @Volatile
    private var prefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences =
        prefs ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }

    /** Antes de enviar: guarda el estado deseado (true = "Me gusta", false = quitarlo). */
    fun add(context: Context, songId: String, liked: Boolean) {
        prefs(context).edit().putBoolean(songId, liked).apply()
    }

    /** YouTube confirmó el estado [liked] de [songId]; solo se borra si no hubo un cambio más nuevo. */
    fun confirmed(context: Context, songId: String, liked: Boolean) {
        val store = prefs(context)
        if (store.contains(songId) && store.getBoolean(songId, !liked) == liked) store.edit().remove(songId).apply()
    }

    /** Un "Me gusta" que llegó por otra vía (Sincronizar todo). */
    fun resolved(songId: String) {
        prefs?.let { if (it.getBoolean(songId, false)) it.edit().remove(songId).apply() }
    }

    suspend fun retry(context: Context, database: MusicDatabase) {
        val store = prefs(context)
        store.all.forEach { (songId, value) ->
            val wanted = value as? Boolean ?: return@forEach
            val current = database.songEntity(songId)
            // La canción ya no existe o cambió de estado después: ese cambio tiene su propio pendiente.
            if (current == null || current.liked != wanted) {
                store.edit().remove(songId).apply()
                return@forEach
            }
            val ok = try {
                YouTube.likeVideo(songId, wanted).isSuccess
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Retry like failed for $songId")
                false
            }
            if (ok) confirmed(context, songId, wanted)
            delay(PAUSE_MS)
        }
    }
}
