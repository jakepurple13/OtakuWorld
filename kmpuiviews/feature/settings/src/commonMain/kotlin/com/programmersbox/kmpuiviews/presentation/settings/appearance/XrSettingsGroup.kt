package com.programmersbox.kmpuiviews.presentation.settings.appearance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.spatial.LocalSpaceController
import com.programmersbox.kmpuiviews.spatial.Space
import com.programmersbox.kmpuiviews.spatial.Surroundings
import com.programmersbox.kmpuiviews.spatial.xrOpenIn
import com.programmersbox.kmpuiviews.utils.CategoryGroupScope
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.xr_experimental
import otakuworld.kmpuiviews.generated.resources.xr_full_space
import otakuworld.kmpuiviews.generated.resources.xr_headset_title
import otakuworld.kmpuiviews.generated.resources.xr_home_space
import otakuworld.kmpuiviews.generated.resources.xr_my_room
import otakuworld.kmpuiviews.generated.resources.xr_open_in_title
import otakuworld.kmpuiviews.generated.resources.xr_space_title
import otakuworld.kmpuiviews.generated.resources.xr_surroundings_title
import otakuworld.kmpuiviews.generated.resources.xr_virtual
import otakuworld.kmpuiviews.generated.resources.xr_works_in_full_space

/** The headset's settings. Draws nothing without XR. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun XrSettingsGroup() {
    val controller = LocalSpaceController.current ?: return
    var openIn by xrOpenIn.asState()
    // Read here: the group is only rebuilt when something its builder captures changes.
    val space = controller.space
    val switching = controller.switching
    val surrounding = controller.surroundings
    val savedOpenIn = openIn
    val inFullSpace = space == Space.Full
    val spaces = listOf(Space.Home to Res.string.xr_home_space, Space.Full to Res.string.xr_full_space)
    val surroundings = listOf(Surroundings.MyRoom to Res.string.xr_my_room, Surroundings.Virtual to Res.string.xr_virtual)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        XrHeader()
        CategoryGroupListItem {
            choiceItem(
                index = 0,
                title = Res.string.xr_space_title,
                leadingContent = { Icon(Icons.Default.ViewInAr, null) },
                choices = spaces,
                selected = space,
                enabled = !switching,
                onSelect = { if (it == Space.Full) controller.enterFullSpace() else controller.exitFullSpace() },
            )
            choiceItem(
                index = 1,
                title = Res.string.xr_open_in_title,
                leadingContent = { Icon(Icons.Default.RocketLaunch, null) },
                choices = spaces,
                selected = savedOpenIn,
                onSelect = { openIn = it },
            )
            choiceItem(
                index = 2,
                title = Res.string.xr_surroundings_title,
                leadingContent = { Icon(Icons.Default.Landscape, null) },
                choices = surroundings,
                selected = surrounding,
                enabled = inFullSpace,
                note = Res.string.xr_works_in_full_space.takeUnless { inFullSpace },
                onSelect = controller::setSurroundings,
            )
        }
    }
}

@Composable
private fun XrHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        Text(
            stringResource(Res.string.xr_headset_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(
                stringResource(Res.string.xr_experimental),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

private const val RowCount = 3

/** A row with its two choices under the title. Only the choices can be pressed, and each says whether it is selected. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
private fun <T> CategoryGroupScope.choiceItem(
    index: Int,
    title: StringResource,
    leadingContent: @Composable () -> Unit,
    choices: List<Pair<T, StringResource>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    note: StringResource? = null,
) = item(includeDivider = false) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        leadingContent = leadingContent,
        supportingContent = {
            Column {
                SingleChoiceSegmentedButtonRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    choices.forEachIndexed { choice, (value, label) ->
                        SegmentedButton(
                            selected = value == selected,
                            onClick = { onSelect(value) },
                            enabled = enabled,
                            shape = SegmentedButtonDefaults.itemShape(choice, choices.size),
                        ) { Text(stringResource(label)) }
                    }
                }
                note?.let { Text(stringResource(it), modifier = Modifier.padding(top = 4.dp)) }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.clip(ListItemDefaults.segmentedShapes(index, RowCount).shape),
    )
}
