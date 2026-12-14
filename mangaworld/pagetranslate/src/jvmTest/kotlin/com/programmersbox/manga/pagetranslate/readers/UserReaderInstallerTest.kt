package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.manga.pagetranslate.models.ModelFile
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.io.File
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserReaderInstallerTest {

    private val dir = createTempDirectory("uri").toFile().apply { deleteOnExit() }
    private val modelsDir = dir.absolutePath
    private var now = 1_000L
    private val store = UserReaderStore(modelsDir) { now }
    private val released = mutableListOf<List<String>>()

    private val modelBytes = ByteArray(5000) { (it % 251).toByte() }
    private val dictText = "가\n나\n다\n"

    private object PassingCheck : ReaderCheck {
        override suspend fun run(modelPath: String, dictionary: List<String>) =
            listOf(CheckResult("Model opens", true, ""))
    }

    private fun installer(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        UserReaderInstaller(
            store = store,
            client = HttpClient(MockEngine(handler)),
            check = PassingCheck,
            modelsDir = modelsDir,
            release = { files: List<ModelFile>, then: () -> Unit ->
                released += files.map { it.name }
                then()
            },
            clock = { now },
        )

    /** Serves [files] by URL path ending; HEAD answers with [etag]. */
    private fun serving(files: Map<String, ByteArray>, etag: String = "\"a\"") = installer { req ->
        val body = files.entries.firstOrNull { req.url.encodedPath.endsWith(it.key) }?.value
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
    }

    private fun remote(name: String) = RemoteFile(name, "https://example.com/korean/$name", null)

    private fun readerDirs() = File(dir, "readers").listFiles().orEmpty().filter { it.isDirectory }.map { it.name }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Test
    fun folderLookupSuggestsSiblingDictionary() = runTest {
        val tree = """
            [
              {"type":"directory","oid":"1","size":0,"path":"korean/old"},
              {"type":"file","oid":"2","size":1046,"path":"korean/config.json"},
              {"type":"file","oid":"3","size":47451,"path":"korean/ppocrv5_korean_dict.txt"},
              {"type":"file","oid":"4","size":13401252,"lfs":{"oid":"x","size":13401252,"pointerSize":133},"path":"korean/korean_rec.onnx"},
              {"type":"file","oid":"5","size":24356,"path":"korean/README.md"}
            ]
        """.trimIndent()
        var asked: String? = null
        val installer = installer { req ->
            asked = req.url.toString()
            respond(tree, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }

        val folder = assertIs<LinkLookup.Folder>(installer.lookUp("https://huggingface.co/someone/ppocr-onnx/tree/main/korean"))

        assertEquals("https://huggingface.co/api/models/someone/ppocr-onnx/tree/main/korean", asked)
        assertEquals(listOf("korean_rec.onnx"), folder.models.map { it.name })
        assertEquals(13401252L, folder.models.single().bytes)
        assertEquals("https://huggingface.co/someone/ppocr-onnx/resolve/main/korean/korean_rec.onnx", folder.models.single().url)
        assertEquals(listOf("config.json", "ppocrv5_korean_dict.txt"), folder.dictionaries.map { it.name }.sorted())
        assertEquals("ppocrv5_korean_dict.txt", folder.suggestedDictionary?.name)
    }

    @Test
    fun folderWithoutModelFails() = runTest {
        val installer = installer {
            respond("""[{"type":"file","oid":"3","size":10,"path":"dict.txt"}]""", HttpStatusCode.OK)
        }
        assertIs<LinkLookup.Failed>(installer.lookUp("https://huggingface.co/someone/ppocr-onnx"))
    }

    @Test
    fun directOnnxLinkIsSingleModel() = runTest {
        val installer = installer { error("no request expected") }
        val single = assertIs<LinkLookup.SingleModel>(installer.lookUp("https://example.com/x/rec.onnx"))
        assertEquals(RemoteFile("rec.onnx", "https://example.com/x/rec.onnx", null), single.model)

        val hf = assertIs<LinkLookup.SingleModel>(installer.lookUp("https://huggingface.co/someone/ppocr-onnx/blob/main/korean/rec.onnx"))
        assertEquals("https://huggingface.co/someone/ppocr-onnx/resolve/main/korean/rec.onnx", hf.model.url)
    }

    @Test
    fun rejectsOtherExtensions() = runTest {
        val installer = installer { error("no request expected") }
        assertIs<LinkLookup.Failed>(installer.lookUp("https://example.com/a.bin"))
    }

    @Test
    fun downloadStagesBothFilesWithGuessedLanguages() = runTest {
        val installer = serving(mapOf("rec.onnx" to modelBytes, "dict.txt" to dictText.encodeToByteArray()))

        val staged = assertIs<InstallProgress.Staged>(installer.download(remote("rec.onnx"), remote("dict.txt")).last()).reader

        assertContentEquals(modelBytes, File(staged.dir, staged.model).readBytes())
        assertEquals(dictText, File(staged.dir, staged.dictionary).readText())
        assertEquals(listOf("ko"), staged.guessedLanguages)
        val source = assertIs<ReaderSource.Link>(staged.source)
        assertEquals("\"a\"", source.etag)
        assertEquals(modelBytes.size.toLong(), source.modelBytes)
        assertTrue(store.readers.value.isEmpty())
    }

    @Test
    fun cancelledDownloadLeavesNothing() = runTest {
        val installer = installer {
            val ch = ByteChannel(autoFlush = true)
            ch.writeFully(modelBytes, 0, 1000)
            // Never closed: the body stalls mid-download until the collector cancels.
            respond(ch, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, modelBytes.size.toString()))
        }

        val first = installer.download(remote("rec.onnx"), remote("dict.txt"))
            .first { it is InstallProgress.Bytes && it.done > 0 }

        assertIs<InstallProgress.Bytes>(first)
        assertEquals(emptyList(), readerDirs())
        assertTrue(store.readers.value.isEmpty())
    }

    @Test
    fun oversizeFileFails() = runTest {
        val installer = installer {
            respond(modelBytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, (301L shl 20).toString()))
        }

        val out = installer.download(remote("rec.onnx"), remote("dict.txt")).toList()

        assertIs<InstallProgress.Failed>(out.last())
        assertTrue(out.none { it is InstallProgress.Staged })
        assertEquals(emptyList(), readerDirs())
    }

    @Test
    fun listedOversizeFileFailsWithoutRequest() = runTest {
        val installer = installer { error("no request expected") }
        val big = RemoteFile("rec.onnx", "https://example.com/rec.onnx", MAX_READER_FILE_BYTES + 1)

        assertIs<InstallProgress.Failed>(installer.download(big, remote("dict.txt")).last())
        assertEquals(emptyList(), readerDirs())
    }

    @Test
    fun commitMovesFilesAndSaves() = runTest {
        val installer = serving(mapOf("rec.onnx" to modelBytes, "dict.txt" to dictText.encodeToByteArray()))
        val staged = assertIs<InstallProgress.Staged>(installer.download(remote("rec.onnx"), remote("dict.txt")).last()).reader

        val reader = installer.commit(staged, "Korean", listOf("ko"))

        assertEquals(listOf(reader), store.readers.value)
        assertEquals("readers/${reader.id}/rec.onnx", reader.model)
        assertEquals("readers/${reader.id}/dict.txt", reader.dictionary)
        assertEquals(sha(modelBytes), reader.modelSha256)
        assertEquals(1_000L, reader.addedAt)
        assertTrue(store.hasFiles(reader))
        assertEquals(listOf(reader.id), readerDirs())
    }

    @Test
    fun commitReplacingKeepsAddedAtAndSwapsFiles() = runTest {
        val first = serving(mapOf("rec.onnx" to modelBytes, "dict.txt" to dictText.encodeToByteArray()))
        val old = first.commit(
            assertIs<InstallProgress.Staged>(first.download(remote("rec.onnx"), remote("dict.txt")).last()).reader,
            "Korean", listOf("ko"),
        )

        now = 2_000L
        val newBytes = ByteArray(4000) { (it % 13).toByte() }
        val second = serving(mapOf("rec.onnx" to newBytes, "dict.txt" to dictText.encodeToByteArray()), etag = "\"b\"")
        val staged = assertIs<InstallProgress.Staged>(second.download(remote("rec.onnx"), remote("dict.txt")).last()).reader
        val replaced = second.commit(staged, "Korean v2", listOf("ko"), replacing = old.id)

        assertEquals(old.id, replaced.id)
        assertEquals(1_000L, replaced.addedAt)
        assertEquals(2_000L, replaced.updatedAt)
        assertEquals(sha(newBytes), replaced.modelSha256)
        assertNotEquals(old.modelSha256, replaced.modelSha256)
        assertEquals(listOf(replaced), store.readers.value)
        assertContentEquals(newBytes, File(dir, replaced.model).readBytes())
        assertTrue(store.hasFiles(replaced))
        assertEquals(listOf(old.id), readerDirs())
        assertEquals(listOf(listOf(old.model, old.dictionary)), released)
    }

    @Test
    fun discardRemovesStaging() = runTest {
        val installer = serving(mapOf("rec.onnx" to modelBytes, "dict.txt" to dictText.encodeToByteArray()))
        val staged = assertIs<InstallProgress.Staged>(installer.download(remote("rec.onnx"), remote("dict.txt")).last()).reader

        installer.discard(staged)

        assertEquals(emptyList(), readerDirs())
    }

    @Test
    fun importCopiesFilesAndLeavesOriginals() = runTest {
        val src = createTempDirectory("src").toFile().apply { deleteOnExit() }
        val model = File(src, "korean_rec.onnx").apply { writeBytes(modelBytes) }
        val dict = File(src, "ppocrv5_korean_dict.txt").apply { writeText(dictText) }
        val installer = installer { error("no request expected") }

        val staged = assertIs<InstallProgress.Staged>(installer.import(PlatformFile(model), PlatformFile(dict)).last()).reader

        assertEquals(ReaderSource.Files, staged.source)
        assertEquals(listOf("ko"), staged.guessedLanguages)
        assertContentEquals(modelBytes, File(staged.dir, staged.model).readBytes())
        assertContentEquals(modelBytes, model.readBytes())
        assertEquals(dictText, dict.readText())
    }

    @Test
    fun importRejectsWrongExtension() = runTest {
        val src = createTempDirectory("src").toFile().apply { deleteOnExit() }
        val model = File(src, "rec.bin").apply { writeBytes(modelBytes) }
        val dict = File(src, "dict.txt").apply { writeText(dictText) }
        val installer = installer { error("no request expected") }

        assertIs<InstallProgress.Failed>(installer.import(PlatformFile(model), PlatformFile(dict)).last())
        assertEquals(emptyList(), readerDirs())
    }

    @Test
    fun checkParsesDictionaryForTheCheck() = runTest {
        var seen: List<String>? = null
        val installer = UserReaderInstaller(
            store, HttpClient(MockEngine { respond(modelBytes, HttpStatusCode.OK) }),
            object : ReaderCheck {
                override suspend fun run(modelPath: String, dictionary: List<String>): List<CheckResult> {
                    seen = dictionary
                    assertTrue(File(modelPath).isFile)
                    return emptyList()
                }
            },
            modelsDir,
        )
        val src = createTempDirectory("src").toFile().apply { deleteOnExit() }
        val staged = assertIs<InstallProgress.Staged>(
            installer.import(
                PlatformFile(File(src, "rec.onnx").apply { writeBytes(modelBytes) }),
                PlatformFile(File(src, "dict.txt").apply { writeText(dictText) }),
            ).last(),
        ).reader

        installer.check(staged)

        assertEquals(listOf("가", "나", "다"), seen)
    }

    @Test
    fun updateDetectedByEtag() = runTest {
        val reader = UserReader(
            id = "r1", name = "Korean", languages = listOf("ko"), model = "readers/r1/rec.onnx", dictionary = "readers/r1/dict.txt",
            modelBytes = 5000, dictionaryBytes = 9, modelSha256 = "x",
            source = ReaderSource.Link("https://example.com/korean/rec.onnx", "https://example.com/korean/dict.txt", etag = "\"a\""),
            addedAt = 1, updatedAt = 1,
        )

        val changed = serving(mapOf("rec.onnx" to modelBytes), etag = "\"b\"").checkForUpdate(reader)
        assertNotNull(changed)
        assertEquals("https://example.com/korean/rec.onnx", changed.url)

        assertNull(serving(mapOf("rec.onnx" to modelBytes), etag = "\"a\"").checkForUpdate(reader))
        // A weak ETag for the same file is no update.
        assertNull(serving(mapOf("rec.onnx" to modelBytes), etag = "W/\"a\"").checkForUpdate(reader))
    }

    @Test
    fun deleteReleasesSessionsBeforeRemovingFiles() = runTest {
        val first = serving(mapOf("rec.onnx" to modelBytes, "dict.txt" to dictText.encodeToByteArray()))
        val reader = first.commit(
            assertIs<InstallProgress.Staged>(first.download(remote("rec.onnx"), remote("dict.txt")).last()).reader,
            "Korean", listOf("ko"),
        )
        val seen = mutableListOf<String>()
        val installer = UserReaderInstaller(
            store, HttpClient(MockEngine { error("no request expected") }), PassingCheck, modelsDir,
            release = { files, then ->
                seen += "release ${files.map { it.name }}, files there: ${store.hasFiles(reader)}"
                then()
                seen += "after, files there: ${store.hasFiles(reader)}"
            },
        )

        installer.delete(reader)

        assertEquals(
            listOf("release [${reader.model}, ${reader.dictionary}], files there: true", "after, files there: false"),
            seen,
        )
        assertTrue(store.readers.value.isEmpty())
        assertEquals(emptyList(), readerDirs())
    }

    @Test
    fun remoteFileAcceptsOnlyHttpsDictionaryLinks() = runTest {
        var headed: String? = null
        val installer = installer { req ->
            headed = req.url.toString()
            assertEquals(HttpMethod.Head, req.method)
            respond("", HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "47451"))
        }

        val dict = assertNotNull(installer.remoteFile("https://huggingface.co/someone/ppocr-onnx/blob/main/korean/dict.txt"))
        assertEquals(RemoteFile("dict.txt", "https://huggingface.co/someone/ppocr-onnx/resolve/main/korean/dict.txt", 47451), dict)
        assertEquals(dict.url, headed)
        assertEquals("keys.json", installer.remoteFile("https://example.com/x/keys.json?x=1")?.name)

        assertNull(installer.remoteFile("https://example.com/x/rec.onnx"))
        assertNull(installer.remoteFile("http://example.com/x/dict.txt"))
        assertNull(installer.remoteFile("https://huggingface.co/someone/ppocr-onnx/tree/main/korean"))
    }

    @Test
    fun lookUpRejectsNonHttpsLinks() = runTest {
        val installer = installer { error("no request expected") }
        assertEquals(LinkLookup.Failed("Use an https link."), installer.lookUp("http://example.com/x/rec.onnx"))
        assertEquals(LinkLookup.Failed("Use an https link."), installer.lookUp("file:///tmp/rec.onnx"))
    }

    @Test
    fun linkModelWithPickedDictionaryStagesBoth() = runTest {
        val src = createTempDirectory("src").toFile().apply { deleteOnExit() }
        val dict = File(src, "ppocrv5_korean_dict.txt").apply { writeText(dictText) }
        val installer = serving(mapOf("rec.onnx" to modelBytes))

        val staged = assertIs<InstallProgress.Staged>(installer.download(remote("rec.onnx"), PlatformFile(dict)).last()).reader

        assertContentEquals(modelBytes, File(staged.dir, staged.model).readBytes())
        assertEquals(dictText, File(staged.dir, staged.dictionary).readText())
        assertEquals(dictText, dict.readText())
        val source = assertIs<ReaderSource.Link>(staged.source)
        assertEquals("https://example.com/korean/rec.onnx", source.modelUrl)
        assertEquals("", source.dictionaryUrl)
        assertEquals(listOf("ko"), staged.guessedLanguages)
    }

    @Test
    fun leftoverStagingFoldersAreSweptOnFirstUse() = runTest {
        val readers = File(dir, "readers")
        File(readers, "abc.tmp").mkdirs()
        File(readers, "abc.tmp/rec.onnx").writeBytes(modelBytes)
        File(readers, "def.old").mkdirs()
        File(readers, "keep").mkdirs()
        val installer = serving(mapOf("rec.onnx" to modelBytes, "dict.txt" to dictText.encodeToByteArray()))

        val staged = assertIs<InstallProgress.Staged>(installer.download(remote("rec.onnx"), remote("dict.txt")).last()).reader

        assertEquals(listOf("keep", File(staged.dir).name).sorted(), readerDirs().sorted())
    }

    @Test
    fun bodyWithoutLengthPastTheCapFailsAndLeavesNothing() = runTest {
        val big = ByteArray((MAX_DICTIONARY_BYTES + 1).toInt())
        val installer = installer { req ->
            if (req.url.encodedPath.endsWith("rec.onnx")) {
                respond(modelBytes, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, modelBytes.size.toString()))
            } else {
                // No Content-Length: only the streamed byte count can catch it.
                respond(ByteReadChannel(big), HttpStatusCode.OK)
            }
        }

        val out = installer.download(remote("rec.onnx"), remote("dict.txt")).toList()

        val failed = assertIs<InstallProgress.Failed>(out.last())
        assertEquals("dict.txt is over 16 MB.", failed.message)
        assertEquals(emptyList(), readerDirs())
    }

    @Test
    fun listingNamesAreSanitised() = runTest {
        val tree = """[{"type":"file","oid":"4","size":5000,"path":"korean/..\\..\\evil.onnx"}]"""
        val installer = installer { req ->
            if (req.url.encodedPath.startsWith("/api/")) respond(tree, HttpStatusCode.OK)
            else respond(if (req.url.encodedPath.endsWith(".onnx")) modelBytes else dictText.encodeToByteArray(), HttpStatusCode.OK)
        }
        val folder = assertIs<LinkLookup.Folder>(installer.lookUp("https://huggingface.co/someone/ppocr-onnx/tree/main/korean"))

        val staged = assertIs<InstallProgress.Staged>(
            installer.download(folder.models.single(), RemoteFile("../../dict.txt", "https://example.com/dict.txt", null)).last(),
        ).reader

        for (name in listOf(staged.model, staged.dictionary)) {
            assertTrue('/' !in name && '\\' !in name && name != "..", name)
            assertEquals(File(staged.dir).canonicalFile, File(staged.dir, name).canonicalFile.parentFile)
        }
    }
}
