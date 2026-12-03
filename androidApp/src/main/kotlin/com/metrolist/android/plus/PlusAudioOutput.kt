/**
 * Metrolist Plus — salida de audio (Bluetooth, audífonos, teléfono) al estilo del selector de dispositivos de Spotify.
 *
 * Android no deja que una app cambie el dispositivo Bluetooth activo por su cuenta; lo que sí permite es abrir el
 * selector de salida del sistema, que lista los dispositivos conectados y deja cambiar entre ellos.
 */

package com.metrolist.android.plus

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_output_headphones
import com.metrolist.shared.generated.resources.plus_output_phone
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

enum class PlusAudioOutputKind { PHONE, BLUETOOTH, HEADPHONES }

/** [name] es null cuando se muestra el texto propio ("Este teléfono", "Audífonos"). */
data class PlusAudioOutputInfo(
    val name: String?,
    val kind: PlusAudioOutputKind,
)

private val BLUETOOTH_TYPES =
    setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID,
    )

private val WIRED_TYPES =
    setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
    )

fun Context.openPlusAudioOutputPicker() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val shown = runCatching { MediaRouter2.getInstance(this).showSystemOutputSwitcher() }.getOrDefault(false)
        if (shown) return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val sent =
            runCatching {
                sendBroadcast(
                    Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                        .setPackage("com.android.systemui")
                        .putExtra("package_name", packageName),
                )
            }.isSuccess
        if (sent) return
    }
    runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun Context.selectedSystemRouteName(): String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            MediaRouter2
                .getInstance(this)
                .systemController.selectedRoutes
                .firstOrNull()
                ?.name
                ?.toString()
        }.getOrNull()?.takeIf { it.isNotBlank() }
    } else {
        null
    }

internal fun Context.currentPlusAudioOutput(): PlusAudioOutputInfo {
    val outputs =
        runCatching {
            getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList()
        }.getOrNull().orEmpty()
    val bluetooth = outputs.firstOrNull { it.type in BLUETOOTH_TYPES }
    if (bluetooth != null) {
        // Con varios Bluetooth conectados, la ruta del sistema dice cuál está sonando.
        return PlusAudioOutputInfo(selectedSystemRouteName() ?: bluetooth.productName?.toString(), PlusAudioOutputKind.BLUETOOTH)
    }
    if (outputs.any { it.type in WIRED_TYPES }) return PlusAudioOutputInfo(null, PlusAudioOutputKind.HEADPHONES)
    return PlusAudioOutputInfo(null, PlusAudioOutputKind.PHONE)
}

@Composable
private fun rememberPlusAudioOutput(): PlusAudioOutputInfo {
    val context = LocalContext.current
    var info by remember { mutableStateOf(context.currentPlusAudioOutput()) }
    DisposableEffect(context) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val callback =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    info = context.currentPlusAudioOutput()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    info = context.currentPlusAudioOutput()
                }
            }
        audioManager?.registerAudioDeviceCallback(callback, null)
        onDispose { audioManager?.unregisterAudioDeviceCallback(callback) }
    }
    // Cambiar entre dispositivos ya conectados no avisa por el callback; se revisa cada pocos segundos
    // solo mientras el reproductor está abierto (este composable solo existe ahí).
    LaunchedEffect(context) {
        while (true) {
            delay(3_000)
            info = context.currentPlusAudioOutput()
        }
    }
    return info
}

/** Línea "dispositivo" debajo de los controles: muestra dónde suena y al tocarla abre el selector del sistema. */
@Composable
fun PlusAudioOutputRow(contentColor: Color) {
    val context = LocalContext.current
    val output = rememberPlusAudioOutput()
    val label =
        output.name ?: when (output.kind) {
            PlusAudioOutputKind.HEADPHONES -> stringResource(Res.string.plus_output_headphones)
            else -> stringResource(Res.string.plus_output_phone)
        }
    val active = output.kind != PlusAudioOutputKind.PHONE
    val color = if (active) MaterialTheme.colorScheme.primary else contentColor.copy(alpha = 0.8f)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { context.openPlusAudioOutputPicker() }
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            if (output.kind == PlusAudioOutputKind.PHONE) MetrolistIcons.Outlined.PhoneAndroid else MetrolistIcons.Outlined.Headphones,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
