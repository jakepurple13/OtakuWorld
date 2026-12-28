package com.programmersbox.sharedcomponents.components

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private object NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun onClear() = Unit
}

class SystemBarsStateTest {
    @Test
    fun aScreenHidesTheStatusBarOnlyWhileItIsShown() {
        val repository = ChangingSettingsRepository()
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(NoNodes, recomposer)

        composition.setContent { rememberSystemBarsState(defaultValue = false, repository) }
        assertFalse(repository.showInsets.value)

        composition.dispose()
        recomposer.cancel()
        assertTrue(repository.showInsets.value)
    }
}
