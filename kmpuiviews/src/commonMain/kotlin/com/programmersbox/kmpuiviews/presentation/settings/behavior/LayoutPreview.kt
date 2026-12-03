package com.programmersbox.kmpuiviews.presentation.settings.behavior

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.GridChoice
import com.programmersbox.datastore.MiddleMultipleActions
import com.programmersbox.datastore.MiddleNavigationAction
import com.programmersbox.kmpuiviews.presentation.components.item
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.layout_phone
import otakuworld.kmpuiviews.generated.resources.layout_tablet

/** Illustrative column counts for the preview, not the real grid math. */
internal fun previewColumns(grid: GridChoice, tablet: Boolean): Int = when (grid) {
    GridChoice.FullAdaptive -> if (tablet) 8 else 4
    GridChoice.Adaptive -> if (tablet) 6 else 3
    GridChoice.Fixed -> if (tablet) 5 else 3
}

internal fun MiddleNavigationAction.previewIcon(): ImageVector =
    item?.icon?.invoke(true) ?: Icons.Default.UnfoldLess

private const val DETAIL_FRACTION = 0.45f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LayoutPreview(
    grid: GridChoice,
    listDetail: Boolean,
    floating: Boolean,
    middle: MiddleNavigationAction,
    multiple: MiddleMultipleActions?,
    modifier: Modifier = Modifier,
) {
    var tablet by remember { mutableStateOf(false) }
    val motion = MaterialTheme.motionScheme

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            FilterChip(
                selected = !tablet,
                onClick = { tablet = false },
                label = { Text(stringResource(Res.string.layout_phone)) },
            )
            FilterChip(
                selected = tablet,
                onClick = { tablet = true },
                label = { Text(stringResource(Res.string.layout_tablet)) },
            )
        }

        val widthFraction by animateFloatAsState(
            targetValue = if (tablet) 1f else 0.46f,
            animationSpec = motion.defaultSpatialSpec(),
        )
        val screenShape = RoundedCornerShape(18.dp)
        val columns = previewColumns(grid, tablet)
        val detailFraction by animateFloatAsState(
            targetValue = if (tablet && listDetail) DETAIL_FRACTION else 0f,
            animationSpec = motion.defaultSpatialSpec(),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth(widthFraction)
                .height(230.dp)
                .clip(screenShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(3.dp, MaterialTheme.colorScheme.surfaceContainerHighest, screenShape),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 52.dp),
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    userScrollEnabled = false,
                    modifier = Modifier.weight(1f - detailFraction),
                ) {
                    items((0 until columns * 3).toList(), key = { it }) { index ->
                        Box(
                            Modifier
                                .animateItem()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    when {
                                        index % 4 == 2 -> MaterialTheme.colorScheme.surfaceContainerHighest
                                        index % 3 == 1 -> MaterialTheme.colorScheme.secondaryContainer
                                        else -> MaterialTheme.colorScheme.primaryContainer
                                    }
                                )
                        )
                    }
                }
                if (detailFraction > 0.001f) {
                    Spacer(Modifier.width(6.dp * (detailFraction / DETAIL_FRACTION)))
                    Box(
                        Modifier
                            .weight(detailFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                }
            }

            PreviewNavBar(
                floating = floating,
                middle = middle,
                multiple = multiple,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewNavBar(
    floating: Boolean,
    middle: MiddleNavigationAction,
    multiple: MiddleMultipleActions?,
    modifier: Modifier = Modifier,
) {
    val spatial = spring<Dp>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
    val horizontal by animateDpAsState(if (floating) 36.dp else 0.dp, spatial)
    val bottom by animateDpAsState(if (floating) 8.dp else 0.dp, spatial)
    val corner by animateDpAsState(if (floating) 20.dp else 0.dp, spatial)
    val height by animateDpAsState(if (floating) 40.dp else 46.dp, spatial)
    val container by animateColorAsState(
        if (floating) MaterialTheme.colorScheme.surfaceContainerHighest
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    val iconTint = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(start = horizontal.coerceAtLeast(0.dp), end = horizontal.coerceAtLeast(0.dp), bottom = bottom.coerceAtLeast(0.dp))
            .fillMaxWidth()
            .height(height.coerceAtLeast(0.dp))
            .shadow(if (floating) 4.dp else 0.dp, shape)
            .clip(shape)
            .background(container),
    ) {
        Icon(Icons.Default.Schedule, null, tint = iconTint, modifier = Modifier.size(18.dp))
        Icon(Icons.Default.Favorite, null, tint = iconTint, modifier = Modifier.size(18.dp))
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .animateContentSize()
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 10.dp),
        ) {
            val onPrimary = MaterialTheme.colorScheme.onPrimaryContainer
            if (middle == MiddleNavigationAction.Multiple && multiple != null) {
                Icon(multiple.startAction.previewIcon(), null, tint = onPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Icon(multiple.endAction.previewIcon(), null, tint = onPrimary, modifier = Modifier.size(18.dp))
            } else {
                Icon(middle.previewIcon(), null, tint = onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Icon(Icons.Default.Notifications, null, tint = iconTint, modifier = Modifier.size(18.dp))
        Icon(Icons.Default.Settings, null, tint = iconTint, modifier = Modifier.size(18.dp))
    }
}
