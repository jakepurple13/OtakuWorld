package com.programmersbox.animeworldtv.player.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.player.BarsLook
import com.programmersbox.animeworldtv.ui.TvSizes

internal val ClassicColor = Color(0xD90B0A0F)

/** Full-width bars that slide in from the edges. */
internal val ClassicBars = BarsLook(
    slide = 1f,
    title = Modifier
        .fillMaxWidth()
        .background(ClassicColor)
        .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, top = TvSizes.SafeY, bottom = 16.dp),
    controls = Modifier
        .fillMaxWidth()
        .background(ClassicColor)
        .padding(start = TvSizes.SafeX, end = TvSizes.SafeX, top = 16.dp, bottom = TvSizes.SafeY),
)
