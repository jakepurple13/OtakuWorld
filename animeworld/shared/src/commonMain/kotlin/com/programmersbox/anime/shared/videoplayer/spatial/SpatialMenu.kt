package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Fits beside the bar above the controls. */
private val MenuWidth = 320.dp

/** Fits between the controls' buttons and the picture, also below the largest one. */
private val MenuHeight = 232.dp

/** The surface of a menu of the player in Full Space. [content] scrolls if it is too high. */
@Composable
internal fun SpatialMenu(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.width(MenuWidth).heightIn(max = MenuHeight),
    ) {
        Box(Modifier.scrollbar(scroll, MaterialTheme.colorScheme.outline).verticalScroll(scroll)) { content() }
    }
}

/** A menu can be cut off right between two rows, where nothing else tells that there is more. */
private fun Modifier.scrollbar(scroll: ScrollState, color: Color) = drawWithContent {
    drawContent()
    // It is infinite before the first layout
    if (scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE) return@drawWithContent
    val corner = 28.dp.toPx()
    val track = size.height - corner * 2
    val thumb = Size(4.dp.toPx(), track * size.height / (size.height + scroll.maxValue))
    val top = corner + (track - thumb.height) * scroll.value / scroll.maxValue
    drawRoundRect(color, Offset(size.width - thumb.width - 4.dp.toPx(), top), thumb, CornerRadius(thumb.width / 2))
}
