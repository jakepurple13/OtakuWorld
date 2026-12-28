package com.programmersbox.sharedcomponents.components

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun changingTheStateShowsAndHidesTheStatusBar() = runTest {
        val repository = ChangingSettingsRepository()
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext)
        val running = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(NoNodes, recomposer)
        lateinit var state: MutableState<Boolean>
        fun change(visible: Boolean) {
            state.value = visible
            Snapshot.sendApplyNotifications()
            runCurrent()
            clock.sendFrame(0)
            runCurrent()
        }

        composition.setContent { state = rememberSystemBarsState(defaultValue = true, repository) }
        runCurrent()
        assertTrue(repository.showInsets.value)

        change(visible = false)
        assertFalse(repository.showInsets.value)
        change(visible = true)
        assertTrue(repository.showInsets.value)

        composition.dispose()
        recomposer.cancel()
        running.join()
    }
}
