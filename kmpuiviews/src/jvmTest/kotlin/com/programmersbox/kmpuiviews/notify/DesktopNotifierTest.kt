package com.programmersbox.kmpuiviews.notify

import com.programmersbox.sharedcomponents.notify.DesktopNotificationType
import com.programmersbox.sharedcomponents.notify.NucleusDesktopNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopNotifierTest {
    private val sent = CopyOnWriteArrayList<Pair<String, String>>()
    private val notifier = NucleusDesktopNotifier { t, m -> sent += t to m }

    @Test
    fun `notify forwards title and message`() {
        notifier.notify("Url Copied!")
        assertEquals(listOf("Url Copied!" to ""), sent.toList())
        notifier.notify("Failed", "boom", DesktopNotificationType.Error)
        assertEquals("Failed" to "boom", sent.last())
    }

    @Test
    fun `notify from a background thread does not throw`() {
        runBlocking { withContext(Dispatchers.IO) { notifier.notify("io") } }
        assertEquals(1, sent.count { it.first == "io" })
        thread { notifier.notify("thread") }.join()
        assertEquals(1, sent.count { it.first == "thread" })
    }

    @Test
    fun `notify swallows a send failure`() {
        NucleusDesktopNotifier { _, _ -> throw IllegalStateException("no tray") }.notify("x", "y")
    }
}
