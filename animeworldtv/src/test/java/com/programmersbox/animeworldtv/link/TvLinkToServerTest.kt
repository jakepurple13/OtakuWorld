package com.programmersbox.animeworldtv.link

import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkException
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.animeworldtv.data.BackupPlace
import com.programmersbox.animeworldtv.data.PhoneBackups
import com.programmersbox.animeworldtv.player.TestPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

/** The phone's side and the TV's side as they are in the two apps. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class TvLinkToServerTest {

    private val phones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val server = LinkServer(phones, "Living room")
    private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
    private val found = MutableStateFlow(emptyList<OpenTv>())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val link = TvLink(tvs, object : TvFinder { override val open = found }, scope, { "Pixel 9" }, localAddress = { it })

    @After
    fun tearDown() {
        scope.cancel()
        server.stop()
    }

    private suspend fun talk(maySetUp: Boolean) = coroutineScope {
        link.status.first { it is LinkStatus.Connected }
        server.connected.first { it == setOf(tvs.phoneId()) }
        val atTv = async(start = CoroutineStart.UNDISPATCHED) { server.messages.first() }
        // The TV skips what this device may not send
        assertTrue(link.send(SetupEnd))
        assertTrue(link.send(Control(LinkAction.Stop)))
        assertEquals(if (maySetUp) SetupEnd else Control(LinkAction.Stop), atTv.await().message)
        val backups = PhoneBackups(server, phones)
        if (maySetUp) backups.phones.first { it.isNotEmpty() } else assertEquals(emptyList<BackupPlace.Phone>(), backups.phones.first())
        val atPhone = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
        server.send(PlayFailed("no"))
        assertEquals(PlayFailed("no"), atPhone.await())
    }

    /** The TV's app is closed and opened. */
    private suspend fun reopenTv() {
        server.stop()
        link.status.first { it is LinkStatus.Lost }
        server.start("127.0.0.1")
        found.value = listOf(openTv("Living room (2)"))
    }

    private fun openTv(name: String = "Living room") = OpenTv(server.tvId!!, name, "127.0.0.1", server.port!!)

    /** Compares the numbers, with the answers of both users. The one at the TV is the first. */
    private suspend fun match(atTv: Boolean, atComputer: Boolean, announcedId: String? = null): Result<LinkedTv> {
        server.mayAsk = { true }
        server.start("127.0.0.1")
        link.setForeground(true)
        return link.match(openTv().run { copy(deviceId = announcedId ?: deviceId) }) { number ->
            val question = server.question.filterNotNull().first()
            assertEquals(question.number, number)
            assertEquals("Pixel 9", question.name)
            question.answer(atTv)
            atComputer
        }
    }

    private suspend fun assertNothingSaved() {
        // The TV has made up its mind then
        server.question.first { it == null }
        assertEquals(emptyList<LinkedPhone>(), phones.phones.first())
        assertEquals(emptyList<LinkedTv>(), tvs.tvs.first())
        assertEquals(emptySet<String>(), server.connected.value)
    }

    @Test
    fun a_computer_is_linked_once_both_say_yes() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            val tv = match(atTv = true, atComputer = true).getOrThrow()
            assertEquals(server.tvId, tv.deviceId)
            assertEquals(tv, tvs.tvs.first().single())
            assertEquals(tvs.phoneId(), phones.phones.first().single().id)
            // Its login says that it takes backups, as a changed desktop app could
            talk(maySetUp = false)
            // It logs in with what both have stored
            reopenTv()
            talk(maySetUp = false)
        }
        Unit
    }

    // Anybody can announce this TV's address under an ID of their own
    @Test
    fun a_computer_saves_the_id_that_the_tv_says() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            val tv = match(atTv = true, atComputer = true, announcedId = "announced").getOrThrow()
            assertEquals(server.tvId, tv.deviceId)
            assertEquals(tv, tvs.tvs.first().single())
            talk(maySetUp = false)
            reopenTv()
            talk(maySetUp = false)
        }
        Unit
    }

    @Test
    fun nothing_is_saved_when_the_computer_says_no() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            assertTrue(match(atTv = true, atComputer = false).exceptionOrNull() is LinkException)
            assertNothingSaved()
        }
    }

    @Test
    fun nothing_is_saved_when_the_tv_says_no() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            assertTrue(match(atTv = false, atComputer = true).exceptionOrNull() is LinkException)
            assertNothingSaved()
        }
    }

    @Test
    fun a_phone_pairs_talks_and_comes_back() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            server.start("127.0.0.1")
            link.setForeground(true)
            val tv = link.pair(server.invite()!!).getOrThrow()
            assertEquals(server.tvId, tv.deviceId)
            assertEquals("Pixel 9", phones.phones.first().single().name)

            talk(maySetUp = true)
            reopenTv()
            talk(maySetUp = true)

            link.setForeground(false)
            server.connected.first { it.isEmpty() }
        }
        Unit
    }
}
