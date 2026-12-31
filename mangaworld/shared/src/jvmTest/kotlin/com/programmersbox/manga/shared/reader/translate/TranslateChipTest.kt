package com.programmersbox.manga.shared.reader.translate

import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Box
import com.programmersbox.manga.pagetranslate.model.Bubble
import kotlin.test.Test
import kotlin.test.assertEquals

class TranslateChipTest {
    private val bubbles = (0 until 3).map { Bubble(it, Box(0f, 0f, 1f, 1f), null, isSfx = false, vertical = false) }

    @Test
    fun progressStages_labelAndCurrentStep() {
        assertEquals(
            ChipMessage("Finding text · page 3", ChipProgress(ChipStep.Find)),
            chipMessage(PageStage.Finding, 3, emptyList()),
        )
        assertEquals(
            ChipMessage("Reading 3 bubbles", ChipProgress(ChipStep.Read)),
            chipMessage(PageStage.Found(bubbles, 10, 10), 3, emptyList()),
        )
        assertEquals(
            ChipMessage("Reading 1 bubble", ChipProgress(ChipStep.Read)),
            chipMessage(PageStage.Found(bubbles.take(1), 10, 10), 3, emptyList()),
        )
        assertEquals(
            ChipMessage("Lettering page 3", ChipProgress(ChipStep.Letter)),
            chipMessage(PageStage.Lettering, 3, emptyList()),
        )
    }

    @Test
    fun translating_countsFromOne_capsAtTotal_andFillsDoneOverTotal() {
        fun at(done: Int) = chipMessage(PageStage.Translating(bubbles, 10, 10, done, 3), 3, emptyList())
        assertEquals(ChipMessage("Translating 1 of 3", ChipProgress(ChipStep.Translate, 0f)), at(0))
        assertEquals(ChipMessage("Translating 2 of 3", ChipProgress(ChipStep.Translate, 1 / 3f)), at(1))
        assertEquals(ChipMessage("Translating 3 of 3", ChipProgress(ChipStep.Translate, 2 / 3f)), at(2))
        assertEquals(ChipMessage("Translating 3 of 3", ChipProgress(ChipStep.Translate, 1f)), at(3))
    }

    @Test
    fun `DownloadingPack without bytes is indeterminate`() {
        assertEquals(
            ChipMessage("Downloading Japanese pack", ChipProgress(ChipStep.Translate)),
            chipMessage(PageStage.DownloadingPack(TranslatorPack("ja", "Japanese pack")), 3, emptyList()),
        )
        // A size without bytes done yet (or bytes without a size) stays indeterminate too.
        assertEquals(
            ChipMessage("Downloading Offline translator", ChipProgress(ChipStep.Translate)),
            chipMessage(PageStage.DownloadingPack(TranslatorPack("library", "Offline translator", 7_700_000)), 3, emptyList()),
        )
    }

    @Test
    fun `DownloadingPack with bytes shows MB`() {
        assertEquals(
            ChipMessage("Downloading Offline translator · 3.9 of 7.7 MB", ChipProgress(ChipStep.Translate, 0.5f)),
            chipMessage(PageStage.DownloadingPack(TranslatorPack("library", "Offline translator", 7_700_000), 3_850_000), 3, emptyList()),
        )
    }

    @Test
    fun noText_hasNoSteps() {
        assertEquals(ChipMessage("No text on this page", autoHide = true), chipMessage(PageStage.NoText, 3, emptyList()))
    }

    @Test
    fun failed_showsReason_andRetryOnlyWhenRetryable() {
        assertEquals(
            ChipMessage("Couldn't translate this page.", retry = true),
            chipMessage(PageStage.Failed("Couldn't translate this page."), 3, emptyList()),
        )
        assertEquals(
            ChipMessage("Long-strip pages aren't supported yet.", onceKey = "longStrip"),
            chipMessage(PageStage.Failed("Long-strip pages aren't supported yet.", retryable = false), 3, emptyList()),
        )
    }

    @Test
    fun sameLanguage_saysSo() {
        assertEquals(
            ChipMessage("Page is already in the target language", autoHide = true),
            chipMessage(PageStage.SameLanguage, 3, emptyList()),
        )
    }

    @Test
    fun badgeState_followsDoneCount() {
        // Before translation starts every bubble waits.
        assertEquals(List(3) { BadgeState.Waiting }, (0 until 3).map { badgeState(it, null) })
        assertEquals(listOf(BadgeState.Working, BadgeState.Waiting, BadgeState.Waiting), (0 until 3).map { badgeState(it, 0) })
        assertEquals(listOf(BadgeState.Done, BadgeState.Working, BadgeState.Waiting), (0 until 3).map { badgeState(it, 1) })
        assertEquals(List(3) { BadgeState.Done }, (0 until 3).map { badgeState(it, 3) })
    }
}
