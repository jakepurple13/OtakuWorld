package com.programmersbox.manga.shared.reader.bar

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.manga.shared.reader.ReaderTopBar
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class, androidx.compose.animation.ExperimentalAnimationApi::class)
class ReaderTopBarHiddenTest {

    @Test
    fun hiddenActionsLeaveTopBar() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalReducedMotionOverride provides true) {
                MaterialExpressiveTheme {
                    ReaderTopBar(
                        currentChapter = "Ch 1",
                        onSettingsClick = {},
                        showBlur = false,
                        isBookmarked = false,
                        onEditPageClick = {},
                        hidden = setOf(ReaderBarItem.Settings, ReaderBarItem.EditPage),
                    )
                }
            }
        }
        onAllNodesWithContentDescription("Edit page").assertCountEquals(0)
        onAllNodesWithContentDescription("Settings").assertCountEquals(0)
        onNodeWithContentDescription("Reload").assertExists()
        onNodeWithContentDescription("Add to Dictionary").assertExists()
    }
}
