package com.programmersbox.manga.shared.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.manga.shared.settings.readerbar.DragSource
import com.programmersbox.manga.shared.settings.readerbar.DragZone
import com.programmersbox.manga.shared.settings.readerbar.dropOutcome
import com.programmersbox.manga.shared.settings.readerbar.insertionIndex
import com.programmersbox.manga.shared.settings.readerbar.isRemoval
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BarDragMathTest {
    private val phoneDefault = defaultReaderBarLayout(ReaderBarDevice.Phone, hidePages = false)

    @Test
    fun barIndexCountsCentresLeftOfPointer() {
        val boxes = listOf(0f, 50f, 100f).map { Rect(it, 0f, it + 50f, 50f) }
        assertEquals(0, insertionIndex(boxes, Offset(10f, 25f), horizontalOnly = true))
        assertEquals(1, insertionIndex(boxes, Offset(60f, 25f), horizontalOnly = true))
        assertEquals(3, insertionIndex(boxes, Offset(140f, 25f), horizontalOnly = true))
    }

    @Test
    fun chipIndexGoesRowThenX() {
        // Row 1: chips 0, 1. Row 2: chips 2, 3.
        val chips = listOf(
            Rect(0f, 0f, 80f, 30f),
            Rect(90f, 0f, 170f, 30f),
            Rect(0f, 40f, 80f, 70f),
            Rect(90f, 40f, 170f, 70f),
        )
        assertEquals(2, insertionIndex(chips, Offset(20f, 55f), horizontalOnly = false))
        assertEquals(4, insertionIndex(chips, Offset(20f, 200f), horizontalOnly = false))
    }

    @Test
    fun separatorOnMoreOrOutsideRemoves() {
        val withDivider = phoneDefault.copy(items = phoneDefault.items + ReaderBarItem.Divider)
        val source = DragSource(ReaderBarItem.Divider, DragZone.Bar, withDivider.items.lastIndex)
        assertEquals(phoneDefault, dropOutcome(withDivider, source, DragZone.More, 0).layout)
        assertEquals(phoneDefault, dropOutcome(withDivider, source, null, 0).layout)
    }

    @Test
    fun availableDroppedOutsideIsNoOp() {
        val source = DragSource(ReaderBarItem.Bookmark, DragZone.Available, 0)
        assertEquals(phoneDefault, dropOutcome(phoneDefault, source, null, 0).layout)
        assertEquals(phoneDefault, dropOutcome(phoneDefault, source, DragZone.Available, 0).layout)
    }

    @Test
    fun availableOntoFullBarRefusesNotOverflows() {
        val six = phoneDefault.copy(items = phoneDefault.items + ReaderBarItem.Bookmark)
        val outcome = dropOutcome(six, DragSource(ReaderBarItem.Settings, DragZone.Available, 0), DragZone.Bar, 2)
        assertTrue(outcome.full)
        assertEquals(six, outcome.layout)
    }

    @Test
    fun removalCoversOutsideAvailableAndSeparatorOnMore() {
        val pages = DragSource(ReaderBarItem.Pages, DragZone.Bar, 3)
        assertTrue(isRemoval(pages, null))
        assertTrue(isRemoval(pages, DragZone.Available))
        assertFalse(isRemoval(pages, DragZone.More))
        assertTrue(isRemoval(DragSource(ReaderBarItem.Divider, DragZone.Bar, 0), DragZone.More))
        assertFalse(isRemoval(DragSource(ReaderBarItem.Bookmark, DragZone.Available, 0), null))
    }
}
