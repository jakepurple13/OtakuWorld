package com.programmersbox.manga.shared.reader.bar

import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class TranslateOptionsAnchorTest {

    private val onBar = ReaderBarLayout(items = listOf(ReaderBarItem.Previous, ReaderBarItem.Translate))
    private val inMore = ReaderBarLayout(items = listOf(ReaderBarItem.Previous), more = listOf(ReaderBarItem.Translate))
    private val absent = ReaderBarLayout(items = listOf(ReaderBarItem.Previous))

    @Test
    fun barWinsOverTopBar() {
        assertEquals(TranslateOptionsAnchor.Bar, translateOptionsAnchor(onBar, translateOnTopBar = true))
    }

    @Test
    fun moreAnchorsOnMoreButton() {
        assertEquals(TranslateOptionsAnchor.More, translateOptionsAnchor(inMore, translateOnTopBar = true))
        assertEquals(TranslateOptionsAnchor.More, translateOptionsAnchor(inMore, translateOnTopBar = false))
    }

    @Test
    fun moreOffIgnoresMoreList() {
        assertEquals(TranslateOptionsAnchor.None, translateOptionsAnchor(inMore.copy(moreMenuOff = true), translateOnTopBar = false))
    }

    @Test
    fun desktopTopBarWhenNotOnFloatingBar() {
        assertEquals(TranslateOptionsAnchor.TopBar, translateOptionsAnchor(absent, translateOnTopBar = true))
    }

    @Test
    fun absentEverywhereIsNone() {
        assertEquals(TranslateOptionsAnchor.None, translateOptionsAnchor(absent, translateOnTopBar = false))
    }
}
