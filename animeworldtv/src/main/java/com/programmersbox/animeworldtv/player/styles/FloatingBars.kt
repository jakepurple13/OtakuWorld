package com.programmersbox.animeworldtv.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.player.BarsLook
import com.programmersbox.animeworldtv.ui.TvSizes

internal val FloatingColor = Color(0xE6201E28)

/** A pill as wide as the title, and a dock. They rise a little while they fade in. */
internal val FloatingBars = BarsLook(
    slide = .33f,
    title = Modifier
        .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, top = TvSizes.SafeY)
        .background(FloatingColor, RoundedCornerShape(22.dp))
        .padding(horizontal = 24.dp, vertical = 12.dp),
    controls = Modifier
        .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, bottom = TvSizes.SafeY)
        .fillMaxWidth()
        .background(FloatingColor, RoundedCornerShape(28.dp))
        .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 14.dp),
)
