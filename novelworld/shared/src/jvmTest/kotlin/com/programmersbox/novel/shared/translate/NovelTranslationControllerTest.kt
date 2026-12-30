package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.novel.shared.novelTranslateNext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class NovelTranslationControllerTest {

    private class Translator : TranslationHandler {
        val calls = mutableListOf<String>()
        val pairs = mutableListOf<Pair<String, String>>()
        var detected: String? = "ja"
        var detections = 0
        var onDetect: suspend () -> Unit = {}
        var cleared = 0
        private var active = 0
        var mostAtOnce = 0
        var reply: suspend (String) -> String = { "$it!" }

        override suspend fun translate(text: String, source: String, target: String): String {
            calls += text
            pairs += source to target
            active++
            mostAtOnce = maxOf(mostAtOnce, active)
            try {
                return reply(text)
            } finally {
                active--
            }
        }

        override suspend fun detectLanguage(text: String): String? {
            detections++
            active++
            mostAtOnce = maxOf(mostAtOnce, active)
            try {
                onDetect()
                return detected
            } finally {
                active--
            }
        }

        override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) =
            error("Not used")

        override suspend fun translate(textToTranslate: String): String = error("Not used")
        override fun clear() {
            cleared++
        }
    }

    private class Packs : LanguagePacks {
        var missing = emptyList<TranslatorPack>()
        val asked = mutableListOf<Pair<String, String>>()
        override suspend fun missing(source: String, target: String): List<TranslatorPack> {
            asked += source to target
            return missing
        }

        override suspend fun download(pack: TranslatorPack, onBytes: (done: Long) -> Unit) {
            missing = missing - pack
        }
    }

    private val translator = Translator()
    private val packs = Packs()
    private val store = MemoryNovelTranslationStore()

    private class Prefs(private val memory: NovelTitlePrefs) : NovelTitlePrefs by memory {
        val recent = mutableListOf<String>()
        override suspend fun recentTargets(): List<String> = recent
        override suspend fun addRecentTarget(code: String) {
            recent.add(0, code)
        }
    }

    private object NoPrefs : NovelTitlePrefs {
        override suspend fun get(itemUrl: String) = null
        override suspend fun set(itemUrl: String, value: NovelTitleLanguages) = Unit
        override fun observe(itemUrl: String) = MutableStateFlow(null)
        override suspend fun recentTargets() = emptyList<String>()
        override suspend fun addRecentTarget(code: String) = Unit
    }

    private val prefs = Prefs(MemoryNovelTitlePrefs(NoPrefs))
    private val defaultTarget = MutableStateFlow("en")
    private val nextSwitch = MutableStateFlow(true)
    private var engine = true
    private var engineFailure: Throwable? = null
    private var wifi: Boolean? = null

    @AfterTest
    fun `the translator is never used twice at once`() {
        assertTrue(translator.mostAtOnce <= 1)
    }

    /** Long enough for all but a held translator call, and well before that one times out. */
    private fun TestScope.settle() = advanceTimeBy(5.seconds)

    private fun TestScope.reader(
        worker: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
        store: NovelTranslationStore = this@NovelTranslationControllerTest.store,
    ): NovelTranslationController {
        val main = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob(backgroundScope.coroutineContext.job) + main)
        return NovelTranslationController(
            translator, packs, store, prefs, defaultTarget, nextSwitch,
            engineReady = { engineFailure?.let { throw it }; engine }, onWifi = { wifi }, readerScope = scope, worker = worker,
        )
    }

    private suspend fun remembered(
        enabled: Boolean = true, source: String? = "ja", target: String? = null, remember: Boolean = true,
    ) = prefs.set(ITEM, NovelTitleLanguages(enabled, source, target, remember))

    private fun NovelTranslationController.open(language: String? = null, incognito: Boolean = false) = open(ITEM, language, incognito)

    /** A reader of a title that is on, from Japanese. */
    private suspend fun TestScope.onReader(): NovelTranslationController {
        remembered()
        return reader().also { it.open() }
    }

    /** Named without letters, so only [lines] are translated. */
    private fun chapter(url: String, vararg lines: String, name: String = "1") =
        NovelChapter(url, name, splitPlainText(lines.joinToString("\n")))

    private fun NovelTranslation.text(index: Int) = (block(index).value as? BlockState.Done)?.text

    private suspend fun saved(url: String, target: String = "en") = store.load(ITEM, url, target)

    @Test
    fun `the first toggle of a title asks, the second doesn't`() = runTest {
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack"))
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        assertEquals(NovelSetup.FirstRun(null, "ja", "en", packs.missing), reader.setup.value)
        assertFalse(reader.enabled.value)
        assertEquals("ja", reader.languages.value?.detected)
        assertEquals(emptyList(), translator.calls)

        reader.start(null, "en")
        settle()
        assertNull(reader.setup.value)
        assertTrue(reader.enabled.value)
        assertEquals("one!", reader.text(0))
        assertEquals(RunStatus.Finished, reader.status.value)

        reader.toggle()
        settle()
        assertFalse(reader.enabled.value)
        reader.toggle()
        settle()
        assertTrue(reader.enabled.value)
        assertNull(reader.setup.value)
    }

    @Test
    fun `closing the setup sheet saves nothing`() = runTest {
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        reader.dismissSetup()
        // Too late: the sheet is gone
        reader.start("ja", "es")
        settle()
        assertNull(reader.setup.value)
        assertFalse(reader.enabled.value)
        assertNull(prefs.get(ITEM))
        assertEquals(emptyList(), prefs.recent)
        reader.toggle()
        settle()
        assertIs<NovelSetup.FirstRun>(reader.setup.value)
    }

    @Test
    fun `a title with remember off doesn't ask again`() = runTest {
        remembered(enabled = false, source = null, remember = false)
        val reader = reader().also { it.open("ja") }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        assertNull(reader.setup.value)
        assertTrue(reader.enabled.value)
        assertEquals(false, reader.languages.value?.remember)
        assertEquals("one!", reader.text(0))
    }

    @Test
    fun `turning remember off keeps the languages in this reader only`() = runTest {
        val reader = onReader()
        reader.setLanguages("ko", "es", remember = true)
        reader.setRemember(false)
        settle()
        assertEquals(NovelTitleLanguages(true, null, null, remember = false), prefs.get(ITEM))
        assertEquals("ko" to "es", reader.languages.value?.let { it.source to it.target })
        assertEquals("en", reader().also { it.open(); settle() }.languages.value?.target)

        reader.setRemember(true)
        settle()
        assertEquals(NovelTitleLanguages(true, "ko", "es"), prefs.get(ITEM))
    }

    @Test
    fun `on is remembered per title and across chapters`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one"), null)
        settle()
        reader.show(null, null)
        assertTrue(reader.enabled.value)
        assertNull(reader.status.value)
        reader.show(chapter("b", "two"), null)
        settle()
        assertEquals("two!", reader.text(0))

        reader.toggle()
        settle()
        val again = reader().also { it.open() }
        again.show(chapter("a", "one"), null)
        settle()
        assertFalse(again.enabled.value)
        val other = reader().also { it.open("other", null, false) }
        settle()
        assertFalse(other.enabled.value)
    }

    @Test
    fun `no engine shows its setup and stays off`() = runTest {
        engine = false
        remembered()
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        settle()
        assertFalse(reader.enabled.value)
        assertNull(reader.setup.value)
        reader.toggle()
        settle()
        assertEquals(NovelSetup.NoEngine, reader.setup.value)
        assertFalse(reader.enabled.value)

        // Set up meanwhile
        engine = true
        reader.toggle()
        settle()
        assertNull(reader.setup.value)
        assertTrue(reader.enabled.value)
    }

    @Test
    fun `an engine check that fails counts as not ready`() = runTest {
        remembered()
        engineFailure = NoClassDefFoundError("gone")
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        settle()
        assertFalse(reader.enabled.value)
        assertEquals("ja", reader.languages.value?.source)
        reader.toggle()
        settle()
        assertEquals(NovelSetup.NoEngine, reader.setup.value)

        engineFailure = null
        reader.toggle()
        settle()
        assertEquals("one!", reader.text(0))

        // From the first-run sheet
        val other = reader().also { it.open("other", "ja", false) }
        other.toggle()
        settle()
        assertIs<NovelSetup.FirstRun>(other.setup.value)
        engineFailure = IllegalStateException("no")
        other.start("ja", "en")
        settle()
        assertEquals(NovelSetup.NoEngine, other.setup.value)
        assertFalse(other.enabled.value)
    }

    @Test
    fun `off keeps finished blocks and on continues`() = runTest {
        val gate = CompletableDeferred<Unit>()
        translator.reply = { if (it == "two") gate.await(); "$it!" }
        val reader = onReader()
        reader.show(chapter("a", "one", "two"), null)
        settle()
        assertEquals("one!", reader.text(0))
        assertEquals(BlockState.Working, reader.block(1).value)

        reader.toggle()
        settle()
        assertNull(reader.block(0).value)
        assertNull(reader.status.value)
        assertEquals(1, saved("a")?.blocks?.size)

        gate.complete(Unit)
        reader.toggle()
        settle()
        assertEquals("one!", reader.text(0))
        assertEquals("two!", reader.text(1))
        assertEquals(listOf("one", "two", "two"), translator.calls)
    }

    @Test
    fun `a late result never reaches the next chapter`() = runTest {
        val gate = CompletableDeferred<Unit>()
        // Like an engine that can't be interrupted
        translator.reply = { if (it == "a0") withContext(NonCancellable) { gate.await() }; "$it!" }
        val reader = onReader()
        reader.show(chapter("a", "a0"), null)
        settle()
        val block = reader.block(0)
        val seen = mutableListOf<BlockState?>()
        backgroundScope.launch { block.toList(seen) }
        settle()
        assertEquals(BlockState.Working, block.value)

        reader.show(chapter("b", "b0"), null)
        settle()
        assertNull(block.value)
        // It waits, as the translator is still busy
        assertEquals(listOf("a0"), translator.calls)
        assertNull(saved("b"))

        gate.complete(Unit)
        settle()
        assertEquals("b0!", reader.text(0))
        assertTrue(seen.none { (it as? BlockState.Done)?.text == "a0!" })
        assertEquals(listOf("b0!"), saved("b")?.blocks?.values?.map { it.text })
        assertNull(saved("a"))
    }

    @Test
    fun `a chapter still being prepared doesn't replace the one opened after it`() = runTest {
        // Changes chapter at every step of preparing and starting the first one
        for (steps in 0..15) {
            val reader = onReader()
            settle()
            reader.show(chapter("a$steps", "a"), null)
            repeat(steps) { yield() }
            reader.show(chapter("b$steps", "b"), null)
            settle()
            assertEquals("b!", reader.text(0), "after $steps steps")
            assertEquals(RunStatus.Finished, reader.status.value)
            reader.job.cancelAndJoin()
        }
    }

    @Test
    fun `picking languages while off doesn't turn it on`() = runTest {
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        reader.setLanguages("ko", "es", remember = true)
        settle()
        assertFalse(reader.enabled.value)
        assertNull(reader.setup.value)
        assertEquals(emptyList(), translator.calls)
        assertEquals(NovelTitleLanguages(false, "ko", "es"), prefs.get(ITEM))
        assertEquals(listOf("es"), prefs.recent)
        assertEquals(NovelLanguages("ko", "es", "en", null, remember = true), reader.languages.value)
    }

    @Test
    fun `only languages of the To list become a target`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one"), null)
        settle()
        reader.setLanguages("ja", "../../x", remember = true)
        settle()
        assertEquals("en", reader.languages.value?.target)
        reader.setLanguages("ja", "PT_br", remember = true)
        settle()
        assertEquals("pt", reader.languages.value?.target)
        assertNotNull(saved("a", "pt"))
    }

    @Test
    fun `changing From translates again and keeps edits`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one", "two"), null)
        settle()
        reader.edit(0, "mine")
        reader.setLanguages("ko", "en", remember = true)
        settle()
        assertEquals(BlockState.Done("mine", edited = true), reader.block(0).value)
        assertEquals("two!", reader.text(1))
        assertEquals(listOf("one", "two", "two"), translator.calls)
        assertEquals("ko" to "en", translator.pairs.last())
    }

    @Test
    fun `going back to auto-detect translates a finished chapter again`() = runTest {
        val reader = onReader()
        reader.setLanguages("ko", "en", remember = true)
        reader.show(chapter("a", "one", "two"), null)
        settle()
        reader.edit(0, "mine")
        settle()
        val detected = mutableListOf<String?>()
        backgroundScope.launch { reader.languages.collect { detected += it?.detected } }

        reader.setLanguages(null, "en", remember = true)
        settle()
        assertEquals(BlockState.Done("mine", edited = true), reader.block(0).value)
        assertEquals("two!", reader.text(1))
        assertEquals(listOf("one", "two", "two"), translator.calls)
        assertEquals("ja" to "en", translator.pairs.last())
        assertEquals("ja", reader.languages.value?.detected)
        assertTrue(detected.none { it == "ko" })
    }

    /** Files in a folder of their own. Each [reopened] reads them like a new start of the app. */
    private class Files(private val io: CoroutineDispatcher) {
        val dir: File = createTempDirectory("novel-languages").toFile()
        fun reopened() = DiskNovelTranslationStore(dir.path, io = io)
        fun chapter(url: String) = dir.walk().single { it.isFile && it.name != "index.json" && "\"chapterUrl\":\"$url\"" in it.readText() }
    }

    private fun onDisk(test: suspend TestScope.(Files) -> Unit) = runTest {
        val files = Files(StandardTestDispatcher(testScheduler))
        try {
            test(files)
        } finally {
            files.dir.deleteRecursively()
        }
    }

    /** Translates [urls], of blocks "<url>0" and "<url>1", in a reader that then closes. The second block of each is edited. */
    private suspend fun TestScope.readBefore(files: Files, source: String?, vararg urls: String) {
        remembered(source = source ?: "auto")
        nextSwitch.value = false
        val reader = reader(store = files.reopened()).also { it.open() }
        for (url in urls) {
            reader.show(chapter(url, "${url}0", "${url}1"), null)
            settle()
            reader.edit(1, "mine")
            settle()
        }
        reader.job.cancelAndJoin()
        translator.calls.clear()
        translator.detections = 0
    }

    private suspend fun NovelTranslationStore.complete() = completeTargets(ITEM).first()

    @Test
    fun `auto-detect picked in one chapter checks the others saved with a stated language`() = onDisk { files ->
        readBefore(files, "ko", "a", "b")
        val store = files.reopened()
        val reader = reader(store = store).also { it.open() }
        reader.show(chapter("b", "b0", "b1"), null)
        settle()
        assertEquals(emptyList(), translator.calls)
        reader.setLanguages(null, "en", remember = true)
        settle()
        assertEquals(listOf("b0"), translator.calls)

        val gate = CompletableDeferred<Unit>()
        translator.reply = { gate.await(); "$it?" }
        reader.show(chapter("a", "a0", "a1"), null)
        settle()
        assertEquals(BlockState.Working, reader.block(0).value)
        // Not complete any more, so Details doesn't say so
        assertEquals(mapOf("b" to setOf("en")), store.complete())
        gate.complete(Unit)
        settle()
        assertEquals("a0?", reader.text(0))
        assertEquals(BlockState.Done("mine", edited = true), reader.block(1).value)
        assertEquals("ja" to "en", translator.pairs.last())
        assertEquals("ja", reader.languages.value?.detected)
        assertEquals(listOf("b0", "a0"), translator.calls)
        assertEquals(2, translator.detections)
        assertEquals(mapOf("a" to setOf("en"), "b" to setOf("en")), store.complete())
        assertEquals(mapOf("a" to setOf("en"), "b" to setOf("en")), files.reopened().complete())
    }

    @Test
    fun `a stated language that detection confirms is only checked once`() = onDisk { files ->
        readBefore(files, "ja", "a")
        packs.asked.clear()
        remembered(source = "auto")
        for (time in 1..2) {
            val store = files.reopened()
            val reader = reader(store = store).also { it.open() }
            reader.show(chapter("a", "a0", "a1"), null)
            settle()
            assertEquals("a0!", reader.text(0))
            assertEquals("mine", reader.text(1))
            assertEquals(RunStatus.Finished, reader.status.value)
            assertEquals("ja", reader.languages.value?.detected)
            assertEquals(1, translator.detections, "after $time")
            assertEquals(mapOf("a" to setOf("en")), store.complete())
            reader.job.cancelAndJoin()
        }
        assertEquals(emptyList(), translator.calls)
        assertEquals(emptyList(), packs.asked)
    }

    @Test
    fun `a chapter whose language was detected opens without detection`() = onDisk { files ->
        readBefore(files, null, "a")
        // Stating the same language doesn't make it less sure
        readBefore(files, "ja", "a")
        remembered(source = "auto")
        packs.asked.clear()
        val reader = reader(store = files.reopened()).also { it.open() }
        reader.show(chapter("a", "a0", "a1"), null)
        settle()
        assertEquals("a0!", reader.text(0))
        assertEquals(RunStatus.Finished, reader.status.value)
        assertEquals(0, translator.detections)
        assertEquals(emptyList(), translator.calls)
        assertEquals(emptyList(), packs.asked)
    }

    @Test
    fun `a file that doesn't say where its language is from counts as stated`() = onDisk { files ->
        readBefore(files, null, "a")
        val file = files.chapter("a")
        val old = file.readText().replace(Regex(""","detected":(true|false)"""), "")
        assertFalse("detected" in old)
        file.writeText(old)
        remembered(source = "auto")
        for (time in 1..2) {
            val reader = reader(store = files.reopened()).also { it.open() }
            reader.show(chapter("a", "a0", "a1"), null)
            settle()
            assertEquals("a0!", reader.text(0))
            assertEquals(1, translator.detections, "after $time")
            reader.job.cancelAndJoin()
        }
        assertEquals(emptyList(), translator.calls)
    }

    @Test
    fun `a detection that fails keeps the saved text and its file`() = onDisk { files ->
        readBefore(files, "ko", "a")
        remembered(source = "auto")
        val before = files.chapter("a").readText()
        // It throws, then doesn't recognise the language
        for (failure in listOf(IllegalStateException("no"), null)) {
            translator.onDetect = { failure?.let { throw it } }
            translator.detected = null
            val store = files.reopened()
            val reader = reader(store = store).also { it.open() }
            reader.show(chapter("a", "a0", "a1"), null)
            settle()
            assertEquals("a0!", reader.text(0))
            assertEquals("mine", reader.text(1))
            assertNull(reader.languages.value?.detected)
            if (failure != null) assertIs<RunStatus.Stopped>(reader.status.value)
            reader.job.cancelAndJoin()
            assertEquals(before, files.chapter("a").readText())
            assertEquals(mapOf("a" to setOf("en")), store.complete())
        }
        assertEquals(2, translator.detections)

        // Works the next time
        translator.onDetect = {}
        translator.detected = "ja"
        val reader = reader(store = files.reopened()).also { it.open() }
        reader.show(chapter("a", "a0", "a1"), null)
        settle()
        assertEquals(listOf("a0"), translator.calls)
        assertEquals("ja", reader.languages.value?.detected)
    }

    @Test
    fun `an edit comes back when the source has served other text`() = onDisk { files ->
        readBefore(files, "ja", "a")
        val listed = mapOf("a" to setOf("en"))
        val error = files.reopened()
        reader(store = error).also { it.open() }.let { reader ->
            reader.show(chapter("a", "Error"), null)
            settle()
            assertEquals("Error!", reader.text(0))
            assertEquals(RunStatus.Finished, reader.status.value)
            assertEquals(listed, error.complete())
            reader.job.cancelAndJoin()
        }

        val gate = CompletableDeferred<Unit>()
        translator.reply = { gate.await(); "$it?" }
        val store = files.reopened()
        assertEquals(listed, store.complete())
        val reader = reader(store = store).also { it.open() }
        reader.show(chapter("a", "a0", "a1"), null)
        settle()
        assertEquals(BlockState.Done("mine", edited = true), reader.block(1).value)
        // Not edited, so it wasn't kept
        assertEquals(BlockState.Working, reader.block(0).value)
        assertEquals(emptyMap(), store.complete())
        gate.complete(Unit)
        settle()
        assertEquals("a0?", reader.text(0))
        assertEquals(listOf("Error", "a0"), translator.calls)
        assertEquals(listed, store.complete())
        assertEquals(listed, files.reopened().complete())
        assertEquals(1, store.usage.first().chapters)
        assertFalse("Error" in files.chapter("a").readText())
    }

    @Test
    fun `preparing the next chapter with other text keeps its edit`() = onDisk { files ->
        readBefore(files, "ja", "b")
        nextSwitch.value = true
        val reader = reader(store = files.reopened()).also { it.open() }
        reader.show(chapter("a", "a0")) { chapter("b", "Error") }
        settle()
        assertTrue(reader.nextReady.value)
        reader.show(chapter("b", "b0", "b1"), null)
        settle()
        assertEquals(BlockState.Done("mine", edited = true), reader.block(1).value)
        assertEquals(listOf("a0", "Error", "b0"), translator.calls)
    }

    @Test
    fun `retranslating the chapter also drops the edits of text that isn't there`() = onDisk { files ->
        readBefore(files, "ja", "a")
        val reader = reader(store = files.reopened()).also { it.open() }
        reader.show(chapter("a", "Error"), null)
        settle()
        assertTrue("mine" in files.chapter("a").readText())
        reader.retranslateChapter()
        settle()
        assertFalse("mine" in files.chapter("a").readText())
        reader.show(chapter("a", "a0", "a1"), null)
        settle()
        assertEquals(listOf("a0!", "a1!"), List(2) { reader.text(it) })
    }

    @Test
    fun `the default target follows Settings until a title has its own`() = runTest {
        val reader = reader().also { it.open("ja") }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        defaultTarget.value = "es"
        settle()
        assertEquals("es", assertIs<NovelSetup.FirstRun>(reader.setup.value).target)
        reader.start("ja", "es")
        settle()
        assertEquals("ja" to "es", translator.pairs.last())

        defaultTarget.value = "fr"
        settle()
        assertEquals("ja" to "fr", translator.pairs.last())
        assertEquals("fr", reader.languages.value?.target)

        reader.setLanguages("ja", "de", remember = true)
        settle()
        defaultTarget.value = "it"
        settle()
        assertEquals("de", reader.languages.value?.target)
        assertEquals("it", reader.languages.value?.globalTarget)
        assertEquals("ja" to "de", translator.pairs.last())
    }

    @Test
    fun `packs are listed for the pair asked, saving nothing`() = runTest {
        packs.missing = listOf(TranslatorPack("m", "Model", 30_000_000))
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        packs.asked.clear()

        assertEquals(packs.missing, reader.packsFor("fr", "es"))
        // Auto-detect goes by what was found
        assertEquals(packs.missing, reader.packsFor(null, "es"))
        assertEquals(listOf("fr" to "es", "ja" to "es"), packs.asked)
        // Nothing to translate, and a target that isn't one
        assertEquals(emptyList(), reader.packsFor("es", "es"))
        assertEquals(emptyList(), reader.packsFor("fr", "nothing"))
        assertNull(prefs.get(ITEM))
    }

    @Test
    fun `other languages picked in the setup sheet are the title's own`() = runTest {
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        reader.start(null, "es")
        settle()
        assertEquals(NovelTitleLanguages(true, "auto", "es"), prefs.get(ITEM))
        assertEquals(listOf("es"), prefs.recent)
        assertEquals("ja" to "es", translator.pairs.single())
    }

    @Test
    fun `the next chapter is translated once this one is done`() = runTest {
        val gate = CompletableDeferred<Unit>()
        translator.reply = { if (it == "a1") gate.await(); "$it!" }
        val reader = onReader()
        var loads = 0
        reader.show(chapter("a", "a0", "a1")) { loads++; chapter("b", "b0", "b1") }
        settle()
        assertEquals(0, loads)
        assertFalse(reader.nextReady.value)

        val statuses = mutableListOf<RunStatus?>()
        backgroundScope.launch { reader.status.toList(statuses) }
        runCurrent()
        gate.complete(Unit)
        settle()
        assertTrue(reader.nextReady.value)
        assertEquals(true, saved("b")?.complete)
        assertEquals(listOf("a0", "a1", "b0", "b1"), translator.calls)
        // Nothing about the next chapter
        assertEquals(listOf(RunStatus.Translating(2, 2), RunStatus.Finished), statuses.toList())
        assertEquals("a0!", reader.text(0))

        // Opened, it is there without another call
        reader.show(null, null)
        assertFalse(reader.nextReady.value)
        reader.show(chapter("b", "b0", "b1"), null)
        settle()
        assertEquals("b1!", reader.text(1))
        assertEquals(4, translator.calls.size)
    }

    @Test
    fun `opening the next chapter while it is prepared goes on where it was`() = runTest {
        val gate = CompletableDeferred<Unit>()
        translator.reply = { if (it == "b1") gate.await(); "$it!" }
        val reader = onReader()
        reader.show(chapter("a", "a0")) { chapter("b", "b0", "b1") }
        settle()
        reader.show(null, null)
        reader.show(chapter("b", "b0", "b1"), null)
        runCurrent()
        assertEquals("b0!", reader.text(0))
        gate.complete(Unit)
        settle()
        assertEquals("b1!", reader.text(1))
        assertEquals(listOf("a0", "b0", "b1", "b1"), translator.calls)
        assertEquals(true, saved("b")?.complete)
    }

    @Test
    fun `the next chapter stops when the reader changes something`() = runTest {
        translator.reply = { if (it == "b0") awaitCancellation() else "$it!" }
        val reader = onReader()
        var loads = 0
        reader.show(chapter("a", "a0")) { loads++; chapter("b", "b0") }
        settle()
        assertEquals(listOf("a0", "b0"), translator.calls)

        // The open chapter's block goes first, then the next chapter again
        reader.retranslate(0)
        settle()
        assertEquals(listOf("a0", "b0", "a0", "b0"), translator.calls)

        reader.setLanguages("ja", "es", remember = true)
        settle()
        assertEquals(listOf("a0", "b0"), translator.calls.drop(4))
        assertEquals("ja" to "es", translator.pairs.last())

        nextSwitch.value = false
        reader.retranslate(0)
        settle()
        assertEquals(listOf("a0"), translator.calls.drop(6))

        nextSwitch.value = true
        settle()
        assertEquals(listOf("b0"), translator.calls.drop(7))
        reader.toggle()
        settle()
        assertEquals(8, translator.calls.size)
        assertFalse(reader.nextReady.value)
        // Loaded once for all of this
        assertEquals(1, loads)
    }

    @Test
    fun `the next chapter waits for a retranslate that is still going`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var held = "b0"
        translator.reply = { if (it == held) gate.await(); "$it!" }
        val reader = onReader()
        reader.show(chapter("a", "a0", "a1")) { chapter("b", "b0") }
        settle()
        assertEquals(listOf("a0", "a1", "b0"), translator.calls)
        held = "a0"
        reader.retranslate(0)
        reader.retranslate(1)
        settle()
        assertEquals(listOf("a0"), translator.calls.drop(3))
        gate.complete(Unit)
        settle()
        assertEquals(listOf("a0", "a1", "b0"), translator.calls.drop(3))
        assertTrue(reader.nextReady.value)
    }

    /** A reader of "a" ("a0", "a1") whose translator is busy with the next chapter until [gate], cancelled or not. */
    private suspend fun TestScope.busyReader(gate: CompletableDeferred<Unit>): NovelTranslationController {
        translator.reply = {
            if (it == "b0") withContext(NonCancellable) { gate.await() }
            "$it${translator.calls.size}"
        }
        val reader = onReader()
        reader.show(chapter("a", "a0", "a1")) { chapter("b", "b0") }
        settle()
        assertEquals(listOf("a0", "a1", "b0"), translator.calls)
        return reader
    }

    @Test
    fun `an edit made while a retranslate waits wins`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val reader = busyReader(gate)
        reader.retranslate(0)
        settle()
        reader.edit(0, "x")
        settle()
        nextSwitch.value = false
        gate.complete(Unit)
        settle()
        assertEquals(BlockState.Done("x", edited = true), reader.block(0).value)
        assertEquals(listOf("a0", "a1", "b0"), translator.calls)
        assertTrue(saved("a")?.blocks.orEmpty().values.contains(SavedBlock("x", edited = true)))
        assertEquals(RunStatus.Finished, reader.status.value)
    }

    @Test
    fun `a retranslate asked right after an edit replaces it`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "a0", "a1"), null)
        settle()
        translator.reply = { "$it?" }
        reader.edit(0, "x")
        reader.retranslate(0)
        settle()
        assertEquals(BlockState.Done("a0?", edited = false), reader.block(0).value)
        // One edit before and one after: the last one stays
        reader.edit(1, "x")
        reader.retranslate(1)
        reader.edit(1, "y")
        settle()
        assertEquals(BlockState.Done("y", edited = true), reader.block(1).value)
    }

    @Test
    fun `a retranslate asked twice at once leaves a new text`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val reader = busyReader(gate)
        repeat(2) { reader.retranslate(0) }
        gate.complete(Unit)
        settle()
        val text = assertNotNull(reader.text(0))
        assertTrue(text.startsWith("a0") && text != "a01", text)
        assertTrue(saved("a")?.blocks.orEmpty().values.contains(SavedBlock(text)))
        assertEquals(RunStatus.Finished, reader.status.value)
        assertTrue(reader.nextReady.value)
    }

    @Test
    fun `a next chapter that fails to load stays silent`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "a0")) { throw NoClassDefFoundError("gone") }
        settle()
        assertEquals(RunStatus.Finished, reader.status.value)
        assertFalse(reader.nextReady.value)

        // Neither does one that can't be translated
        translator.reply = { if (it.startsWith("c")) error("no") else "$it!" }
        reader.show(chapter("b", "b0")) { chapter("c", "c0", "c1", "c2", "c3") }
        settle()
        assertEquals(RunStatus.Finished, reader.status.value)
        assertFalse(reader.nextReady.value)

        // It gets another try when it is opened
        translator.reply = { "$it!" }
        reader.show(chapter("c", "c0", "c1", "c2", "c3"), null)
        settle()
        assertEquals(RunStatus.Finished, reader.status.value)
        assertEquals("c0!", reader.text(0))
    }

    @Test
    fun `a next chapter that is still loading doesn't hold up the one opened`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val reader = onReader()
        reader.show(chapter("a", "a0")) { withContext(NonCancellable) { gate.await() }; chapter("late", "late") }
        settle()
        reader.show(chapter("b", "b0"), null)
        settle()
        val text = reader.text(0)
        val status = reader.status.value
        gate.complete(Unit)
        settle()
        assertEquals("b0!", text)
        assertEquals(RunStatus.Finished, status)
        // Its result came too late
        assertEquals(listOf("a0", "b0"), translator.calls)
        assertFalse(reader.nextReady.value)
    }

    @Test
    fun `an Error is silent for the next chapter and shown for the open one`() = runTest {
        translator.reply = { if (it == "b0") throw OutOfMemoryError("no") else "$it!" }
        val reader = onReader()
        reader.show(chapter("a", "a0")) { chapter("b", "b0") }
        settle()
        assertEquals(listOf("a0", "b0"), translator.calls)
        assertEquals(RunStatus.Finished, reader.status.value)
        assertFalse(reader.nextReady.value)

        reader.show(chapter("b", "b0"), null)
        settle()
        assertIs<RunStatus.Stopped>(reader.status.value)
        translator.reply = { "$it!" }
        reader.retry()
        settle()
        assertEquals("b0!", reader.text(0))
    }

    @Test
    fun `nothing of a chapter shows after it is left`() = runTest {
        remembered(source = null)
        // Leaves at every step of translating it
        for (steps in 0..60) {
            val reader = reader().also { it.open() }
            settle()
            val seen = mutableListOf<Any?>()
            backgroundScope.launch { reader.block(0).collect { seen += it } }
            backgroundScope.launch { reader.status.collect { seen += it } }
            backgroundScope.launch { reader.chapterTitle.collect { seen += it } }
            backgroundScope.launch { reader.languages.collect { seen += it?.detected } }
            runCurrent()
            reader.show(chapter("a$steps", "a", name = "Name"), null)
            repeat(steps) { yield() }
            reader.show(null, null)
            seen.clear()
            settle()
            assertTrue(seen.all { it == null }, "after $steps steps: $seen")
            assertNull(reader.languages.value?.detected)
            reader.job.cancelAndJoin()
        }
    }

    @Test
    fun `the first run's detection ends before translating starts`() = runTest {
        val gate = CompletableDeferred<Unit>()
        translator.onDetect = { withContext(NonCancellable) { gate.await() } }
        val reader = reader().also { it.open() }
        reader.show(chapter("a", "one"), null)
        reader.toggle()
        settle()
        assertEquals(1, translator.detections)
        reader.start("ja", "en")
        settle()
        val calls = translator.calls.toList()
        gate.complete(Unit)
        settle()
        assertEquals(emptyList(), calls)
        assertEquals("one!", reader.text(0))
    }

    @Test
    fun `with the switch off the next chapter isn't loaded`() = runTest {
        nextSwitch.value = false
        val reader = onReader()
        var loads = 0
        reader.show(chapter("a", "a0")) { loads++; chapter("b", "b0") }
        settle()
        assertEquals(RunStatus.Finished, reader.status.value)
        assertEquals(0, loads)
    }

    @Test
    fun `same language turns off for this chapter only`() = runTest {
        remembered(source = null)
        translator.detected = "en"
        val reader = reader().also { it.open() }
        var loads = 0
        reader.show(chapter("a", "a0")) { loads++; null }
        settle()
        assertFalse(reader.enabled.value)
        assertEquals(RunStatus.SameLanguage, reader.status.value)
        assertNull(reader.block(0).value)
        assertNull(reader.chapterTitle.value)
        assertEquals(0, loads)
        assertEquals(true, prefs.get(ITEM)?.enabled)

        translator.detected = "ja"
        reader.show(chapter("b", "b0"), null)
        settle()
        assertTrue(reader.enabled.value)
        assertEquals("b0!", reader.text(0))
    }

    @Test
    fun `an incognito title leaves no files`() {
        val dir = createTempDirectory("novel-incognito").toFile()
        withModule(dir) { factory, scope ->
            val reader = assertNotNull(factory.create(scope))
            reader.open(ITEM, "ja", incognito = true)
            reader.show(chapter("a", "a0")) { chapter("b", "b0") }
            reader.toggle()
            val offered = assertIs<NovelSetup.FirstRun>(reader.setup.filterNotNull().first())
            reader.start(offered.source, "es")
            reader.nextReady.first { it }
            reader.edit(0, "mine")
            reader.block(0).first { it == BlockState.Done("mine", edited = true) }
            reader.toggle()
            reader.job.cancelAndJoin()
            assertEquals(emptyList(), dir.walk().filter { it.isFile }.toList())
        }
    }

    @Test
    fun `the last save of earlier work waits for the incognito lookup`() = runTest {
        for (incognito in listOf(true, false, null)) {
            store.clear()
            translator.reply = { if (it == "b1") delay(100); if (it == "b2") awaitCancellation(); "$it!" }
            val reader = onReader()
            reader.show(chapter("a", "a0")) { chapter("b", "b0", "b1", "b2") }
            // "b1" came within a second of "b0", so it is only saved when the run ends
            advanceTimeBy(500)
            assertEquals(1, saved("b")?.blocks?.size)

            reader.loading {
                delay(1.seconds)
                incognito ?: error("no")
            }
            advanceTimeBy(500)
            assertEquals(1, saved("b")?.blocks?.size)
            translator.reply = { "$it!" }
            reader.show(chapter("b", "b0", "b1", "b2"), null)
            settle()
            assertEquals("b2!", reader.text(2))
            assertEquals(if (incognito == true) 1 else 3, saved("b")?.blocks?.size)
            reader.job.cancelAndJoin()
        }
    }

    @Test
    fun `the chapter title is translated`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "a0", name = "Chapter 1"), null)
        settle()
        assertEquals("Chapter 1!", reader.chapterTitle.value)
        // At the top of the chapter it is what is read first
        assertEquals(listOf("Chapter 1", "a0"), translator.calls)
        reader.toggle()
        assertNull(reader.chapterTitle.value)
    }

    @Test
    fun `a chapter title without letters stays as it is`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "a0", name = "12"), null)
        settle()
        assertNull(reader.chapterTitle.value)
        assertEquals(listOf("a0"), translator.calls)
    }

    @Test
    fun `retry runs only failed blocks`() = runTest {
        var failing = true
        translator.reply = { if (failing && it == "two") error("no") else "$it!" }
        val reader = onReader()
        reader.show(chapter("a", "one", "two", "three"), null)
        settle()
        assertEquals(RunStatus.Incomplete(1), reader.status.value)
        failing = false
        translator.calls.clear()
        reader.retry()
        settle()
        assertEquals(listOf("two"), translator.calls)
        assertEquals(RunStatus.Finished, reader.status.value)
    }

    @Test
    fun `a failed retranslate says so and retry tries that block again`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one", "two"), null)
        settle()
        translator.reply = { error("no") }
        reader.retranslate(1)
        settle()
        assertIs<RunStatus.Stopped>(reader.status.value)
        assertEquals("two!", reader.text(1))

        translator.reply = { "$it?" }
        translator.calls.clear()
        reader.retry()
        settle()
        assertEquals(listOf("two"), translator.calls)
        assertEquals("two?", reader.text(1))
        assertEquals(RunStatus.Finished, reader.status.value)
    }

    @Test
    fun `turning off also cancels a retranslate waiting for Wi-Fi`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one"), null)
        settle()
        wifi = false
        packs.missing = listOf(TranslatorPack("ja", "Japanese pack"))
        reader.retranslate(0)
        runCurrent()
        assertEquals(RunStatus.WaitingForWifi("Japanese pack"), reader.status.value)
        reader.toggle()
        runCurrent()
        assertNull(reader.status.value)
        wifi = true
        advanceTimeBy(10.seconds)
        assertEquals(1, packs.missing.size)
        assertEquals(listOf("one"), translator.calls)
    }

    @Test
    fun `retranslating the chapter drops its text and edits`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one", "two"), null)
        settle()
        reader.edit(0, "mine")
        translator.reply = { "$it?" }
        reader.retranslateChapter()
        assertNull(reader.text(0))
        settle()
        assertEquals("one?", reader.text(0))
        assertEquals("two?", reader.text(1))
        assertEquals(setOf("one?", "two?"), saved("a")?.blocks?.values?.map { it.text }?.toSet())
    }

    @Test
    fun `retranslating a chapter before it ran deletes what is saved, for this target only`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one"), null)
        settle()
        reader.setLanguages("ja", "es", remember = true)
        settle()
        remembered(enabled = false)

        val again = reader().also { it.open() }
        again.show(chapter("a", "one"), null)
        settle()
        again.retranslateChapter()
        settle()
        assertFalse(again.enabled.value)
        assertNull(saved("a", "en"))
        assertNotNull(saved("a", "es"))
        assertEquals(2, translator.calls.size)
    }

    @Test
    fun `going back a chapter shows it without a call`() = runTest {
        val reader = onReader()
        for (url in listOf("a", "b", "a", "b")) {
            reader.show(chapter(url, "${url}0"), null)
            settle()
            assertEquals("${url}0!", reader.text(0))
        }
        assertEquals(listOf("a0", "b0"), translator.calls)
    }

    @Test
    fun `a chapter whose text changed is matched to the new text`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one", "two"), null)
        settle()
        reader.show(chapter("a", "zero", "one", "two"), null)
        settle()
        assertEquals(listOf("zero!", "one!", "two!"), List(3) { reader.text(it) })
        assertEquals(listOf("one", "two", "zero"), translator.calls)
    }

    @Test
    fun `another title starts from nothing`() = runTest {
        val reader = onReader()
        reader.show(chapter("a", "one"), null)
        settle()
        reader.open("other", "ko", false)
        assertFalse(reader.enabled.value)
        assertNull(reader.block(0).value)
        settle()
        assertNull(reader.block(0).value)
        assertFalse(reader.enabled.value)
        assertEquals("ko", reader.languages.value?.source)
    }

    @Test
    fun `an edit and a switch just before the reader closes are saved`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        remembered()
        val reader = NovelTranslationController(
            translator, packs, store, prefs, defaultTarget, nextSwitch,
            engineReady = { true }, onWifi = { null }, readerScope = scope, worker = StandardTestDispatcher(testScheduler),
        )
        reader.open()
        reader.show(chapter("a", "one"), null)
        settle()
        reader.edit(0, "mine")
        reader.toggle()
        scope.cancel()
        settle()
        assertEquals("mine", saved("a")?.blocks?.values?.single()?.text)
        assertEquals(false, prefs.get(ITEM)?.enabled)
        assertTrue(reader.job.isCompleted)
        assertEquals(1, translator.cleared)
    }

    @Test
    fun `languages picked just before the reader closes are saved`() = runTest {
        for (opened in listOf(true, false)) {
            remembered(source = "ja", target = "en")
            prefs.recent.clear()
            val reader = reader().also { it.open() }
            if (opened) settle()
            reader.setLanguages("ko", "es", remember = true)
            reader.job.cancel()
            settle()
            assertEquals(NovelTitleLanguages(true, "ko", "es"), prefs.get(ITEM), "opened: $opened")
            assertEquals(listOf("es"), prefs.recent)

            val again = reader().also { it.open() }
            if (opened) settle()
            again.setRemember(false)
            again.job.cancel()
            settle()
            assertEquals(NovelTitleLanguages(true, null, null, remember = false), prefs.get(ITEM), "opened: $opened")
            assertTrue(again.job.isCompleted)
        }
    }

    @Test
    fun `edits of a block are saved in the order they were made`() = runTest {
        remembered()
        // Starts the work it is given later in the opposite order
        var left = 1_000L
        val worker = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                backgroundScope.launch {
                    delay(--left)
                    block.run()
                }
            }
        }
        val reader = reader(worker).also { it.open() }
        reader.show(chapter("a", "one"), null)
        advanceTimeBy(60.seconds)
        assertEquals("one!", reader.text(0))
        repeat(20) { reader.edit(0, "edit $it") }
        reader.job.cancel()
        advanceTimeBy(60.seconds)
        assertEquals("edit 19", saved("a")?.blocks?.values?.single()?.text)
    }

    @Test
    fun `the module's language packs are the ones bound for the app`() {
        val dir = createTempDirectory("novel-module").toFile()
        withModule(dir) { factory, scope ->
            assertSame(packs, koin.get<LanguagePacks>())
            val reader = assertNotNull(factory.create(scope))
            reader.open(ITEM, "ja", incognito = false)
            reader.show(chapter("a", "a0"), null)
            reader.toggle()
            reader.setup.first { it is NovelSetup.FirstRun }
            reader.start("ja", "en")
            reader.status.first { it == RunStatus.Finished }
            assertTrue("ja" to "en" in packs.asked)
            while (!File(dir, "noveltranslate/titles.json").isFile) delay(10)
            // The saved chapter is what Details reads
            assertEquals(mapOf("a" to setOf("en")), koin.get<NovelTranslationStore>().completeTargets(ITEM).first { it.isNotEmpty() })
        }
    }

    @Test
    fun `without a translator there is no controller and nothing is touched`() {
        val dir = createTempDirectory("novel-none").toFile()
        withModule(dir, available = false) { factory, scope ->
            assertNull(factory.create(scope))
            assertEquals(emptyList(), dir.list()?.toList())
        }
    }

    @Test
    fun `a reader waits for one that is still closing`() {
        val dir = createTempDirectory("novel-closing").toFile()
        withModule(dir) { factory, scope ->
            koin.get<NovelTitlePrefs>().set(ITEM, NovelTitleLanguages(true, "ja", null))
            val gate = CompletableDeferred<Unit>()
            translator.reply = { if (it == "a2") withContext(NonCancellable) { gate.await() }; "$it!" }
            val closing = CoroutineScope(scope.coroutineContext + SupervisorJob())
            val first = assertNotNull(factory.create(closing))
            first.open(ITEM, null, false)
            first.show(chapter("a", "a0", "a1", "a2"), null)
            first.block(2).first { it == BlockState.Working }
            // "a1" came within a second of "a0", so it is saved only when the run ends
            closing.cancel()

            val second = assertNotNull(factory.create(scope))
            second.open(ITEM, null, false)
            second.show(chapter("a", "a0", "a1", "a2"), null)
            delay(100)
            val opened = second.languages.value
            // Released before anything can fail, or the held call never ends
            gate.complete(Unit)
            assertNull(opened)
            second.status.first { it == RunStatus.Finished }
            assertEquals(listOf("a0!", "a1!", "a2!"), List(3) { second.text(it) })
            assertEquals(listOf("a0", "a1", "a2", "a2"), translator.calls)
        }
    }

    private lateinit var koin: org.koin.core.Koin

    /** The Koin module over real files in [dir], with one thread as the main one. */
    private fun withModule(
        dir: File,
        available: Boolean = true,
        test: suspend (NovelTranslationFactory, CoroutineScope) -> Unit,
    ) {
        createTestDataStoreHandling()
        // Bound to the first data store of this JVM, so it is there either way
        novelTranslateNext
        val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val application = koinApplication {
            modules(
                module {
                    single { createTestNewSettingsHandling() }
                    factory<TranslationHandler> { translator }
                    single<LanguagePacks> { packs }
                },
                novelTranslationModule(dir = { dir.path }, available = { available }),
            )
        }
        koin = application.koin
        val scope = CoroutineScope(SupervisorJob() + main)
        try {
            runBlocking(main) { withTimeout(10_000) { test(koin.get(), scope) } }
        } finally {
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            application.close()
            main.close()
            dir.deleteRecursively()
        }
    }

    private companion object {
        const val ITEM = "item"
    }
}
