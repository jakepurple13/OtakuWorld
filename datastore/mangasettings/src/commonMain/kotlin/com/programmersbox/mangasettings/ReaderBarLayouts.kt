package com.programmersbox.mangasettings

import com.programmersbox.datastore.mangasettings.MangaSettings
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout

enum class ReaderBarDevice { Phone, Tablet, Desktop }

/** Most counted items (everything but Gap and Divider) the bar holds. */
const val MaxBarItems = 6

val ReaderBarItem.isSeparator: Boolean
    get() = this == ReaderBarItem.Gap || this == ReaderBarItem.Divider

fun defaultReaderBarLayout(device: ReaderBarDevice, hidePages: Boolean): ReaderBarLayout = ReaderBarLayout(
    items = buildList {
        add(ReaderBarItem.Previous)
        add(ReaderBarItem.Next)
        add(ReaderBarItem.Chapters)
        if (!hidePages) add(ReaderBarItem.Pages)
        // Desktop keeps the translate action in the top bar.
        if (device != ReaderBarDevice.Desktop) add(ReaderBarItem.Translate)
    }
)

/** Enforces the layout invariants: no separators in More, one Gap, [MaxBarItems] counted items, empty More when off. */
fun ReaderBarLayout.normalized(): ReaderBarLayout {
    var seenGap = false
    val deduped = items.filter { item ->
        if (item != ReaderBarItem.Gap) true else !seenGap.also { seenGap = true }
    }
    var counted = 0
    val overflow = mutableListOf<ReaderBarItem>()
    val kept = deduped.filter { item ->
        when {
            item.isSeparator -> true
            ++counted <= MaxBarItems -> true
            else -> false.also { overflow += item }
        }
    }
    val newMore = if (moreMenuOff) emptyList() else overflow + more.filterNot { it.isSeparator }
    return copy(items = kept, more = newMore)
}

fun MangaSettings.readerBarLayout(device: ReaderBarDevice): ReaderBarLayout {
    val stored = when (device) {
        ReaderBarDevice.Phone -> phoneBar
        ReaderBarDevice.Tablet -> tabletBar
        ReaderBarDevice.Desktop -> desktopBar
    }
    return stored?.normalized() ?: defaultReaderBarLayout(device, hidePageNumberInBar)
}
