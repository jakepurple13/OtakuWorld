package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpmodels.SecondList
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.all
import otakuworld.kmpuiviews.generated.resources.browse_change_list
import otakuworld.kmpuiviews.generated.resources.popular
import otakuworld.kmpuiviews.generated.resources.recent

/** The most the name and the list label can grow and still fit the fixed height of the top bar together. */
private const val MAX_TWO_LINE_FONT_SCALE = 1.3f

/** The source name. With a [secondList] of its own, the selected list is below it and a tap opens the list menu. */
@Composable
internal fun BrowseTitle(
    sourceName: String,
    selected: BrowseList,
    secondList: SecondList?,
    onSelect: (BrowseList) -> Unit,
) {
    val second = when (secondList) {
        SecondList.Popular -> ListOption(BrowseList.Second, Res.string.popular, Icons.Default.Whatshot)
        SecondList.All -> ListOption(BrowseList.Second, Res.string.all, Icons.Default.GridView)
        SecondList.SameAsRecent, null -> null
    }
    if (second == null) {
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { SourceName(sourceName) }
        return
    }

    val options = listOf(ListOption(BrowseList.Recent, Res.string.recent, Icons.Default.History), second)
    val current = options.first { it.list == selected }
    var expanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (rememberReducedMotion()) snap() else tween(250),
    )

    Box {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_TWO_LINE_FONT_SCALE))
        ) {
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable(
                        onClickLabel = stringResource(Res.string.browse_change_list),
                        role = Role.DropdownList,
                    ) { expanded = true }
                    .heightIn(min = 48.dp),
            ) {
                SourceName(sourceName)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(current.label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = arrowRotation },
                    )
                }
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(min = 200.dp),
        ) {
            options.forEach { option ->
                val isSelected = option.list == selected
                val contentColor =
                    if (isSelected) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
                DropdownMenuItem(
                    text = { Text(stringResource(option.label)) },
                    leadingIcon = { Icon(option.icon, null) },
                    onClick = {
                        expanded = false
                        onSelect(option.list)
                    },
                    colors = MenuDefaults.itemColors(textColor = contentColor, leadingIconColor = contentColor),
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .then(if (isSelected) Modifier.background(MaterialTheme.colorScheme.tertiaryContainer) else Modifier)
                        .semantics { this.selected = isSelected },
                )
            }
        }
    }
}

private class ListOption(val list: BrowseList, val label: StringResource, val icon: ImageVector)

@Composable
private fun SourceName(name: String) = Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
