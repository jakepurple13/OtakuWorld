package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.favoritesdatabase.BlurHashDao
import com.programmersbox.favoritesdatabase.BookmarkDao
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeCrashReporter
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.FakeTranslationHandler
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.sharedcomponents.notify.DesktopNotifier
import com.programmersbox.sharedcomponents.qrcode.QrCodeRepository
import com.programmersbox.telemetry.Analytics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
class DetailLoadingTest {

    private val viewModelStore = ViewModelStore()

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
    }

    /** An interface whose flows are empty and whose other answers are null. */
    private inline fun <reified T : Any> nothing() =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            if (method.returnType == Flow::class.java) emptyFlow<Any>() else null
        } as T

    /** Without details there is nothing to load, so it stays in its loading state. */
    private fun viewModel(): DetailsViewModel {
        val sources = SourceRepository()
        val aiText = FakeAiText()
        val itemDao = nothing<ItemDao>()
        return DetailsViewModel(
            details = null,
            genericInfo = FakeKmpGenericInfo(),
            blurHashDao = nothing<BlurHashDao>(),
            sourceRepository = sources,
            favoritesRepository = FavoritesRepository(itemDao, SystemAlerter(), FakeAuthManager(), sources),
            translationHandler = FakeTranslationHandler(),
            exceptionDao = nothing<ExceptionDao>(),
            imageModifier = ImageModifier(),
            bookmarkRepository = BookmarkRepository(nothing<BookmarkDao>(), FakeAuthManager()),
            sharedCoverBitmaps = SharedCoverBitmaps(),
            aiText = aiText,
            tldrCache = TldrCache(),
            moodRepository = MoodRepository(itemDao, aiText),
            crashReporter = FakeCrashReporter(),
            settings = createTestNewSettingsHandling(),
        ).also { viewModelStore.put("details", it) }
    }

    private fun ComposeUiTest.show() {
        val details = viewModel()
        val koin = koinApplication {
            modules(module {
                single { QrCodeRepository(AppDirs { appName = "test" }, nothing<DesktopNotifier>()) }
                single<Analytics> { FakeAnalytics() }
            })
        }
        // The placeholders never stop shimmering
        mainClock.autoAdvance = false
        setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNavHostPadding provides PaddingValues()) {
                    MaterialTheme {
                        DetailsPanesHost {
                            Box(Modifier.size(1000.dp, 700.dp)) {
                                DetailLoading(details, WindowSizeClass.calculateFromSize(DpSize(1000.dp, 700.dp)))
                            }
                        }
                    }
                }
            }
        }
        mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun dragging_the_divider_changes_nothing() = runDesktopComposeUiTest(width = 1000, height = 700) {
        show()
        fun chaptersLeft() = onAllNodesWithText("Chapter 000").onFirst().fetchSemanticsNode().boundsInRoot.left
        val before = chaptersLeft()
        // The handle is in the middle of the 24 dp between the panes, which start under the 64 dp top bar
        val divider = Offset(before - 12, (64f + 700f) / 2)
        onRoot().performTouchInput { swipe(divider, divider + Offset(120f, 0f), durationMillis = 300) }
        mainClock.advanceTimeBy(1_000)
        assertEquals(before, chaptersLeft())
    }
}
