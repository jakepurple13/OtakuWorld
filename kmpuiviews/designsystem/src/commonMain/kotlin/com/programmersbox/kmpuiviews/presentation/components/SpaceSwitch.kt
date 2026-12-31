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
import androidx.compose.material3.IconButton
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
    FilledTonalButton(
        onClick = controller::toggle,
        enabled = !controller.switching,
        shape = if (compact) MaterialTheme.shapes.large else ButtonDefaults.filledTonalShape,
        contentPadding = if (compact) PaddingValues(horizontal = 4.dp, vertical = 8.dp) else ButtonDefaults.ContentPadding,
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        if (compact) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(controller.switchIcon, contentDescription = null)
                Text(
                    if (inFullSpace) "Home Space" else "Full Space",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        } else {
            Icon(
                controller.switchIcon,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(controller.switchLabel, maxLines = 1)
        }
    }
}

/** [SpaceSwitch] as an icon button, for a row of them. */
@Composable
fun SpaceSwitchIcon(controller: SpaceController, modifier: Modifier = Modifier) {
    IconButton(onClick = controller::toggle, enabled = !controller.switching, modifier = modifier) {
        Icon(controller.switchIcon, contentDescription = controller.switchLabel)
    }
}

private val SpaceController.switchIcon
    get() = if (space == Space.Full) Icons.Default.FullscreenExit else Icons.Default.Fullscreen

private val SpaceController.switchLabel
    get() = if (space == Space.Full) "Home Space" else "Enter Full Space"

private fun SpaceController.toggle() = if (space == Space.Full) exitFullSpace() else enterFullSpace()
