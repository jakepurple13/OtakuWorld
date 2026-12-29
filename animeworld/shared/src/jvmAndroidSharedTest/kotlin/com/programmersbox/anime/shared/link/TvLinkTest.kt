package com.programmersbox.anime.shared.link

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class TvLinkTest {

    private val store = TestPreferences()
    private val tvs = LinkedTvs({ store })
    private val finder = FakeFinder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = CopyOnWriteArrayList<TestTv>()
    private val sockets = CopyOnWriteArrayList<ServerSocket>()
    private val connections = CopyOnWriteArrayList<Socket>()

    // Nothing is found on 127.0.0.1 in the app
    private fun link(
        patience: Duration = 10.seconds,
        retryAfter: List<Duration> = listOf(1.milliseconds, 20.milliseconds),
        answerTime: Duration = 1.hours,
        takesBackups: Boolean = true,
    ) = TvLink(tvs, finder, scope, { "Pixel 9" }, patience, retryAfter, answerTime, takesBackups, localAddress = { it })

    private val link by lazy { link() }

    /** One thread that always goes on with what came last, so that a chain of coroutines overtakes what waits already. */
    private val waiting = object : LinkedBlockingDeque<Runnable>() {
        override fun offer(e: Runnable) = offerFirst(e)
    }
    private val newestFirst = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, waiting).asCoroutineDispatcher()

    /** Until [newestFirst] has nothing else to do. */
    private suspend fun untilIdle() {
        val isIdle = CompletableDeferred<Unit>()
        waiting.putLast { isIdle.complete(Unit) }
        isIdle.await()
    }

    private fun newestFirstLink() = TvLink(tvs, finder, CoroutineScope(scope.coroutineContext + newestFirst), { "Pixel 9" }, localAddress = { it })

    @AfterTest
    fun tearDown() {
        scope.cancel()
        servers.forEach(TestTv::stop)
        sockets.forEach(ServerSocket::close)
        connections.forEach(Socket::close)
        newestFirst.close()
    }

    private fun TestTv(id: String = "living-room", name: String = "Living room") = TestTv(scope, id, name).also { servers += it }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60.seconds, block) }

    /** An address where nobody listens. */
    private fun dead(tv: TestTv) =
        OpenTv(tv.id, tv.name, "127.0.0.1", ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort })

    private suspend inline fun <reified T : LinkStatus> until(link: TvLink = this.link): T = link.status.first { it is T } as T

    // region Pairing

    @Test
    fun pairs_and_remembers() = test {
        val tv = TestTv().start()
        assertEquals(tv.linked, link.pair(tv.invite()).getOrThrow())
        assertEquals(listOf(tv.linked), tvs.tvs.first())
        assertEquals("Pixel 9", (tv.firsts.single() as PairRequest).phoneName)

        tv.token = "a-newer-token"
        assertTrue(link.pair(tv.invite()).isSuccess)
        assertEquals(listOf("a-newer-token"), tvs.tvs.first().map { it.token })
        // The app isn't in the foreground
        assertEquals(0, finder.started.get())
        assertIs<LinkStatus.Off>(link.status.value)
    }

    @Test
    fun a_paired_tv_is_connected_without_a_search() = test {
        val tv = TestTv().start()
        link.setForeground(true)
        assertTrue(link.pair(tv.invite()).isSuccess)
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)
        assertEquals(tv.open.address, until<LinkStatus.Connected>().address)
        assertIs<Login>(tv.firsts.last())
    }

    @Test
    fun the_first_tv_ever_is_connected_at_once() = test {
        val tvs = LinkedTvs(TestPreferences().let { store -> { store } }, hasFile = { false })
        val link = TvLink(tvs, finder, scope, { "Pixel 9" }, localAddress = { it })
        val tv = TestTv().start()
        link.setForeground(true)
        assertTrue(link.pair(tv.invite()).isSuccess)
        assertEquals("living-room", until<LinkStatus.Connected>(link).tv.deviceId)
        // And found again later in this run
        link.setForeground(false)
        until<LinkStatus.Off>(link)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>(link)
    }

    @Test
    fun a_message_for_one_connection_goes_to_no_other() = test {
        val old = TestTv("old").start()
        val new = TestTv("new").start()
        tvs.add(old.linked)
        finder.tvs.value = listOf(old.open, new.open)
        link.setForeground(true)
        val before = until<LinkStatus.Connected>()
        assertTrue(link.send(TypeText(1, "old", done = true), before))
        assertEquals(TypeText(1, "old", done = true), old.received.receive())
        assertTrue(link.pair(new.invite()).isSuccess)
        val after = link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "new" } as LinkStatus.Connected
        assertFalse(link.send(TypeText(1, "old", done = true), before))
        assertTrue(link.send(TypeText(1, "new", done = true), after))
        assertEquals(TypeText(1, "new", done = true), new.received.receive())
    }

    @Test
    fun a_new_tv_takes_the_place_of_the_connected_one() = test {
        val old = TestTv("old").start()
        val new = TestTv("new").start()
        tvs.add(old.linked)
        finder.tvs.value = listOf(old.open, new.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertTrue(link.pair(new.invite()).isSuccess)
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "new" }
        old.phones.first { it.isEmpty() }
    }

    private suspend fun failure(invite: LinkInvite, link: TvLink = this.link) = link.pair(invite).exceptionOrNull()!!.message

    @Test
    fun an_unreachable_tv_gives_up_in_time() = test {
        val closed = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val message = "Couldn't reach the TV. Are both on the same Wi-Fi?"
        assertEquals(message, withTimeout(10.seconds) { failure(TestTv().start().invite().copy(port = closed)) })

        // Takes the connection and says nothing
        val silent = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).also { sockets += it }
        assertEquals(message, withTimeout(10.seconds) { failure(TestTv().start().invite().copy(port = silent.localPort), link(300.milliseconds)) })
        assertEquals(emptyList(), tvs.tvs.first())
    }

    @Test
    fun an_opening_without_a_welcome_gives_up_in_time() = test {
        val tv = TestTv().start()
        tv.welcome = { awaitCancellation() }
        assertTrue(withTimeout(10.seconds) { link(1.seconds).pair(tv.invite()) }.isFailure)
    }

    @Test
    fun a_code_that_does_not_work_anymore() = test {
        val message = "This code doesn't work anymore. Scan the one on the TV now."
        val tv = TestTv().start()
        // The TV just hangs up
        assertEquals(message, failure(tv.invite(code = "000000")))
        assertEquals(message, failure(tv.invite().copy(secret = "an-older-secret")))
        tv.welcome = { Welcome("Living room", token = null) }
        assertEquals(message, failure(tv.invite()))
        tv.welcome = { Welcome("Living room", token = "") }
        assertEquals(message, failure(tv.invite()))
        tv.welcome = { Welcome("Living room", token = "x".repeat(129)) }
        assertEquals(message, failure(tv.invite()))
        tv.refusal = LinkRefusal.CodeExpired
        assertEquals(message, failure(tv.invite()))
        assertEquals(LinkRefusal.CodeExpired, assertIs<LinkStatus.Refused>(link.status.value).why)
        assertEquals(emptyList(), tvs.tvs.first())
    }

    @Test
    fun an_invite_from_elsewhere_is_not_followed() = test {
        val tv = TestTv().start()
        // As in the app
        val link = TvLink(tvs, finder, scope, { "Pixel 9" })
        assertTrue(link.pair(tv.invite()).isFailure)
        assertTrue(link.pair(tv.invite().copy(address = "localhost")).isFailure)
        assertEquals(0, tv.attempts.value)
    }

    // Otherwise whoever answers there could send the phone to any address
    @Test
    fun a_redirect_is_not_followed() = test {
        val elsewhere = TestTv().start()
        val fake = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    MockResponse.Builder().code(302).addHeader("Location", "http://127.0.0.1:${elsewhere.open.port}$LINK_PATH").build()
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        fake.use {
            assertTrue(link.pair(elsewhere.invite().copy(port = fake.port)).isFailure)
            assertEquals(1, fake.requestCount)
        }
        assertEquals(0, elsewhere.attempts.value)
    }

    // endregion

    // region Comparing a number

    private val linkingFailed = "Linking failed. Try again."
    private val notLinked = "The TV wasn't linked."

    /** Why it failed. Nothing may be left of it. */
    private suspend fun matchFailure(tv: OpenTv, link: TvLink = this.link, compare: suspend (String) -> Boolean = { true }): LinkException {
        val failure = assertIs<LinkException>(link.match(tv, compare).exceptionOrNull())
        assertEquals(emptyList(), tvs.tvs.first())
        return failure
    }

    @Test
    fun matchLinksAndConnects() = test {
        val tv = TestTv().start()
        val shown = CompletableDeferred<String>()
        val asked = tv.question
        tv.question = { channel, match ->
            shown.complete(match.number)
            asked(channel, match)
        }
        link.setForeground(true)
        var compared: String? = null
        val linked = link.match(tv.open) { compared = it; true }.getOrThrow()
        assertEquals(shown.await(), compared)
        assertEquals(tv.linked, linked)
        assertEquals(listOf(tv.linked), tvs.tvs.first())
        assertEquals(MatchRequest("Pixel 9"), tv.firsts.first())
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)
        assertIs<Login>(tv.firsts.last())
    }

    /** Lets the computer in once it has said yes, and says this ID. */
    private fun TestTv.says(tvId: String?) {
        question = { channel, _ -> Welcome(name, token, tvId).takeIf { channel.incoming.firstOrNull() == MatchConfirmed } }
    }

    // Anybody can announce a TV under another ID
    @Test
    fun theTvItselfSaysItsId() = test {
        val tv = TestTv().start()
        tv.says(tv.id)
        link.setForeground(true)
        val linked = link.match(tv.open.copy(deviceId = "announced")) { true }.getOrThrow()
        assertEquals(tv.linked, linked)
        assertEquals(listOf(linked), tvs.tvs.first())
        // At the address of this connection, because nothing is found under the ID
        assertEquals(tv.id, until<LinkStatus.Connected>().tv.deviceId)
    }

    // Or a TV that says the ID of another one would take its place
    @Test
    fun aTvUnderAnotherIdReplacesNoLinkedOne() = test {
        val linked = TestTv("linked").start().linked
        tvs.add(linked)
        val tv = TestTv().start()
        tv.says("linked")
        assertEquals(linkingFailed, assertIs<LinkException>(link.match(tv.open) { true }.exceptionOrNull()).message)
        assertEquals(listOf(linked), tvs.tvs.first())

        // One that announced it can: its user compared the number for that TV
        link.match(tv.open.copy(deviceId = "linked")) { true }.getOrThrow()
        assertEquals(listOf(tv.token), tvs.tvs.first().map { it.token })
    }

    @Test
    fun anOlderTvKeepsTheIdItAnnounced() = test {
        val tv = TestTv().start()
        tv.says(null)
        assertEquals("announced", link.match(tv.open.copy(deviceId = "announced")) { true }.getOrThrow().deviceId)
        assertEquals("announced", tvs.tvs.first().single().deviceId)
    }

    @Test
    fun anIdThatNoTvHasIsNotSaved() = test {
        val tv = TestTv().start()
        listOf("", "living\nroom", "living room", "x".repeat(65)).forEach {
            tv.says(it)
            assertEquals(linkingFailed, matchFailure(tv.open).message)
        }
    }

    @Test
    fun itsLoginSaysWhetherItTakesBackups() = test {
        for (takesBackups in listOf(true, false)) {
            val tv = TestTv("tv-$takesBackups").start()
            tvs.add(tv.linked)
            finder.tvs.value = listOf(tv.open)
            val link = link(takesBackups = takesBackups)
            link.setForeground(true)
            until<LinkStatus.Connected>(link)
            assertEquals(Login(tv.token!!, takesBackups), tv.firsts.single())
            link.setForeground(false)
            assertTrue(link.pair(tv.invite()).isSuccess)
            assertEquals(takesBackups, (tv.firsts.last() as PairRequest).takesBackups)
        }
    }

    @Test
    fun matchingAgainReplacesTheEntryAndTheConnection() = test {
        val old = TestTv("old").start()
        val tv = TestTv().start()
        tvs.add(tv.linked.copy(token = "an-old-token"))
        tvs.add(old.linked)
        finder.tvs.value = listOf(old.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        link.match(tv.open) { true }.getOrThrow()
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == tv.id }
        old.phones.first { it.isEmpty() }
        assertEquals(setOf(tv.linked, old.linked), tvs.tvs.first().toSet())
    }

    @Test
    fun nothingIsSavedWhenTheUserSaysNo() = test {
        val tv = TestTv().start()
        val said = CompletableDeferred<LinkMessage?>()
        tv.question = { channel, _ ->
            said.complete(channel.incoming.firstOrNull())
            null
        }
        assertEquals(notLinked, matchFailure(tv.open) { false }.message)
        assertNull(said.await())
    }

    @Test
    fun nothingIsSavedWhenTheTvDeclines() = test {
        val tv = TestTv().start()
        val asking = CompletableDeferred<Unit>()
        tv.question = { _, _ ->
            asking.await()
            null
        }
        // The user still looks at the number
        val isGone = CompletableDeferred<Unit>()
        assertEquals(notLinked, matchFailure(tv.open) {
            asking.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                isGone.complete(Unit)
            }
        }.message)
        assertTrue(isGone.isCompleted)
        assertNull(link.status.value.tv)
    }

    @Test
    fun aYesIsTooLateOnceTheTvHasHungUp() = test {
        val tv = TestTv().start()
        tv.question = { _, _ -> null }
        assertEquals(notLinked, matchFailure(tv.open) {
            // Says yes in any case
            try {
                awaitCancellation()
            } catch (_: CancellationException) {
                true
            }
        }.message)
        // Just as the yes arrives
        tv.question = { channel, _ ->
            assertEquals(MatchConfirmed, channel.incoming.firstOrNull())
            null
        }
        assertEquals(notLinked, matchFailure(tv.open).message)
    }

    @Test
    fun aFakeTvThatWelcomesTooEarlyIsNotSaved() = test {
        val tv = TestTv().start()
        listOf(Welcome("Living room", "a-token"), Welcome("Living room"), PlayerState(null)).forEach { early ->
            tv.question = { channel, _ ->
                channel.send(early)
                awaitCancellation()
            }
            assertEquals(linkingFailed, matchFailure(tv.open) { awaitCancellation() }.message)
        }
    }

    @Test
    fun aFakeTvWithoutATokenIsNotSaved() = test {
        val tv = TestTv().start()
        listOf(Welcome("Living room"), Welcome("Living room", ""), Welcome("Living room", "x".repeat(129)), PlayerState(null)).forEach { answer ->
            tv.question = { channel, _ ->
                channel.incoming.firstOrNull()
                channel.send(answer)
                awaitCancellation()
            }
            assertEquals(linkingFailed, matchFailure(tv.open).message)
        }
    }

    @Test
    fun aSilentTvDoesNotHoldItForever() = test {
        val tv = TestTv().start()
        tv.question = { _, _ -> awaitCancellation() }
        val link = link(answerTime = 200.milliseconds)
        // Neither before the user's answer nor after it
        assertEquals(notLinked, matchFailure(tv.open, link) { awaitCancellation() }.message)
        assertEquals(notLinked, matchFailure(tv.open, link).message)
        // The exchange has a time of its own
        tv.opening = { awaitCancellation() }
        val message = "Couldn't reach the TV. Are both on the same network?"
        assertEquals(message, matchFailure(tv.open, link(patience = 500.milliseconds)).message)
    }

    @Test
    fun aComparisonThatFailsIsANo() = test {
        val tv = TestTv().start()
        val said = CopyOnWriteArrayList<LinkMessage?>()
        tv.question = { channel, _ ->
            said += channel.incoming.firstOrNull()
            null
        }
        assertEquals(notLinked, matchFailure(tv.open) { error("The number is $it") }.message)
        assertEquals(notLinked, matchFailure(tv.open) { withTimeout(1.milliseconds) { awaitCancellation() } }.message)
        assertEquals(notLinked, matchFailure(tv.open) { CompletableDeferred<Boolean>().apply { cancel() }.await() }.message)
        assertTrue(said.all { it == null })
    }

    @Test
    fun aFailedMatchLeavesTheConnectedTvAlone() = test {
        val old = TestTv("old").start()
        val tv = TestTv().start()
        tvs.add(old.linked)
        finder.tvs.value = listOf(old.open, tv.open)
        link.setForeground(true)
        val connected = until<LinkStatus.Connected>()
        val fails: List<suspend () -> Result<LinkedTv>> = listOf(
            { link.match(tv.open) { false } },
            {
                tv.question = { channel, _ -> channel.send(Welcome("Living room", "a-token")).let { null } }
                link.match(tv.open) { awaitCancellation() }
            },
            {
                tv.refusal = LinkRefusal.Busy
                link.match(tv.open) { true }
            },
        )
        fails.forEach { fail ->
            assertTrue(fail().isFailure)
            assertEquals(listOf(old.linked), tvs.tvs.first())
            assertSame(connected, link.status.value)
            assertTrue(link.send(SetupEnd, connected))
            assertEquals(SetupEnd, old.received.receive())
        }
        assertEquals(1, old.attempts.value)
    }

    @Test
    fun cancellingHangsUp() = test {
        val tv = TestTv().start()
        val said = CompletableDeferred<LinkMessage?>()
        tv.question = { channel, _ ->
            said.complete(channel.incoming.firstOrNull())
            null
        }
        val asked = CompletableDeferred<Unit>()
        val matching = launch {
            link.match(tv.open) {
                asked.complete(Unit)
                awaitCancellation()
            }
        }
        asked.await()
        matching.cancelAndJoin()
        assertNull(said.await())
        assertEquals(emptyList(), tvs.tvs.first())
    }

    @Test
    fun cancellingWhileItIsSavedFinishesIt() = test {
        val tv = TestTv().start()
        val isSaving = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        var isConfirmed = false
        val slow = object : DataStore<Preferences> by store {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (isConfirmed) {
                    isSaving.complete(Unit)
                    goOn.await()
                }
                return store.updateData(transform)
            }
        }
        val link = TvLink(LinkedTvs({ slow }), finder, scope, { "Pixel 9" }, localAddress = { it })
        link.setForeground(true)
        val matching = launch { link.match(tv.open) { isConfirmed = true; true } }
        isSaving.await()
        matching.cancel()
        goOn.complete(Unit)
        matching.join()
        assertEquals(listOf(tv.linked), tvs.tvs.first())
        until<LinkStatus.Connected>(link)
    }

    @Test
    fun aTvThatCanNotBeSaved() = test {
        val tv = TestTv().start()
        tvs.phoneId()
        store.isFull = true
        assertEquals("Couldn't save the TV on this computer.", matchFailure(tv.open).message)
    }

    @Test
    fun anOldTvSaysUpdate() = test {
        val message = "Update AnimeWorld on the TV first."
        val tv = TestTv().start()
        val hello = byteArrayOf(LINK_VERSION.toByte()) + ByteArray(32)
        // It doesn't know what the hello asks for
        tv.instead = {
            it.send(hello)
            it.receive()
            it.close()
        }
        repeat(20) { assertEquals(message, matchFailure(tv.open).message) }
        tv.instead = null
        tv.version = LINK_VERSION - 1
        assertEquals(message, matchFailure(tv.open).message)

        // The network fails
        val unreachable = "Couldn't reach the TV. Are both on the same network?"
        assertEquals(unreachable, matchFailure(dead(tv)).message)
        tv.instead = {
            it.awaitOpen()
            it.close()
        }
        assertEquals(unreachable, matchFailure(tv.open).message)
        val cut = tvThatIsCutOff(hello)
        repeat(20) { assertEquals(linkingFailed, matchFailure(cut).message) }
    }

    /** Its connection breaks after the computer's hello, without a goodbye. */
    private fun tvThatIsCutOff(hello: ByteArray) = rawTv {
        it.send(hello)
        it.receive()
    }

    /** Does [serve] with each connection, and then cuts it. */
    private fun rawTv(serve: suspend (RawTransport) -> Unit): OpenTv {
        val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).also { sockets += it }
        scope.launch(Dispatchers.IO) {
            try {
                while (true) server.accept().use { socket ->
                    connections += socket
                    serve(RawTransport(socket).also { it.upgrade() })
                }
            } catch (_: IOException) {
                // The test is over
            }
        }
        return OpenTv("living-room", "Living room", "127.0.0.1", server.localPort)
    }

    // It asks for more and more answers, and takes none
    @Test
    fun aTvThatFloodsAndDoesNotReadIsLeft() = test {
        val written = AtomicLong()
        val tooMuch = 32L * 1024 * 1024
        val tv = rawTv { transport ->
            val open = assertIs<OpenResult.Open>(openAsTv(transport) { _, _ -> TvAnswer.Match })
            assertIs<MatchRequest>(open.channel.incoming.first())
            val ping = transport.frame(9, ByteArray(125))
            val pings = ByteArray(ping.size * 100) { ping[it % ping.size] }
            while (written.get() < tooMuch) {
                transport.write(pings)
                written.addAndGet(pings.size.toLong())
            }
            awaitCancellation()
        }
        val link = link(patience = 5.seconds, answerTime = 5.seconds)
        // Not in this scope, which would wait for it whatever happens
        val matching = scope.async {
            matchFailure(tv, link) {
                // Once nothing goes through anymore
                do {
                    val before = written.get()
                    delay(500.milliseconds)
                } while (before == 0L || written.get() != before)
                true
            }
        }
        // Ends when the time for the answer and the one for a stuck message are over
        assertEquals(notLinked, withTimeout(30.seconds) { matching.await() }.message)
        assertTrue(written.get() < tooMuch, "${written.get()}")
    }

    @Test
    fun aTvThatChangesItsMindInTheExchangeFails() = test {
        val tv = TestTv().start()
        tv.instead = { transport ->
            transport.send(byteArrayOf(LINK_VERSION.toByte()) + ByteArray(32))
            transport.receive()
            transport.send(byteArrayOf(0))
            val point = transport.receive()!!
            // Any point of the curve, and a promise that no nonce keeps
            transport.send(point + ByteArray(32))
            transport.receive()
            transport.send(ByteArray(32))
        }
        assertEquals(linkingFailed, matchFailure(tv.open) { error("There is no number") }.message)
    }

    @Test
    fun inUseSaysBusy() = test {
        val tv = TestTv().start()
        tv.refusal = LinkRefusal.InUse
        val failure = matchFailure(tv.open)
        assertEquals("The TV is busy. Go to its home screen, then try again.", failure.message)
        assertEquals(LinkRefusal.InUse, failure.why)
    }

    @Test
    fun busySaysToWaitOrReopen() = test {
        val tv = TestTv().start()
        tv.refusal = LinkRefusal.Busy
        assertEquals(
            "The TV isn't taking a new computer now. Wait a minute, or close and open AnimeWorld on the TV, then try again.",
            matchFailure(tv.open).message,
        )
        tv.refusal = LinkRefusal.PhoneTooOld
        assertEquals("Update AnimeWorld on this computer first.", matchFailure(tv.open).message)
    }

    @Test
    fun onlyATvOfTheLocalNetworkIsMatched() = test {
        val tv = TestTv().start()
        // As in the app
        matchFailure(tv.open, TvLink(tvs, finder, scope, { "Pixel 9" }))
        matchFailure(tv.open.copy(deviceId = "living\nroom"))
        assertEquals(0, tv.attempts.value)
    }

    @Test
    fun withoutCollectorsAndLinkedTvsItDoesNotSearch() = test {
        val tv = TestTv().start()
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        // Shows that the link has looked at the list
        tvs.remove("nobody")
        assertEquals(0, finder.started.get())

        val looking = link.newTvs.launchIn(scope)
        assertEquals(listOf(tv.open), link.newTvs.first { it.isNotEmpty() })
        finder.tvs.value = emptyList()
        link.newTvs.first { it.isEmpty() }
        assertEquals(1, finder.started.get())
        looking.cancel()
        finder.searches.first { it == 0 }

        // The list can be open in a window without the focus
        link.setForeground(false)
        finder.tvs.value = listOf(tv.open)
        assertEquals(listOf(tv.open), link.newTvs.first { it.isNotEmpty() })
        finder.searches.first { it == 0 }
        assertEquals(0, tv.attempts.value)
    }

    @Test
    fun aLinkedTvIsNotInNewTvs() = test {
        val tv = TestTv().start()
        val new = TestTv("new", "New").start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open, new.open)
        val looking = link.newTvs.launchIn(scope)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertEquals(listOf(new.open), link.newTvs.first { it.isNotEmpty() })
        link.match(new.open) { true }.getOrThrow()
        link.newTvs.first { it.isEmpty() }
        tvs.remove(tv.id)
        assertEquals(listOf(tv.open), link.newTvs.first { it.isNotEmpty() })
        looking.cancel()
    }

    @Test
    fun newTvsHasALimit() = test {
        val many = List(60) { OpenTv("tv-$it", "TV $it", "127.0.0.1", 1) }
        finder.tvs.value = many
        assertEquals(many.take(50), link.newTvs.first { it.isNotEmpty() })
    }

    @Test
    fun whatTheNetworkSaysIsCleaned() = test {
        val tv = TestTv(name = " Living\n\u202Eroom\u2028 " + "x".repeat(100)).start()
        val clean = "Livingroom " + "x".repeat(29)
        finder.tvs.value = listOf(
            OpenTv("a\nb", "Strange", "127.0.0.1", 1),
            OpenTv("no-port", "Strange", "127.0.0.1", 0),
            // An old entry of the same TV
            dead(tv),
            tv.open,
            OpenTv("nameless", "\u0000", "127.0.0.1", 1),
        )
        val found = link.newTvs.first { it.isNotEmpty() }
        assertEquals(listOf(tv.open.copy(name = clean), OpenTv("nameless", "TV", "127.0.0.1", 1)), found)
        link.setForeground(true)
        assertEquals(clean, link.match(found.first()) { true }.getOrThrow().name)
        // Also with what it says at its login
        until<LinkStatus.Connected>()
        assertEquals(clean, tvs.tvs.first().single().name)
    }

    // endregion

    // region Staying connected

    @Test
    fun no_linked_tv_no_search() = test {
        finder.tvs.value = listOf(TestTv().start().open)
        link.setForeground(true)
        link.openTvs.launchIn(scope)
        // Shows that the link has looked at the list, and still searches as soon as there is a TV
        tvs.remove("nobody")
        assertEquals(0, finder.started.get())
        val tv = TestTv("bedroom").start()
        tvs.add(tv.linked)
        finder.searches.first { it == 1 }
        tvs.remove("bedroom")
        finder.searches.first { it == 0 }
        assertEquals(1, finder.started.get())
        assertIs<LinkStatus.Off>(link.status.value)
    }

    @Test
    fun connects_in_the_foreground_only() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        assertFalse(link.send(SetupEnd))

        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertTrue(link.send(SetupEnd))
        assertEquals(SetupEnd, tv.received.receive())
        // Nobody looks anymore
        finder.searches.first { it == 0 }

        link.setForeground(false)
        until<LinkStatus.Off>()
        tv.phones.first { it.isEmpty() }
        assertFalse(link.send(SetupEnd))

        link.setForeground(true)
        until<LinkStatus.Connected>()
        link.keep(true)
        link.setForeground(false)
        assertTrue(link.send(TypeText(1, "still here", false)))
        assertEquals(TypeText(1, "still here", false), tv.received.receive())
        assertEquals(2, tv.attempts.value)

        link.keep(false)
        until<LinkStatus.Off>()
        finder.searches.first { it == 0 }
    }

    @Test
    fun leaving_and_coming_back_at_once_connects_again() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        repeat(10) { round ->
            link.setForeground(false)
            if (round % 2 == 0) link.setForeground(true) else link.keep(true)
            tv.attempts.first { it == round + 2 }
            until<LinkStatus.Connected>()
            // For the next round. The connection stays, because one of both is always on.
            link.setForeground(true)
            link.keep(false)
        }
    }

    @Test
    fun a_connection_does_not_need_the_store() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked.copy(name = "Its old name"))
        tvs.phoneId()
        store.isFull = true
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        val phone = tv.phones.first { it.isNotEmpty() }.single()
        until<LinkStatus.Connected>()
        val message = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
        phone.send(PlayFailed("no"))
        assertEquals(PlayFailed("no"), message.await())
        assertEquals(1, tv.attempts.value)
    }

    @Test
    fun messages_arrive() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        val message = async(start = CoroutineStart.UNDISPATCHED) { link.messages.first() }
        link.setForeground(true)
        tv.phones.first { it.isNotEmpty() }.single().send(PlayFailed("no"))
        assertEquals(PlayFailed("no"), message.await())
    }

    @Test
    fun finds_a_moved_tv() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        val before = tv.open.port

        tv.stop()
        finder.tvs.value = emptyList()
        assertEquals("living-room", until<LinkStatus.Lost>().tv.deviceId)
        finder.searches.first { it == 1 }

        tv.start()
        assertTrue(before != tv.open.port)
        finder.tvs.value = listOf(tv.open)
        until<LinkStatus.Connected>()
    }

    // A TV that lost its power is still announced for a while
    @Test
    fun keeps_trying_an_address_that_is_dead() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(dead(tv))
        link.setForeground(true)
        until<LinkStatus.Lost>()
        // Each try is with a new search
        while (finder.started.get() < 4) finder.searches.first { it == 1 }
        finder.tvs.value = listOf(tv.open)
        until<LinkStatus.Connected>()
    }

    @Test
    fun a_tv_that_forgot_this_phone() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        tv.refusal = LinkRefusal.NotPaired
        link.setForeground(true)
        val refused = until<LinkStatus.Refused>()
        assertEquals(LinkRefusal.NotPaired, refused.why)
        assertEquals("living-room", refused.tv?.deviceId)
        // Neither a search nor a try, although the TV is there
        finder.searches.first { it == 0 }
        finder.tvs.value = listOf(tv.open)
        assertEquals(1, tv.attempts.value)
        // Anybody can refuse
        assertEquals(listOf(tv.linked), tvs.tvs.first())

        link.setForeground(false)
        until<LinkStatus.Off>()
        link.setForeground(true)
        until<LinkStatus.Refused>()
        assertEquals(2, tv.attempts.value)

        tv.refusal = null
        assertTrue(link.pair(tv.invite()).isSuccess)
        until<LinkStatus.Connected>()
    }

    // An old announcement, and somebody who claims to be the TV
    @Test
    fun other_entries_do_not_hide_the_real_tv() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        listOf(
            listOf(tv.open, dead(tv), fake.open),
            listOf(tv.open, fake.open, dead(tv)),
            listOf(fake.open, tv.open, fake.open),
        ).forEach { entries ->
            finder.tvs.value = entries
            link.setForeground(true)
            until<LinkStatus.Connected>()
            link.setForeground(false)
            until<LinkStatus.Off>()
        }
        assertEquals(3, tv.attempts.value)
    }

    @Test
    fun many_entries_are_not_tried_all_at_once() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        val fakes = List(12) { OpenTv(tv.id, "Fake $it", "127.0.0.1", fake.open.port) }
        finder.tvs.value = fakes.take(6) + tv.open + fakes.drop(6)

        val patient = link(retryAfter = listOf(1.hours))
        patient.setForeground(true)
        patient.status.first { it is LinkStatus.Lost || it is LinkStatus.Refused || it is LinkStatus.Connected }
        assertEquals(4, fake.attempts.value)
        assertIs<LinkStatus.Lost>(patient.status.value)
        patient.setForeground(false)
        until<LinkStatus.Off>(patient)

        // The real one has its turn after some waits
        link.setForeground(true)
        until<LinkStatus.Connected>()
    }

    @Test
    fun a_refusal_does_not_end_the_search_while_an_entry_is_silent() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        finder.tvs.value = listOf(fake.open, dead(tv))
        link.setForeground(true)
        fake.attempts.first { it >= 2 }
        finder.tvs.value = listOf(fake.open, tv.open)
        until<LinkStatus.Connected>()
        link.setForeground(false)
        until<LinkStatus.Off>()
        // Now all of them refuse
        tv.refusal = LinkRefusal.NotPaired
        link.setForeground(true)
        until<LinkStatus.Refused>()
        finder.searches.first { it == 0 }
    }

    @Test
    fun a_tv_that_is_removed_while_it_refuses() = test {
        val tv = TestTv().start()
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val asked = CompletableDeferred<Unit>()
        val removed = CompletableDeferred<Unit>()
        tv.refusal = LinkRefusal.NotPaired
        tv.opening = {
            asked.complete(Unit)
            removed.await()
        }
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        asked.await()
        tvs.remove(tv.id)
        until<LinkStatus.Off>()

        val seen = CopyOnWriteArrayList<LinkStatus>()
        val watching = launch(Dispatchers.Unconfined) { link.status.collect(seen::add) }
        removed.complete(Unit)
        finder.tvs.value = listOf(bedroom.open)
        tvs.add(bedroom.linked)
        until<LinkStatus.Connected>()
        watching.cancel()
        assertEquals(emptyList(), seen.filter { it is LinkStatus.Refused || it is LinkStatus.Lost })
    }

    @Test
    fun wrong_version() = test {
        val tv = TestTv().start()
        tv.version = LINK_VERSION + 1
        assertTrue(link.pair(tv.invite()).isFailure)
        assertIs<LinkStatus.Refused>(link.status.value).let {
            assertEquals(LinkRefusal.PhoneTooOld, it.why)
            assertNull(it.tv)
        }
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        link.status.first { it is LinkStatus.Refused && it.tv != null && it.why == LinkRefusal.PhoneTooOld }
        link.setForeground(false)
        until<LinkStatus.Off>()
        tv.version = LINK_VERSION - 1
        link.setForeground(true)
        link.status.first { it is LinkStatus.Refused && it.tv != null && it.why == LinkRefusal.TvTooOld }
    }

    @Test
    fun a_removed_tv_is_disconnected() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        link.setForeground(true)
        until<LinkStatus.Connected>()
        tvs.remove(tv.id)
        until<LinkStatus.Off>()
        tv.phones.first { it.isEmpty() }
        assertFalse(link.send(SetupEnd))
    }

    @Test
    fun the_tv_used_last_is_preferred() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        // The other one is found first
        finder.tvs.value = listOf(bedroom.open)
        link.setForeground(true)
        launch {
            finder.searches.first { it == 1 }
            finder.tvs.value = listOf(bedroom.open, livingRoom.open)
        }
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)

        // Without it, the other one will do, and is the one used last from then on
        livingRoom.stop()
        finder.tvs.value = listOf(bedroom.open)
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "bedroom" }
        tvs.tvs.first { it.first().deviceId == "bedroom" }
    }

    @Test
    fun a_refusal_leaves_the_other_tvs() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        livingRoom.refusal = LinkRefusal.NotPaired
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(bedroom.open, livingRoom.open)
        link.setForeground(true)
        assertEquals("bedroom", until<LinkStatus.Connected>().tv.deviceId)
        assertEquals(1, livingRoom.attempts.value)
    }

    @Test
    fun open_tvs_are_the_linked_ones() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(livingRoom.open, OpenTv("a-neighbor", "Living room", "127.0.0.1", 1))
        link.setForeground(true)
        until<LinkStatus.Connected>()
        assertEquals(listOf("living-room"), link.openTvs.first { it.isNotEmpty() }.map { it.deviceId })
        // Someone looks, so the search goes on although a TV is connected
        val both = async { link.openTvs.first { it.size == 2 } }
        finder.searches.first { it == 1 }
        finder.tvs.update { it + bedroom.open }
        assertEquals(listOf("living-room", "bedroom"), both.await().map { it.deviceId })
        finder.searches.first { it == 0 }
    }

    @Test
    fun a_failed_try_does_not_hide_open_tvs() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        val dead = listOf(dead(bedroom), dead(livingRoom))
        val seen = CopyOnWriteArrayList<Int>()
        val watching = launch(Dispatchers.Unconfined) { link.openTvs.collect { seen += it.size } }
        finder.tvs.value = dead
        link.setForeground(true)
        while (finder.started.get() < 10) finder.searches.first { it == 1 }
        link.openTvs.first { it.size == 2 }
        watching.cancel()
        assertEquals(listOf(0, 2), seen)
    }

    @Test
    fun a_dead_tv_does_not_hide_an_open_one() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val kitchen = TestTv("kitchen", "Kitchen").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(kitchen.linked)
        tvs.add(livingRoom.linked)
        // The last two lost their power, but are still announced
        finder.tvs.value = listOf(bedroom.open, dead(kitchen), dead(livingRoom))
        link.setForeground(true)
        assertEquals("bedroom", until<LinkStatus.Connected>().tv.deviceId)
    }

    @Test
    fun the_tv_used_last_has_its_turn_again() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(dead(bedroom), dead(livingRoom))
        link.setForeground(true)
        link.status.first { it is LinkStatus.Lost && it.tv.deviceId == "bedroom" }
        finder.tvs.value = listOf(dead(bedroom), livingRoom.open)
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)
    }

    @Test
    fun the_chosen_tv_is_the_only_one() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(bedroom.open, livingRoom.open)
        link.setForeground(true)
        assertEquals("living-room", until<LinkStatus.Connected>().tv.deviceId)

        link.choose("bedroom")
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "bedroom" }
        livingRoom.phones.first { it.isEmpty() }
        // Again, or let go of: the connection stays
        link.choose("bedroom")
        link.choose(null)
        assertTrue(link.send(SetupEnd))
        assertEquals(SetupEnd, bedroom.received.receive())
        assertEquals(1, bedroom.attempts.value)

        link.choose("bedroom")
        val tries = livingRoom.attempts.value
        bedroom.stop()
        finder.tvs.value = listOf(dead(bedroom), livingRoom.open)
        until<LinkStatus.Lost>()
        val searches = finder.started.get()
        while (finder.started.get() < searches + 4) finder.searches.first { it == 1 }
        assertEquals(tries, livingRoom.attempts.value)
        link.choose(null)
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "living-room" }
    }

    @Test
    fun choosing_a_tv_that_refused_tries_it_again() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        tv.refusal = LinkRefusal.Busy
        link.setForeground(true)
        until<LinkStatus.Refused>()
        tv.refusal = null
        link.choose(tv.id)
        assertFalse(link.status.value is LinkStatus.Refused)
        until<LinkStatus.Connected>()
    }

    @Test
    fun a_choice_ends_with_its_tv() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        finder.tvs.value = listOf(bedroom.open)
        link.setForeground(true)
        link.choose("bedroom")
        until<LinkStatus.Connected>()
        assertEquals("bedroom", link.chosen.value)
        // The user wants this one now
        link.pair(livingRoom.invite()).getOrThrow()
        assertNull(link.chosen.value)
        link.status.first { it is LinkStatus.Connected && it.tv.deviceId == "living-room" }
        link.choose("living-room")
        tvs.remove("living-room")
        link.chosen.first { it == null }
    }

    // Otherwise somebody who goes on announcing new ones could keep a new search from starting
    @Test
    fun endless_entries_do_not_hold_up_the_next_search() = test {
        val tv = TestTv().start()
        val fake = TestTv().start()
        fake.refusal = LinkRefusal.NotPaired
        tvs.add(tv.linked)
        finder.tvs.value = List(20) { OpenTv(tv.id, "Fake $it", "127.0.0.1", fake.open.port) }
        link.setForeground(true)
        while (finder.started.get() < 2) finder.searches.first { it == 1 }
        // Not all were asked, so they can't speak for the TV
        assertTrue(fake.attempts.value in 16..20, "${fake.attempts.value}")
        assertFalse(link.status.value is LinkStatus.Refused)
        finder.tvs.value = listOf(tv.open)
        until<LinkStatus.Connected>()
    }

    @Test
    fun knowing_the_open_tvs_does_not_keep_a_search_going() = test {
        val bedroom = TestTv("bedroom", "Bedroom").start()
        val livingRoom = TestTv().start()
        tvs.add(bedroom.linked)
        tvs.add(livingRoom.linked)
        finder.tvs.value = listOf(livingRoom.open)
        val seen = CopyOnWriteArrayList<List<String>>()
        val watching = launch(Dispatchers.Unconfined) { link.knownTvs.collect { tvs -> seen += tvs.map { it.deviceId } } }
        link.setForeground(true)
        until<LinkStatus.Connected>()
        finder.searches.first { it == 0 }
        link.knownTvs.first { it.isNotEmpty() }
        assertEquals(listOf("living-room"), link.knownTvs.value.map { it.deviceId })
        watching.cancel()
        assertEquals(listOf(emptyList(), listOf("living-room")), seen)
    }

    /** The search ends because the TV is connected, and that must not be noticed first. */
    @Test
    fun aTvThatIsConnectedStaysKnownInAnyOrder() = test {
        val link = newestFirstLink()
        val tv = TestTv().start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open)
        val seen = CopyOnWriteArrayList<List<String>>()
        val watching = launch(Dispatchers.Unconfined) { link.knownTvs.collect { tvs -> seen += tvs.map { it.deviceId } } }
        link.setForeground(true)
        until<LinkStatus.Connected>(link)
        // The lists follow a moment after the connection
        link.knownTvs.first { it.isNotEmpty() }
        finder.searches.first { it == 0 }
        untilIdle()
        assertEquals(listOf(emptyList(), listOf("living-room")), seen.toList())
        // One that really went away
        finder.tvs.value = emptyList()
        tv.stop()
        link.knownTvs.first { it.isEmpty() }
        watching.cancel()
    }

    /** What the last search found stays until the next one had time to find it too. */
    @Test
    fun aNewTvStaysDuringANewSearchInAnyOrder() = test {
        val link = newestFirstLink()
        val new = TestTv("new", "New").start().open
        finder.tvs.value = listOf(new)
        val seen = CopyOnWriteArrayList<List<OpenTv>>()
        // Whoever collects starts the search, which only this thread can do. So the empty list comes first
        val watching = withContext(newestFirst) {
            this@test.launch(Dispatchers.Unconfined) { link.newTvs.collect { seen += it } }
        }
        link.newTvs.first { it.isNotEmpty() }
        // It isn't found again. At once, so that the search before doesn't notice
        withContext(newestFirst) {
            finder.tvs.value = emptyList()
            link.searchAgain()
        }
        while (finder.started.get() < 2) yield()
        untilIdle()
        link.newTvs.first { it.isEmpty() }
        watching.cancel()
        assertEquals(listOf(emptyList(), listOf(new), emptyList()), seen.toList())
    }

    // endregion

    // region A TV that forgot this device

    @Test
    fun aTvThatForgotThisComputerCanBeLinkedAgain() = test {
        val tv = TestTv().start()
        val old = tv.linked.copy(secret = "an-old-secret")
        tvs.add(old)
        finder.tvs.value = listOf(tv.open)
        tv.refusal = LinkRefusal.NotPaired
        link.setForeground(true)
        until<LinkStatus.Refused>()
        // For a phone, which can't compare numbers, it stays where it was
        assertEquals(listOf(old), link.openTvs.first { it.isNotEmpty() })

        val looking = link.newTvs.launchIn(scope)
        assertEquals(listOf(tv.open), link.newTvs.first { it.isNotEmpty() })
        link.openTvs.first { it.isEmpty() }
        assertEquals(listOf(old), link.knownTvs.first { it.isNotEmpty() })
        // Anybody can refuse
        assertEquals(listOf(old), tvs.tvs.first())

        tv.refusal = null
        val new = link.match(tv.open) { true }.getOrThrow()
        assertTrue(new.secret != old.secret)
        until<LinkStatus.Connected>()
        assertEquals(listOf(new), tvs.tvs.first())
        link.newTvs.first { it.isEmpty() }
        link.openTvs.first { it.isNotEmpty() }
        looking.cancel()
    }

    @Test
    fun aTvThatKnowsThisComputerAfterAllIsNotNew() = test {
        val tv = TestTv().start()
        val other = TestTv("new", "New").start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open, other.open)
        val looking = link.newTvs.launchIn(scope)
        tv.refusal = LinkRefusal.NotPaired
        link.setForeground(true)
        link.newTvs.first { it.size == 2 }
        // It is remembered between two runs
        link.setForeground(false)
        looking.cancel()
        until<LinkStatus.Off>()
        assertEquals(listOf(tv.open, other.open), link.newTvs.first { it.isNotEmpty() })
        tv.refusal = null
        link.setForeground(true)
        until<LinkStatus.Connected>()
        // The lists follow a moment after the connection
        link.newTvs.first { it == listOf(other.open) }
    }

    /** The network can still have an old address of it. */
    @Test
    fun aTvThatForgotThisComputerAndIsAnnouncedTwiceIsNew() = test {
        val tv = TestTv().start()
        tvs.add(tv.linked)
        tv.refusal = LinkRefusal.NotPaired
        finder.tvs.value = listOf(dead(tv), tv.open)
        val looking = link.newTvs.launchIn(scope)
        link.setForeground(true)
        assertEquals(listOf(tv.open), link.newTvs.first { it.isNotEmpty() })
        looking.cancel()
    }

    @Test
    fun aTvThatRefusesForAnotherReasonIsNotNew() = test {
        val tv = TestTv().start()
        val other = TestTv("new", "New").start()
        tvs.add(tv.linked)
        finder.tvs.value = listOf(tv.open, other.open)
        tv.refusal = LinkRefusal.Busy
        link.setForeground(true)
        until<LinkStatus.Refused>()
        assertEquals(listOf(other.open), link.newTvs.first { it.isNotEmpty() })
    }

    // endregion

    @Test
    fun linkedTvsThatCanNotBeReadAreReadAgain() = test {
        var isBroken = true
        val link = TvLink(
            LinkedTvs({ if (isBroken) throw IOException("No key") else store }), finder, scope, { "Pixel 9" }, localAddress = { it },
        )
        val tv = TestTv().start()
        finder.tvs.value = listOf(tv.open)
        assertFalse(link.isUnreadable.value)
        link.setForeground(true)
        link.isUnreadable.first { it }
        val looking = link.newTvs.launchIn(scope)
        isBroken = false
        link.readAgain()
        assertEquals(listOf(tv.open), link.newTvs.first { it.isNotEmpty() })
        assertFalse(link.isUnreadable.value)
        looking.cancel()
    }
}
