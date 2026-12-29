package com.programmersbox.anime.shared.link

import android.app.Application
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvPairingTest {

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val invites = mutableListOf<LinkInvite>()
    private var answer = CompletableDeferred<Result<LinkedTv>>()
    private val pairing = TvPairing(scope) {
        invites += it
        answer.await()
    }
    private val livingRoom = invite("Living room", "111111")
    private val bedroom = invite("Bedroom", "222222")
    private val tv = LinkedTv("living-room", "Living room", "token", "secret")

    private fun invite(name: String, code: String) =
        LinkInvite(address = "192.168.1.20", port = 40_000, code = code, tvName = name, secret = newLinkSecret(), deviceId = newLinkSecret())

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun links_the_scanned_tv() {
        pairing.start()
        assertIs<PairingState.Nothing>(pairing.state.value)
        pairing.offer(livingRoom.encode())
        assertEquals("Living room", assertIs<PairingState.Scanned>(pairing.state.value).tvName)
        assertTrue(invites.isEmpty())
        pairing.start()
        assertEquals("Living room", assertIs<PairingState.Linking>(pairing.state.value).tvName)
        answer.complete(Result.success(tv))
        assertEquals(tv, assertIs<PairingState.Linked>(pairing.state.value).tv)
        assertEquals(listOf(livingRoom), invites)
    }

    @Test
    fun a_code_can_ask_for_the_setup_once() {
        pairing.offer(livingRoom.copy(forSetup = true).encode())
        pairing.start()
        pairing.setupOpened()
        assertIs<PairingState.Linking>(pairing.state.value)
        answer.complete(Result.success(tv))
        assertTrue(assertIs<PairingState.Linked>(pairing.state.value).wantsSetup)
        pairing.setupOpened()
        assertFalse(assertIs<PairingState.Linked>(pairing.state.value).wantsSetup)

        pairing.offer(bedroom.encode())
        pairing.start()
        assertFalse(assertIs<PairingState.Linked>(pairing.state.value).wantsSetup)
    }

    @Test
    fun the_same_code_does_nothing_while_it_is_in_use() {
        repeat(2) {
            pairing.offer(livingRoom.encode())
            pairing.start()
        }
        assertIs<PairingState.Linking>(pairing.state.value)
        assertEquals(1, invites.size)
        answer.complete(Result.failure(LinkException("The TV is busy.")))
        assertEquals("The TV is busy.", assertIs<PairingState.Failed>(pairing.state.value).message)
        // Then it may be tried again
        pairing.offer(livingRoom.encode())
        assertIs<PairingState.Scanned>(pairing.state.value)
    }

    @Test
    fun another_code_takes_over() {
        pairing.offer(livingRoom.encode())
        pairing.start()
        val first = answer
        answer = CompletableDeferred()
        pairing.offer(bedroom.encode())
        pairing.start()
        first.complete(Result.success(tv))
        assertEquals("Bedroom", assertIs<PairingState.Linking>(pairing.state.value).tvName)
    }

    @Test
    fun can_be_cancelled() {
        pairing.offer(livingRoom.encode())
        pairing.start()
        pairing.cancel()
        answer.complete(Result.success(tv))
        assertIs<PairingState.Nothing>(pairing.state.value)
        pairing.start()
        assertEquals(1, invites.size)
    }

    @Test
    fun only_the_code_of_a_tv_opens_the_page() {
        val codes = TvQrCode(pairing)
        assertFalse(codes.accepts("https://example.com"))
        assertFalse(codes.accepts("""{"title":"Naruto"}"""))
        assertTrue(codes.accepts(livingRoom.encode()))

        val navigation = Navigation3Actions(Screen.RecentScreen)
        navigation.navigate(LinkTv)
        codes.open(livingRoom.encode(), navigation)
        // The page that is open takes it
        assertEquals(listOf(Screen.RecentScreen, LinkTv), navigation.backStack.toList())
        assertIs<PairingState.Scanned>(pairing.state.value)

        navigation.navigate(Screen.SettingsScreen)
        codes.open(bedroom.encode(), navigation)
        assertEquals(listOf(Screen.RecentScreen, Screen.SettingsScreen, LinkTv), navigation.backStack.toList())
        assertEquals("Bedroom", assertIs<PairingState.Scanned>(pairing.state.value).tvName)
    }

    @Test
    fun the_state_is_calm_while_a_tv_cannot_be_reached() = runBlocking {
        val connecting = LinkStatus.Connecting(tv)
        val lost = LinkStatus.Lost(tv)
        val other = LinkStatus.Connecting(tv.copy(deviceId = "bedroom"))
        val shown = flowOf(connecting, lost, connecting, lost, connecting, other).calm().toList()
        assertEquals(listOf(connecting, lost, lost, lost, lost, other), shown)

        assertEquals("Connecting…", stateText(tv, connecting, emptyList()))
        assertEquals("Not on this Wi-Fi, or the app isn't open", stateText(tv, lost, listOf(tv)))
        assertEquals("Not on this Wi-Fi, or the app isn't open", stateText(tv, other, emptyList()))
        assertEquals("Open on this Wi-Fi", stateText(tv, other, listOf(tv)))
        assertEquals("Update AnimeWorld on the TV first.", stateText(tv, LinkStatus.Refused(tv, LinkRefusal.TvTooOld), emptyList()))
        assertTrue(isUnknownTo(tv, LinkStatus.Refused(tv, LinkRefusal.NotPaired)))
        assertFalse(isUnknownTo(tv, LinkStatus.Refused(tv, LinkRefusal.Busy)))
    }

    @Test
    fun the_settings_tell_an_open_tv_from_a_closed_one() {
        val open = listOf(tv)
        assertEquals("${tv.name} is open", tvSummary(tv, LinkStatus.Connected(tv), emptyList(), null))
        assertEquals("${tv.name} is open", tvSummary(tv, LinkStatus.Off, open, null))
        assertEquals("${tv.name} isn't open on this Wi-Fi", tvSummary(tv, LinkStatus.Lost(tv), open, null))
        assertEquals("${tv.name} isn't open on this Wi-Fi", tvSummary(tv, LinkStatus.Off, emptyList(), null))
        assertEquals("Scan the code of ${tv.name} again", tvSummary(tv, LinkStatus.Refused(tv, LinkRefusal.NotPaired), open, null))
    }

    @Test
    fun the_tv_this_phone_is_busy_with_comes_first() {
        val bedroom = tv.copy(deviceId = "bedroom")
        val tvs = listOf(tv, bedroom)
        assertEquals(tv, mainTv(tvs, listOf(null), emptyList()))
        assertEquals(bedroom, mainTv(tvs, listOf(null), listOf(bedroom)))
        assertEquals(bedroom, mainTv(tvs, listOf(null, "bedroom"), listOf(tv)))
        assertEquals(tv, mainTv(tvs, listOf("removed"), emptyList()))
        assertEquals(null, mainTv(emptyList(), listOf("removed"), emptyList()))
    }
}
