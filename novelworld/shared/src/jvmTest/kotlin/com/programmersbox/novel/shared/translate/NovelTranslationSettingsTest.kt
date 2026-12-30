package com.programmersbox.novel.shared.translate

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import com.programmersbox.novel.shared.novelTranslateNext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.Path.Companion.toOkioPath
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.util.concurrent.Executors
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class)
class NovelTranslationSettingsTest {
    private var previousStore: DataStore<Preferences>? = null
    private lateinit var tempDir: File
    private val store by lazy { DiskNovelTranslationStore(tempDir.path) }

    @BeforeTest
    fun freshDataStore() {
        // otakuDataStore is a lateinit global: keep whatever another test or setup put there.
        previousStore = runCatching { otakuDataStore }.getOrNull()
        tempDir = createTempDirectory("novel-settings").toFile()
        otakuDataStore = PreferenceDataStoreFactory.createWithPath(
            produceFile = { File(tempDir, "otaku.preferences_pb").toOkioPath() },
        )
    }

    @AfterTest
    fun restoreDataStore() {
        previousStore?.let { otakuDataStore = it }
        tempDir.deleteRecursively()
    }

    private val showKey = stringPreferencesKey("novel_translation_show")
    private val nextKey = booleanPreferencesKey("novel_translate_next")

    private fun <T> saved(key: Preferences.Key<T>): T? = runBlocking { otakuDataStore.data.first()[key] }

    private fun chapter(url: String, text: String = "Hello") = SavedChapter(
        itemUrl = "title",
        chapterUrl = url,
        source = "ja",
        target = "en",
        blocks = mapOf("key" to SavedBlock(text)),
        complete = true,
    )

    private fun ComposeUiTest.show(content: @Composable () -> Unit = { NovelTranslationSettings(store) }) =
        setContent { MaterialTheme { content() } }

    private fun ComposeUiTest.await(text: String) =
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText(text).assertExists() }.isSuccess }

    @Test
    fun `the section shows and changes both settings`() = runComposeUiTest {
        show()

        onNodeWithText("Novel reader").assertIsDisplayed()
        onNodeWithText("Show").assertIsDisplayed()
        onNodeWithText("Translation").assertIsSelected()
        onNodeWithText("Translate the next chapter").assertIsDisplayed()
        onNodeWithText("Gets it ready while you read").assertIsDisplayed()
        onNodeWithTag(NEXT_CHAPTER_SETTING_TAG).assertIsOn()

        onNodeWithText("Both").performClick()
        waitUntil(timeoutMillis = 5_000) { saved(showKey) == NovelShow.Both.name }
        onNodeWithText("Side by side").performClick()
        waitUntil(timeoutMillis = 5_000) { saved(showKey) == NovelShow.SideBySide.name }
        onNodeWithText("Side by side").assertIsSelected()
        onNodeWithText("Side by side applies in wide windows. Narrow ones show Both.").assertIsDisplayed()

        onNodeWithTag(NEXT_CHAPTER_SETTING_TAG).performClick()
        waitUntil(timeoutMillis = 5_000) { saved(nextKey) == false }
        onNodeWithTag(NEXT_CHAPTER_SETTING_TAG).assertIsOff()
    }

    @Test
    fun `the section follows what the reader's options wrote`() = runComposeUiTest {
        runBlocking {
            otakuDataStore.edit {
                it[showKey] = NovelShow.Both.name
                it[nextKey] = false
            }
        }
        show()

        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithText("Both").assertIsSelected() }.isSuccess }
        onNodeWithTag(NEXT_CHAPTER_SETTING_TAG).assertIsOff()
    }

    @Test
    fun `clear asks first and then empties the store`() = runComposeUiTest {
        val prefs = DiskNovelTitlePrefs("${tempDir.path}/titles.json")
        val languages = NovelTitleLanguages(enabled = true, source = "ja", target = "es")
        runBlocking {
            prefs.set("title", languages)
            otakuDataStore.edit { it[showKey] = NovelShow.Both.name }
            store.save(chapter("1"))
        }
        show()
        await("1 chapter · 0 KB")

        onNodeWithText("Saved translations").performClick()
        onNodeWithText("Clear saved translations?").assertIsDisplayed()
        assertNotNull(runBlocking { store.load("title", "1", "en") })
        onNodeWithText("Cancel").performClick()
        onNodeWithText("Clear saved translations?").assertDoesNotExist()
        assertNotNull(runBlocking { store.load("title", "1", "en") })

        onNodeWithText("Saved translations").performClick()
        onNodeWithTag(CONFIRM_CLEAR_SAVED_TAG).performClick()
        await("Nothing saved yet")

        onNodeWithText("Clear saved translations?").assertDoesNotExist()
        assertNull(runBlocking { store.load("title", "1", "en") })
        // Only the saved text goes
        assertEquals(languages, runBlocking { prefs.get("title") })
        assertEquals(NovelShow.Both.name, saved(showKey))
    }

    @Test
    fun `a confirmed clear finishes after the page is left`() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        // Stands for a clear that waits behind a save
        val busy = object : NovelTranslationStore by store {
            override suspend fun clear() {
                gate.await()
                store.clear()
            }
        }
        var open by mutableStateOf(true)
        runBlocking { store.save(chapter("1")) }
        show { if (open) NovelTranslationSettings(busy) }
        await("1 chapter · 0 KB")

        onNodeWithText("Saved translations").performClick()
        onNodeWithTag(CONFIRM_CLEAR_SAVED_TAG).performClick()
        open = false
        waitForIdle()
        gate.complete(Unit)

        waitUntil(timeoutMillis = 5_000) { runBlocking { store.usage.first().chapters == 0 } }
    }

    @Test
    fun `nothing saved disables clear`() = runComposeUiTest {
        show()

        await("Nothing saved yet")
        onNodeWithText("Saved translations").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `the count and size follow the store while the page is open`() = runComposeUiTest {
        show()
        await("Nothing saved yet")

        runBlocking { store.save(chapter("1", text = "x".repeat(150_000))) }
        await("1 chapter · 0.2 MB")
        onNodeWithText("Saved translations").assertIsEnabled()

        runBlocking { store.save(chapter("2", text = "x".repeat(950_000))) }
        await("2 chapters · 1.1 MB")

        runBlocking { store.clear() }
        await("Nothing saved yet")
    }

    @Test
    fun `the module's section shows the store the reader saves to`() = runComposeUiTest {
        val app = koinApplication {
            modules(novelTranslationModule(dir = { tempDir.path }, available = { true }))
        }
        try {
            val section = assertNotNull(app.koin.get<TranslationHubOptions>().section)
            show { KoinIsolatedContext(app) { section() } }
            await("Nothing saved yet")

            runBlocking { app.koin.get<NovelTranslationStore>().save(chapter("1")) }

            await("1 chapter · 0 KB")
        } finally {
            app.close()
        }
    }

    /** Desktop can clear from a settings window while a reader window shows the chapter. */
    @Test
    fun `a reader open on a cleared chapter keeps working`() {
        val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val app = koinApplication {
            modules(
                module {
                    single { createTestNewSettingsHandling() }
                    factory<TranslationHandler> {
                        object : TranslationHandler {
                            override suspend fun translate(text: String, source: String, target: String) = "$text!"
                            override suspend fun detectLanguage(text: String) = "ja"
                            override suspend fun translate(textToTranslate: String) = error("Not used by novels")
                            override fun translateDescription(
                                textToTranslate: String,
                                progress: (Boolean) -> Unit,
                                translatedText: (String) -> Unit,
                            ) = Unit

                            override fun clear() = Unit
                        }
                    }
                },
                novelTranslationModule(dir = { tempDir.path }, available = { true }),
            )
        }
        val scope = CoroutineScope(SupervisorJob() + main)
        try {
            runBlocking(main) {
                withTimeout(10_000) {
                    // Bound to the first data store of this JVM, so it is there either way
                    novelTranslateNext
                    val saved = app.koin.get<NovelTranslationStore>()
                    val reader = assertNotNull(app.koin.get<NovelTranslationFactory>().create(scope))
                    reader.open("title", null, incognito = false)
                    reader.show(NovelChapter("1", "1", splitPlainText("one\ntwo")), null)
                    reader.toggle()
                    reader.setup.first { it != null }
                    reader.start("ja", "en")
                    reader.status.first { it == RunStatus.Finished }

                    saved.clear()
                    reader.edit(0, "mine")

                    reader.block(0).first { (it as? BlockState.Done)?.text == "mine" }
                    saved.completeTargets("title").first { "1" in it }
                }
            }
        } finally {
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            app.close()
            main.close()
        }
    }

    @Test
    fun `without a translator there is no section`() {
        val app = koinApplication {
            modules(novelTranslationModule(dir = { error("No file may be touched") }, available = { false }))
        }
        try {
            assertNull(app.koin.get<TranslationHubOptions>().section)
        } finally {
            app.close()
        }
    }
}
