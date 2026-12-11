package com.programmersbox.manga.shared.translate.readers

import androidx.lifecycle.ViewModelStore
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
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.File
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
        override suspend fun run(modelPath: String, dictionary: List<String>) = checkResults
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

    private val installer = UserReaderInstaller(
        store = store,
        client = HttpClient(MockEngine { req ->
            val path = req.url.encodedPath
            val body = when {
                path.startsWith("/api/models/") -> tree.encodeToByteArray()
                path.endsWith("korean_rec.onnx") -> model
                path.endsWith("ppocrv5_korean_dict.txt") -> dictionary
                else -> null
            }
            when {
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
        }),
        check = check,
        modelsDir = dir.absolutePath,
        clock = { now },
    )

    private fun TestScope.viewModel(): UserReadersViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return UserReadersViewModel(store, installer, inUse, io = StandardTestDispatcher(testScheduler))
            .also { viewModelStore.put("vm", it) }
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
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
    fun linkFlowReachesLanguagesWithGuess() = runTest {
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
        vm.state.first { it.flow == null }
        assertEquals(listOf(reader.id), vm.state.value.readers.map { it.reader.id })
    }

    @Test
    fun wrongDictionaryStaysOnChecks() = runTest {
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
    fun sampleFailOffersSaveAnyway() = runTest {
        checkResults = allPass.dropLast(1) + CheckResult("Reads sample text", false, "read 가다")
        val vm = viewModel()
        vm.downloadKorean()
        vm.awaitStep<AddStep.Checks> { !it.running }
        advanceUntilIdle()
        assertIs<AddStep.Checks>(vm.state.value.flow, "a failed sample read waits for the user")

        vm.saveAnyway()

        assertEquals(listOf("ko"), assertIs<AddStep.Languages>(vm.state.value.flow).languages)
    }

    @Test
    fun saveDisabledWithoutLanguages() = runTest {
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
        assertEquals(listOf("ko"), assertIs<AddStep.Languages>(vm.state.value.flow).languages)
        vm.toggleLanguage("ko")
        assertEquals(emptyList(), assertIs<AddStep.Languages>(vm.state.value.flow).languages)
    }

    @Test
    fun cancelDiscardsStaged() = runTest {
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
    fun deleteInUseIsRefused() = runTest {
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
        assertTrue(!vm.state.value.readers.single().inUse, "the row follows the queue")
    }

    @Test
    fun deleteThenUndoRestores() = runTest {
        val reader = saved("aa", listOf("ko"), 1)
        val vm = viewModel()

        vm.delete(reader.id)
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
    fun deleteWithoutUndoRemovesFilesAfterTheToast() = runTest {
        val reader = saved("aa", listOf("ko"), 1)
        val vm = viewModel()

        vm.delete(reader.id)
        assertEquals(listOf(reader), store.readers.value, "files stay while Undo is offered")

        // Undo clears once the delete (metadata, then files) has finished.
        vm.state.first { it.undo == null }
        assertTrue(store.readers.value.isEmpty())
        assertTrue(!File(dir, "readers/aa").exists())
    }

    @Test
    fun updateKeepsOldUntilConfirmed() = runTest {
        val vm = viewModel()
        vm.downloadKorean()
        vm.awaitStep<AddStep.Languages>()
        vm.save()
        val old = store.readers.first { it.isNotEmpty() }.single()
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
    fun notUsedForListsLanguagesTakenByNewer() = runTest {
        saved("old", listOf("ko", "ru"), 1)
        saved("new", listOf("ru"), 2)
        val vm = viewModel()

        val rows = vm.state.value.readers.associateBy { it.reader.id }
        assertEquals(listOf("ru"), rows.getValue("old").notUsedFor)
        assertEquals(emptyList(), rows.getValue("new").notUsedFor)
    }
}
