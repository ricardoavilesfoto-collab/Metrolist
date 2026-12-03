package com.metrolist.shared.plus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Metrolist Plus: piezas del reproductor que solo existen en Android y que la app registra al arrancar. */
object PlusPlayerSlots {
    /** Línea "dispositivo de salida" debajo de los controles; recibe el color del texto del reproductor. */
    var audioOutput: (@Composable (Color) -> Unit)? by mutableStateOf(null)
}
