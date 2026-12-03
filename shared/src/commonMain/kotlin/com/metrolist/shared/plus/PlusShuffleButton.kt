package com.metrolist.shared.plus

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.plus_shuffle_plus
import com.metrolist.shared.ui.icons.MetrolistIcons
import org.jetbrains.compose.resources.stringResource

/** Botón de "Aleatorio Plus" junto a Reproducir / Aleatorio. */
@Composable
fun PlusShuffleButton(
    onClick: () -> Unit,
    height: Dp,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier.height(height).width(48.dp),
    ) {
        Icon(MetrolistIcons.Outlined.AutoAwesome, stringResource(Res.string.plus_shuffle_plus), Modifier.size(20.dp))
    }
}
