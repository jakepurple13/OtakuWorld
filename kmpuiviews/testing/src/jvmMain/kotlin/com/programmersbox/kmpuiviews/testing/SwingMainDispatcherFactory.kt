package com.programmersbox.kmpuiviews.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.internal.MainDispatcherFactory
import kotlinx.coroutines.swing.Swing

/**
 * Makes Dispatchers.Main the Swing event thread in tests, as it was before Nucleus 3.
 *
 * Nucleus' Tao runtime registers its own Main factory (priority 100). With no Tao app running it
 * runs Main work on a "Nucleus-Tao-Main-Fallback" thread, while Compose UI tests lay out on the
 * Swing event thread. Compose then sees two threads touching one layout and fails at random
 * ("Detected multithreaded access to SnapshotStateObserver", DepthSortedSet.pop). This factory
 * outranks Tao's and only ships on test classpaths, through this module.
 */
@OptIn(InternalCoroutinesApi::class)
class SwingMainDispatcherFactory : MainDispatcherFactory {
    override val loadPriority: Int = 1_000

    override fun createDispatcher(allFactories: List<MainDispatcherFactory>): MainCoroutineDispatcher = Dispatchers.Swing
}
