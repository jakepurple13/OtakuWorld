package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** App-provided content at the end of the desktop tab toolbar (before the update chip). Bind each one in Koin. */
fun interface ToolbarExtra {
    @Composable
    fun Content(modifier: Modifier)
}
