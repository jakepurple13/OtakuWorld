package com.programmersbox.anime.shared.episodeload

import androidx.compose.runtime.Composable

/**
 * Call inside a Dialog's content: turns off the platform window's dim and enter animation, where it has them.
 * [passThrough] lets touches and focus go to the app underneath, where the platform allows it.
 */
@Composable
internal expect fun PlainOverlayWindow(passThrough: Boolean = false)
