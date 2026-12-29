package com.programmersbox.anime.shared.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.DataInputStream
import java.net.InetAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** Finds what it is told. */
internal class FakeFinder : TvFinder {
    val tvs = MutableStateFlow(emptyList<OpenTv>())
    val searches = MutableStateFlow(0)
    val started = AtomicInteger()
    override val open: Flow<List<OpenTv>> = flow {
        started.incrementAndGet()
        searches.update { it + 1 }
        emitAll(tvs)
    }.onCompletion { searches.update { it - 1 } }
}

/** What a TV says over a real WebSocket. */
internal class TestTv(private val scope: CoroutineScope, val id: String = "living-room", val name: String = "Living room") {
    var secret = "the-secret-of-$id"
    var token: String? = "the-token-of-$id"
    var refusal: LinkRefusal? = null
    var version = LINK_VERSION

    /** Before the TV says whether it knows the phone. */
    var opening: suspend () -> Unit = {}

    /** What the TV does with the code; true lets the phone in. */
    var welcome: suspend (PairRequest) -> Welcome? = { if (it.code == "123456") Welcome(name, token) else null }

    /** What the TV does after the exchange of a computer; what isn't null lets it in. By itself it waits for the computer's yes. */
    var question: suspend (LinkChannel, LinkMatch) -> Welcome? = { channel, _ ->
        if (channel.incoming.firstOrNull() == MatchConfirmed) Welcome(name, token) else null
    }

    /** Replaces everything that the TV does. */
    var instead: (suspend (OkTransport) -> Unit)? = null
    val attempts = MutableStateFlow(0)
    val phones = MutableStateFlow(emptyList<LinkChannel>())
    val firsts = CopyOnWriteArrayList<LinkMessage>()
    val received = Channel<LinkMessage>(Channel.UNLIMITED)
    private var server: MockWebServer? = null

    fun start(): TestTv {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.url.encodedPath != LINK_PATH) return MockResponse(code = 404)
                    attempts.update { it + 1 }
                    val transport = OkTransport()
                    scope.launch { serve(transport) }
                    return MockResponse.Builder().webSocketUpgrade(transport).build()
                }
            }
            start(InetAddress.getByName("127.0.0.1"), 0)
        }
        return this
    }

    fun stop() {
        server?.close()
        server = null
    }

    val open get() = OpenTv(id, name, "127.0.0.1", server!!.port)
    val linked get() = LinkedTv(id, name, token!!, secret)
    fun invite(code: String = "123456") = LinkInvite("127.0.0.1", server!!.port, id, name, code, secret)

    private suspend fun serve(transport: OkTransport) {
        instead?.let { return it(transport) }
        if (version != LINK_VERSION) return transport.send(byteArrayOf(version.toByte()) + ByteArray(32))
        val opened = openAsTv(transport) { _, mode ->
            opening()
            refusal?.let(TvAnswer::Refuse) ?: when (mode) {
                LinkMode.Login -> TvAnswer.Accept(loginKey(secret, token!!))
                LinkMode.Pair -> TvAnswer.Accept(pairingKey(secret))
                LinkMode.Match -> TvAnswer.Match
            }
        }
        val channel = (opened as? OpenResult.Open)?.channel ?: return
        opened.match?.let { secret = it.secret }
        val first = channel.incoming.firstOrNull() ?: return
        firsts += first
        val answer = when (first) {
            is PairRequest -> welcome(first)
            is Login -> Welcome(name).takeIf { first.token == token }
            is MatchRequest -> question(channel, opened.match!!)
            else -> null
        }
        if (answer == null) return channel.close()
        channel.send(answer)
        phones.update { it + channel }
        channel.incoming.collect(received::send)
        phones.update { it - channel }
    }
}

internal class OkTransport : WebSocketListener(), LinkTransport {
    private val frames = Channel<ByteArray>(Channel.UNLIMITED)
    private val opened = Channel<WebSocket>(1)

    @Volatile
    var socket: WebSocket? = null

    override fun onOpen(webSocket: WebSocket, response: Response) {
        socket = webSocket
        opened.trySend(webSocket)
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        frames.trySend(bytes.toByteArray())
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(1000, null)
        frames.close()
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        frames.close()
    }

    override suspend fun send(frame: ByteArray) {
        check(awaitOpen().send(frame.toByteString()))
    }

    suspend fun awaitOpen(): WebSocket = socket ?: opened.receive()

    override suspend fun receive() = frames.receiveCatching().getOrNull()
    override suspend fun close() {
        socket?.close(1000, null)
        frames.close()
    }
}

/** A WebSocket without any library, so that the test decides what is read and how the connection ends. */
internal class RawTransport(private val socket: Socket) : LinkTransport {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = socket.getOutputStream()

    fun upgrade() {
        val headers = generateSequence { readLine() }.takeWhile(String::isNotEmpty).toList()
        val key = headers.first { it.startsWith("Sec-WebSocket-Key", ignoreCase = true) }.substringAfter(':').trim()
        val accept = MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encodeToByteArray())
        output.write(
            ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: ${Base64.getEncoder().encodeToString(accept)}\r\n\r\n").encodeToByteArray()
        )
    }

    /** Waits as long as the other side doesn't take them. */
    fun write(bytes: ByteArray) = output.write(bytes)

    fun frame(kind: Int, data: ByteArray): ByteArray {
        val size = if (data.size < 126) byteArrayOf(data.size.toByte()) else byteArrayOf(126, (data.size shr 8).toByte(), data.size.toByte())
        return byteArrayOf((0x80 or kind).toByte()) + size + data
    }

    override suspend fun send(frame: ByteArray) = write(frame(2, frame))

    override suspend fun receive(): ByteArray? {
        val kind = input.read() and 0xF
        val short = input.read() and 0x7F
        val size = if (short == 126) input.readUnsignedShort() else short
        val mask = ByteArray(4).also(input::readFully)
        val data = ByteArray(size).also(input::readFully)
        data.indices.forEach { data[it] = (data[it].toInt() xor mask[it % 4].toInt()).toByte() }
        return data.takeIf { kind == 2 }
    }

    override suspend fun close() = socket.close()

    private fun readLine() = generateSequence { input.read().takeIf { it >= 0 }?.toChar() }.takeWhile { it != '\n' }.joinToString("").trimEnd('\r')
}
