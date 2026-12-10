package com.programmersbox.mangaworldbaselineprofile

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

    if (!device.wait(Until.hasObject(By.res("reader_root")), 30_000)) {
        error("Reader never appeared")
    }

    repeat(3) {
        if (device.hasObject(By.res(RECENT_LIST))) return
        device.pressBack()
        device.wait(Until.hasObject(By.res(RECENT_LIST)), 3_000)
    }
}
