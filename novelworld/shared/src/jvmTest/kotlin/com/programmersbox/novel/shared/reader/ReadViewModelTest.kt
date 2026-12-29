package com.programmersbox.novel.shared.reader

import androidx.compose.runtime.snapshots.Snapshot
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import com.programmersbox.novel.shared.reader.html.plainText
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
import java.nio.file.Files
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
}
