package com.programmersbox.novel.shared.translate

import androidx.compose.runtime.Composable
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Translated
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.novel.shared.ChapterHolder
import com.programmersbox.novel.shared.GenericSharedNovel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelTranslationBadgeTest {

    private class Novel(private val app: Koin) : GenericSharedNovel(ChapterHolder()) {
        override val apkString: AppUpdate.AppUpdates.() -> String? = { null }
        override fun getKoin(): Koin = app

        @Composable
        override fun ProfileIcon(): String = ""
    }

    private fun chapter(url: String) = KmpChapterModel(url, url, "", ITEM, FakeApiService("source"))

    private fun saved(url: String, target: String, complete: Boolean = true) = SavedChapter(
        itemUrl = ITEM,
        chapterUrl = url,
        source = "ja",
        target = target,
        blocks = mapOf("key" to SavedBlock("text")),
        complete = complete,
    )

    private val chapters = listOf(chapter("1"), chapter("2"))

    private class Fixture(
        val novel: GenericSharedNovel,
        val store: NovelTranslationStore,
        val prefs: NovelTitlePrefs,
        val settings: NewSettingsHandling,
    )

    private fun withModule(test: suspend Fixture.() -> Unit) {
        val dir: File = createTempDirectory("novel-badge").toFile()
        val settings = createTestNewSettingsHandling()
        val app = koinApplication {
            modules(
                module { single { settings } },
                novelTranslationModule(dir = { dir.path }, available = { true }),
            )
        }
        try {
            runBlocking {
                withTimeout(10_000) { Fixture(Novel(app.koin), app.koin.get(), app.koin.get(), settings).test() }
            }
        } finally {
            app.close()
            dir.deleteRecursively()
        }
    }

    private suspend fun Fixture.badges(of: List<KmpChapterModel> = chapters) =
        novel.observeChapterTranslationStates(of, "Some title").first()

    @Test
    fun `the badge follows the title's current target`() = withModule {
        store.save(saved("1", "es"))
        assertEquals(emptyMap(), badges())

        prefs.set(ITEM, NovelTitleLanguages(enabled = false, source = null, target = "es"))

        assertEquals(mapOf<String, ChapterTranslationUiState>("1" to Translated("es")), badges())
    }

    @Test
    fun `the badge changes while details is open`() = withModule {
        val seen = Channel<Map<String, ChapterTranslationUiState>>(Channel.UNLIMITED)
        coroutineScope {
            val watching = launch(start = CoroutineStart.UNDISPATCHED) {
                novel.observeChapterTranslationStates(chapters, "Some title").collect { seen.send(it) }
            }
            suspend fun await(vararg expected: Pair<String, String>) {
                val wanted = expected.associate { it.first to Translated(it.second) }
                while (seen.receive() != wanted) Unit
            }
            await()
            store.save(saved("1", "en"))
            await("1" to "en")
            store.save(saved("2", "es"))
            settings.translationTargetLanguage.set("es")
            await("2" to "es")
            prefs.set(ITEM, NovelTitleLanguages(enabled = true, source = "ja", target = "en"))
            await("1" to "en")
            store.clear()
            await()
            watching.cancel()
        }
    }

    @Test
    fun `an incomplete chapter has no badge`() = withModule {
        store.save(saved("1", "en", complete = false))
        store.save(saved("2", "en"))
        // Saved, but not listed by the source any more
        store.save(saved("3", "en"))

        assertEquals(mapOf<String, ChapterTranslationUiState>("2" to Translated("en")), badges())
        assertEquals(emptyMap(), badges(emptyList()))
    }

    @Test
    fun `novels never offer translate on details`() = withModule {
        assertFalse(novel.supportsChapterTranslation.first())
        assertTrue(novel.showsChapterTranslationStatus.first())
    }

    @Test
    fun `no translator, no badge and no file touched`() {
        val unavailable = koinApplication {
            modules(novelTranslationModule(dir = { error("No file may be touched") }, available = { false }))
        }
        // iOS doesn't have the module at all
        val without = koinApplication {}
        try {
            runBlocking {
                listOf(unavailable, without).forEach { app ->
                    val novel = Novel(app.koin)
                    assertFalse(novel.showsChapterTranslationStatus.first())
                    assertEquals(emptyMap(), novel.observeChapterTranslationStates(chapters, "Some title").first())
                }
            }
        } finally {
            unavailable.close()
            without.close()
        }
    }

    private companion object {
        const val ITEM = "item"
    }
}
