/*
 * Metrolist Plus — piezas del reproductor traídas de Plus 13: etiqueta verde "Recomendada" y botón
 * "Agregar a playlist" junto a Me gusta / Compartir.
 */
package com.metrolist.shared.plus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.add_to_playlist
import com.metrolist.shared.generated.resources.plus_recommended
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.stringResource

private val PlusGreen = Color(0xFF1ED760)

@Composable
fun PlusRecommendedLabel(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MetrolistIcons.Outlined.AutoAwesome, contentDescription = null, tint = PlusGreen, modifier = Modifier.size(14.dp))
        Text(
            text = stringResource(Res.string.plus_recommended),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = PlusGreen,
            maxLines = 1,
        )
    }
}

@Composable
fun PlusAddToPlaylistButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = modifier.size(width = 48.dp, height = 40.dp),
    ) {
        Icon(
            MetrolistIcons.AutoMirrored.Outlined.PlaylistAdd,
            contentDescription = stringResource(Res.string.add_to_playlist),
            modifier = Modifier.size(20.dp),
        )
    }
}
