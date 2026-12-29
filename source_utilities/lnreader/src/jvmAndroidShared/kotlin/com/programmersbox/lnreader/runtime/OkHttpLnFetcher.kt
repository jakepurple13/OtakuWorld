package com.programmersbox.lnreader.runtime

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.IOException
import kotlin.coroutines.resumeWithException

/** The most that is read of one response, after decompression. */
internal const val MAX_BODY_BYTES = 8L * 1024 * 1024

private const val MAX_COOKIES = 300

/** Headers that OkHttp sets itself. It only decompresses a response when it asked for the compression. */
private val OKHTTP_HEADERS = setOf("accept-encoding", "connection")

private val METHODS_WITH_BODY = setOf("POST", "PUT", "PATCH")

/**
 * Does a plugin's requests with [client]'s connections and LNReader's default headers. Each instance keeps its own
 * cookies in memory, so use one per plugin.
 */
class OkHttpLnFetcher(client: OkHttpClient, userAgent: String) : LnFetcher {
    private val client = client.newBuilder()
        .cookieJar(MemoryCookieJar())
        .addNetworkInterceptor(::addPluginCookies)
        .build()

    private val defaultHeaders = mapOf(
        "Accept" to "*/*",
        "Accept-Language" to "*",
        "Sec-Fetch-Mode" to "cors",
        "Cache-Control" to "max-age=0",
        "User-Agent" to userAgent,
    )

    override suspend fun fetch(request: LnRequest): LnResponse {
        val url = request.url.toHttpUrlOrNull() ?: throw IOException("Only http and https links can be opened")
        val body = request.body ?: if (request.method in METHODS_WITH_BODY) ByteArray(0) else null
        val builder = Request.Builder().url(url).method(request.method, body?.toRequestBody())
        // Replaces a header of the same name in any case, so the plugin's own win.
        (defaultHeaders + request.headers).forEach { (name, value) ->
            if (name.lowercase() !in OKHTTP_HEADERS) builder.header(name, value)
        }
        val built = builder.build()
        val cookies = built.header("Cookie") ?: return client.newCall(built).await()
        val withoutCookies = built.newBuilder().removeHeader("Cookie").tag(PluginCookies::class.java, PluginCookies(url, cookies))
        return client.newCall(withoutCookies.build()).await()
    }

    /**
     * OkHttp would replace the plugin's `Cookie` header with the stored cookies, and send it on after a redirect. This
     * runs for each request of a redirect chain, after the stored cookies were added.
     */
    private fun addPluginCookies(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val own = request.tag(PluginCookies::class.java)
        if (own == null || request.url.host != own.url.host || (own.url.isHttps && !request.url.isHttps)) return chain.proceed(request)
        val names = own.header.split(';').map { it.cookieName() }
        val stored = request.header("Cookie")?.split(';').orEmpty().map { it.trim() }.filter { it.cookieName() !in names }
        return chain.proceed(request.newBuilder().header("Cookie", (stored + own.header).joinToString("; ")).build())
    }

    private fun String.cookieName() = substringBefore('=').trim()

    private suspend fun Call.await(): LnResponse = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                // The body is read here, so that cancelling stops that too.
                override fun onResponse(call: Call, response: Response) =
                    continuation.resumeWith(runCatching { response.use { it.toLnResponse() } })
            },
        )
    }

    private fun Response.toLnResponse() = LnResponse(
        status = code,
        statusText = message,
        url = request.url.toString(),
        headers = headers.toList(),
        body = body.readLimited(),
    )

    private fun ResponseBody.readLimited(): ByteArray {
        val source = source()
        if (source.request(MAX_BODY_BYTES + 1)) throw IOException("The response is too large")
        return source.buffer.readByteArray()
    }
}

/** The `Cookie` [header] that a plugin sent with its request to [url]. */
private class PluginCookies(val url: HttpUrl, val header: String)

private class MemoryCookieJar : CookieJar {
    private val cookies = mutableListOf<Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { new ->
            this.cookies.removeAll { it.name == new.name && it.domain == new.domain && it.path == new.path }
            this.cookies += new
        }
        removeExpired()
        while (this.cookies.size > MAX_COOKIES) this.cookies.removeAt(0)
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        removeExpired()
        return cookies.filter { it.matches(url) }
    }

    private fun removeExpired() {
        val now = System.currentTimeMillis()
        cookies.removeAll { it.expiresAt <= now }
    }
}
