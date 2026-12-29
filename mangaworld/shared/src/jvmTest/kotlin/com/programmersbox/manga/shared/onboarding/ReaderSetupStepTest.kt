package com.programmersbox.manga.shared.onboarding

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.datastore.mangasettings.ImageLoaderType
import com.programmersbox.datastore.mangasettings.MangaSettings
import com.programmersbox.datastore.mangasettings.ReaderBarItem
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderType
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.presentation.onboarding.rememberOnboardingScope
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.manga.shared.reader.bar.ReaderBarTags
import com.programmersbox.manga.shared.settings.workingImageLoaders
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import com.programmersbox.mangasettings.ReaderBarDevice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(
    ExperimentalTestApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3WindowSizeClassApi::class,
)
class ReaderSetupStepTest {
    private fun handling(): MangaNewSettingsHandling {
        val file = File.createTempFile("manga-settings-test", ".preferences_pb").also {
            it.delete()
            it.deleteOnExit()
        }
        return MangaNewSettingsHandling(
            createProtobuf(serializer = MangaNewSettingsSerializer, fileName = file.absolutePath)
        )
    }

    private fun ComposeUiTest.show(
        handling: MangaNewSettingsHandling,
        loaders: List<ImageLoaderType> = workingImageLoaders,
        onMessage: (String) -> Unit = {},
        features: PlatformFeatures = platformFeatures,
    ) = setContent {
        MaterialExpressiveTheme {
            CompositionLocalProvider(
                LocalReducedMotionOverride provides true,
                LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(DpSize(400.dp, 3000.dp)),
            ) {
                val scope = rememberOnboardingScope { readerSetupStep(handling, loaders, onMessage, features) }
                scope[0].content()
            }
        }
    }

    private fun MangaNewSettingsHandling.settings(): MangaSettings =
        runBlocking { preferences.data.first() }

    @Test
    fun padding_slider_range_0_to_16() = runComposeUiTest {
        show(handling())
        val range = onNodeWithTag(ReaderPaddingTag).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
        assertEquals(0f..16f, range?.range)
    }

    @Test
    fun page_number_chips_list_all_styles() = runComposeUiTest {
        show(handling())
        listOf(
            "Classic", "Rolling pill", "Scrubber", "Edge rail",
            "Story segments", "Printed folio", "Morphing pill", "Line only",
        ).forEach { onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun previewShowsTranslateOnlyWhereItWorks() {
        listOf(true, false).forEach { translation ->
            runComposeUiTest {
                val h = handling()
                runBlocking { h.updateReaderBarLayout(ReaderBarDevice.Desktop) { ReaderBarLayout(items = listOf(ReaderBarItem.Translate)) } }
                show(h, features = platformFeatures.copy(translation = translation))
                onAllNodesWithText("Translate").assertCountEquals(if (translation) 1 else 0)
            }
        }
    }

    @Test
    fun pagesSwitchRemovesPagesFromBar() = runComposeUiTest {
        val h = handling()
        show(h)
        // The test window is Desktop on the JVM, so that is the layout the switch edits.
        val device = ReaderBarDevice.Desktop
        assertTrue(ReaderBarItem.Pages in runBlocking { h.readerBarLayout(device).first() }.items)
        onNodeWithText("Pages button in the bar").performClick()
        waitUntil(timeoutMillis = 5_000) {
            ReaderBarItem.Pages !in runBlocking { h.readerBarLayout(device).first() }.items
        }
    }

    @Test
    fun pagesSwitchOnFullBarSaysSo() = runComposeUiTest {
        val h = handling()
        val device = ReaderBarDevice.Desktop
        val full = ReaderBarLayout(
            items = listOf(
                ReaderBarItem.Previous, ReaderBarItem.Next, ReaderBarItem.Chapters,
                ReaderBarItem.Bookmark, ReaderBarItem.Settings, ReaderBarItem.Reload,
            ),
            moreMenuOff = true,
        )
        runBlocking { h.updateReaderBarLayout(device) { full } }
        val messages = mutableListOf<String>()
        show(h, onMessage = { messages += it })
        onNodeWithText("Pages button in the bar").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { messages.isNotEmpty() }
        assertEquals(listOf("Bar is full (6 max)"), messages)
        assertEquals(full, runBlocking { h.readerBarLayout(device).first() })
    }

    @Test
    fun previewShowsTranslateWhenLayoutHoldsIt() = runComposeUiTest {
        val h = handling()
        val layout = ReaderBarLayout(items = listOf(ReaderBarItem.Previous, ReaderBarItem.Translate), moreMenuOff = true)
        runBlocking { h.updateReaderBarLayout(ReaderBarDevice.Desktop) { layout } }
        show(h)
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithTag(ReaderBarTags.item(ReaderBarItem.Translate, 1)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun previewBarHeightFollowsCompact() {
        assertEquals(80.dp * .6f, previewBarHeight(ReaderBarLayout()))
        assertEquals(64.dp * .6f, previewBarHeight(ReaderBarLayout(compact = true)))
    }

    @Test
    fun drawer_toggle_peeks_drawer() = runComposeUiTest {
        val h = handling()
        show(h)
        onNodeWithTag(ReaderDrawerTag).assertDoesNotExist()
        onNodeWithText("Swipe for chapter list").performScrollTo().performClick()
        onNodeWithTag(ReaderDrawerTag).assertIsDisplayed()
        mainClock.advanceTimeBy(1600)
        onNodeWithTag(ReaderDrawerTag).assertDoesNotExist()
        waitUntil(timeoutMillis = 5_000) { h.settings().allowUserDrawerGesture }
    }

    @Test
    fun reader_type_saves() = runComposeUiTest {
        val h = handling()
        show(h)
        onNodeWithText("Pager").performClick()
        waitUntil(timeoutMillis = 5_000) { h.settings().readerType == ReaderType.Pager }
    }

    @Test
    fun image_loader_hidden_with_single_working_loader() = runComposeUiTest {
        show(handling(), listOf(ImageLoaderType.Kamel))
        onNodeWithText("Image loader").assertDoesNotExist()
        onNodeWithText("Kamel").assertDoesNotExist()
        onNodeWithText("Telephoto and Panpf add pinch-to-zoom.").assertDoesNotExist()
    }

    @Test
    fun image_loader_options() = runComposeUiTest {
        val loaders = listOf(ImageLoaderType.Kamel, ImageLoaderType.Glide, ImageLoaderType.Telephoto, ImageLoaderType.Panpf)
        show(handling(), loaders)
        onNodeWithText("Image loader").assertExists()
        loaders.forEach { onNodeWithText(it.name).assertExists() }
        onNodeWithText("Telephoto and Panpf add pinch-to-zoom.").assertExists()
    }
}
