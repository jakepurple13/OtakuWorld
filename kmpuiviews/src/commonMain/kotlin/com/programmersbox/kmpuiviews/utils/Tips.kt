package com.programmersbox.kmpuiviews.utils

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwipeRight
import androidx.compose.material.icons.filled.SwipeVertical
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

enum class TipGesture(val icon: ImageVector) {
    Hold(Icons.Outlined.BackHand),
    Tap(Icons.Default.TouchApp),
    Swipe(Icons.Default.SwipeRight),
    Drag(Icons.Default.SwipeVertical),
}

/**
 * A hidden gesture worth teaching. A [demo] adds a "Try" button that opens a practice view;
 * the demo calls its `onDone` once the user has done the gesture.
 */
class Tip(
    val title: String,
    val description: String,
    val gesture: TipGesture,
    val demo: (@Composable (onDone: () -> Unit) -> Unit)? = null,
)

class TipsScope {
    internal val tips = mutableListOf<Tip>()

    fun tip(
        title: String,
        description: String,
        gesture: TipGesture,
        demo: (@Composable (onDone: () -> Unit) -> Unit)? = null,
    ) {
        tips += Tip(title, description, gesture, demo)
    }
}

fun buildTips(block: TipsScope.() -> Unit): List<Tip> = TipsScope().apply(block).tips.toList()
