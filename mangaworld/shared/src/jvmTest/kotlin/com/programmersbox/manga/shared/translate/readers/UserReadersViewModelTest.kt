package com.programmersbox.manga.shared.translate.readers

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.manga.pagetranslate.readers.CheckResult
import com.programmersbox.manga.pagetranslate.readers.LinkLookup
import com.programmersbox.manga.pagetranslate.readers.ReaderCheck
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.UserReader
import com.programmersbox.manga.pagetranslate.readers.UserReaderInstaller
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.File
import java.util.Collections
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UserReadersViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val dir = createTempDirectory("urvm").toFile().apply { deleteOnExit() }
    private var now = 1_000L
    private val store = UserReaderStore(dir.absolutePath) { now }
    private val inUse = MutableStateFlow(false)

    private val pass = { title: String -> CheckResult(title, true, "") }
    private val allPass = listOf(pass("Model opens"), pass("Dictionary matches the model"), pass("Reads sample text"))

    /** What the checks report; a test sets it before the staged files are checked. */
    private var checkResults = allPass
    private val check = object : ReaderCheck {
        override suspend fun run(modelPath: String, dictionary: List<String>): List<CheckResult> {
            threads += Thread.currentThread()
            return checkResults
        }
    }

    private var model = ByteArray(4000) { (it % 251).toByte() }
    private var etag = "\"a\""
    private val dictionary = "가\n나\n다\n".encodeToByteArray()
    private val folderUrl = "https://huggingface.co/someone/ppocr-onnx/tree/main/korean"
    private val tree = """
        [
          {"type":"file","oid":"1","size":4000,"path":"korean/korean_rec.onnx"},
          {"type":"file","oid":"2","size":9,"path":"korean/ppocrv5_korean_dict.txt"}
        ]
    """.trimIndent()

    private val releases = MutableStateFlow(0)

    /** Threads the fake checks, the mock server and the installer's release ran on. */
    private val threads: MutableSet<Thread> = Collections.synchronizedSet(mutableSetOf())

    /** Every request as "METHOD path". */
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** When set, dictionary HEAD requests wait for it. */
    private var dictionaryGate: CompletableDeferred<Unit>? = null

    private fun dictionaryGets() = requests.count { it.startsWith("GET ") && it.endsWith("_dict.txt") }

    private val singleModelUrl = "https://example.com/x/korean_rec.onnx"
    private val dictionaryUrl = "https://example.com/x/ppocrv5_korean_dict.txt"

    /** The installer under test: its file IO and its MockEngine both run on [io]. */
    private fun installer(io: CoroutineDispatcher) = UserReaderInstaller(
        store = store,
        client = HttpClient(MockEngine(MockEngineConfig().apply { dispatcher = io; addHandler { req -> serve(req) } })),
        check = check,
        // Counts finished releases: a delete has removed its metadata and files once its release returns.
        release = { _, then ->
            threads += Thread.currentThread()
            then()
            releases.update { it + 1 }
        },
        modelsDir = dir.absolutePath,
        clock = { now },
        io = io,
    )

    private suspend fun MockRequestHandleScope.serve(req: HttpRequestData): HttpResponseData {
        threads += Thread.currentThread()
        val path = req.url.encodedPath
        requests += "${req.method.value} $path"
        if (req.method == HttpMethod.Head && path.endsWith(".txt")) dictionaryGate?.await()
        val body = when {
            path.startsWith("/api/models/") -> tree.encodeToByteArray()
            path.endsWith("korean_rec.onnx") -> model
            path.endsWith("ppocrv5_korean_dict.txt") -> dictionary
            else -> null
        }
        return when {
            body == null -> respond("", HttpStatusCode.NotFound)
            req.method == HttpMethod.Head -> respond(
                "", HttpStatusCode.OK,
                headersOf(HttpHeaders.ETag to listOf(etag), HttpHeaders.ContentLength to listOf(body.size.toString())),
            )
            else -> respond(
                body, HttpStatusCode.OK,
                headersOf(HttpHeaders.ETag to listOf(etag), HttpHeaders.ContentLength to listOf(body.size.toString())),
            )
        }
    }

    private lateinit var notifierScope: CoroutineScope
    private lateinit var notifier: DefaultInAppNotifier

    /**
     * A view model whose every coroutine runs on this test's scheduler: Main, the view model's IO,
     * the installer's file IO, the MockEngine and the notifier. No real thread is involved, so the
     * test is single-threaded on virtual time. State updates need the scheduler to run: read
     * [UserReadersViewModel.state] after runCurrent() or through first {}.
     */
    private fun TestScope.viewModel(): UserReadersViewModel {
        val test = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(test)
        notifierScope = CoroutineScope(SupervisorJob() + test)
        notifier = DefaultInAppNotifier(notifierScope)
        return UserReadersViewModel(store, installer(test), inUse, notifier, io = test)
            .also { viewModelStore.put("vm", it) }
            .also { runCurrent() }
    }

    /**
     * runTest for these view models: after [body], clears the store and joins the view models'
     * scopes inside runTest, where the scheduler still runs their cancellation (on a standard
     * Main, the teardown's clearAndJoin could not).
     */
    private fun vmTest(body: suspend TestScope.() -> Unit): TestResult = runTest {
        try {
            body()
        } finally {
            clearAndJoinHere()
        }
        assertEquals(setOf(Thread.currentThread()), threads + Thread.currentThread(), "the checks, server and releases ran on the test thread only")
    }

    private suspend fun clearAndJoinHere() {
        dictionaryGate?.complete(Unit)
        val jobs = viewModelStore.keys().mapNotNull { viewModelStore.get(it)?.viewModelScope?.coroutineContext?.job }
        viewModelStore.clear()
        jobs.joinAll()
    }

    @AfterTest
    fun tearDown() {
        dictionaryGate?.complete(Unit)
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        if (::notifierScope.isInitialized) notifierScope.cancel()
    }

    private suspend inline fun <reified T : AddStep> UserReadersViewModel.awaitStep(crossinline until: (T) -> Boolean = { true }): T =
        state.first { s -> (s.flow as? T)?.let(until) == true }.flow as T

    /** Looks up the Korean folder and downloads its pre-picked pair. */
    private suspend fun UserReadersViewModel.downloadKorean() {
        startLink()
        lookUp(folderUrl)
        awaitStep<AddStep.Link> { it.lookup != null && !it.loading }
        download()
    }

    private fun stagingDirs() = File(dir, "readers").listFiles().orEmpty().filter { it.name.endsWith(".tmp") }

    private fun saved(id: String, languages: List<String>, addedAt: Long): UserReader {
        val folder = File(dir, "readers/$id").apply { mkdirs() }
        File(folder, "m.onnx").writeBytes(ByteArray(10))
        File(folder, "d.txt").writeText("a\n")
        return UserReader(
            id = id, name = "$id reader", languages = languages,
            model = "readers/$id/m.onnx", dictionary = "readers/$id/d.txt",
            modelBytes = 10, dictionaryBytes = 2, modelSha256 = "0".repeat(64),
            source = ReaderSource.Files, addedAt = addedAt, updatedAt = addedAt,
        ).also(store::save)
    }

    @Test
    fun linkFlowReachesLanguagesWithGuess() = vmTest {
        val vm = viewModel()
        vm.startLink()
        vm.lookUp(folderUrl)
        val link = vm.awaitStep<AddStep.Link> { it.lookup != null && !it.loading }
        val folder = assertIs<LinkLookup.Folder>(link.lookup)
        assertEquals("korean_rec.onnx", link.model?.name)
        assertEquals(folder.suggestedDictionary, link.dictionary)

        vm.download()
        val step = vm.awaitStep<AddStep.Languages>()

        assertEquals(listOf("ko"), step.languages)
        assertEquals("Korean reader", step.name)
        assertTrue(store.readers.value.isEmpty(), "nothing saved before Save")

        vm.save()
        val reader = store.readers.first { it.isNotEmpty() }.single()
        assertEquals(listOf("ko"), reader.languages)
        assertEquals("Korean reader", reader.name)
        val done = vm.state.first { it.flow == null && it.readers.isNotEmpty() }
        assertEquals(listOf(reader.id), done.readers.map { it.reader.id })
    }

    @Test
    fun wrongDictionaryStaysOnChecks() = vmTest {
        checkResults = listOf(pass("Model opens"), CheckResult("Dictionary matches the model", false, "3 vs 11947"))
        val vm = viewModel()
        vm.downloadKorean()
        val checks = vm.awaitStep<AddStep.Checks> { !it.running }
        assertEquals(checkResults, checks.results)

        vm.save()
        vm.saveAnyway()
        advanceUntilIdle()

        assertIs<AddStep.Checks>(vm.state.value.flow)
        assertTrue(store.readers.value.isEmpty())
    }

    @Test
    fun sampleFailOffersSaveAnyway() = vmTest {
        checkResults = allPass.dropLast(1) + CheckResult("Reads sample text", false, "read 가다")
        val vm = viewModel()
        vm.downloadKorean()
        vm.awaitStep<AddStep.Checks> { !it.running }
        advanceUntilIdle()
        assertIs<AddStep.Checks>(vm.state.value.flow, "a failed sample read waits for the user")

        vm.saveAnyway()
        runCurrent()

        assertEquals(listOf("ko"), assertIs<AddStep.Languages>(vm.state.value.flow).languages)
    }

    @Test
    fun saveDisabledWithoutLanguages() = vmTest {
        val picked = createTempDirectory("picked").toFile().apply { deleteOnExit() }
        val modelFile = File(picked, "model.onnx").apply { writeBytes(model) }
        val dictFile = File(picked, "chars.txt").apply { writeBytes(dictionary) }
        val vm = viewModel()
        vm.startFiles()
        vm.import(PlatformFile(modelFile), PlatformFile(dictFile))
        val step = vm.awaitStep<AddStep.Languages>()
        assertEquals(emptyList(), step.languages)

        vm.setName("Mine")
        vm.save()
        advanceUntilIdle()

        assertTrue(store.readers.value.isEmpty())
        assertIs<AddStep.Languages>(vm.state.value.flow)

        vm.toggleLanguage("ko")
        runCurrent()
        assertEquals(listOf("ko"), assertIs<AddStep.Languages>(vm.state.value.flow).languages)
        vm.toggleLanguage("ko")
        runCurrent()
        assertEquals(emptyList(), assertIs<AddStep.Languages>(vm.state.value.flow).languages)
    }

    @Test
    fun cancelDiscardsStaged() = vmTest {
        checkResults = allPass.dropLast(1) + CheckResult("Reads sample text", false, "")
        val vm = viewModel()
        vm.downloadKorean()
        vm.awaitStep<AddStep.Checks> { !it.running }
        assertEquals(1, stagingDirs().size, "staged while checking")

        vm.cancel()
        advanceUntilIdle()

        assertNull(vm.state.value.flow)
        assertTrue(stagingDirs().isEmpty())
        assertTrue(store.readers.value.isEmpty())
    }

    @Test
    fun deleteInUseIsRefused() = vmTest {
        val reader = saved("aa", listOf("ko"), 1)
        inUse.value = true
        val vm = viewModel()

        vm.delete(reader.id)
        advanceUntilIdle()

        val row = vm.state.value.readers.single()
        assertTrue(row.inUse)
        assertNull(vm.state.value.undo)
        assertEquals(listOf(reader), store.readers.value)

        inUse.value = false
        runCurrent()
        assertTrue(!vm.state.value.readers.single().inUse, "the row follows the queue")
    }

    @Test
    fun deleteThenUndoRestores() = vmTest {
        val reader = saved("aa", listOf("ko"), 1)
        val vm = viewModel()

        vm.delete(reader.id)
        runCurrent()
        assertEquals(reader, vm.state.value.undo)
        assertTrue(vm.state.value.readers.isEmpty(), "the row leaves at once")

        vm.undoDelete()
        advanceUntilIdle()

        assertNull(vm.state.value.undo)
        assertEquals(listOf(reader.id), vm.state.value.readers.map { it.reader.id })
        assertEquals(listOf(reader), store.readers.value)
        assertTrue(File(dir, "readers/aa/m.onnx").exists())
    }

    @Test
    fun deleteWithoutUndoRemovesFilesAfterTheToast() = vmTest {
        val reader = saved("aa", listOf("ko"), 1)
        val vm = viewModel()

        vm.delete(reader.id)
        assertEquals(listOf(reader), store.readers.value, "files stay while Undo is offered")

        releases.first { it == 1 }
        assertTrue(store.readers.value.isEmpty())
        assertTrue(!File(dir, "readers/aa").exists())
    }

    @Test
    fun updateKeepsOldUntilConfirmed() = vmTest {
        val vm = viewModel()
        vm.downloadKorean()
        vm.awaitStep<AddStep.Languages>()
        vm.save()
        vm.state.first { it.flow == null && it.readers.isNotEmpty() }
        val old = store.readers.value.single()
        val oldModel = File(dir, old.model).readBytes()

        model = ByteArray(5000) { (it % 13).toByte() }
        etag = "\"b\""
        vm.checkForUpdate(old.id)
        val banner = vm.state.first { it.banner != null }.banner!!
        assertEquals(old.id, banner.readerId)

        vm.useUpdate()
        val checks = vm.awaitStep<AddStep.Checks> { !it.running }
        assertTrue(checks.updating)
        advanceUntilIdle()
        assertIs<AddStep.Checks>(vm.state.value.flow, "all checks pass, but the old files stay until Use new file")
        assertEquals(listOf(old), store.readers.value)
        assertTrue(oldModel.contentEquals(File(dir, old.model).readBytes()))

        vm.save()
        val updated = store.readers.first { it.single().modelSha256 != old.modelSha256 }.single()
        assertEquals(old.id, updated.id)
        assertEquals(old.name, updated.name)
        assertEquals(old.languages, updated.languages)
        assertNotEquals(oldModel.size, File(dir, updated.model).readBytes().size)
        assertNull(vm.state.first { it.flow == null }.banner)
    }

    @Test
    fun notUsedForListsLanguagesTakenByNewer() = vmTest {
        saved("old", listOf("ko", "ru"), 1)
        saved("new", listOf("ru"), 2)
        val vm = viewModel()

        val rows = vm.state.value.readers.associateBy { it.reader.id }
        assertEquals(listOf("ru"), rows.getValue("old").notUsedFor)
        assertEquals(emptyList(), rows.getValue("new").notUsedFor)
    }

    @Test
    fun deleteWaitsForChapterStartedDuringUndo() = vmTest {
        val reader = saved("aa", listOf("ko"), 1)
        val vm = viewModel()

        vm.delete(reader.id)
        inUse.value = true
        advanceTimeBy(UNDO_MILLIS + 1)
        runCurrent()

        assertEquals(listOf(reader), store.readers.value, "files stay while the chapter runs")
        assertTrue(vm.state.value.readers.isEmpty(), "the row stays hidden")
        assertNull(vm.state.value.undo, "Undo ends with its window")

        inUse.value = false
        store.readers.first { it.isEmpty() }
        vm.state.first { it.readers.isEmpty() && it.undo == null }
    }

    @Test
    fun secondDeleteKeepsFirstHidden() = vmTest {
        saved("aa", listOf("ko"), 1)
        saved("bb", listOf("ru"), 2)
        val vm = viewModel()

        vm.delete("aa")
        vm.delete("bb")
        runCurrent()
        assertTrue(vm.state.value.readers.isEmpty(), "both rows wait on Undo")

        vm.undoDelete("aa")
        runCurrent()
        assertEquals(listOf("aa"), vm.state.value.readers.map { it.reader.id }, "Undo brings back only its reader")

        vm.state.first { it.undo == null }
        assertEquals(listOf("aa"), store.readers.first { it.size == 1 }.map { it.id })
    }

    @Test
    fun undoAfterTheWindowDoesNothing() = vmTest {
        saved("aa", listOf("ko"), 1)
        val vm = viewModel()
        vm.delete("aa")
        runCurrent()
        assertEquals(listOf("aa reader deleted"), notifier.banners.value.map { it.title })

        advanceTimeBy(UNDO_MILLIS + 1)
        vm.undoDelete("aa")
        runCurrent()

        assertTrue(notifier.banners.value.isEmpty(), "the toast leaves with the window")
        store.readers.first { it.isEmpty() }
        assertTrue(vm.state.value.readers.isEmpty())
    }

    @Test
    fun leavingThePageDismissesTheUndoToast() = vmTest {
        saved("aa", listOf("ko"), 1)
        val vm = viewModel()
        vm.delete("aa")
        runCurrent()
        assertEquals(1, notifier.banners.value.size)

        clearAndJoinHere()
        runCurrent()

        assertTrue(notifier.banners.value.isEmpty())
    }

    @Test
    fun saveRightAfterNextIsNotDropped() = vmTest {
        val vm = viewModel()
        vm.downloadKorean()
        vm.awaitStep<AddStep.Checks> { !it.running }

        vm.saveAnyway() // Next, inside the auto-advance moment
        vm.save()

        vm.state.first { it.flow == null }
        assertEquals("Korean reader", store.readers.value.single().name)
    }

    @Test
    fun singleModelWithDictionaryLink() = vmTest {
        val vm = viewModel()
        vm.startLink()
        vm.lookUp(singleModelUrl)
        assertIs<LinkLookup.SingleModel>(vm.awaitStep<AddStep.Link> { !it.loading && it.lookup != null }.lookup)

        vm.dictionaryLink("https://example.com/x/notes.md")
        assertEquals("Paste an https link to a .txt or .json dictionary.", vm.awaitStep<AddStep.Link> { it.error != null }.error)

        vm.dictionaryLink(dictionaryUrl)
        assertEquals(dictionaryUrl, vm.awaitStep<AddStep.Link> { !it.loading && it.dictionary != null }.dictionary?.url)
        vm.download()
        vm.awaitStep<AddStep.Languages>()
        vm.save()

        val source = assertIs<ReaderSource.Link>(store.readers.first { it.isNotEmpty() }.single().source)
        assertEquals(singleModelUrl, source.modelUrl)
        assertEquals(dictionaryUrl, source.dictionaryUrl)
    }

    @Test
    fun backDuringDictionaryLinkLoadStaysOnLink() = vmTest {
        val vm = viewModel()
        vm.startLink()
        vm.lookUp(singleModelUrl)
        vm.awaitStep<AddStep.Link> { !it.loading && it.lookup != null }
        dictionaryGate = CompletableDeferred()

        vm.dictionaryLink(dictionaryUrl)
        runCurrent()
        assertTrue(assertIs<AddStep.Link>(vm.state.value.flow).loading)
        vm.back()
        runCurrent()

        val link = assertIs<AddStep.Link>(vm.state.value.flow)
        assertIs<LinkLookup.SingleModel>(link.lookup)
        assertTrue(!link.loading)
        assertNull(link.dictionary)
    }

    @Test
    fun pickedDictionaryUpdateDownloadsTheModelOnly() = vmTest {
        val picked = createTempDirectory("picked").toFile().apply { deleteOnExit() }
        val dictFile = File(picked, "korean_dict.txt").apply { writeBytes(dictionary) }
        val vm = viewModel()
        vm.startLink()
        vm.lookUp(singleModelUrl)
        vm.awaitStep<AddStep.Link> { !it.loading && it.lookup != null }
        vm.dictionaryFile(PlatformFile(dictFile))
        vm.awaitStep<AddStep.Languages>()
        vm.save()
        vm.state.first { it.flow == null && it.readers.isNotEmpty() }
        val old = store.readers.value.single()
        assertEquals("", assertIs<ReaderSource.Link>(old.source).dictionaryUrl)

        model = ByteArray(5000) { (it % 13).toByte() }
        etag = "\"b\""
        vm.checkForUpdate(old.id)
        vm.state.first { it.banner != null }
        val modelGetsBefore = requests.count { it == "GET /x/korean_rec.onnx" }
        vm.useUpdate()
        vm.awaitStep<AddStep.Checks> { !it.running }
        vm.save()

        val updated = store.readers.first { it.single().modelSha256 != old.modelSha256 }.single()
        assertEquals(0, dictionaryGets(), "the dictionary is never downloaded")
        assertEquals(modelGetsBefore + 1, requests.count { it == "GET /x/korean_rec.onnx" })
        assertTrue(dictionary.contentEquals(File(dir, updated.dictionary).readBytes()), "the dictionary is kept")
        assertEquals("", assertIs<ReaderSource.Link>(updated.source).dictionaryUrl)
    }
}
