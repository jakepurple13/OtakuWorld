package com.programmersbox.anime.shared.link

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Over a real connection to a stand-in for the TV. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class SetupSenderTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    private val finder = FakeFinder()
    private val link = TvLink(tvs, finder, scope, { "Pixel 9" }, retryAfter = listOf(1.milliseconds), localAddress = { it })
    private val tv = TestTv(scope)
    private val folder by lazy { File(temporary.root, "setup") }

    private val sync = LinkSync("https://project.supabase.co", "key", 1, 2, 3, 4, "me@example.com", password = "")
    private var contents = SetupContents(
        extensions = listOf(LinkExtension("com.example.hoshi", "Hoshi")),
        repos = listOf("https://repo.example"),
        continueWatching = listOf(row(1)),
        favorites = 1,
        lists = 2,
        notes = 3,
        episodes = 4,
        account = sync,
    )

    /** An entry for each key, as the real backup. */
    private var backup: suspend (File, Set<String>) -> Unit = { file, keys ->
        ZipOutputStream(file.outputStream()).use { zip ->
            keys.forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write("[]".toByteArray())
            }
        }
    }

    private val phone = object : PhoneContents {
        override suspend fun read() = contents
        override suspend fun backup(file: File, keys: Set<String>) = this@SetupSenderTest.backup(file, keys)
    }

    private fun row(n: Int, episodeUrl: String = "episode$n") =
        ContinueRow("show$n", "source", "Hidden title $n", "image", episodeUrl, "Episode", 1, 2, time = 1_000L - n)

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

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) {
        link.setForeground(true)
        link.status.first { it is LinkStatus.Connected }
        withTimeout(60.seconds, block)
    }

    private fun sender(patience: Duration = 30.seconds, patienceWithUser: Duration = 30.seconds) =
        SetupSender(link, phone, folder, scope, patience, patienceWithUser)

    private suspend fun say(message: LinkMessage) = tv.phones.first { it.isNotEmpty() }.last().send(message)

    private fun progress(status: SetupStatus, isOver: Boolean = false) =
        SetupProgress(listOf(SetupStep(SetupKind.Backup, status)), isOver, setup)

    private suspend fun offer() = assertIs<SetupStart>(tv.received.receive()).offer.also { setup = it.id }

    /** The ID of the last offer. */
    private var setup = 0L

    /** All that follows the offer. */
    private suspend fun data(): List<ByteArray> = buildList {
        while (true) when (val message = tv.received.receive()) {
            is SetupData -> add(message.bytes)
            is SetupEnd -> return@buildList
            else -> error("$message")
        }
    }

    private fun List<ByteArray>.joined() = ByteArrayOutputStream().also { out -> forEach(out::write) }.toByteArray()

    private suspend inline fun <reified T : SendPhase> SetupSender.until(): T = state.first { it?.phase is T }!!.phase as T

    @Test
    fun only_what_was_chosen() = test {
        val choices = listOf(
            SetupPart.entries.toSet(),
            setOf(SetupPart.Extensions),
            setOf(SetupPart.Library),
            setOf(SetupPart.History),
            setOf(SetupPart.Sync),
        )
        for (parts in choices) {
            val sender = sender()
            sender.send(tv.linked, parts, password = "secret")
            val offer = offer()
            say(progress(SetupStatus.Waiting))
            val sent = data().joined()
            val entries = ZipInputStream(sent.inputStream()).use { zip -> generateSequence { zip.nextEntry?.name }.toSet() }

            assertEquals(setupKeys(parts), entries, "$parts")
            assertEquals(setupKeys(parts), offer.backupKeys)
            assertEquals(sent.size.toLong(), offer.backupBytes)
            assertEquals(if (SetupPart.Extensions in parts) contents.extensions else emptyList(), offer.extensions)
            assertEquals(if (SetupPart.Extensions in parts) contents.repos else emptyList(), offer.repos)
            assertEquals(if (SetupPart.History in parts) contents.continueWatching else emptyList(), offer.continueWatching)
            assertEquals(sync.copy(password = "secret").takeIf { SetupPart.Sync in parts }, offer.sync)
            say(progress(SetupStatus.Done, isOver = true))
            sender.until<SendPhase.Over>()
        }
    }

    @Test
    fun a_big_backup_arrives_whole() = test {
        val big = Random(1).nextBytes(5_000_000)
        backup = { file, _ -> file.writeBytes(big) }
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        assertEquals(5_000_000, offer().backupBytes)
        say(progress(SetupStatus.Waiting))
        val pieces = data()
        assertContentEquals(big, pieces.joined())
        // Read one by one from the file, so more of it is never in memory
        assertTrue(pieces.dropLast(1).all { it.size == SetupData.MAX_BYTES })
        sender.until<SendPhase.Working>()
        say(progress(SetupStatus.Done, isOver = true))
        assertEquals(SetupStatus.Done, sender.until<SendPhase.Over>().steps.single().status)
        assertEquals(emptyList(), folder.list().orEmpty().toList())
    }

    @Test
    fun nothing_is_sent_before_the_tv_agrees() = test {
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(SetupRefused(LinkRefusal.Busy))
        assertEquals("The TV is busy. Try again in a moment.", sender.until<SendPhase.Failed>().message)
        assertTrue(tv.received.tryReceive().isFailure)
        assertEquals(emptyList(), folder.list().orEmpty().toList())
    }

    // The TV tells it again to a phone that comes back
    @Test
    fun how_the_last_setup_ended_is_not_how_this_one_ends() = test {
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        val last = progress(SetupStatus.Failed, isOver = true)
        say(last)
        sender.until<SendPhase.Over>()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(last)
        say(progress(SetupStatus.Waiting))
        data()
        say(last)
        say(progress(SetupStatus.Done, isOver = true))
        sender.state.first { (it?.phase as? SendPhase.Over)?.steps?.single()?.status == SetupStatus.Done }
    }

    @Test
    fun a_tv_that_gives_up_stops_the_sending() = test {
        backup = { file, _ -> file.writeBytes(ByteArray(1_000_000)) }
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(SetupProgress(listOf(SetupStep(SetupKind.Backup, SetupStatus.Failed, "There isn't enough space on the TV.")), isOver = true, id = setup))
        val over = sender.until<SendPhase.Over>()
        assertEquals("There isn't enough space on the TV.", over.steps.single().detail)
        assertTrue(tv.received.tryReceive().isFailure)
    }

    // Such a TV skips the message without a word
    @Test
    fun a_tv_that_does_not_know_setups() = test {
        val sender = sender(patience = 300.milliseconds)
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        assertEquals(
            "The TV doesn't answer. Update AnimeWorld on the TV and try again.",
            sender.until<SendPhase.Failed>().message,
        )
    }

    @Test
    fun a_tv_that_falls_silent() = test {
        val sender = sender(patience = 5.seconds)
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        assertEquals("The TV doesn't answer anymore. Look there how far it is.", sender.until<SendPhase.Failed>().message)
    }

    @Test
    fun the_connection_ends_before_everything_is_sent() = test {
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        tv.phones.value.last().close()
        assertEquals("The connection to the TV ended. Try again.", sender.until<SendPhase.Failed>().message)
        assertEquals(emptyList(), folder.list().orEmpty().toList())
    }

    // The TV has everything then, and goes on by itself
    @Test
    fun a_lost_connection_after_the_end_is_waited_for() = test {
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        sender.until<SendPhase.Working>()
        val before = tv.phones.value.last()
        before.close()
        val after = tv.phones.first { phones -> phones.any { it !== before } }.last { it !== before }
        after.send(progress(SetupStatus.Done, isOver = true))
        sender.until<SendPhase.Over>()
    }

    private fun needsPassword() =
        SetupProgress(listOf(SetupStep(SetupKind.Sync, SetupStatus.NeedsYou, "Wrong email or password")), id = setup)

    /** Up to where the TV asks for the password again. */
    private suspend fun SetupSender.sendWithWrongPassword() {
        send(tv.linked, setOf(SetupPart.Library, SetupPart.Sync), password = "wrong")
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        say(needsPassword())
        state.first { state -> (state?.phase as? SendPhase.Working)?.steps?.any { it.status == SetupStatus.NeedsYou } == true }
    }

    @Test
    fun a_new_password_goes_without_the_backup() = test {
        val sender = sender()
        sender.sendWithWrongPassword()
        assertTrue(sender.sendPassword("right"))
        assertEquals(SetupPassword("right", setup), tv.received.receive())
        say(progress(SetupStatus.Done, isOver = true))
        sender.until<SendPhase.Over>()
        assertTrue(tv.received.tryReceive().isFailure)
    }

    @Test
    fun a_password_goes_only_to_a_tv_that_asks() = test {
        val sender = sender()
        assertFalse(sender.sendPassword("right"))
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        sender.until<SendPhase.Working>()
        assertFalse(sender.sendPassword("right"))
        say(progress(SetupStatus.Done, isOver = true))
        sender.until<SendPhase.Over>()
        assertFalse(sender.sendPassword("right"))
        assertTrue(tv.received.tryReceive().isFailure)
    }

    // Android's install prompt covers the TV's app, which stops the link until the user has answered it
    @Test
    fun a_tv_that_waits_for_its_user_can_be_gone_for_longer() = test {
        val sender = sender(patience = 2.seconds)
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        say(progress(SetupStatus.NeedsYou))
        sender.state.first { (it?.phase as? SendPhase.Working)?.steps?.isNotEmpty() == true }
        assertNull(withTimeoutOrNull(3.seconds) { sender.until<SendPhase.Failed>() })
        say(progress(SetupStatus.Done, isOver = true))
        sender.until<SendPhase.Over>()
    }

    @Test
    fun a_user_who_never_comes() = test {
        val sender = sender(patience = 5.seconds, patienceWithUser = 300.milliseconds)
        sender.sendWithWrongPassword()
        assertEquals("The TV doesn't answer anymore. Look there how far it is.", sender.until<SendPhase.Failed>().message)
    }

    @Test
    fun a_connection_that_does_not_come_back() = test {
        val sender = sender(patience = 5.seconds)
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        tv.stop()
        link.setForeground(false)
        assertEquals(
            "The connection to the TV ended. Look there how far it is.",
            sender.until<SendPhase.Failed>().message,
        )
    }

    @Test
    fun another_tv_does_not_get_it() = test {
        val sender = sender()
        sender.send(LinkedTv("bedroom", "Bedroom", "token", "secret"), setOf(SetupPart.Library))
        assertEquals("The connection to the TV ended. Try again.", sender.until<SendPhase.Failed>().message)
        assertTrue(tv.received.tryReceive().isFailure)
    }

    // It can be another TV by then, and the offer holds a password
    @Test
    fun a_new_connection_does_not_get_the_offer() = test {
        val before = link.status.value
        backup = { file, _ ->
            file.writeText("backup")
            tv.phones.value.last().close()
            link.status.first { it is LinkStatus.Connected && it !== before }
        }
        val sender = sender()
        sender.send(tv.linked, SetupPart.entries.toSet(), password = "secret")
        assertEquals("The connection to the TV ended. Try again.", sender.until<SendPhase.Failed>().message)
        assertTrue(tv.received.tryReceive().isFailure)
    }

    @Test
    fun a_backup_that_fails() = test {
        backup = { file, _ ->
            file.writeText("half")
            error("Hidden title")
        }
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        assertEquals("Couldn't read what is on this phone.", sender.until<SendPhase.Failed>().message)
        assertEquals(emptyList(), folder.list().orEmpty().toList())
        assertFalse(ShadowLog.getLogs().any { "Hidden" in it.msg.orEmpty() || "Hidden" in it.throwable?.message.orEmpty() })
    }

    @Test
    fun what_a_crash_left_is_deleted() = test {
        folder.mkdirs()
        File(folder, "old.zip").writeText("private")
        sender()
        while (folder.exists()) yield()
    }

    @Test
    fun no_password_no_sync() = test {
        val sender = sender()
        sender.send(tv.linked, SetupPart.entries.toSet(), password = "")
        assertNull(sender.state.value)
    }

    // Signed out while the sheet was open
    @Test
    fun without_the_account_it_ends() = test {
        contents = contents.copy(account = null)
        val sender = sender()
        sender.send(tv.linked, SetupPart.entries.toSet(), password = "secret")
        assertEquals(
            "This phone isn't signed in to sync anymore. Try again without your sync account.",
            sender.until<SendPhase.Failed>().message,
        )
        assertTrue(tv.received.tryReceive().isFailure)
        assertEquals(emptyList(), folder.list().orEmpty().toList())
    }

    @Test
    fun the_end_stays_the_end() = test {
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        offer()
        say(progress(SetupStatus.Waiting))
        data()
        say(progress(SetupStatus.Done, isOver = true))
        val over = sender.until<SendPhase.Over>()
        val heard = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
        say(progress(SetupStatus.Running))
        heard.await()
        assertSame(over, sender.state.value?.phase)
    }

    @Test
    fun the_password_is_not_logged() = test {
        val sender = sender()
        sender.send(tv.linked, SetupPart.entries.toSet(), password = "hidden-password")
        assertEquals("hidden-password", offer().sync?.password)
        say(progress(SetupStatus.Done, isOver = true))
        sender.until<SendPhase.Over>()
        assertFalse(ShadowLog.getLogs().any { "hidden-password" in it.msg.orEmpty() })
    }

    // The sheet can be closed and opened again meanwhile
    @Test
    fun one_at_a_time() = test {
        val done = CompletableDeferred<Unit>()
        var backups = 0
        backup = { file, _ ->
            backups++
            file.writeText("backup")
            done.await()
        }
        val sender = sender()
        sender.send(tv.linked, setOf(SetupPart.Library))
        sender.send(tv.linked, setOf(SetupPart.History))
        sender.forget()
        sender.until<SendPhase.Preparing>()
        done.complete(Unit)
        assertEquals(setupKeys(setOf(SetupPart.Library)), offer().backupKeys)
        say(progress(SetupStatus.Done, isOver = true))
        sender.until<SendPhase.Over>()
        assertEquals(1, backups)
        sender.forget()
        assertNull(sender.state.value)
    }

    @Test
    fun the_offer_always_fits_a_message() = test {
        contents = contents.copy(
            continueWatching = listOf(row(0, episodeUrl = "https://" + "x".repeat(200_000))) + (1..50).map { row(it, "e".repeat(4_000)) },
        )
        sender().send(tv.linked, setOf(SetupPart.History))
        val rows = offer().continueWatching
        assertTrue(rows.size in 10..49, "${rows.size}")
        // The newest ones, without the one that would take the place of all others
        assertEquals((1..rows.size).map { "show$it" }, rows.map { it.itemUrl })
        assertFalse(rows.any { it.itemUrl == "show0" })
    }

    @Test
    fun a_scope_that_ends_deletes_the_file() = test {
        val own = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val isWritten = CompletableDeferred<Unit>()
        backup = { file, _ ->
            file.writeText("private")
            isWritten.complete(Unit)
            awaitCancellation()
        }
        SetupSender(link, phone, folder, own).send(tv.linked, setOf(SetupPart.Library))
        isWritten.await()
        own.coroutineContext[kotlinx.coroutines.Job]!!.let {
            it.cancel()
            it.join()
        }
        assertEquals(emptyList(), folder.list().orEmpty().toList())
    }
}
