package com.programmersbox.manga.shared.reader.bar

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_BUTTON_TAG
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.manga.shared.reader.ReaderFloatingBarSlot
import com.programmersbox.manga.shared.reader.ReaderTopBar
import com.programmersbox.manga.shared.reader.ReaderTopBarSlot
import com.programmersbox.mangasettings.ReaderBarDevice
import com.programmersbox.mangasettings.defaultReaderBarLayout
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class, androidx.compose.animation.ExperimentalAnimationApi::class)
class ReaderBarWiringTest {

    private val state = ReaderBarState(
        chapterNumber = "12", chapterCount = "40", currentPage = 2, pages = 20,
        previousEnabled = true, nextEnabled = true, translateOn = false,
    )

    /** The reader's two bars as desktop wires them: 文A always offered (`translateInToolbar = true`). */
    private fun ComposeUiTest.showDesktopReader(layout: ReaderBarLayout?) = showDesktopReader { layout }

    private fun ComposeUiTest.showDesktopReader(layout: () -> ReaderBarLayout?) = setContent {
        CompositionLocalProvider(LocalReducedMotionOverride provides true) {
            MaterialExpressiveTheme {
                Column {
                    ReaderTopBarSlot(layout = layout(), showItems = true) { hidden ->
                        ReaderTopBar(
                            currentChapter = "Ch 1",
                            onSettingsClick = {},
                            showBlur = false,
                            isBookmarked = false,
                            translateOn = state.translateOn,
                            hidden = hidden,
                        )
                    }
                    ReaderFloatingBarSlot(
                        layout = layout(),
                        state = state,
                        actions = ReaderBarActions(),
                        showItems = true,
                        showBlur = false,
                        isAmoledMode = false,
                    )
                }
            }
        }
    }

    private val onFloatingBar = hasAnyAncestor(hasTestTag(ReaderBarTags.Surface))

    @Test
    fun desktopTranslateStaysInTopBarByDefault() = runComposeUiTest {
        showDesktopReader(defaultReaderBarLayout(ReaderBarDevice.Desktop, hidePages = false))
        onAllNodesWithTag(TRANSLATE_BUTTON_TAG, useUnmergedTree = true).assertCountEquals(1)
        onAllNodes(hasTestTag(TRANSLATE_BUTTON_TAG) and onFloatingBar, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun translateMovesWhenPlacedOnBar() = runComposeUiTest {
        val default = defaultReaderBarLayout(ReaderBarDevice.Desktop, hidePages = false)
        val layout = default.copy(items = default.items + ReaderBarItem.Translate)
        showDesktopReader(layout)
        onAllNodesWithTag(TRANSLATE_BUTTON_TAG, useUnmergedTree = true).assertCountEquals(1)
        onAllNodes(hasTestTag(TRANSLATE_BUTTON_TAG) and onFloatingBar, useUnmergedTree = true).assertCountEquals(1)
        onAllNodesWithTag(ReaderBarTags.item(ReaderBarItem.Translate, layout.items.lastIndex)).assertCountEquals(1)
    }

    @Test
    fun translateInMoreLeavesTopBar() = runComposeUiTest {
        val default = defaultReaderBarLayout(ReaderBarDevice.Desktop, hidePages = false)
        showDesktopReader(default.copy(more = listOf(ReaderBarItem.Translate)))
        onAllNodesWithTag(TRANSLATE_BUTTON_TAG, useUnmergedTree = true).assertCountEquals(0)
        onAllNodesWithTag(ReaderBarTags.More).assertCountEquals(1)
    }

    @Test
    fun barsWaitForTheStoredLayout() = runComposeUiTest {
        var layout by mutableStateOf<ReaderBarLayout?>(null)
        showDesktopReader { layout }
        // Still loading: neither the floating bar nor the top bar draws, so the default never flashes.
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(0)
        onAllNodesWithText("Ch 1").assertCountEquals(0)

        layout = ReaderBarLayout(items = listOf(ReaderBarItem.Settings), moreMenuOff = true)
        waitForIdle()
        onAllNodesWithTag(ReaderBarTags.Surface).assertCountEquals(1)
        onAllNodesWithText("Ch 1").assertCountEquals(1)
        // The top bar comes up already honouring the stored layout.
        onAllNodes(hasContentDescription("Settings") and onFloatingBar.not()).assertCountEquals(0)
    }
}
