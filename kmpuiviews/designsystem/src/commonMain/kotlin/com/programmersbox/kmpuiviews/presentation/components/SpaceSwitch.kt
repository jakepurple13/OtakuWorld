package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.spatial.Space
import com.programmersbox.kmpuiviews.spatial.SpaceController

/**
 * Moves the app between Home Space and Full Space on an XR headset. Names the space it goes to.
 *
 * @param compact puts a short label under the icon, to fit a navigation rail
 */
@Composable
fun SpaceSwitch(controller: SpaceController, modifier: Modifier = Modifier, compact: Boolean = false) {
    val inFullSpace = controller.space == Space.Full
    val icon = if (inFullSpace) Icons.Default.FullscreenExit else Icons.Default.Fullscreen
    val onClick = { if (inFullSpace) controller.exitFullSpace() else controller.enterFullSpace() }
    if (compact) {
        FilledTonalButton(
            onClick = onClick,
            enabled = !controller.switching,
            shape = MaterialTheme.shapes.large,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            modifier = modifier.heightIn(min = 56.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, contentDescription = null)
                Text(
                    if (inFullSpace) "Home Space" else "Full Space",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            enabled = !controller.switching,
            modifier = modifier.heightIn(min = 56.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(if (inFullSpace) "Home Space" else "Enter Full Space", maxLines = 1)
        }
    }
}
