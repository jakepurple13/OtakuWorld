package com.programmersbox.animeworldtv.data

import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.programmersbox.anime.shared.link.BackupData
import com.programmersbox.anime.shared.link.BackupEnd
import com.programmersbox.anime.shared.link.BackupFromTv
import com.programmersbox.anime.shared.link.BackupFromTvDialog
import com.programmersbox.anime.shared.link.BackupReply
import com.programmersbox.anime.shared.link.BackupStart
import com.programmersbox.anime.shared.link.BackupStatus
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The real link between a TV and a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PhoneBackupsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val temporary = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val server = LinkServer(phones, "Living room")
    private val store = TestPreferences()
    private val tvs = LinkedTvs({ store })
    private val open = MutableStateFlow(emptyList<OpenTv>())
    private val link = TvLink(tvs, object : TvFinder { override val open = this@PhoneBackupsTest.open }, scope, { "Pixel 9" }, localAddress = { it })
    private val notifier = DefaultInAppNotifier()

    // Many more pieces than the TV keeps for a phone
    private val bytes = ByteArray(BackupData.MAX_BYTES * 200 + 17) { (it % 251).toByte() }
    private val file by lazy { File(temporary.root, "made").apply { writeBytes(bytes) } }

    @Before
    fun setUp() = runBlocking {
        server.start("127.0.0.1")
        link.setForeground(true)
        link.pair(server.invite()!!).getOrThrow()
        open.value = listOf(OpenTv(server.tvId!!, "Living room", "127.0.0.1", server.port!!))
        untilLoggedIn(link)
    }

    /** Until the TV has heard something over the login of [link]. Before that, the connection that linked it can still come or go. */
    private suspend fun untilLoggedIn(link: TvLink) = coroutineScope {
        link.status.first { it is LinkStatus.Connected }
        val heard = async(start = CoroutineStart.UNDISPATCHED) { server.messages.first() }
        assertTrue(link.send(Control(LinkAction.Stop)))
        heard.await()
        Unit
    }

    @After
    fun tearDown() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        server.stop()
    }

    private fun receiver() = BackupFromTv(link, File(temporary.root, "backup"), scope)
    private fun sender(patience: Duration = 30.seconds, patienceWithUser: Duration = 30.seconds) = PhoneBackups(server, phones, patience, patienceWithUser)
    private fun PhoneBackups.sendAsync(to: BackupPlace.Phone, name: String = "animeworld-tv-2026-12-26.zip"): Deferred<Result<Unit>> =
        scope.async { runCatching { send(file, name, to) } }

    private fun <T> run(block: suspend () -> T): T = runBlocking(Dispatchers.Default) { withTimeout(60.seconds) { block() } }
    private suspend fun PhoneBackups.phone() = phones.first { it.isNotEmpty() }.single()

    @Test
    fun a_backup_gets_to_the_phone() = run {
        val receiver = receiver()
        val sender = sender()
        val phone = sender.phone()
        assertEquals("Pixel 9", phone.name)
        val sending = sender.sendAsync(phone)
        val asked = receiver.state.first { it != null }!!
        assertEquals("animeworld-tv-2026-12-26", asked.name)
        // The picker is another app
        link.setForeground(false)
        server.connected.first { it.isEmpty() }
        link.setForeground(true)
        val out = ByteArrayOutputStream()
        assertTrue(receiver.save { out })
        sending.await().getOrThrow()
        assertArrayEquals(bytes, out.toByteArray())

        // A phone that isn't connected isn't there
        link.setForeground(false)
        assertEquals(emptyList<BackupPlace.Phone>(), sender.phones.first { it.isEmpty() })
    }

    @Test
    fun the_phone_leaves_or_says_nothing() = run {
        // Nobody listens on the phone
        assertEquals("The phone doesn't answer", sender(patience = 100.milliseconds).let { it.sendAsync(it.phone()) }.await().exceptionOrNull()?.message)

        val sender = sender(patienceWithUser = 100.milliseconds)
        val phone = sender.phone()
        val receiver = receiver()
        val problem = sender.sendAsync(phone).await().exceptionOrNull()
        assertTrue(problem is BackupException && "Nobody answered on the phone" in problem.message)
        receiver.decline()
        receiver.state.first { it == null }

        link.setForeground(false)
        sender.phones.first { it.isEmpty() }
        assertEquals("The phone isn't connected", sender.sendAsync(phone).await().exceptionOrNull()?.message)
    }

    // The phone's ID is no secret, so a computer can come under it
    @Test
    fun a_backup_ends_when_a_computer_takes_the_phones_place() = run {
        val sender = sender()
        val start = scope.async(start = CoroutineStart.UNDISPATCHED) { link.messages.first { it is BackupStart } as BackupStart }
        val sending = sender.sendAsync(sender.phone())
        // It takes the first pieces, and the rest waits for its next reply
        link.send(BackupReply(start.await().id, BackupStatus.Receiving))

        val sameId = TestPreferences().also { copy -> copy.updateData { store.data.first() } }
        val computerTvs = LinkedTvs({ sameId })
        assertEquals(tvs.phoneId(), computerTvs.phoneId())
        val computer = TvLink(computerTvs, object : TvFinder { override val open = this@PhoneBackupsTest.open }, scope, { "Mac" }, localAddress = { it })
        val received = CopyOnWriteArrayList<LinkMessage>()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { computer.messages.collect { received += it } }
        server.mayAsk = { true }
        computer.match(open.value.single()) {
            server.question.filterNotNull().first().answer(link = true)
            true
        }.getOrThrow()

        val problem = sending.await().exceptionOrNull()
        assertEquals("The phone isn't connected", problem?.message)
        assertEquals(emptyList<BackupPlace.Phone>(), sender.phones.first())
        computer.setForeground(true)
        untilLoggedIn(computer)
        server.send(BackupEnd(1), tvs.phoneId())
        server.send(PlayFailed("the last one"), tvs.phoneId())
        while (received.lastOrNull() != PlayFailed("the last one")) yield()
        assertEquals(1, received.size)
    }

    @Test
    fun the_phone_asks_first() {
        val receiver = receiver()
        val sender = sender()
        val phone = run { sender.phone() }
        compose.setContent { MaterialTheme { BackupFromTvDialog(receiver, notifier) } }
        val first = sender.sendAsync(phone)
        waitFor("Save the backup of Living room?")
        compose.onNodeWithText("Don't save").performClick()
        assertEquals("Nothing was saved, because the phone said no", run { first.await().exceptionOrNull()?.message })
        compose.runUntil { !isThere("Save the backup") }

        val second = sender.sendAsync(phone)
        waitFor("Save the backup of Living room?")
        compose.onNodeWithText("Choose where").performClick()
        // Its own file picker, with the name from the TV. Nothing is saved until that answers.
        val picker = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.action)
        assertEquals("animeworld-tv-2026-12-26.zip", picker.getStringExtra(Intent.EXTRA_TITLE))
        assertTrue(second.isActive)
        // Without a choice it asks again
        shadowOf(compose.activity).receiveResult(picker, android.app.Activity.RESULT_CANCELED, null)
        waitFor("Save the backup of Living room?")
        compose.onNodeWithText("Don't save").performClick()
        run { second.await() }

        // A list is another kind of file
        sender.sendAsync(phone, "Rainy days.json")
        waitFor("Save the list “Rainy days”?")
        compose.onNodeWithText("Choose where").performClick()
        val listPicker = shadowOf(compose.activity).nextStartedActivity
        assertEquals("application/json", listPicker.type)
        assertEquals("Rainy days.json", listPicker.getStringExtra(Intent.EXTRA_TITLE))
    }

    private fun isThere(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(text: String) = compose.runUntil { isThere(text) }
}
