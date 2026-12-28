package com.programmersbox.anime.ios

import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.OtakuIosApp
import com.programmersbox.kmpuiviews.presentation.navactions.NavInterceptor
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.runBlocking
import org.koin.core.context.stopKoin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AnimeIosAppTest {
    private var app: OtakuIosApp? = null

    /** Counts the links it is asked for. */
    private class CountingSource : KmpApiService {
        override val baseUrl = "https://example.com"
        var requests = 0

        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            requests++
            return emptyList()
        }
    }

    @AfterTest
    fun tearDown() {
        // Without an app, Koin may still have started before the failure.
        app?.stop() ?: stopKoin()
    }

    private fun start() = createAnimeApp(isDebug = true).also { app = it }.koin

    @Test
    fun appBindsItsGenericInfo() {
        val genericInfo = assertIs<GenericAnimeIos>(start().get<KmpGenericInfo>())

        assertEquals("anime", genericInfo.sourceType)
        assertFalse(genericInfo.opensChapters)
        assertFalse(ComposeSettingsDsl().apply(genericInfo.composeCustomPreferences()).hasPlayerSettings)
    }

    @Test
    fun anEpisodeSaysPlaybackIsNotAvailable() = runBlocking {
        val koin = start()
        val source = CountingSource()
        val episode = KmpChapterModel("Episode 1", "https://example.com/1", "", "https://example.com/show", source)
        val show = KmpInfoModel("Show", "", "https://example.com/show", "", listOf(episode), emptyList(), emptyList(), source)
        val navigated = mutableListOf<NavKey>()
        val navigation = Navigation3Actions().apply {
            interceptor = NavInterceptor { _, key -> navigated.add(key) }
        }

        // A second tap replaces the banner instead of adding one.
        repeat(2) {
            koin.get<KmpGenericInfo>().chapterOnClick(episode, listOf(episode), show, navigation, null)
        }

        assertEquals(
            listOf("Playback isn't available on iOS yet"),
            koin.get<InAppNotifier>().banners.value.map { it.title },
        )
        assertTrue(navigated.isEmpty(), "Navigated to $navigated")
        assertEquals(0, source.requests, "It asked the source for links")
    }
}
