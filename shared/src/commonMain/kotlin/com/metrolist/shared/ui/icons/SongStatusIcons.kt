@file:Suppress("ktlint:standard:max-line-length")

package com.metrolist.shared.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Generated from Material Symbols and rendered with fixed status colors.
object SongStatusIcons {
    val Explicit: ImageVector by lazy {
        materialSymbol(
            name = "SongStatus.Explicit",
            pathData = "M360-280h240v-80H440v-80h160v-80H440v-80h160v-80H360v400ZM200-120q-33 0-56.5-23.5T120-200v-560q0-33 23.5-56.5T200-840h560q33 0 56.5 23.5T840-760v560q0 33-23.5 56.5T760-120H200Zm0-80h560v-560H200v560Zm0-560v560-560Z",
            fill = Color(0xFFBFC8CC),
            defaultSize = 10.dp,
        )
    }

    val Saved: ImageVector by lazy {
        materialSymbol(
            name = "SongStatus.Saved",
            pathData = "M500-360q42 0 71-29t29-71v-220h120v-80H560v220q-13-10-28-15t-32-5q-42 0-71 29t-29 71q0 42 29 71t71 29ZM320-240q-33 0-56.5-23.5T240-320v-480q0-33 23.5-56.5T320-880h480q33 0 56.5 23.5T880-800v480q0 33-23.5 56.5T800-240H320ZM160-80q-33 0-56.5-23.5T80-160v-560h80v560h560v80H160Z",
            fill = Color(0xFFBFC8CC),
            defaultSize = 10.dp,
        )
    }

    val Liked: ImageVector by lazy {
        materialSymbol(
            name = "SongStatus.Liked",
            pathData = "m480-120-58-52q-101-91-167-157T150-447.5Q111-500 95.5-544T80-634q0-94 63-157t157-63q52 0 99 22t81 62q34-40 81-62t99-22q94 0 157 63t63 157q0 46-15.5 90T810-447.5Q771-395 705-329T538-172l-58 52Z",
            fill = Color(0xFFF2B8B5),
            defaultSize = 10.dp,
        )
    }

    // Metrolist Plus: círculo verde Spotify con flecha negra (como Plus 13), en vez del ícono gris.
    val Downloaded: ImageVector by lazy {
        ImageVector
            .Builder(name = "SongStatus.Downloaded", defaultWidth = 10.dp, defaultHeight = 10.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(addPathNodes("M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2z"), fill = SolidColor(Color(0xFF1ED760)))
            .addPath(addPathNodes("M11,6.5h2v6.67l2.59,-2.58L17,12l-5,5 -5,-5 1.41,-1.41L11,13.17z"), fill = SolidColor(Color.Black))
            .build()
    }
}
