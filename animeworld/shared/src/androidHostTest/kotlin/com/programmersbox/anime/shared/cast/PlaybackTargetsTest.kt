package com.programmersbox.anime.shared.cast

import com.programmersbox.anime.shared.link.LinkedTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PlaybackTargetsTest {

    /** What was asked of either player, in order. */
    private val calls = mutableListOf<String>()

    private open inner class FakePlayer(private val name: String, start: CastConnection) : RemotePlayer {
        val states = MutableStateFlow(CastUiState(start))
        var stateReads = 0
        override val state: StateFlow<CastUiState>
            get() {
                stateReads++
                return states
            }
        override val playbackErrors = MutableSharedFlow<String>(extraBufferCapacity = 1)
        val result = CastResult.Failed(name)

        override suspend fun cast(request: CastRequest): CastResult {
            calls += "$name cast ${request.url}"
            return result
        }

        override fun togglePlay() = add("togglePlay")
        override fun seekBy(deltaMs: Long) = add("seekBy $deltaMs")
        override fun seekTo(ms: Long) = add("seekTo $ms")
        override fun selectTrack(id: Long?) = add("selectTrack $id")
        override fun setVolume(v: Float) = add("setVolume $v")
        override fun stop() = add("stop")

        protected fun add(call: String) {
            calls += "$name $call"
        }
    }

    private inner class FakeTv : FakePlayer("tv", CastConnection.Unavailable), TvTarget {
        override val openTvs = MutableStateFlow(emptyList<LinkedTv>())
        override val knownTvs = MutableStateFlow(emptyList<LinkedTv>())
        override fun choose(deviceId: String) {
            add("choose $deviceId")
            states.value = CastUiState(CastConnection.Connecting, "Living room")
        }
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val chromecast = FakePlayer("chromecast", CastConnection.Disconnected)
    private val tv = FakeTv()
    private val targets = PlaybackTargets(chromecast, tv, scope)

    private val livingRoom = LinkedTv("living-room", "Living room", "token", "secret")
    private val onChromecast = CastUiState(CastConnection.Connected, "Bedroom", showTitle = "Lantern Road", positionMs = 1)
    private val onTv = CastUiState(CastConnection.Connected, "Living room", showTitle = "Hoshi", canSetVolume = false)
    private val request = CastRequest(
        showTitle = "", episodeName = "", posterUrl = null, url = "https://hoshi.example/1.mp4", mimeType = null,
        headers = emptyMap(), sourceHeaders = emptyMap(), subtitles = emptyList(), selectedSubtitle = null, startPositionMs = 0,
    )

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun <T> Flow<T>.seen(): List<T> = mutableListOf<T>().also { seen -> scope.launch { collect { seen += it } } }

    private fun useEverything() = with(targets) {
        togglePlay()
        seekBy(-10)
        seekTo(20)
        selectTrack(3)
        selectTrack(null)
        setVolume(0.5f)
    }

    private fun everythingOf(name: String) =
        listOf("togglePlay", "seekBy -10", "seekTo 20", "selectTrack 3", "selectTrack null", "setVolume 0.5").map { "$name $it" }

    @Test
    fun without_a_tv_it_is_chromecast() = runBlocking {
        val seen = targets.state.seen()
        val states = listOf(
            CastUiState(CastConnection.Connecting),
            onChromecast,
            onChromecast.copy(positionMs = 2),
            onChromecast.copy(positionMs = 3, playing = true),
            CastUiState(CastConnection.Disconnected),
            CastUiState(CastConnection.NoDevices),
        )
        states.forEach {
            chromecast.states.value = it
            assertSame(it, targets.state.value)
        }
        assertEquals(listOf(CastUiState(CastConnection.Disconnected)) + states, seen)

        useEverything()
        assertSame(chromecast.result, targets.cast(request))
        targets.stop()
        targets.stop()
        assertEquals(
            everythingOf("chromecast") + "chromecast cast ${request.url}" + "chromecast stop" + "chromecast stop",
            calls,
        )
    }

    /** Reading it starts the Cast SDK, which must not happen before somebody wants to see it. */
    @Test
    fun chromecast_is_not_woken_early() {
        val errors = targets.playbackErrors.seen()
        chromecast.playbackErrors.tryEmit("Couldn't play on TV")
        targets.state
        assertEquals(1, errors.size)
        assertEquals(0, chromecast.stateReads)
        targets.state.value
        assertEquals(1, chromecast.stateReads)
    }

    @Test
    fun an_open_tv_shows_the_cast_button() {
        val seen = targets.state.seen()
        for (hidden in listOf(CastConnection.Unavailable, CastConnection.NoDevices)) {
            chromecast.states.value = CastUiState(hidden)
            assertEquals(hidden, targets.state.value.connection)
            tv.knownTvs.value = listOf(livingRoom)
            assertEquals(CastConnection.Disconnected, targets.state.value.connection)
            assertEquals(CastConnection.Disconnected, seen.last().connection)
            tv.knownTvs.value = emptyList()
            assertEquals(hidden, seen.last().connection)
        }
        tv.knownTvs.value = listOf(livingRoom)
        chromecast.states.value = onChromecast
        assertSame(onChromecast, targets.state.value)
        // That would keep a search going for as long as the app is open
        assertEquals(0, tv.openTvs.subscriptionCount.value)
    }

    @Test
    fun choosing_a_tv_ends_chromecast() = runBlocking {
        chromecast.states.value = onChromecast
        val seen = targets.state.seen()
        targets.chooseTv("living-room")
        assertEquals(listOf("chromecast stop", "tv choose living-room"), calls)
        // Chromecast is still ending
        chromecast.states.value = onChromecast.copy(positionMs = 2)
        tv.states.value = onTv
        chromecast.states.value = CastUiState(CastConnection.Disconnected)
        assertEquals(listOf(onChromecast, CastUiState(CastConnection.Connecting, "Living room"), onTv), seen)

        calls.clear()
        useEverything()
        assertSame(tv.result, targets.cast(request))
        assertEquals(everythingOf("tv") + "tv cast ${request.url}", calls)
    }

    @Test
    fun stopping_the_tv_goes_back() {
        targets.chooseTv("living-room")
        tv.states.value = onTv
        val seen = targets.state.seen()
        calls.clear()
        targets.stop()
        // The TV takes a moment to end
        assertEquals(CastConnection.Disconnected, targets.state.value.connection)
        tv.states.value = onTv.copy(positionMs = 2)
        tv.states.value = CastUiState(CastConnection.Disconnected)
        assertEquals(listOf(onTv, CastUiState(CastConnection.Disconnected)), seen)
        targets.stop()
        assertEquals(1, calls.count { it == "tv stop" })

        chromecast.states.value = onChromecast
        assertSame(onChromecast, targets.state.value)
    }

    @Test
    fun a_tv_that_ends_by_itself_goes_back() {
        targets.chooseTv("living-room")
        tv.states.value = onTv
        val seen = targets.state.seen()
        tv.states.value = CastUiState(CastConnection.Disconnected)
        chromecast.states.value = onChromecast
        assertEquals(listOf(onTv, CastUiState(CastConnection.Disconnected), onChromecast), seen)
        calls.clear()
        useEverything()
        targets.stop()
        assertEquals(everythingOf("chromecast") + "chromecast stop", calls)
    }

    @Test
    fun one_error_once() {
        val errors = targets.playbackErrors.seen()
        tv.playbackErrors.tryEmit("not chosen")
        chromecast.playbackErrors.tryEmit("chromecast")
        targets.chooseTv("living-room")
        chromecast.playbackErrors.tryEmit("not chosen")
        tv.playbackErrors.tryEmit("tv")
        // The session can be over by the time its error comes
        tv.states.value = CastUiState(CastConnection.Disconnected)
        tv.playbackErrors.tryEmit("tv is gone")
        chromecast.playbackErrors.tryEmit("chromecast again")
        targets.stop()
        tv.playbackErrors.tryEmit("not chosen")
        assertEquals(listOf("chromecast", "tv", "tv is gone", "chromecast again"), errors)
    }

    @Test
    fun a_late_collector_sees_what_is_now() {
        targets.chooseTv("living-room")
        tv.playbackErrors.tryEmit("before")
        tv.states.value = onTv
        assertEquals(listOf(onTv), targets.state.seen())
        assertEquals(emptyList(), targets.playbackErrors.seen())
    }

    @Test
    fun picking_a_chromecast_ends_the_tv() {
        targets.chooseChromecast { calls += "select" }
        assertEquals(listOf("select"), calls)
        for (state in listOf(CastUiState(CastConnection.Connecting, "Living room"), onTv)) {
            targets.chooseTv("living-room")
            assertEquals("living-room", targets.chosenTv.value)
            tv.states.value = state
            calls.clear()
            targets.chooseChromecast { calls += "select" }
            assertEquals(listOf("tv stop", "select"), calls)
            assertEquals(null, targets.chosenTv.value)
            chromecast.states.value = onChromecast
            assertSame(onChromecast, targets.state.value)
        }
    }

    // Its session can end between two reads
    @Test
    fun the_tv_is_read_once_for_each_answer() {
        targets.chooseTv("living-room")
        tv.states.value = onTv
        tv.stateReads = 0
        assertSame(onTv, targets.state.value)
        assertEquals(1, tv.stateReads)
        targets.togglePlay()
        assertEquals(2, tv.stateReads)
    }
}
