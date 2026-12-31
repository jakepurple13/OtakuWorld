package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize

/** One registration of panels. The instance lasts as long as the registration, so it can key what is drawn. */
@Stable
class PanelRequest(main: DpSize, start: SlotContent?, end: SlotContent?, sideWidth: Dp, lowered: Dp) {
    var main by mutableStateOf(main)
        internal set
    var start by mutableStateOf(start)
        internal set
    var end by mutableStateOf(end)
        internal set
    var sideWidth by mutableStateOf(sideWidth)
        internal set
    var lowered by mutableStateOf(lowered)
        internal set
}

/**
 * Registered content and the locals of the screen it came from. Lasts as long as the screen keeps passing content: a side
 * that goes null and comes back gets a new instance.
 */
@Stable
class SlotContent(locals: CompositionLocalContext, content: @Composable () -> Unit) {
    var locals by mutableStateOf(locals)
        internal set
    var content by mutableStateOf(content)
        internal set
}

/** An open episode. */
@Stable
internal class WatchRequest(isPlaying: Boolean) {
    var isPlaying by mutableStateOf(isPlaying)
}

/** What screens have registered, in the order they registered. */
@Stable
class SpatialSlots {
    internal val panelRequests = mutableStateListOf<PanelRequest>()
    internal val bars = SpatialEdge.entries.associateWith { mutableStateListOf<SlotContent>() }

    internal val watchRequests = mutableStateListOf<WatchRequest>()

    /** Whether the open episode plays, or null without one. */
    val isPlaying: Boolean? get() = watchRequests.lastOrNull()?.isPlaying

    val panels: PanelRequest? get() = panelRequests.lastOrNull()

    fun bar(edge: SpatialEdge): SlotContent? = bars.getValue(edge).lastOrNull()
}

class RegisteringSpatialLayout(private val slots: SpatialSlots) : SpatialLayout {

    @Composable
    override fun FloatingBar(edge: SpatialEdge, content: @Composable () -> Unit) {
        Register(slots.bars.getValue(edge), rememberSlot(content))
    }

    @Composable
    override fun Panels(
        main: DpSize,
        start: (@Composable () -> Unit)?,
        end: (@Composable () -> Unit)?,
        sideWidth: Dp,
        lowered: Dp,
    ) {
        val startSlot = start?.let { rememberSlot(it) }
        val endSlot = end?.let { rememberSlot(it) }
        val request = remember(slots) { PanelRequest(main, startSlot, endSlot, sideWidth, lowered) }
        request.main = main
        request.start = startSlot
        request.end = endSlot
        request.sideWidth = sideWidth
        request.lowered = lowered
        Register(slots.panelRequests, request)
    }

    @Composable
    override fun Watching(isPlaying: Boolean) {
        val request = remember(slots) { WatchRequest(isPlaying) }
        request.isPlaying = isPlaying
        Register(slots.watchRequests, request)
    }

    @Composable
    private fun rememberSlot(content: @Composable () -> Unit): SlotContent {
        val locals = currentCompositionLocalContext
        return remember(slots) { SlotContent(locals, content) }.also {
            it.locals = locals
            it.content = content
        }
    }

    // Updates change the holder in place, so only entering the composition moves a registration to the top.
    @Composable
    private fun <T> Register(registrations: SnapshotStateList<T>, registration: T) {
        DisposableEffect(registrations, registration) {
            registrations.add(registration)
            onDispose { registrations.remove(registration) }
        }
    }
}
