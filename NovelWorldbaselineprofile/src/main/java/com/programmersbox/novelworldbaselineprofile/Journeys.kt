package com.programmersbox.novelworldbaselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until

private const val RECENT_LIST = "recent_list"

fun MacrobenchmarkScope.waitForRecent() {
    if (!device.wait(Until.hasObject(By.res(RECENT_LIST)), 30_000)) {
        error("Recent list never appeared")
    }
}

fun MacrobenchmarkScope.browseAndOpen() {
    val list = device.findObject(By.res(RECENT_LIST)) ?: error("Recent list missing")
    list.setGestureMargin(device.displayWidth / 5)
    list.fling(Direction.DOWN)
    list.fling(Direction.UP)

    val card = device.findObject(By.res("item_card").hasDescendant(By.text("Example")))
        ?: error("Example item card missing")
    card.click()

    if (!device.wait(Until.hasObject(By.res("chapter_row")), 30_000)) {
        error("Chapter rows never appeared")
    }
    device.findObject(By.res("chapter_row")).click()

    if (!device.wait(Until.hasObject(By.res("reader_root")), 30_000)) {
        error("Reader never appeared")
    }

    repeat(3) {
        if (device.hasObject(By.res(RECENT_LIST))) return
        device.pressBack()
        device.wait(Until.hasObject(By.res(RECENT_LIST)), 3_000)
    }
}
