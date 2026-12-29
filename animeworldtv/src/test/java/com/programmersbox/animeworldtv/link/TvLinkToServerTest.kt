package com.programmersbox.animeworldtv.link

import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.animeworldtv.player.TestPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val link = TvLink(tvs, object : TvFinder { override val open = found }, scope, "Pixel 9", localAddress = { it })

    @After
    fun tearDown() {
        scope.cancel()
        server.stop()
    }

    @Test
    fun a_phone_pairs_talks_and_comes_back() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            server.start("127.0.0.1")
            link.setForeground(true)
            val tv = link.pair(server.invite()!!).getOrThrow()
            assertEquals(server.tvId, tv.deviceId)
            assertEquals("Pixel 9", phones.phones.first().single().name)

            suspend fun talk() {
                link.status.first { it is LinkStatus.Connected }
                server.connected.first { it == setOf(tvs.phoneId()) }
                val atTv = async(start = CoroutineStart.UNDISPATCHED) { server.messages.first() }
                assertTrue(link.send(SetupEnd))
                assertEquals(SetupEnd, atTv.await().message)
                val atPhone = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
                server.send(PlayFailed("no"))
                assertEquals(PlayFailed("no"), atPhone.await())
            }
            talk()

            // The TV's app was closed and opened
            server.stop()
            link.status.first { it is LinkStatus.Lost }
            server.start("127.0.0.1")
            found.value = listOf(OpenTv(server.tvId!!, "Living room (2)", "127.0.0.1", server.port!!))
            talk()

            link.setForeground(false)
            server.connected.first { it.isEmpty() }
        }
        Unit
    }
}
