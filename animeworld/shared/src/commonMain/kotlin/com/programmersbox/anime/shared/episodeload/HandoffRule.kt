package com.programmersbox.anime.shared.episodeload

/**
 * Whether the Android player, having drawn a frame, may end the loading overlay's hand-off.
 *
 * The player requests landscape. On a phone the overlay must cover the portrait frames until the window has rotated:
 * wait for landscape. Where no rotation comes, finish anyway: on XR devices, where the player doesn't ask for one, in
 * multi-window, and on large screens (smallest width >= 600dp, e.g. tablets, unfolded foldables, desktop windowing;
 * Android 16+ ignores orientation requests there).
 */
internal fun shouldFinishHandoff(
    isLandscape: Boolean,
    inMultiWindow: Boolean,
    smallestWidthDp: Int,
    isXrDevice: Boolean = false,
): Boolean = isLandscape || inMultiWindow || smallestWidthDp >= 600 || isXrDevice
