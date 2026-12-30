package com.programmersbox.novel.shared.reader

import androidx.compose.runtime.snapshots.Snapshot
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.translation.NoLanguagePacks
import com.programmersbox.novel.shared.novelSharedModule
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.plainText
import com.programmersbox.novel.shared.translate.BlockState
import com.programmersbox.novel.shared.translate.DiskNovelTitlePrefs
import com.programmersbox.novel.shared.translate.DiskNovelTranslationStore
import com.programmersbox.novel.shared.translate.MemoryNovelTranslationStore
import com.programmersbox.novel.shared.translate.NovelTitleLanguages
import com.programmersbox.novel.shared.translate.NovelTitlePrefs
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.NovelTranslationController
import com.programmersbox.novel.shared.translate.NovelTranslationFactory
import com.programmersbox.novel.shared.translate.NovelTranslationStore
import com.programmersbox.novel.shared.translate.RunStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadViewModelTest {
    private lateinit var fixture: ReadViewModelFixture

    // One thread plays the UI thread, as in the app
    @OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
    private val mainThread = newSingleThreadContext("main")

    private val uncaught = mutableListOf<Throwable>()
    private var oldHandler: Thread.UncaughtExceptionHandler? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeTest
    fun setUp() {
        oldHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        Dispatchers.setMain(mainThread)
        fixture = ReadViewModelFixture()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @AfterTest
    fun tearDown() {
        fixture.close()
        Dispatchers.resetMain()
        mainThread.close()
        Thread.setDefaultUncaughtExceptionHandler(oldHandler)
        assertEquals(emptyList<Throwable>(), uncaught)
    }

    private fun onMain(block: suspend CoroutineScope.() -> Unit) = runBlocking { withContext(Dispatchers.Main, block) }

    private suspend fun awaitCondition(condition: () -> Boolean) = withTimeout(5_000) {
        while (true) {
            Snapshot.sendApplyNotifications()
            if (condition()) break
            delay(10)
        }
    }

    private suspend fun ReadViewModel.awaitLoaded() = awaitCondition { !isLoadingPages }

    private val ReadViewModel.blocks get() = assertIs<ChapterContent.Html>(content).blocks

    @Test
    fun `text without a mime type stays as it is`() = onMain {
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "<b>x</b>"))) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        assertEquals(ChapterContent.Plain("<b>x</b>"), vm.content)
    }

    @Test
    fun `an html chapter becomes blocks with addresses from the chapter's page`() = onMain {
        fixture.onLoad = { flowOf(listOf(html("<p><b>x</b></p><img src='pic.png'>"))) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        assertEquals("x", vm.blocks.plainText())
        assertEquals(ChapterBlock.Image("https://site.example/novel/pic.png", null), vm.blocks[1])
    }

    @Test
    fun `an empty html chapter has no blocks and is no error`() = onMain {
        fixture.onLoad = { flowOf(listOf(html(""))) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        assertEquals(emptyList(), vm.blocks)
        assertNull(vm.loadError)
    }

    @Test
    fun `a source that gives nothing shows empty text and no error`() = onMain {
        fixture.onLoad = { flowOf(emptyList()) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        assertEquals(ChapterContent.Plain(""), vm.content)
        assertNull(vm.loadError)
    }

    @Test
    fun `a failing first load sets the error and refresh clears it`() = onMain {
        fixture.onLoad = { flow { error("Could not reach site.example") } }
        val vm = fixture.viewModel()
        awaitCondition { vm.loadError != null }
        assertEquals("Could not reach site.example", vm.loadError)
        assertEquals(false, vm.isLoadingPages)

        val gate = CompletableDeferred<Unit>()
        fixture.onLoad = { flow { gate.await(); emit(listOf(html("<p>text</p>"))) } }
        vm.refresh()
        assertNull(vm.loadError)
        assertTrue(vm.isLoadingPages)
        gate.complete(Unit)
        vm.awaitLoaded()
        assertEquals("text", vm.blocks.plainText())
    }

    @Test
    fun `failures while refreshing and changing chapter are errors too`() = onMain {
        fixture.onLoad = { flowOf(listOf(html("<p>text</p>"))) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()

        // Not an Exception, and thrown before there is a flow
        fixture.onLoad = { throw NoClassDefFoundError("gone") }
        vm.refresh()
        awaitCondition { vm.loadError != null }
        assertEquals("gone", vm.loadError)
        assertEquals(ChapterContent.Plain(""), vm.content)

        fixture.onLoad = { flow { throw IllegalStateException() } }
        vm.addChapterToWatched(1) {}
        awaitCondition { vm.loadError != null && vm.loadError != "gone" }
        assertTrue(assertNotNull(vm.loadError).isNotBlank())
    }

    @Test
    fun `a source's own cancellation or timeout is an error`() = onMain {
        fixture.onLoad = { flow { throw CancellationException("stop") } }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        assertEquals("stop", vm.loadError)

        fixture.onLoad = { flow<List<KmpStorage>> { withTimeout(1) { awaitCancellation() } }.flowOn(Dispatchers.IO) }
        vm.refresh()
        vm.awaitLoaded()
        assertNotNull(vm.loadError)
    }

    @Test
    fun `a source's own cancellation fails the recap instead of loading forever`() = onMain {
        fixture.onLoad = { flow { throw CancellationException("stop") } }
        val vm = fixture.viewModel()
        vm.requestRecap(0)
        awaitCondition { vm.recaps.stateFor(fixture.chapters[0].url).value is AiTextState.Error }
    }

    @Test
    fun `leaving the chapter still cancels its recap`() = onMain {
        fixture.onLoad = { flow { awaitCancellation() } }
        val vm = fixture.viewModel()
        vm.requestRecap(0)
        awaitCondition { vm.recaps.stateFor(fixture.chapters[0].url).value is AiTextState.Loading }
        vm.addChapterToWatched(1) {}
        delay(100)
        assertEquals(AiTextState.Idle, vm.recaps.stateFor(fixture.chapters[0].url).value)
    }

    @Test
    fun `changing chapter drops the old headers and error and fills the new headers`() = onMain {
        fixture.onLoad = { flowOf(listOf(html("<p>a</p>", mapOf("Referer" to "one", "Old" to "1")))) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        assertEquals(mapOf("Referer" to "one", "Old" to "1"), vm.headers.toMap())

        fixture.onLoad = { flow { error("no") } }
        vm.addChapterToWatched(1) {}
        awaitCondition { vm.loadError != null }
        assertEquals(emptyMap(), vm.headers.toMap())

        val gate = CompletableDeferred<Unit>()
        fixture.onLoad = { flow { gate.await(); emit(listOf(html("<p>b</p>", mapOf("Referer" to "two")))) } }
        vm.addChapterToWatched(2) {}
        assertNull(vm.loadError)
        gate.complete(Unit)
        vm.awaitLoaded()
        assertEquals(mapOf("Referer" to "two"), vm.headers.toMap())
    }

    @Test
    fun `a replaced load shows neither its text nor its failure`() = onMain {
        val gate = CompletableDeferred<Unit>()
        var fail = false
        fixture.onLoad = {
            flow {
                // Like a source doing blocking work
                withContext(NonCancellable) { gate.await() }
                if (fail) error("old") else emit(listOf(html("<p>old</p>")))
            }
        }
        val vm = fixture.viewModel()
        fail = true
        vm.refresh()
        fixture.onLoad = { flowOf(listOf(html("<p>new</p>"))) }
        vm.addChapterToWatched(1) {}
        vm.awaitLoaded()
        gate.complete(Unit)
        delay(200)
        assertEquals("new", vm.blocks.plainText())
        assertNull(vm.loadError)
    }

    @Test
    fun `the recap of an html chapter gets text without markup`() = onMain {
        fixture.onLoad = { flowOf(listOf(html("<h1>One</h1><p>He <b>left</b>.</p><hr>"))) }
        val vm = fixture.viewModel()
        vm.requestRecap(0)
        awaitCondition { vm.recaps.stateFor(fixture.chapters[0].url).value is AiTextState.Done }
        assertEquals(listOf<Any?>("One\n\nHe left."), fixture.aiText.inputsFor<AiFeature.Recap>())
    }

    @Test
    fun `the recap of a plain chapter gets its text unchanged`() = onMain {
        fixture.onLoad = { flowOf(listOf(KmpStorage(link = "a <b>b</b>"))) }
        val vm = fixture.viewModel()
        vm.requestRecap(0)
        awaitCondition { vm.recaps.stateFor(fixture.chapters[0].url).value is AiTextState.Done }
        assertEquals(listOf<Any?>("a <b>b</b>"), fixture.aiText.inputsFor<AiFeature.Recap>())
    }

    @Test
    fun `a failing recap leaves the chapter alone`() = onMain {
        fixture.onLoad = { flowOf(listOf(html("<p>text</p>"))) }
        val vm = fixture.viewModel()
        vm.awaitLoaded()
        fixture.onLoad = { throw NoClassDefFoundError("gone") }
        vm.requestRecap(0)
        awaitCondition { vm.recaps.stateFor(fixture.chapters[0].url).value is AiTextState.Error }
        assertNull(vm.loadError)
        assertEquals("text", vm.blocks.plainText())
    }

    @Test
    fun `a downloaded chapter loads as before`() = onMain {
        val folder = Files.createTempDirectory("chapter").toFile()
        try {
            listOf("2.txt", "10.txt", "1.txt").forEach { folder.resolve(it).writeText("x") }
            val vm = fixture.viewModel(downloadedTo = folder.path)
            awaitCondition { vm.content != ChapterContent.Plain("") }
            assertEquals(ChapterContent.Plain(folder.resolve("1.txt").path), vm.content)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** Adds "!" to every text. A text in [held] never finishes. */
    private class Translator : TranslationHandler {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val held: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

        @Volatile
        var cancelled = 0

        override suspend fun translate(text: String, source: String, target: String): String {
            calls += text
            if (text in held) {
                try {
                    awaitCancellation()
                } finally {
                    cancelled++
                }
            }
            return "$text!"
        }

        override suspend fun detectLanguage(text: String) = "ja"
        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
        override suspend fun translate(textToTranslate: String) = textToTranslate
        override fun clear() = Unit
    }

    private val translator = Translator()
    private val translations = MemoryNovelTranslationStore()

    /** Every title is on, except in incognito, whose languages aren't read from here. */
    private val titles = object : NovelTitlePrefs {
        override suspend fun get(itemUrl: String) = NovelTitleLanguages(enabled = true, source = "ja", target = "en")
        override suspend fun set(itemUrl: String, value: NovelTitleLanguages) = Unit
        override fun observe(itemUrl: String) = flowOf(null)
        override suspend fun recentTargets() = emptyList<String>()
        override suspend fun addRecentTarget(code: String) = Unit
    }

    private fun translating(store: NovelTranslationStore = translations, prefs: NovelTitlePrefs = titles) {
        fixture.translationFactory = NovelTranslationFactory { scope ->
            NovelTranslationController(
                translator, NoLanguagePacks, store, prefs, flowOf("en"), flowOf(true),
                engineReady = { true }, onWifi = { null }, readerScope = scope,
            )
        }
        fixture.onLoad = { flowOf(listOf(html("<p>text of ${it.name}</p>"))) }
    }

    private fun NovelTranslation.text(index: Int) = (block(index).value as? BlockState.Done)?.text

    @Test
    fun `translation is null without a factory`() = onMain {
        assertNull(fixture.viewModel().translation)
        fixture.translationFactory = NovelTranslationFactory { null }
        assertNull(fixture.viewModel().translation)
    }

    @Test
    fun `the app's module gives the reader a translation only where one is bound`() = onMain {
        translating()
        val factory = assertNotNull(fixture.translationFactory)
        for (bound in listOf(false, true)) {
            val application = koinApplication {
                modules(novelSharedModule(), fixture.dependencies(), module { if (bound) single { factory } })
            }
            try {
                val vm = application.koin.get<ReadViewModel> { parametersOf(ReadViewModel.NovelReader("Title", downloaded = false)) }
                fixture.keep(vm)
                assertEquals("Title", vm.title)
                assertEquals(bound, vm.translation != null)
            } finally {
                application.close()
            }
        }
    }

    @Test
    fun `the next chapter loaded for translation is not marked read`() = onMain {
        translating()
        val loaded = Collections.synchronizedList(mutableListOf<String>())
        val load = fixture.onLoad
        fixture.onLoad = { loaded += it.name; load(it) }
        val vm = fixture.viewModel(chapter = 1)
        val translation = assertNotNull(vm.translation)
        awaitCondition { translation.nextReady.value }

        // Newest first: the one after "Chapter 2" is at index 0
        assertEquals(listOf("Chapter 2", "Chapter 3"), loaded.toList())
        assertEquals("text of Chapter 2!", translation.text(0))
        assertEquals("Chapter 2!", translation.chapterTitle.value)
        assertEquals(1, vm.currentChapter)
        assertEquals("text of Chapter 2", vm.blocks.plainText())
        assertEquals(emptyList(), fixture.dao.getAllChaptersSync())

        // Reading it does
        vm.addChapterToWatched(0) {}
        awaitCondition { translation.text(0) == "text of Chapter 3!" }
        awaitCondition { runBlocking { fixture.dao.getAllChaptersSync() }.size == 1 }
    }

    @Test
    fun `a next chapter that fails to load for translation shows no error`() = onMain {
        translating()
        val load = fixture.onLoad
        var tried = false
        fixture.onLoad = { if (it.name == "Chapter 3") { tried = true; throw NoClassDefFoundError("gone") } else load(it) }
        val vm = fixture.viewModel(chapter = 1)
        awaitCondition { tried }
        delay(100)
        assertNull(vm.loadError)
        assertEquals(RunStatus.Finished, vm.translation?.status?.value)
        assertEquals(false, vm.translation?.nextReady?.value)
    }

    @Test
    fun `a chapter that is loading or failed shows no translation`() = onMain {
        translating()
        val vm = fixture.viewModel()
        val translation = assertNotNull(vm.translation)
        awaitCondition { translation.text(0) != null }
        fixture.onLoad = { flow { error("no") } }
        vm.refresh()
        awaitCondition { vm.loadError != null }
        assertNull(translation.block(0).value)
        assertNull(translation.status.value)
        assertTrue(translation.enabled.value)
    }

    @Test
    fun `leaving the reader cancels translation`() = onMain {
        translating()
        translator.held += "text of Chapter 3"
        fixture.viewModel()
        awaitCondition { "text of Chapter 3" in translator.calls }
        withContext(Dispatchers.IO) { fixture.leave() }
        assertEquals(1, translator.cancelled)
        val calls = translator.calls.size
        delay(100)
        assertEquals(calls, translator.calls.size)
    }

    @Test
    fun `the recap still gets the original text`() = onMain {
        translating()
        val vm = fixture.viewModel()
        val translation = assertNotNull(vm.translation)
        awaitCondition { translation.text(0) != null }
        vm.requestRecap(0)
        awaitCondition { vm.recaps.stateFor(fixture.chapters[0].url).value is AiTextState.Done }
        assertEquals(listOf<Any?>("text of Chapter 2"), fixture.aiText.inputsFor<AiFeature.Recap>())
    }

    @Test
    fun `incognito turned on in an open reader keeps what follows off the disk`() = onMain {
        val dir = Files.createTempDirectory("novel-incognito-later").toFile()
        val disk = DiskNovelTranslationStore(dir.path)
        val prefs = DiskNovelTitlePrefs("${dir.path}/titles.json")
        prefs.set("https://site.example/novel", NovelTitleLanguages(enabled = true, source = "ja", target = "en"))
        translating(disk, prefs)
        fixture.onLoad = { flowOf(listOf(html("<p>text of ${it.name}</p><p>end of ${it.name}</p>"))) }
        fun files() = dir.walk().filter { it.isFile }.associate { it.path to it.readText() }
        translator.held += "end of Chapter 3"
        try {
            val vm = fixture.viewModel(chapter = 1)
            val translation = assertNotNull(vm.translation)
            // The next chapter is half done, and its last save is still to come
            awaitCondition { "end of Chapter 3" in translator.calls }
            awaitCondition { files().values.any { "Chapter 3!" in it } }
            val before = files()

            val incognito = IncognitoSource(source = "Novels", name = "Novels", isIncognito = true)
            fixture.dao.insertIncognitoSource(incognito)
            translator.held.clear()
            vm.addChapterToWatched(0) {}
            awaitCondition { translation.text(1) == "end of Chapter 3!" && translation.status.value == RunStatus.Finished }
            translation.edit(0, "mine")
            translation.setLanguages("ja", "es", remember = true)
            awaitCondition { translation.languages.value?.target == "es" && translation.status.value == RunStatus.Finished }
            translation.toggle()
            delay(100)
            assertEquals(before, files())

            // And back: what was picked and written in incognito stays there
            fixture.dao.deleteIncognitoSource("Novels")
            vm.refresh()
            awaitCondition { translation.text(1) == "end of Chapter 3!" && translation.status.value == RunStatus.Finished }
            assertEquals("text of Chapter 3!", translation.text(0))
            assertEquals("en", translation.languages.value?.target)
            awaitCondition { files().values.any { "end of Chapter 3!" in it } }
            withContext(Dispatchers.IO) { fixture.leave() }
            assertTrue(files().values.none { "mine" in it })
            assertEquals("en", prefs.get("https://site.example/novel")?.target)
        } finally {
            withContext(Dispatchers.IO) { fixture.leave() }
            dir.deleteRecursively()
        }
    }

    @Test
    fun `an incognito source or title opens without saved languages`() = onMain {
        for (marked in listOf("Novels", "https://site.example/novel")) {
            translating()
            fixture.dao.insertIncognitoSource(IncognitoSource(source = marked, name = marked, isIncognito = true))
            val vm = fixture.viewModel()
            val translation = assertNotNull(vm.translation)
            awaitCondition { translation.languages.value != null }
            assertEquals(false, translation.enabled.value)
            withContext(Dispatchers.IO) { fixture.close() }
            fixture = ReadViewModelFixture()
        }
    }
}
