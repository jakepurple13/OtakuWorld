package com.programmersbox.kmpuiviews

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layoutId
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals

private object NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

class ZoomOverlayTest {
    // Covers put it last, after their size and click handling.
    @Test
    fun zoomOverlayKeepsTheModifiersBeforeIt() {
        val before = Modifier.layoutId("cover")
        var after: Modifier? = null

        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(NoNodes, recomposer)
        composition.setContent { after = before.zoomOverlay() }
        composition.dispose()
        recomposer.cancel()

        assertEquals<Modifier?>(before, after)
    }
}
