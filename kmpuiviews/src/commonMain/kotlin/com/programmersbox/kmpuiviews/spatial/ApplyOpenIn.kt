package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Asks for Full Space at launch if [saved] says so. Once only: a recreated or restored activity doesn't ask
 * again, and nothing pulls the user back out of Home Space.
 */
@Composable
fun ApplyOpenIn(controller: SpaceController, saved: suspend () -> Space = xrOpenIn::get) {
    var applied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(controller) {
        if (applied) return@LaunchedEffect
        // Read first: an activity recreated before the answer is in hasn't had its turn.
        val space = saved()
        applied = true
        if (space == Space.Full) controller.enterFullSpace()
    }
}
