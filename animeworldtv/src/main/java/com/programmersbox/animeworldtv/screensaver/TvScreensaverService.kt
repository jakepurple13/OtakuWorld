package com.programmersbox.animeworldtv.screensaver

import android.service.dreams.DreamService
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** The screensaver, in place of the phone's. Android can start it without the app ever having been opened. */
class TvScreensaverService : DreamService() {
    private var owner: ScreensaverOwner? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Then every key ends it, and none gets here
        isInteractive = false
        isFullscreen = true

        val owner = ScreensaverOwner().also { owner = it }
        setContentView(
            ComposeView(this).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent { TvScreensaver() }
            }
        )
    }

    override fun onDetachedFromWindow() {
        end()
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        end()
        super.onDestroy()
    }

    private fun end() {
        owner?.end()
        owner = null
    }
}

/** What Compose expects of an activity, for as long as the screensaver is on the screen. */
private class ScreensaverOwner : SavedStateRegistryOwner, ViewModelStoreOwner {
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle
        field = LifecycleRegistry(this)
    override val savedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    init {
        savedState.performRestore(null)
        lifecycle.currentState = Lifecycle.State.RESUMED
    }

    fun end() {
        lifecycle.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
