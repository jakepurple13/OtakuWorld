package com.programmersbox.anime.shared.link

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class BackupFromTvTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    private val finder = FakeFinder()
    private val link = TvLink(tvs, finder, scope, "Pixel 9", retryAfter = listOf(1.milliseconds), localAddress = { it })
    private val tv = TestTv(scope)
    private val folder by lazy { File(temporary.root, "backup") }
    private var free = 1_000_000_000L

    @Before
    fun setUp() = runBlocking {
        tv.start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
    }

    @After
    fun tearDown() {
        // Its last work is to delete files, which the rule does too
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        tv.stop()
    }

    private fun receiver(patience: Duration = 30.seconds) = BackupFromTv(link, folder, scope, { free }, patience)

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            link.setForeground(true)
            link.status.first { it is LinkStatus.Connected }
            block()
        }
    }

    private suspend fun say(vararg messages: LinkMessage) {
        val phone = tv.phones.first { it.isNotEmpty() }.last()
        messages.forEach { phone.send(it) }
    }

    private suspend fun reply() = tv.received.receive() as BackupReply

    /** Sends one of 100 000 bytes, up to the question. */
    private suspend fun BackupFromTv.receiveAll(name: String = "a.zip"): ByteArray {
        val bytes = ByteArray(100_000) { it.toByte() }
        say(
            BackupStart(1, name, bytes.size.toLong()),
            BackupData(bytes.copyOf(BackupData.MAX_BYTES)), BackupData(bytes.copyOfRange(BackupData.MAX_BYTES, bytes.size)),
            BackupEnd(1),
        )
        listOf(0L, BackupData.MAX_BYTES.toLong(), bytes.size.toLong()).forEach { assertEquals(BackupReply(1, BackupStatus.Receiving, it), reply()) }
        assertEquals(BackupStatus.Asking, reply().status)
        state.first { it != null }
        return bytes
    }

    @Test
    fun it_never_saves_without_the_question() = test {
        val receiver = receiver()
        val bytes = receiver.receiveAll("../../animeworld-tv-2026-12-26.zip")
        val asked = receiver.state.value!!
        assertEquals("Living room", asked.tvName)
        assertTrue('/' !in asked.name)
        assertTrue(asked.name.endsWith("animeworld-tv-2026-12-26"))
        // Only the copy in the cache so far
        assertEquals(1, folder.listFiles()!!.size)

        val out = ByteArrayOutputStream()
        assertTrue(receiver.save { out })
        assertContentEquals(bytes, out.toByteArray())
        assertEquals(BackupStatus.Saved, reply().status)
        assertNull(receiver.state.value)
        assertTrue(folder.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun the_user_says_no() = test {
        val receiver = receiver()
        receiver.receiveAll()
        receiver.decline()
        assertEquals(BackupStatus.Declined, reply().status)
        receiver.state.first { it == null }
        assertTrue(folder.listFiles().orEmpty().isEmpty())
    }

    // Android's file picker is another app, so the link ends while it is open
    @Test
    fun the_answer_comes_after_the_picker() = test {
        val receiver = receiver()
        receiver.receiveAll()
        link.setForeground(false)
        link.status.first { it is LinkStatus.Off }
        link.setForeground(true)
        assertTrue(receiver.save { ByteArrayOutputStream() })
        assertEquals(BackupStatus.Saved, reply().status)
    }

    @Test
    fun a_place_that_cannot_be_written() = test {
        val receiver = receiver()
        receiver.receiveAll()
        assertEquals(false, receiver.save { throw IOException() })
        assertEquals(BackupStatus.Failed, reply().status)
        assertNull(receiver.state.value)
    }

    @Test
    fun what_it_does_not_take() = test {
        val receiver = receiver()
        suspend fun answer(bytes: Long, id: Long = 2): BackupStatus {
            say(BackupStart(id, "a.zip", bytes))
            return reply().also { assertEquals(id, it.id) }.status
        }
        assertEquals(BackupStatus.TooBig, answer(200_000_001))
        assertEquals(BackupStatus.TooBig, answer(-1))
        free = 1_000
        assertEquals(BackupStatus.Full, answer(100_000))
        free = 1_000_000_000L
        // More than it said, and less
        assertEquals(BackupStatus.Receiving, answer(3))
        say(BackupData(ByteArray(4)))
        assertEquals(BackupStatus.Failed, reply().status)
        assertEquals(BackupStatus.Receiving, answer(3))
        say(BackupEnd(2))
        assertEquals(BackupStatus.Failed, reply().status)
        assertNull(receiver.state.value)
        // While one is asked for
        receiver.receiveAll()
        assertEquals(BackupStatus.Busy, answer(3))
        assertEquals("a", receiver.state.value!!.name)
    }

    @Test
    fun not_in_the_background() = test {
        receiver()
        // The TV plays something for this phone
        link.keep(true)
        link.setForeground(false)
        say(BackupStart(1, "a.zip", 10))
        assertEquals(BackupStatus.Background, reply().status)
    }

    @Test
    fun a_tv_that_leaves_in_the_middle() = test {
        val receiver = receiver()
        say(BackupStart(1, "a.zip", 100_000), BackupData(ByteArray(10)))
        repeat(2) { assertEquals(BackupStatus.Receiving, reply().status) }
        link.setForeground(false)
        link.status.first { it is LinkStatus.Off }
        while (folder.listFiles().orEmpty().isNotEmpty()) kotlinx.coroutines.yield()
        link.setForeground(true)
        link.status.first { it is LinkStatus.Connected }
        // It starts over
        receiver.receiveAll()
        Unit
    }

    @Test
    fun a_tv_that_says_nothing_more() = test {
        receiver(patience = 50.milliseconds)
        say(BackupStart(1, "a.zip", 100_000))
        assertEquals(BackupStatus.Receiving, reply().status)
        assertEquals(BackupStatus.Failed, reply().status)
    }
}
