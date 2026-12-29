package com.programmersbox.animeworldtv.link

import com.programmersbox.anime.shared.link.LINK_MAX_FRAME
import com.programmersbox.anime.shared.link.LINK_PATH
import com.programmersbox.anime.shared.link.LinkTransport
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.awaitClosed
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.InternalAPI
import io.ktor.utils.io.readLineStrict
import io.ktor.utils.io.writeStringUtf8
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.RawWebSocket
import io.ktor.websocket.WebSocketChannelsConfig
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MAX_LINE = 1024L
private const val MAX_HEADERS = 40

/** Frames that wait in either direction. They come from the network, so there has to be a limit. */
private const val WAITING_FRAMES = 4

private val STALLED = 10.seconds
private val GOODBYE = 1.seconds

/** A phone's WebSocket. */
internal class LinkSocket private constructor(
    private val socket: Socket,
    private val webSocket: WebSocketSession,
    /** A phone that says nothing for so long, not even an answer to [ping], is gone. */
    private val silence: Duration,
) : LinkTransport {

    private val closing = AtomicBoolean()

    override suspend fun send(frame: ByteArray) {
        withTimeoutOrNull(STALLED) {
            webSocket.send(Frame.Binary(true, frame))
            // Waits until Ktor's channel has taken the frame. Up to 1 MiB can wait in there for the phone.
            webSocket.flush()
        } ?: throw IOException("The phone doesn't read")
    }

    override suspend fun receive(): ByteArray? {
        while (true) {
            when (val frame = withTimeoutOrNull(silence) { webSocket.incoming.receiveCatching().getOrNull() }) {
                is Frame.Binary -> return frame.data.takeIf { frame.fin }
                is Frame.Ping -> webSocket.outgoing.trySend(Frame.Pong(frame.data))
                is Frame.Pong -> Unit
                else -> return null
            }
        }
    }

    fun ping() {
        webSocket.outgoing.trySend(Frame.Ping(ByteArray(0)))
    }

    override suspend fun close() {
        if (closing.getAndSet(true)) return
        // It queues behind the frames that were accepted
        webSocket.outgoing.trySend(Frame.Close(CloseReason(CloseReason.Codes.NORMAL, "")))
        webSocket.incoming.cancel()
    }

    /** Gives what was sent last a moment to arrive, then ends the connection whatever the phone does. */
    suspend fun finish() {
        close()
        withTimeoutOrNull(GOODBYE) {
            webSocket.coroutineContext.job.join()
            socket.close()
            socket.awaitClosed()
        }
        webSocket.cancel()
        socket.cut()
    }

    companion object {
        /** Null if whoever is there doesn't ask for [LINK_PATH] as a WebSocket, or is a web page. There is no timeout. */
        suspend fun accept(socket: Socket, context: CoroutineContext, silence: Duration): LinkSocket? {
            val input = socket.openReadChannel()
            val output = socket.openWriteChannel()
            if (input.readLineStrict(MAX_LINE) != "GET $LINK_PATH HTTP/1.1") return null
            var key: String? = null
            repeat(MAX_HEADERS) {
                val header = input.readLineStrict(MAX_LINE) ?: return null
                val name = header.substringBefore(':')
                // Browsers let any web page connect to any address, and always say which page it is. The apps never send it.
                if (name.equals("Origin", ignoreCase = true)) return null
                if (name.equals("Sec-WebSocket-Key", ignoreCase = true)) key = header.substringAfter(':').trim()
                if (header.isNotEmpty()) return@repeat

                output.writeStringUtf8(
                    "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Accept: ${webSocketAccept(key ?: return null)}\r\n\r\n"
                )
                output.flush()
                // Without limits, whoever is there could fill the TV's memory
                @OptIn(InternalAPI::class)
                val limits = WebSocketChannelsConfig().apply {
                    incoming = bounded(WAITING_FRAMES)
                    outgoing = bounded(WAITING_FRAMES)
                }
                return LinkSocket(socket, RawWebSocket(input, output, LINK_MAX_FRAME.toLong(), false, context, limits), silence)
            }
            return null
        }

        /** RFC 6455, 4.2.2. It shows that this is a WebSocket server, nothing more. */
        private fun webSocketAccept(key: String): String = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray())
        )
    }
}

/** Closes it now. `close` alone waits until the other side has read everything. */
internal fun Socket.cut() {
    socketContext.cancel()
    close()
}
