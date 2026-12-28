package com.programmersbox.manga.shared.reader.bar

import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Bookmark
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Bubbles
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Chapters
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Compare
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Divider
import com.programmersbox.datastore.mangasettings.ReaderBarItem.EditPage
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Gap
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Next
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Pages
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Previous
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Settings
import com.programmersbox.datastore.mangasettings.ReaderBarItem.Translate
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderBarEditorTest {
    private val today = defaultReaderBarLayout(ReaderBarDevice.Phone, hidePages = false)

    @Test
    fun seventhItemRefused() {
        val six = today.copy(items = today.items + Bookmark)
        val r = ReaderBarEditor.insert(six, Settings, BarZone.Bar, 0)
        assertTrue(r.full)
        assertEquals(six, r.layout)
        assertFalse(ReaderBarEditor.insert(six, Divider, BarZone.Bar, 2).full)
    }

    @Test
    fun reorderWithinBarIsNeverFull() {
        val six = today.copy(items = today.items + Bookmark)
        assertEquals(
            listOf(Next, Previous, Chapters, Pages, Translate, Bookmark),
            ReaderBarEditor.move(six, BarZone.Bar, 0, BarZone.Bar, 1).layout.items
        )
    }

    @Test
    fun separatorsStayOutOfMore() {
        assertEquals(today, ReaderBarEditor.insert(today, Divider, BarZone.More, 0).layout)
        val withGap = ReaderBarEditor.insert(today, Gap, BarZone.Bar, 2).layout
        assertEquals(withGap, ReaderBarEditor.insert(withGap, Gap, BarZone.Bar, 0).layout)
    }

    @Test
    fun insertExistingItemMoves() {
        val r = ReaderBarEditor.insert(today, Translate, BarZone.Bar, 0)
        assertFalse(r.full)
        assertEquals(listOf(Translate, Previous, Next, Chapters, Pages), r.layout.items)
        val withMore = today.copy(more = listOf(Bookmark))
        val m = ReaderBarEditor.insert(withMore, Bookmark, BarZone.Bar, 1).layout
        assertEquals(listOf(Previous, Bookmark, Next, Chapters, Pages, Translate), m.items)
        assertEquals(emptyList(), m.more)
        assertEquals(today, ReaderBarEditor.tapAdd(today, Next).layout)
    }

    @Test
    fun tapAddFallsBackToMoreThenFull() {
        val six = today.copy(items = today.items + Bookmark)
        assertEquals(listOf(Settings), ReaderBarEditor.tapAdd(six, Settings).layout.more)
        assertTrue(ReaderBarEditor.tapAdd(six, Settings).overflowedToMore)
        assertFalse(ReaderBarEditor.tapAdd(today, Settings).overflowedToMore)
        assertTrue(ReaderBarEditor.tapAdd(six.copy(moreMenuOff = true), Settings).full)
        assertFalse(ReaderBarEditor.tapAdd(six.copy(moreMenuOff = true), Settings).overflowedToMore)
    }

    @Test
    fun moreOffClearsMore() {
        assertEquals(emptyList(), ReaderBarEditor.setMoreMenu(today.copy(more = listOf(Bookmark)), on = false).more)
    }

    @Test
    fun setPagesAddsAndRemovesEveryPages() {
        val without = ReaderBarEditor.setPages(today, shown = false).layout
        assertFalse(Pages in without.items)
        assertEquals(today, ReaderBarEditor.setPages(without, shown = true).layout.copy(items = today.items))
        assertTrue(Pages in ReaderBarEditor.setPages(without, shown = true).layout.items)
    }

    @Test
    fun setPagesOnFullBarWithMoreOffIsRefused() {
        val full = ReaderBarLayout(items = listOf(Previous, Next, Chapters, Translate, Bookmark, Settings), moreMenuOff = true)
        val outcome = ReaderBarEditor.setPages(full, shown = true)
        assertTrue(outcome.full)
        assertEquals(full, outcome.layout)
        // With More on, Pages goes to More instead.
        assertFalse(ReaderBarEditor.setPages(full.copy(moreMenuOff = false), shown = true).full)
    }

    @Test
    fun availableListsUnusedAndAlwaysDivider() {
        val a = ReaderBarEditor.available(today, editPageSupported = false, translateToolsSupported = false)
        assertFalse(Previous in a)
        assertFalse(EditPage in a)
        assertFalse(Compare in a)
        assertFalse(Bubbles in a)
        assertTrue(Divider in a)
        assertTrue(Gap in a)
        val desktop = ReaderBarEditor.available(today, editPageSupported = true, translateToolsSupported = true)
        assertTrue(EditPage in desktop)
        assertTrue(Compare in desktop)
        assertTrue(Bubbles in desktop)
    }

    @Test
    fun supportedOnlyDropsUnsupportedItems() {
        val translator = ReaderBarLayout(items = listOf(Previous, Translate, Compare, Bubbles, Next), more = listOf(EditPage, Chapters))
        val android = ReaderBarEditor.supportedOnly(translator, editPageSupported = false, translateToolsSupported = false)
        assertEquals(listOf(Previous, Translate, Next), android.items)
        assertEquals(listOf(Chapters), android.more)
        assertEquals(translator, ReaderBarEditor.supportedOnly(translator, editPageSupported = true, translateToolsSupported = true))
    }

    @Test
    fun topBarLosesActionsOnBarOrInMore() {
        val l = today.copy(items = today.items + Bookmark, more = listOf(Settings))
        assertEquals(setOf(Translate, Bookmark, Settings), ReaderBarEditor.hiddenFromTopBar(l))
        assertEquals(setOf(Translate, Bookmark), ReaderBarEditor.hiddenFromTopBar(l.copy(moreMenuOff = true, more = emptyList())))
    }

    @Test
    fun desktopDefaultPresetMatchesDefault() {
        assertEquals(defaultReaderBarLayout(ReaderBarDevice.Desktop, false), readerBarPresets(ReaderBarDevice.Desktop, false).first().layout)
        assertEquals(
            listOf("Default", "Minimal", "Divided", "Translator", "Split", "Right hand", "Left hand"),
            readerBarPresets(ReaderBarDevice.Phone, false).map { it.name }
        )
    }

    @Test
    fun deviceForWindowSizeClass() {
        val android = listOf(ReaderBarDevice.Phone, ReaderBarDevice.Tablet)
        // Portrait phone.
        assertEquals(ReaderBarDevice.Phone, readerBarDevice(WindowWidthSizeClass.Compact, WindowHeightSizeClass.Medium, android))
        // Landscape phone: Medium width but Compact height stays Phone.
        assertEquals(ReaderBarDevice.Phone, readerBarDevice(WindowWidthSizeClass.Medium, WindowHeightSizeClass.Compact, android))
        assertEquals(ReaderBarDevice.Phone, readerBarDevice(WindowWidthSizeClass.Expanded, WindowHeightSizeClass.Compact, android))
        // Unfolded foldable.
        assertEquals(ReaderBarDevice.Tablet, readerBarDevice(WindowWidthSizeClass.Medium, WindowHeightSizeClass.Medium, android))
        assertEquals(ReaderBarDevice.Tablet, readerBarDevice(WindowWidthSizeClass.Expanded, WindowHeightSizeClass.Expanded, android))
        // Desktop at any size.
        assertEquals(
            ReaderBarDevice.Desktop,
            readerBarDevice(WindowWidthSizeClass.Compact, WindowHeightSizeClass.Compact, listOf(ReaderBarDevice.Desktop))
        )
    }

    @Test
    fun translateIsNotOfferedWhereItCannotRun() {
        val empty = ReaderBarLayout(items = listOf(Previous, Next))
        fun offered(translate: Boolean) =
            ReaderBarEditor.available(empty, editPageSupported = false, translateToolsSupported = false, translateSupported = translate)
        assertTrue(Translate in offered(translate = true))
        assertFalse(Translate in offered(translate = false))

        val holding = ReaderBarLayout(items = listOf(Previous, Translate, Next))
        assertEquals(
            listOf(Previous, Next),
            ReaderBarEditor.supportedOnly(holding, editPageSupported = false, translateToolsSupported = false, translateSupported = false).items,
        )
    }
}
