package com.programmersbox.anime.shared.episodeload

import androidx.compose.runtime.Composable

// Compose's Dialog here is a focusable layer with no pass-through; the host's failsafe timer bounds how long it stays.
@Composable
internal actual fun PlainOverlayWindow(passThrough: Boolean) = Unit
