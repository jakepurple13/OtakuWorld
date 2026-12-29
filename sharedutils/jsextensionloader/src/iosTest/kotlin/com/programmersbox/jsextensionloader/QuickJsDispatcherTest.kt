package com.programmersbox.jsextensionloader

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import platform.posix.pthread_self
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

private fun script(name: String) = """
// name: $name
// version: 1.0.0

function request() { return { url: "https://example.com", headers: {} }; }
function items() { return [ { title: "$name", url: "https://example.com/item", imageUrl: null } ]; }

function getPopularRequest(page) { return request(); }
function getPopularParse(page, body) { return items(); }
function getLatestRequest(page) { return request(); }
function getLatestParse(page, body) { return items(); }
function searchRequest(query, page) { return request(); }
function searchParse(query, page, body) { return items(); }
function getDetailRequest(url) { return request(); }
function getDetailParse(url, body) { return {}; }
function getContentRequest(url) { return request(); }
function getContentParse(url, body) { return {}; }
""".trimIndent()

private object EmptyHostBridge : HostBridge {
    override suspend fun httpGet(url: String, headersJson: String): String = ""
}

@OptIn(ExperimentalForeignApi::class)
class QuickJsDispatcherTest {

    private fun threadId(): String = pthread_self().toString()

    @Test
    fun dispatcherStaysOnOneThread() = runBlocking {
        val testThread = threadId()
        val dispatcher = singleThreadQuickJsDispatcher("quickjs-test")
        try {
            val threads = List(50) {
                async {
                    withContext(dispatcher) {
                        delay(1)
                        threadId()
                    }
                }
            }.awaitAll().toSet()

            assertEquals(1, threads.size, "Ran on $threads")
            assertNotEquals(testThread, threads.single())
        } finally {
            closeQuickJsDispatcher(dispatcher)
        }
    }

    @Test
    fun quickJsSurvivesInterleavedUse() = runBlocking {
        val loader = JSExtensionLoader(EmptyHostBridge)
        val extensions = listOf("First", "Second").map { loader.load(script(it), "$it.js", null) }
        try {
            val titles = List(20) { index ->
                async { extensions[index % 2].getPopular(1).single().title }
            }.awaitAll()

            assertEquals(List(20) { if (it % 2 == 0) "First" else "Second" }, titles)
        } finally {
            extensions.forEach {
                it.close()
                it.awaitClosed()
            }
        }
    }
}
