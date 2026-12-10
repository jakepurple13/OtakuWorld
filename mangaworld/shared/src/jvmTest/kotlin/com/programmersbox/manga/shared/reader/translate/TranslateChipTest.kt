package com.programmersbox.manga.shared.reader.translate

import com.programmersbox.manga.pagetranslate.PageStage
import kotlin.test.Test
import kotlin.test.assertEquals

class TranslateChipTest {
    @Test
    fun failed_showsReason_andRetryOnlyWhenRetryable() {
        assertEquals(
            ChipMessage("Couldn't translate: bad json ·", retry = true),
            chipMessage(PageStage.Failed("bad json"), 3, emptyList()),
        )
        assertEquals(
            ChipMessage("Long-strip pages aren't supported yet"),
            chipMessage(PageStage.Failed("Long-strip pages aren't supported yet", retryable = false), 3, emptyList()),
        )
    }

    @Test
    fun sameLanguage_saysSo() {
        assertEquals(
            ChipMessage("Page is already in the target language", autoHide = true),
            chipMessage(PageStage.SameLanguage, 3, emptyList()),
        )
    }
}
