package com.programmersbox.lnreader.runtime

data class LnRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val body: ByteArray?,
)

data class LnResponse(
    val status: Int,
    val statusText: String,
    val url: String,
    val headers: List<Pair<String, String>>,
    val body: ByteArray,
)

/** Does the network requests a plugin asks for. */
fun interface LnFetcher {
    suspend fun fetch(request: LnRequest): LnResponse
}
