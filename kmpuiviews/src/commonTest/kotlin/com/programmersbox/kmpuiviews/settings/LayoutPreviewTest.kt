package com.programmersbox.kmpuiviews.settings

import com.programmersbox.datastore.GridChoice
import com.programmersbox.kmpuiviews.presentation.settings.behavior.previewColumns
import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutPreviewTest {
    @Test
    fun phoneColumns() {
        assertEquals(4, previewColumns(GridChoice.FullAdaptive, tablet = false))
        assertEquals(3, previewColumns(GridChoice.Adaptive, tablet = false))
        assertEquals(3, previewColumns(GridChoice.Fixed, tablet = false))
    }

    @Test
    fun tabletColumns() {
        assertEquals(8, previewColumns(GridChoice.FullAdaptive, tablet = true))
        assertEquals(6, previewColumns(GridChoice.Adaptive, tablet = true))
        assertEquals(5, previewColumns(GridChoice.Fixed, tablet = true))
    }
}
