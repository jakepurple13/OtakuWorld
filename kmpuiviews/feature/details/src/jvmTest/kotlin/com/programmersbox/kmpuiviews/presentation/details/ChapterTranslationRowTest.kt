package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.ChapterDownloadUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.presentation.components.CHAPTER_TRANSLATE_BADGE_TAG
import com.programmersbox.kmpuiviews.presentation.components.CHAPTER_TRANSLATE_RING_TAG
import com.programmersbox.kmpuiviews.presentation.components.ChapterTrailingStatus
import com.programmersbox.kmpuiviews.presentation.components.TranslateAmber
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.translateArcColor
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.utils.LocalTabActions
import com.programmersbox.kmpuiviews.utils.TabActions
import com.programmersbox.kmpuiviews.utils.TabMenuEntry
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class ChapterTranslationRowTest {

    private val service = ExampleService()

    private val chapters = List(5) {
        KmpChapterModel(
            name = "Chapter $it",
            url = "https://example.com/$it",
            uploaded = "Oct 2, 2026",
            sourceUrl = "https://example.com/",
            source = service,
        )
    }

    private val info = KmpInfoModel(
        title = "Starlight Witch",
        description = "",
        url = "https://example.com/",
        imageUrl = "",
        chapters = chapters,
        genres = emptyList(),
        alternativeNames = emptyList(),
        source = service,
    )

    private fun actions(
        selection: ChapterSelectionActions = ChapterSelectionActions(),
        onTranslate: (List<KmpChapterModel>, Boolean) -> Unit = { _, _ -> },
        onCancelTranslate: (KmpChapterModel) -> Unit = {},
    ) = DetailsActions(
        onClick = {},
        onDownload = {},
        onDeleteDownload = {},
        shareChapter = {},
        markAsRead = { _, _ -> },
        favoriteAction = {},
        notifyChange = {},
        globalSearch = {},
        addToList = { false },
        addToSaved = {},
        removeFromSaved = {},
        rereadClick = {},
        selection = selection,
        onTranslate = onTranslate,
        onCancelTranslate = onCancelTranslate,
    )

    private fun androidx.compose.ui.test.ComposeUiTest.row(
        translation: ChapterTranslationUiState,
        download: ChapterDownloadUiState = ChapterDownloadUiState.None,
        canTranslate: Boolean = true,
    ) = setContent {
        ChapterItem(
            c = chapters.first(),
            readUrls = emptySet(),
            isBookmarked = false,
            showDownload = { true },
            swipeBehavior = SettingsSerializer.defaultDetailsChapterSwipeBehavior,
            detailsActions = actions(),
            downloadUiState = download,
            translationUiState = translation,
            canTranslate = canTranslate,
        )
    }

    @Test
    fun translating_showsRingAndCount() = runComposeUiTest {
        row(ChapterTranslationUiState.Translating(done = 7, total = 22))
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("7 / 22").assertExists()
        onNodeWithText("Translating").assertExists()
        onNodeWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun translated_showsBadgeWithCode() = runComposeUiTest {
        row(ChapterTranslationUiState.Translated("en-US"))
        onNodeWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("EN").assertExists()
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertDoesNotExist()
        // A translated chapter keeps its date line
        onNodeWithText("Oct 2, 2026").assertExists()
    }

    @Test
    fun translatingThenTranslated_ringMorphsIntoBadge() = runComposeUiTest {
        val state = mutableStateOf<ChapterTranslationUiState>(ChapterTranslationUiState.Translating(done = 21, total = 22))
        setContent {
            ChapterTrailingStatus(state.value) {}
        }
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertExists()
        state.value = ChapterTranslationUiState.Translated("en")
        // Past the full-ring hold and the morph
        mainClock.advanceTimeBy(2_000)
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("EN").assertExists()
    }

    @Test
    fun holdCancelledMidway_laterTranslatingShowsNormalRing() = runComposeUiTest {
        val state = mutableStateOf<ChapterTranslationUiState>(ChapterTranslationUiState.Translating(done = 21, total = 22))
        mainClock.autoAdvance = false
        setContent {
            ChapterTrailingStatus(state.value) {}
        }
        mainClock.advanceTimeBy(100)
        state.value = ChapterTranslationUiState.Translated("en")
        mainClock.advanceTimeBy(100)
        onNodeWithText("Done", useUnmergedTree = true).assertExists()
        // A re-run starts before the full-ring hold ends
        state.value = ChapterTranslationUiState.Translating(done = 3, total = 10)
        mainClock.advanceTimeBy(2_000)
        onNodeWithText("3 / 10", useUnmergedTree = true).assertExists()
        onNodeWithText("Done", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun translateArcColor_lemonOnDark_amberOnLight() {
        assertEquals(TranslateLemon, translateArcColor(Color(0xFF1C1D22)))
        assertEquals(TranslateAmber, translateArcColor(Color.White))
        // Light rows: surfaceContainer of the default light scheme, and plain white
        listOf(Color(0xFFF3EDF7), Color.White).forEach { surface ->
            val ratio = contrast(translateArcColor(surface), surface)
            assertTrue(ratio >= 3f, "amber on $surface is only $ratio:1")
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun canTranslateFalse_rowIgnoresTranslationState() = runComposeUiTest {
        row(ChapterTranslationUiState.Translating(done = 1, total = 4), canTranslate = false)
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Translating").assertDoesNotExist()
        onNodeWithText("Oct 2, 2026").assertExists()
    }

    @Test
    fun none_showsDownloadIndicatorAsBefore() = runComposeUiTest {
        row(ChapterTranslationUiState.None, download = ChapterDownloadUiState.Downloading(0.5f))
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f))).assertExists()
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Oct 2, 2026").assertExists()
    }

    @Test
    fun translationState_replacesDownloadIndicator() = runComposeUiTest {
        row(ChapterTranslationUiState.Translating(done = 1, total = 4), download = ChapterDownloadUiState.Downloading(0.5f))
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f))).assertDoesNotExist()
        onNodeWithTag(CHAPTER_TRANSLATE_RING_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun waitingForWifi_label() = runComposeUiTest {
        row(ChapterTranslationUiState.WaitingForWifi(done = 6, total = 19))
        onNodeWithText("Wi-Fi").assertExists()
        onNodeWithText("Waiting for Wi-Fi · 6 / 19 kept").assertExists()
    }

    @Test
    fun queuedDownloading_showsSpinnerAndLine() = runComposeUiTest {
        row(ChapterTranslationUiState.Queued(downloading = true))
        onNodeWithText("Downloading…").assertExists()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
    }

    @Test
    fun failed_showsErrorWithMessage() = runComposeUiTest {
        row(ChapterTranslationUiState.Failed("Network timeout on page 4"))
        onNode(hasContentDescription("Network timeout on page 4")).assertExists()
        onNodeWithText("Failed · Network timeout on page 4").assertExists()
    }

    @Test
    fun toolbarTranslate_callsGenericInfo_inListOrder_andClearsSelection() = runComposeUiTest {
        val genericInfo = FakeKmpGenericInfo()
        // Selected out of list order on purpose
        val selected = mutableStateSetOf(chapters[3].url, chapters[1].url)
        val detailsActions = actions(
            selection = ChapterSelectionActions(selectedUrls = selected, onClear = { selected.clear() }),
            onTranslate = { it, pick -> genericInfo.translateChapters(it, info, pick) },
            onCancelTranslate = genericInfo::cancelChapterTranslation,
        )
        setContent {
            ChapterSelectionToolbarHost(
                visible = true,
                chapters = chapters,
                read = emptyList(),
                detailsActions = detailsActions,
                downloadStates = emptyMap(),
                canDownload = false,
                translationStates = emptyMap(),
                canTranslate = true,
                notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))),
            )
        }
        onNodeWithContentDescription("Translate 2 chapters").performClick()
        waitForIdle()
        assertEquals(listOf("translate:${chapters[1].url},${chapters[3].url}"), genericInfo.calls)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun toolbarCancel_whenAllRunning_cancelsEachAndClearsSelection() = runComposeUiTest {
        val genericInfo = FakeKmpGenericInfo()
        val selected = mutableStateSetOf(chapters[0].url, chapters[2].url)
        val detailsActions = actions(
            selection = ChapterSelectionActions(selectedUrls = selected, onClear = { selected.clear() }),
            onTranslate = { it, pick -> genericInfo.translateChapters(it, info, pick) },
            onCancelTranslate = genericInfo::cancelChapterTranslation,
        )
        setContent {
            ChapterSelectionToolbarHost(
                visible = true,
                chapters = chapters,
                read = emptyList(),
                detailsActions = detailsActions,
                downloadStates = emptyMap(),
                canDownload = false,
                translationStates = mapOf(
                    chapters[0].url to ChapterTranslationUiState.Queued(),
                    chapters[2].url to ChapterTranslationUiState.Translating(done = 2, total = 9),
                ),
                canTranslate = true,
                notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))),
            )
        }
        onNodeWithContentDescription("Cancel translation").performClick()
        waitForIdle()
        assertEquals(
            listOf("cancelTranslate:${chapters[0].url}", "cancelTranslate:${chapters[2].url}"),
            genericInfo.calls
        )
        assertTrue(selected.isEmpty())
    }

    @Test
    fun toolbarTranslate_hiddenWhenUnsupported() = runComposeUiTest {
        val selected = mutableStateSetOf(chapters[0].url)
        setContent {
            ChapterSelectionToolbarHost(
                visible = true,
                chapters = chapters,
                read = emptyList(),
                detailsActions = actions(selection = ChapterSelectionActions(selectedUrls = selected)),
                downloadStates = emptyMap(),
                canDownload = false,
                notifier = DefaultInAppNotifier(CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))),
            )
        }
        onNodeWithContentDescription("Translate chapter").assertDoesNotExist()
        onNodeWithText("Read").assertExists()
    }

    /** Records the right-click entries each target is given. */
    private class RecordingTabActions : TabActions {
        var extra: List<TabMenuEntry>? = null

        @Composable
        override fun Modifier.target(
            onOpen: () -> Unit,
            onMore: (() -> Unit)?,
            item: SharedItemKey?,
            extra: List<TabMenuEntry>,
        ): Modifier {
            this@RecordingTabActions.extra = extra
            return this
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.rowWithTabs(
        canTranslate: Boolean,
        actions: DetailsActions,
        translation: ChapterTranslationUiState = ChapterTranslationUiState.None,
        showTranslationStatus: Boolean = canTranslate,
    ): RecordingTabActions {
        val tabs = RecordingTabActions()
        setContent {
            CompositionLocalProvider(LocalTabActions provides tabs) {
                ChapterItem(
                    c = chapters[2],
                    readUrls = emptySet(),
                    isBookmarked = false,
                    showDownload = { true },
                    swipeBehavior = SettingsSerializer.defaultDetailsChapterSwipeBehavior,
                    detailsActions = actions,
                    translationUiState = translation,
                    canTranslate = canTranslate,
                    showTranslationStatus = showTranslationStatus,
                )
            }
        }
        waitForIdle()
        return tabs
    }

    @Test
    fun rightClickEntries_translateThisAndNextFive() = runComposeUiTest {
        val calls = mutableListOf<String>()
        val tabs = rowWithTabs(
            canTranslate = true,
            actions = actions(onTranslate = { list, _ -> calls += "this:" + list.joinToString { it.name } })
                .copy(onTranslateNext = { calls += "next:" + it.name }),
        )

        val entries = tabs.extra.orEmpty()
        assertEquals(listOf("Translate this chapter", "Translate next 5 chapters"), entries.map { it.label })
        entries.forEach { it.onClick() }
        assertEquals(listOf("this:Chapter 2", "next:Chapter 2"), calls)
    }

    @Test
    fun rightClickEntries_noneWhenUnsupported() = runComposeUiTest {
        val tabs = rowWithTabs(canTranslate = false, actions = actions())
        assertEquals(emptyList(), tabs.extra)
    }

    @Test
    fun statusWithoutTranslate_showsBadgeAndNoMenuEntries() = runComposeUiTest {
        val tabs = rowWithTabs(
            canTranslate = false,
            actions = actions(),
            translation = ChapterTranslationUiState.Translated("en"),
            showTranslationStatus = true,
        )
        onNodeWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).assertExists()
        onNodeWithText("EN").assertExists()
        onNodeWithText("Translate this chapter").assertDoesNotExist()
        assertEquals(emptyList(), tabs.extra)
    }

    @Test
    fun neither_showsNothing() = runComposeUiTest {
        val tabs = rowWithTabs(
            canTranslate = false,
            actions = actions(),
            translation = ChapterTranslationUiState.Translated("en"),
            showTranslationStatus = false,
        )
        onNodeWithTag(CHAPTER_TRANSLATE_BADGE_TAG, useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("EN").assertDoesNotExist()
        assertEquals(emptyList(), tabs.extra)
    }
}
