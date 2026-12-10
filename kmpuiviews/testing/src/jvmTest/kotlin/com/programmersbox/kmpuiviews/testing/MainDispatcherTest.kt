package com.programmersbox.kmpuiviews.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertTrue

class MainDispatcherTest {
    // Compose UI tests lay out on the Swing event thread. Work posted to Dispatchers.Main must run there
    // too, or Compose sees two threads touching one layout and fails at random.
    @Test
    fun mainRunsOnTheSwingEventThread() = runBlocking {
        val onEdt = withContext(Dispatchers.Main) { SwingUtilities.isEventDispatchThread() }
        assertTrue(onEdt, "Dispatchers.Main is ${Dispatchers.Main}")
    }
}
