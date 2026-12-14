package com.programmersbox.manga.pagetranslate.models

import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.readers.READER_FILES_MISSING
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.UserReader
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ModelStoreTest {
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val bytesA = ByteArray(5000) { (it % 251).toByte() }
    private val bytesB = ByteArray(300) { (it % 7).toByte() }
    private val fileA = ModelFile("a.onnx", bytesA.size.toLong(), sha(bytesA), "test")
    private val fileB = ModelFile("b.json", bytesB.size.toLong(), sha(bytesB), "test")
    private val manifest = ModelManifestSpec(
        detector = listOf(fileA), bubbles = emptyList(), japaneseReader = listOf(fileB),
        paddleReader = emptyList(), cleaner = emptyList(),
    )

    private fun tmp() = createTempDirectory("ms").toFile().also { it.deleteOnExit() }

    private fun client(bodies: Map<String, ByteArray>) = HttpClient(MockEngine { req ->
        val name = req.url.encodedPath.substringAfterLast('/')
        val body = bodies[name]
        if (body == null) respond("", HttpStatusCode.NotFound)
        else respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, body.size.toString()))
    })

    @Test
    fun required_japanese_isDetectorBubblesCharspotCleaner() {
        val names = ModelManifest.required(SourceScript.Japanese).map { it.name }
        assertEquals(
            listOf(
                "animetext_yolo12n.onnx", "comic_text_bubble_detector_int8.onnx",
                "charspot_nano.onnx", "charspot_nano_vocab.json", "hayai_inpaint_nano_512.onnx",
            ),
            names,
        )
    }

    @Test
    fun required_paddle_swapsReader() {
        val names = ModelManifest.required(SourceScript.PaddleBuiltIn).map { it.name }
        assertEquals(6, names.size)
        assertTrue("paddle_v6_small_det.onnx" in names && "paddle_v6_small_rec.onnx" in names && "paddle_v6_dict_18708.json" in names)
        assertFalse("charspot_nano.onnx" in names)
    }

    @Test
    fun ensure_verifiesAndInstalls() = runTest {
        val dir = tmp()
        val store = ModelStore(client(mapOf("a.onnx" to bytesA, "b.json" to bytesB)), dir.path, manifest)
        val out = store.ensure(SourceScript.Japanese).toList()
        assertEquals(ModelDownload.Done, out.last())
        assertTrue(out.any { it is ModelDownload.Progress && it.fraction == 1f })
        assertTrue(File(store.path(fileA)).readBytes().contentEquals(bytesA))
        assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".part") })
    }

    @Test
    fun ensure_badHash_failsAndLeavesNoFile() = runTest {
        val dir = tmp()
        val bad = bytesA.copyOf().also { it[0] = (it[0] + 1).toByte() }
        val store = ModelStore(client(mapOf("a.onnx" to bad, "b.json" to bytesB)), dir.path, manifest)
        val out = store.ensure(SourceScript.Japanese).toList()
        val failed = assertIs<ModelDownload.Failed>(out.last())
        assertEquals("a.onnx", failed.file)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
        assertEquals(2, store.missing(SourceScript.Japanese).size)
    }

    @Test
    fun ensure_interrupted_noPartialLoaded_thenRetrySucceeds() = runTest {
        val dir = tmp()
        val broken = HttpClient(MockEngine {
            val ch = ByteChannel()
            ch.writeFully(bytesA, 0, 1000)
            ch.cancel(IOException("connection reset"))
            respond(ch, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, bytesA.size.toString()))
        })
        val out = ModelStore(broken, dir.path, manifest).ensure(SourceScript.Japanese).toList()
        assertIs<ModelDownload.Failed>(out.last())
        assertTrue(dir.listFiles().orEmpty().isEmpty())

        val good = ModelStore(client(mapOf("a.onnx" to bytesA, "b.json" to bytesB)), dir.path, manifest)
        assertEquals(ModelDownload.Done, good.ensure(SourceScript.Japanese).toList().last())
    }

    @Test
    fun missing_isEmptyAfterInstall() = runTest {
        val store = ModelStore(client(mapOf("a.onnx" to bytesA, "b.json" to bytesB)), tmp().path, manifest)
        assertEquals(2, store.missing(SourceScript.Japanese).size)
        store.ensure(SourceScript.Japanese).toList()
        assertTrue(store.missing(SourceScript.Japanese).isEmpty())
    }

    @Test
    fun download_oneFile_installsOnlyIt_thenDoneWithoutRefetch() = runTest {
        var requests = 0
        val counting = HttpClient(MockEngine { req ->
            requests++
            val body = mapOf("a.onnx" to bytesA, "b.json" to bytesB)[req.url.encodedPath.substringAfterLast('/')]!!
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, body.size.toString()))
        })
        val store = ModelStore(counting, tmp().path, manifest)
        assertEquals(ModelDownload.Done, store.download(fileB).toList().last())
        assertEquals(listOf("a.onnx"), store.missing(SourceScript.Japanese).map { it.name })
        assertEquals(listOf<ModelDownload>(ModelDownload.Done), store.download(fileB).toList())
        assertEquals(1, requests)
    }

    @Test
    fun groups_coverManifest() {
        val groups = ModelManifest.groups()
        assertEquals(
            listOf("Text finder", "Bubble finder", "Japanese reader", "Chinese and Latin reader", "Cleaner"),
            groups.map { it.label },
        )
        val grouped = groups.flatMap { g -> g.files.map { it.name } }
        val required = (ModelManifest.required(SourceScript.Japanese) + ModelManifest.required(SourceScript.PaddleBuiltIn))
            .map { it.name }.toSet()
        assertEquals(required, grouped.toSet())
        assertEquals(grouped.size, grouped.toSet().size, "a file is in one group only")
        val reader = groups.single { it.label == "Japanese reader" }
        assertEquals(6926056L + 48538L, reader.bytes)
        assertEquals(listOf("CC BY-NC-SA 4.0"), reader.licences)
        assertEquals("Text finder", ModelManifest.groupOf(ModelManifest.detector.single())?.label)
        assertEquals(null, ModelManifest.groupOf(fileA))
    }

    @Test
    fun delete_removesFiles_installedFalse() = runTest {
        val dir = tmp()
        val store = ModelStore(client(mapOf("a.onnx" to bytesA, "b.json" to bytesB)), dir.path, manifest)
        store.ensure(SourceScript.Japanese).toList()
        val (detector, reader) = store.groups()
        assertTrue(store.installed(detector) && store.installed(reader))

        store.delete(detector)

        assertFalse(store.installed(detector))
        assertFalse(File(store.path(fileA)).exists())
        assertTrue(store.installed(reader), "other groups stay")
        assertEquals(listOf("a.onnx"), store.missing(SourceScript.Japanese).map { it.name })
    }

    @Test
    fun download_group_onlyItsFiles() = runTest {
        val requested = mutableListOf<String>()
        val recording = HttpClient(MockEngine { req ->
            val name = req.url.encodedPath.substringAfterLast('/')
            requested += name
            val body = mapOf("a.onnx" to bytesA, "b.json" to bytesB).getValue(name)
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, body.size.toString()))
        })
        val store = ModelStore(recording, tmp().path, manifest)
        val reader = store.groups().single { it.id == "japaneseReader" }

        val out = store.download(reader).toList()

        assertEquals(ModelDownload.Done, out.last())
        assertTrue(out.filterIsInstance<ModelDownload.Progress>().all { it.file == "b.json" })
        assertEquals(listOf("b.json"), requested)
        assertTrue(store.installed(reader))
        assertFalse(store.installed(store.groups().single { it.id == "detector" }))
        assertEquals(listOf<ModelDownload>(ModelDownload.Done), store.download(reader).toList(), "installed: no refetch")
        assertEquals(1, requested.size)
    }
    @Test
    fun userReaderFiles_areNeverDownloaded() = runTest {
        val requested = mutableListOf<String>()
        val recording = HttpClient(MockEngine { req ->
            requested += req.url.encodedPath.substringAfterLast('/')
            respond(bytesA, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, bytesA.size.toString()))
        })
        val reader = UserReader(
            id = "r", name = "Mine", languages = listOf("ko"), model = "readers/r/m.onnx", dictionary = "readers/r/d.txt",
            modelBytes = 1, dictionaryBytes = 1, modelSha256 = "0123456789abcdef", source = ReaderSource.Files,
            addedAt = 1, updatedAt = 1,
        )
        val store = ModelStore(recording, tmp().path, manifest)

        val out = store.ensure(SourceScript.User(reader)).toList()
        assertEquals(ModelDownload.Failed("readers/r/m.onnx", READER_FILES_MISSING), out.last())
        assertEquals(ModelDownload.Failed("readers/r/d.txt", READER_FILES_MISSING), store.download(reader.dictionaryFile).toList().last())
        assertEquals(listOf("a.onnx"), requested, "only the manifest's own file")
    }
}
