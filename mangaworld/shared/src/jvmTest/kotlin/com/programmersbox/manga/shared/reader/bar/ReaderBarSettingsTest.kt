package com.programmersbox.manga.shared.reader.bar

import com.programmersbox.datastore.createProtobuf
import com.programmersbox.datastore.mangasettings.MangaSettings
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Bookmark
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
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.normalized
import com.programmersbox.mangasettings.readerBarLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderBarSettingsTest {
    private fun handling(): MangaNewSettingsHandling {
        val file = File.createTempFile("manga-settings-test", ".preferences_pb").also {
            it.delete()
            it.deleteOnExit()
        }
        return MangaNewSettingsHandling(
            createProtobuf(serializer = MangaNewSettingsSerializer, fileName = file.absolutePath)
        )
    }

    @Test
    fun unsetLayoutIsDefault() {
        val s = MangaNewSettingsSerializer.defaultValue
        assertEquals(listOf(Previous, Next, Chapters, Pages, Translate), s.readerBarLayout(ReaderBarDevice.Phone).items)
        assertEquals(listOf(Previous, Next, Chapters, Pages, Translate), s.readerBarLayout(ReaderBarDevice.Tablet).items)
        assertEquals(listOf(Previous, Next, Chapters, Pages), s.readerBarLayout(ReaderBarDevice.Desktop).items)
    }

    @Test
    fun hiddenPagesCarriesOver() {
        val s = MangaNewSettingsSerializer.defaultValue.copy(hidePageNumberInBar = true)
        assertEquals(listOf(Previous, Next, Chapters, Translate), s.readerBarLayout(ReaderBarDevice.Phone).items)
    }

    @Test
    fun layoutsAreSeparatePerDevice() = runBlocking {
        val h = handling()
        h.updateReaderBarLayout(ReaderBarDevice.Tablet) { it.copy(items = listOf(Pages)) }
        assertEquals(listOf(Pages), h.readerBarLayout(ReaderBarDevice.Tablet).first().items)
        assertEquals(5, h.readerBarLayout(ReaderBarDevice.Phone).first().items.size)
    }

    @Test
    fun normalizesBadLayouts() {
        val bad = ReaderBarLayout(
            items = listOf(Previous, Gap, Next, Chapters, Gap, Pages, Translate, Bookmark, Settings, Divider),
            more = listOf(Divider, Gap, Compare),
        ).normalized()
        assertEquals(listOf(Previous, Gap, Next, Chapters, Pages, Translate, Bookmark, Divider), bad.items)
        assertEquals(listOf(Settings, Compare), bad.more)
        assertEquals(emptyList(), bad.copy(moreMenuOff = true).normalized().more)
    }

    @Test
    fun layoutRoundTripsThroughProto() {
        val s = MangaSettings(
            phoneBar = ReaderBarLayout(items = listOf(Divider, Pages, Divider), style = ReaderBarStyle.Split, compact = true)
        )
        assertEquals(s.phoneBar, MangaSettings.ADAPTER.decode(s.encode()).phoneBar)
    }
}
