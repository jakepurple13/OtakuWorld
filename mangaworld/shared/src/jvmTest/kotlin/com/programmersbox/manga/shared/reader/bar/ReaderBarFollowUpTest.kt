package com.programmersbox.manga.shared.reader.bar

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.manga.shared.FakeMangaSettingsStore
import com.programmersbox.manga.shared.reader.PageNumberSettings
import com.programmersbox.manga.shared.settings.readerbar.BarDragState
import com.programmersbox.manga.shared.settings.readerbar.DragSource
import com.programmersbox.manga.shared.settings.readerbar.DragZone
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import com.programmersbox.mangasettings.ReaderBarDevice
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(
    ExperimentalTestApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3WindowSizeClassApi::class,
)
class ReaderBarFollowUpTest {



    @Test
    fun barLayoutCollectsOnceAcrossRecompositions() = runComposeUiTest {
        val store = FakeMangaSettingsStore()
        val handling = MangaNewSettingsHandling(store)
        var tick by mutableIntStateOf(0)
        setContent {
            val layout by handling.rememberReaderBarLayout(ReaderBarDevice.Phone)
            Text("$tick ${layout?.items?.size}")
        }
        repeat(3) {
            tick++
            waitForIdle()
        }
        onNodeWithText("3 5").assertExists()
        assertEquals(1, store.collections)
    }
}
