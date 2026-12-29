package com.programmersbox.lnreader.runtime

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/** What the bundled script asks of Kotlin; the JavaScript side is `runtime-js/src/host.js`. */
@Serializable
internal sealed interface LnEvent {
    /** Work whose result goes back through `__ln.settle(id, …)`. */
    sealed interface Work : LnEvent {
        val id: Int
        val call: Int
    }

    /** [body] is text, or base64 when [base64] is set. A response in another charset than UTF-8 names its [charset]. */
    @Serializable
    @SerialName("request")
    data class Request(
        override val id: Int,
        override val call: Int,
        val url: String,
        val method: String,
        val headers: Map<String, String>,
        val body: String? = null,
        val base64: Boolean = false,
        val charset: String? = null,
    ) : Work

    /** [delay] is in milliseconds. */
    @Serializable
    @SerialName("timer")
    data class Timer(override val id: Int, override val call: Int, val delay: Long) : Work

    /** The script no longer wants the result of the [Work] with this [id]. */
    @Serializable
    @SerialName("abort")
    data class Abort(val id: Int) : LnEvent

    /** A storage write, or a removal when [value] is null. */
    @Serializable
    @SerialName("store")
    data class Store(val key: String, val value: String?) : LnEvent

    @Serializable
    @SerialName("log")
    data class Log(val level: String, val message: String) : LnEvent

    /** The promise of a plugin call settled. */
    @Serializable
    @SerialName("settled")
    data class Settled(val call: Int, val value: JsonElement = JsonNull, val error: Error? = null) : LnEvent

    @Serializable
    data class Error(val message: String, val code: String? = null)
}

/** The result of an [LnEvent.Request]. */
@Serializable
internal class LnFetchResult(
    val status: Int,
    val statusText: String,
    val url: String,
    val headers: List<List<String>>,
    val body: String,
    val base64: Boolean,
)
