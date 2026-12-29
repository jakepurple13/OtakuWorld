package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** A chapter counts as visited only where the app can open it. */
class OpenChapterTest {
    private val service = ExampleService()
    private val chapter = KmpChapterModel("Episode 1", "https://example.com/1", "", "https://example.com/", service)
    private val info = KmpInfoModel("Show", "", "https://example.com/", "", listOf(chapter), emptyList(), emptyList(), service)

    private fun open(canOpen: Boolean): List<String> = runBlocking {
        val events = mutableListOf<String>()
        val genericInfo = object : KmpGenericInfo by FakeKmpGenericInfo() {
            override val opensChapters = canOpen

            override suspend fun chapterOnClick(
                model: KmpChapterModel,
                allChapters: List<KmpChapterModel>,
                infoModel: KmpInfoModel,
                navController: NavigationActions,
                seedColor: Int?,
            ) {
                events += "click ${model.name}"
            }
        }
        genericInfo.openChapter(chapter, info, Navigation3Actions(), seedColor = null) { events += "record" }
        events
    }

    @Test
    fun `an opened chapter is recorded`() = assertEquals(listOf("click Episode 1", "record"), open(canOpen = true))

    @Test
    fun `a chapter that can't be opened is not recorded`() =
        assertEquals(listOf("click Episode 1"), open(canOpen = false))
}
