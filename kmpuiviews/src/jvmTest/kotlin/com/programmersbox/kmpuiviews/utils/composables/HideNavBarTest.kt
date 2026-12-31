package com.programmersbox.kmpuiviews.utils.composables

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.programmersbox.sharedcomponents.components.HideNavBarFromTransitionStart
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class HideNavBarTest {

    private class Screen : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    private val settings = ChangingSettingsRepository()
    private val koin = koinApplication { modules(module { single { settings } }) }

    /** A replaced activity stops after the new one resumed. */
    @Test
    fun the_bar_stays_hidden_when_the_old_screen_stops_after_the_new_one_starts() = runComposeUiTest {
        val old = Screen()
        val new = Screen()
        setContent {
            KoinIsolatedContext(koin) {
                listOf(old, new).forEach {
                    key(it) { CompositionLocalProvider(LocalLifecycleOwner provides it) { HideNavBarFromTransitionStart() } }
                }
            }
        }
        runOnIdle { old.lifecycle.currentState = Lifecycle.State.RESUMED }
        runOnIdle { new.lifecycle.currentState = Lifecycle.State.RESUMED }
        runOnIdle { old.lifecycle.currentState = Lifecycle.State.CREATED }
        assertFalse(settings.showNavBar.value)

        runOnIdle { new.lifecycle.currentState = Lifecycle.State.CREATED }
        assertTrue(settings.showNavBar.value)
    }
}
