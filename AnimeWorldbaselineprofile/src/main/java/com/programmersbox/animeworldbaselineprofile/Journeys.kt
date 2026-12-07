package com.programmersbox.animeworldbaselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

private const val RECENT_LIST = "recent_list"
private val EXAMPLE_CARD = By.res("item_card").hasDescendant(By.text("Example"))

/** API 33+ asks for notifications on first launch; that dialog hides Recent from UiAutomator. */
fun MacrobenchmarkScope.grantNotificationPermission() {
    device.executeShellCommand("pm grant $packageName android.permission.POST_NOTIFICATIONS")
}

fun MacrobenchmarkScope.waitForRecent() {
    if (!device.wait(Until.hasObject(By.res(RECENT_LIST)), 30_000)) {
        error("Recent list never appeared")
    }
    if (!device.wait(Until.hasObject(EXAMPLE_CARD), 30_000)) {
        error("Example item card never appeared")
    }
}

fun MacrobenchmarkScope.browseAndOpen() {
    val list = device.findObject(By.res(RECENT_LIST)) ?: error("Recent list missing")
    list.setGestureMargin(device.displayWidth / 5)
    list.fling(Direction.DOWN)
    list.fling(Direction.UP)

    val card = device.findObject(EXAMPLE_CARD)
        ?: error("Example item card missing")
    card.click()

    if (!device.wait(Until.hasObject(By.res("chapter_row")), 30_000)) {
        error("Chapter rows never appeared")
    }
    (device.findObject(By.res("chapter_row")) ?: error("Chapter row missing")).click()

    // The player forces landscape. Its tag can stay hidden from UiAutomator while the episode loading
    // overlay (an opaque Dialog window) still covers it, which on a slow CI emulator lasts the whole
    // short clip. The rotation is visible either way.
    if (!waitUntil(60_000) { device.hasObject(By.res("reader_root")) || !device.isNaturalOrientation }) {
        error("Reader never appeared")
    }

    // Let the short sample clip finish: the player closes itself on end and saves position 0.
    // Leaving mid-clip saves the position, so the next iteration resumes near the end and the
    // player is gone again before UiAutomator sees it.
    if (!device.wait(Until.hasObject(By.res("chapter_row")), 60_000)) {
        error("Player never closed after the clip ended")
    }

    repeat(3) {
        if (device.hasObject(By.res(RECENT_LIST))) return
        device.pressBack()
        device.wait(Until.hasObject(By.res(RECENT_LIST)), 3_000)
    }
}

private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
        if (condition()) return true
        Thread.sleep(250)
    }
    return false
}
