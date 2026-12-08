package com.programmersbox.kmpuiviews.presentation.settings.general.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.programmersbox.datastore.ThemeColor
import com.programmersbox.kmpuiviews.theme.themeColorScheme
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.theme_my_eyes
import otakuworld.kmpuiviews.generated.resources.theme_wallpaper

internal val themeChoices: List<ThemeColor> = ThemeColor.entries - ThemeColor.Custom

internal fun themeLabel(t: ThemeColor): String = when (t) {
    ThemeColor.Dynamic -> "Wallpaper"
    ThemeColor.MyEyes -> "My eyes"
    else -> t.name
}

@Composable
internal fun themeLabelText(t: ThemeColor): String = when (t) {
    ThemeColor.Dynamic -> stringResource(Res.string.theme_wallpaper)
    ThemeColor.MyEyes -> stringResource(Res.string.theme_my_eyes)
    else -> themeLabel(t)
}

private val CircleSize = 48.dp
private val CircleRadius = CircleSize / 2
private val SelectedRadius = 16.dp
private val CircleSpacing = 4.dp
private const val CirclesPerRow = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeCircles(
    selected: ThemeColor,
    amoled: Boolean,
    expressive: Boolean,
    style: PaletteStyle,
    onSelect: (ThemeColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Every cell is a fifth of the row so a shorter last row still lines up with the first.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // The extra 1.dp keeps pixel rounding from pushing the fifth cell onto the next row.
        val cellWidth = (maxWidth - CircleSpacing * (CirclesPerRow - 1) - 1.dp) / CirclesPerRow
        FlowRow(
            maxItemsInEachRow = CirclesPerRow,
            horizontalArrangement = Arrangement.spacedBy(CircleSpacing),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            themeChoices.forEach { choice ->
                ThemeCircle(
                    themeColor = choice,
                    selected = choice == selected,
                    amoled = amoled,
                    expressive = expressive,
                    style = style,
                    onClick = { onSelect(choice) },
                    modifier = Modifier.width(cellWidth)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeCircle(
    themeColor: ThemeColor,
    selected: Boolean,
    amoled: Boolean,
    expressive: Boolean,
    style: PaletteStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val light = themeColorScheme(themeColor, false, amoled, expressive, style)
    val dark = themeColorScheme(themeColor, true, amoled, expressive, style)
    val corner: Dp by animateDpAsState(
        targetValue = if (selected) SelectedRadius else CircleRadius,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    )
    val shape = RoundedCornerShape(corner)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(CircleSize)
                .then(
                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
                    else Modifier
                )
                .padding(if (selected) 5.dp else 0.dp)
                .clip(shape)
        ) {
            Quadrants(light.primary, light.primaryContainer, dark.secondaryContainer)
            SelectedCheck(selected)
        }
        Text(
            themeLabelText(themeColor),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

/** Half, quarter, quarter fill starting at the top and going clockwise. */
@Composable
private fun Quadrants(first: Color, second: Color, third: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(CircleSize)) {
        drawArc(first, -90f, 180f, true)
        drawArc(second, 90f, 90f, true)
        drawArc(third, 180f, 90f, true)
    }
}

@Composable
private fun SelectedCheck(selected: Boolean) {
    AnimatedVisibility(
        visible = selected,
        enter = scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        Icon(Icons.Default.Check, null, tint = Color.White)
    }
}
