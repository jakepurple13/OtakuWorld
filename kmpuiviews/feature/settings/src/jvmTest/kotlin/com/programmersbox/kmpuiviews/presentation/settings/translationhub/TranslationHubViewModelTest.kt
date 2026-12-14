package com.programmersbox.kmpuiviews.presentation.settings.translationhub

import androidx.lifecycle.ViewModelStore
import com.programmersbox.datastore.ChapterLanguageMode
import com.programmersbox.kmpuiviews.domain.ModelState
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.testing.FakeTranslationModelHandler
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranslationHubViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val settings = createTestNewSettingsHandling()

    private fun viewModel(handler: FakeTranslationModelHandler? = null) = TranslationHubViewModel(settings, handler)
        .also { viewModelStore.put(System.identityHashCode(it).toString(), it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
    }

    @Test
    fun defaults_holdToPick_english() = runTest {
        val vm = viewModel()
        val s = vm.state.first { it.target.code.isNotEmpty() }
        assertEquals(ChapterLanguageMode.HoldToPick, s.mode)
        assertEquals("en", s.target.code)
    }

    @Test
    fun setMode_and_setTarget_persist() = runTest {
        val vm = viewModel()
        vm.setMode(ChapterLanguageMode.AskEveryTime)
        vm.setTarget("es")
        assertEquals(
            ChapterLanguageMode.AskEveryTime,
            settings.chapterLanguageMode.asFlow().first { it == ChapterLanguageMode.AskEveryTime },
        )
        assertEquals("es", settings.translationTargetLanguage.asFlow().first { it == "es" })
        assertEquals("es", vm.state.first { it.target.code == "es" }.target.code)
    }

    private fun row(code: String, state: ModelState) = TranslationModel(
        language = TranslationLanguages.byCode(code)!!,
        state = state,
        sizeBytes = null,
        sizeIsEstimate = true,
        required = code == "en",
        lastUsedMillis = null,
    )

    @Test
    fun setTarget_downloadsModelThatIsNotDownloaded() = runTest {
        val handler = FakeTranslationModelHandler(
            initial = listOf(row("en", ModelState.Downloaded), row("es", ModelState.NotDownloaded)),
        )
        viewModel(handler).setTarget("es")
        assertEquals(listOf("es"), handler.downloads)
    }

    @Test
    fun setTarget_skipsDownloadWhenAlreadyDownloadedOrDownloading() = runTest {
        val handler = FakeTranslationModelHandler(
            initial = listOf(
                row("ja", ModelState.Downloaded),
                row("ko", ModelState.Downloading(fraction = null)),
            ),
        )
        val vm = viewModel(handler)
        vm.setTarget("ja")
        vm.setTarget("ko")
        assertTrue(handler.downloads.isEmpty())
    }

    @Test
    fun setTarget_withUnavailableHandler_doesNotDownload() = runTest {
        val handler = FakeTranslationModelHandler(
            isAvailable = false,
            initial = listOf(row("es", ModelState.NotDownloaded)),
        )
        val vm = viewModel(handler)
        vm.setTarget("es")
        assertTrue(handler.downloads.isEmpty())
        assertFalse(vm.state.value.downloadsOnPick)
    }

    @Test
    fun noHandler_setTargetPersistsWithoutCrash() = runTest {
        val vm = viewModel(handler = null)
        vm.setTarget("fr")
        assertEquals("fr", settings.translationTargetLanguage.asFlow().first { it == "fr" })
        val s = vm.state.value
        assertFalse(s.downloadsOnPick)
        assertTrue(s.models.all { it.state == ModelState.NotDownloaded })
        assertEquals(TranslationLanguages.all.size, s.models.size)
    }

    @Test
    fun availableHandler_exposesRealModelStates() = runTest {
        val handler = FakeTranslationModelHandler(
            initial = listOf(row("ja", ModelState.Downloaded)),
        )
        val vm = viewModel(handler)
        val s = vm.state.first { st -> st.models.any { it.language.code == "ja" && it.state == ModelState.Downloaded } }
        assertTrue(s.downloadsOnPick)
        assertEquals(TranslationLanguages.all.size, s.models.size)
    }
}
