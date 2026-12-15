package com.programmersbox.manga.shared.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.mangasettings.ImageLoaderType
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.manga.shared.reader.bar.ReaderBarTags
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class)
class ReaderSettingsPreviewTest {

    @Test
    fun previewTopBarSkipsBarItemsAndBarShowsTranslate() = runComposeUiTest {
        val layout = ReaderBarLayout(items = listOf(ReaderBarItem.Settings, ReaderBarItem.Translate), moreMenuOff = true)
        setContent {
            MaterialExpressiveTheme {
                CompositionLocalProvider(
                    LocalReducedMotionOverride provides true,
                    LocalNavHostPadding provides PaddingValues(0.dp),
                ) {
                    ReaderSettings(
                        imageLoaderType = ImageLoaderType.entries.first(),
                        barLayout = layout,
                        readerPadding = 4f,
                        allowUserGesture = true,
                        includeInsets = false,
                    )
                }
            }
        }
        val onBar = hasAnyAncestor(hasTestTag(ReaderBarTags.Surface))
        // Translate shows on the preview bar.
        onAllNodesWithTag(ReaderBarTags.item(ReaderBarItem.Translate, 1)).assertCountEquals(1)
        // Settings sits on the bar, so the preview top bar leaves it out.
        onAllNodes(hasContentDescription("Settings") and onBar.not()).assertCountEquals(0)
        onAllNodes(hasContentDescription("Settings") and onBar).assertCountEquals(1)
    }
}
