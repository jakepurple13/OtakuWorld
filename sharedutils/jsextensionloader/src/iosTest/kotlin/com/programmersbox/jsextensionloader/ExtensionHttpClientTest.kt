package com.programmersbox.jsextensionloader

import io.ktor.client.request.get
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.value
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import platform.posix.AF_INET
import platform.posix.SOCK_STREAM
import platform.posix.bind
import platform.posix.close
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import kotlin.test.Test
import kotlin.test.assertIsNot
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalForeignApi::class)
class ExtensionHttpClientTest {
    @Test
    fun aServerThatNeverAnswersIsGivenUpOn() = memScoped {
        // The system completes connections to a listening socket, but nothing ever answers them.
        val server = socket(AF_INET, SOCK_STREAM, 0)
        val address = alloc<sockaddr_in>()
        address.sin_family = AF_INET.toUByte()
        address.sin_addr.s_addr = 0x0100007Fu
        address.sin_port = 0u
        bind(server, address.ptr.reinterpret(), sizeOf<sockaddr_in>().toUInt())
        listen(server, 5)
        val length = alloc<socklen_tVar>().apply { value = sizeOf<sockaddr_in>().toUInt() }
        getsockname(server, address.ptr.reinterpret(), length.ptr)
        val networkPort = address.sin_port.toInt()
        val port = ((networkPort and 0xFF) shl 8) or (networkPort shr 8)

        val client = extensionHttpClient(silenceTimeoutSeconds = 1.0)
        val failure = runBlocking {
            runCatching { withTimeout(15.seconds) { client.get("http://127.0.0.1:$port/") } }.exceptionOrNull()
        }
        client.close()
        close(server)

        assertNotNull(failure)
        assertIsNot<TimeoutCancellationException>(failure, "The request was still waiting when the test gave up")
    }
}
