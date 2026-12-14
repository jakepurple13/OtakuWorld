package com.programmersbox.manga.pagetranslate.onnx

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.manga.pagetranslate.PagePipeline
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.cache.PageStores
import com.programmersbox.manga.pagetranslate.model.Bubble
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import com.programmersbox.manga.pagetranslate.model.PixelImage
import com.programmersbox.manga.pagetranslate.models.ModelFile
import com.programmersbox.manga.pagetranslate.models.ModelManifest
import com.programmersbox.manga.pagetranslate.readers.ReaderLookup
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import com.programmersbox.manga.pagetranslate.stage.Letterer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OnnxSessionsTest {

    private var loads = 0
    private val sessions = OnnxSessions(
        loadEnvironment = {
            loads++
            throw UnsatisfiedLinkError("no onnxruntime for this platform")
        },
        modelPath = { error("no model should be opened") },
    )

    @Test
    fun nativeLoadFailure_isAnException_rememberedForLaterCalls() {
        repeat(2) {
            val e = assertFailsWith<IllegalStateException> { sessions.environment }
            assertEquals("Page translation isn't supported on this device", e.message)
            assertIs<UnsatisfiedLinkError>(e.cause)
        }
        assertFailsWith<IllegalStateException> { sessions.session(ModelManifest.detector.first()) }
        assertEquals(1, loads)
    }

    @Test
    fun nativeLoadFailure_endsPipelineInFailed() = runTest {
        val letterer = object : Letterer {
            override suspend fun letter(clean: PixelImage, bubbles: List<Bubble>, sizeFraction: Float) = clean
        }
        val translator = object : TranslationHandler {
            override fun translateDescription(textToTranslate: String, progress: (Boolean) -> Unit, translatedText: (String) -> Unit) = Unit
            override suspend fun translate(textToTranslate: String) = textToTranslate
            override suspend fun translate(text: String, source: String, target: String) = text
            override suspend fun detectLanguage(text: String): String? = null
            override fun clear() = Unit
        }
        val cache = PageCache(createTempDirectory("osn").toFile().also { it.deleteOnExit() }.absolutePath)
        val readers = UserReaderStore(createTempDirectory("osn-readers").toFile().also { it.deleteOnExit() }.absolutePath)
        val pipeline = PagePipeline(OnnxStageFactory(sessions, letterer), translator, PageStores(cache), ReaderLookup(readers))

        val out = pipeline.run("u", PixelImage(4, 4, IntArray(16) { -1 }), "ja", "en").toList()

        assertEquals(PageStage.Failed("Page translation isn't supported on this device.", retryable = false), out.last())
    }

    @Test
    fun evict_closesAndDropsSession_nextCallReopens() {
        // The real runtime with a one-node Identity model: OrtSession can't be faked.
        val model = File(createTempDirectory("ose").toFile().also { it.deleteOnExit() }, "identity.onnx")
        model.writeBytes(identityModel())
        val file = ModelFile("identity.onnx", model.length(), "", "test")
        val opened = mutableListOf<String>()
        val real = OnnxSessions { opened += it.name; model.path }

        val first = real.session(file)
        assertSame(first, real.session(file), "cached until evicted")
        real.evict(file)

        val e = assertFailsWith<IllegalStateException> { first.runIdentity(real) }
        assertTrue("closed" in e.message.orEmpty(), e.message)
        val second = real.session(file)
        assertNotSame(first, second)
        assertEquals(listOf(1f), second.runIdentity(real))
        assertEquals(listOf("identity.onnx", "identity.onnx"), opened)
        real.evict(ModelManifest.cleaner.single()) // never opened: nothing to do
        real.close()
    }

    @Test
    fun evict_waitsForRunInProgress_thenCloses() {
        val model = File(createTempDirectory("osw").toFile().also { it.deleteOnExit() }, "identity.onnx")
        model.writeBytes(identityModel())
        val file = ModelFile("identity.onnx", model.length(), "", "test")
        val real = OnnxSessions { model.path }
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        var during: List<Float>? = null
        var used: OrtSession? = null

        val run = thread(isDaemon = true) {
            real.withSession(file) { session ->
                used = session
                entered.countDown()
                finish.await()
                during = session.runIdentity(real) // evict is waiting: the session is still open
            }
        }
        entered.await()
        val evicting = thread(isDaemon = true) { real.evict(file) }
        // Parked on the write lock while the run holds the read lock.
        while (evicting.isAlive && evicting.state != Thread.State.WAITING) Thread.onSpinWait()
        assertTrue(evicting.isAlive, "evict returned while a run held the session")

        finish.countDown()
        run.join()
        evicting.join()

        assertEquals(listOf(1f), during)
        assertFailsWith<IllegalStateException> { used!!.runIdentity(real) }
        assertEquals(listOf(1f), real.withSession(file) { it.runIdentity(real) }, "the next use opens it again")
        real.close()
    }

    @Test
    fun evictThen_runStartingBeforeTheDelete_neverCachesTheDeletedFile() {
        val model = File(createTempDirectory("osd").toFile().also { it.deleteOnExit() }, "identity.onnx")
        model.writeBytes(identityModel())
        val file = ModelFile("identity.onnx", model.length(), "", "test")
        val real = OnnxSessions { model.path }
        real.session(file)
        var racing: Thread? = null
        var raced: Result<List<Float>>? = null

        real.evictThen(listOf(file)) {
            // A reader page starts between the evict and the delete.
            racing = thread(isDaemon = true) { raced = runCatching { real.withSession(file) { it.runIdentity(real) } } }
            while (racing!!.isAlive && racing!!.state != Thread.State.WAITING) Thread.onSpinWait()
            model.delete()
        }
        racing!!.join()

        assertTrue(raced!!.isFailure, "the run opened the model before it was deleted: $raced")
        assertFailsWith<Exception> { real.session(file) } // no session left cached for the deleted file
        real.close()
    }

    private fun OrtSession.runIdentity(sessions: OnnxSessions): List<Float> =
        OnnxTensor.createTensor(sessions.environment, floatArrayOf(1f)).use { x ->
            run(mapOf("x" to x)).use { (it[0].value as FloatArray).toList() }
        }

    /** ONNX protobuf for `y = Identity(x)`, x and y float[1] (IR 8, opset 13). */
    private fun identityModel(): ByteArray {
        fun varint(out: ByteArrayOutputStream, v: Long) {
            var x = v
            while (x and 0x7FL.inv() != 0L) {
                out.write(((x and 0x7F) or 0x80).toInt())
                x = x ushr 7
            }
            out.write(x.toInt())
        }

        fun msg(vararg fields: Pair<Int, Any>): ByteArray = ByteArrayOutputStream().also { out ->
            for ((n, v) in fields) {
                val bytes = when (v) {
                    is String -> v.encodeToByteArray()
                    is ByteArray -> v
                    else -> null
                }
                if (bytes == null) {
                    varint(out, (n shl 3).toLong())
                    varint(out, (v as Number).toLong())
                } else {
                    varint(out, ((n shl 3) or 2).toLong())
                    varint(out, bytes.size.toLong())
                    out.write(bytes)
                }
            }
        }.toByteArray()
        // TypeProto { tensor_type { elem_type: FLOAT, shape { dim { dim_value: 1 } } } }
        val type = msg(1 to msg(1 to 1, 2 to msg(1 to msg(1 to 1L))))
        val graph = msg(
            1 to msg(1 to "x", 2 to "y", 4 to "Identity"),
            2 to "g",
            11 to msg(1 to "x", 2 to type),
            12 to msg(1 to "y", 2 to type),
        )
        return msg(1 to 8L, 7 to graph, 8 to msg(2 to 13L))
    }
}
