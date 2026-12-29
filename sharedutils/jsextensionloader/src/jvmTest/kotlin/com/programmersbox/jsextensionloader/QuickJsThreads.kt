package com.programmersbox.jsextensionloader

import kotlinx.coroutines.delay
import kotlin.test.assertEquals

fun threadNames(): List<String> = Thread.getAllStackTraces().keys.map { it.name }

/** A stopped dispatcher's thread takes a moment to end, so this waits for it. Needs real time, not runTest. */
suspend fun assertNoThreadStartingWith(prefix: String) {
    var left = threadNames().filter { it.startsWith(prefix) }
    var tries = 0
    while (left.isNotEmpty() && tries++ < 500) {
        delay(10)
        left = threadNames().filter { it.startsWith(prefix) }
    }
    assertEquals(emptyList(), left)
}
