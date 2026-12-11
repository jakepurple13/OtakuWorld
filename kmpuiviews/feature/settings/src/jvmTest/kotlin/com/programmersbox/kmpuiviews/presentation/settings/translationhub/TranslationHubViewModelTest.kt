package com.programmersbox.kmpuiviews.presentation.settings.translationhub

import androidx.lifecycle.ViewModelStore
import com.programmersbox.datastore.ChapterLanguageMode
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

class TranslationHubViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val settings = createTestNewSettingsHandling()

    private fun viewModel() = TranslationHubViewModel(settings)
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
}
