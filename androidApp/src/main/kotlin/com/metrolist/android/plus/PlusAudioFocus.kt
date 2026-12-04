/*
 * Metrolist Plus — que otras apps no pausen la música.
 *
 * Con la opción activa, el reproductor no pide el "enfoque de audio" de Android, así que una app que lo pide un
 * momento (asistente de los lentes, avisos, notas de voz) ya no deja la canción en pausa. Como entonces Android
 * tampoco la pausaría en una llamada, aquí se pausa al entrar en llamada y se reanuda al colgar.
 */
package com.metrolist.android.plus

import android.content.Context
import android.media.AudioManager
import android.os.Build
import com.metrolist.shared.settings.Settings

object PlusAudioFocus {
    val ignoreOtherApps: Boolean get() = Settings.shared.plusIgnoreOtherAppsAudio

    /** Devuelve cómo quitar el listener, o null si el sistema no avisa cambios de modo (Android 11 o menor). */
    fun registerCallPause(
        context: Context,
        audioManager: AudioManager,
        wantsPlayback: () -> Boolean,
        pause: () -> Unit,
        resume: () -> Unit,
    ): (() -> Unit)? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        var pausedForCall = false
        val listener =
            AudioManager.OnModeChangedListener { mode ->
                val inCall =
                    mode == AudioManager.MODE_IN_CALL ||
                        mode == AudioManager.MODE_IN_COMMUNICATION ||
                        mode == AudioManager.MODE_RINGTONE ||
                        mode == AudioManager.MODE_CALL_SCREENING
                if (inCall) {
                    if (ignoreOtherApps && !pausedForCall && wantsPlayback()) {
                        pausedForCall = true
                        pause()
                    }
                } else if (mode == AudioManager.MODE_NORMAL && pausedForCall) {
                    pausedForCall = false
                    resume()
                }
            }
        audioManager.addOnModeChangedListener(context.mainExecutor, listener)
        return { audioManager.removeOnModeChangedListener(listener) }
    }
}
