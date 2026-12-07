package com.programmersbox.animeworldbaselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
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

    // Every UiAutomator lookup first waits for the app to go idle (default up to 10 s). A playing
    // video never idles, so one lookup can outlast the short clip and the player is missed.
    val configurator = Configurator.getInstance()
    val idleTimeout = configurator.waitForIdleTimeout
    configurator.setWaitForIdleTimeout(500)
    try {
        if (!device.wait(Until.hasObject(By.res("reader_root")), 60_000)) {
            error("Reader never appeared")
        }

        // Let the short sample clip finish: the player closes itself on end and saves position 0.
        // Leaving mid-clip saves the position, so the next iteration resumes near the end and the
        // player is gone again before UiAutomator sees it.
        if (!device.wait(Until.hasObject(By.res("chapter_row")), 60_000)) {
            error("Player never closed after the clip ended")
        }
    } finally {
        configurator.setWaitForIdleTimeout(idleTimeout)
    }

    repeat(3) {
        if (device.hasObject(By.res(RECENT_LIST))) return
        device.pressBack()
        device.wait(Until.hasObject(By.res(RECENT_LIST)), 3_000)
    }
}
