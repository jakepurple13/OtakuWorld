package com.programmersbox.manga.shared.translate

import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import kotlin.test.Test
import kotlin.test.assertEquals

class ChapterTranslateStateTest {

    private fun state(phase: QueuePhase, done: Int = 6, total: Int = 19, pack: String? = null, error: String? = null, target: String? = null) =
        chapterTranslateState(phase, done, total, pack, error, target)

    @Test
    fun everyPhase_mapsToRowState() {
        assertEquals(ChapterTranslationUiState.Queued(downloading = false), state(QueuePhase.Queued))
        assertEquals(ChapterTranslationUiState.Queued(downloading = true), state(QueuePhase.Downloading))
        assertEquals(ChapterTranslationUiState.Translating(6, 19), state(QueuePhase.Translating))
        assertEquals(ChapterTranslationUiState.WaitingForWifi(6, 19), state(QueuePhase.WaitingForWifi, pack = "ja"))
        assertEquals(ChapterTranslationUiState.Translated("en"), state(QueuePhase.Succeeded, target = "en"))
        assertEquals(ChapterTranslationUiState.Failed("Network timeout"), state(QueuePhase.Failed, error = "Network timeout"))
        assertEquals(ChapterTranslationUiState.None, state(QueuePhase.Cancelled))
    }

    @Test
    fun succeededWithoutTarget_showsNothing_failedWithoutError_hasAMessage() {
        assertEquals(ChapterTranslationUiState.None, state(QueuePhase.Succeeded, target = null))
        assertEquals(ChapterTranslationUiState.Failed("Couldn't translate this chapter."), state(QueuePhase.Failed))
    }
}
