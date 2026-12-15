package com.programmersbox.manga.shared.reader.bar

import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import com.programmersbox.datastore.mangasettings.ReaderBarAlign
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Bookmark
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Bubbles
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Chapters
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Compare
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Divider
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Gap
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Next
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Pages
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Previous
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Settings
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Translate
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderBarStyle
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import com.programmersbox.mangasettings.normalized

data class ReaderBarPreset(val name: String, val layout: ReaderBarLayout)

/** Only "Default" follows [hidePages]; the others always hold Pages. */
fun readerBarPresets(device: ReaderBarDevice, hidePages: Boolean): List<ReaderBarPreset> {
    val handed = ReaderBarLayout(
        items = listOf(Previous, Pages, Next, Divider, Translate),
        more = listOf(Chapters, Bookmark),
        style = ReaderBarStyle.Toolbar,
        hideLabels = true,
    )
    return listOf(
        ReaderBarPreset("Default", defaultReaderBarLayout(device, hidePages)),
        ReaderBarPreset(
            "Minimal",
            ReaderBarLayout(
                items = listOf(Previous, Pages, Next),
                more = listOf(Chapters, Translate, Settings),
                hideLabels = true,
            )
        ),
        ReaderBarPreset(
            "Divided",
            ReaderBarLayout(
                items = listOf(Previous, Next, Divider, Chapters, Pages, Divider, Translate),
                more = listOf(Bookmark),
            )
        ),
        ReaderBarPreset(
            "Translator",
            ReaderBarLayout(
                items = listOf(Previous, Translate, Compare, Bubbles, Next),
                more = listOf(Chapters, Pages),
            )
        ),
        ReaderBarPreset(
            "Split",
            ReaderBarLayout(
                items = listOf(Previous, Chapters, Gap, Pages, Next),
                more = listOf(Translate),
                style = ReaderBarStyle.Split,
                hideLabels = true,
            )
        ),
        ReaderBarPreset("Right hand", handed.copy(align = ReaderBarAlign.End)),
        ReaderBarPreset("Left hand", handed.copy(align = ReaderBarAlign.Start)),
    ).map { it.copy(layout = it.layout.normalized()) }
}

/**
 * The device whose layout applies at [width] by [height]; [devices] is what the platform offers.
 * A Compact side in either direction is a phone (so a landscape phone stays Phone).
 */
fun readerBarDevice(
    width: WindowWidthSizeClass,
    height: WindowHeightSizeClass,
    devices: List<ReaderBarDevice>,
): ReaderBarDevice {
    val phone = width == WindowWidthSizeClass.Compact || height == WindowHeightSizeClass.Compact
    val wanted = if (phone) ReaderBarDevice.Phone else ReaderBarDevice.Tablet
    return if (wanted in devices) wanted else devices.first()
}
