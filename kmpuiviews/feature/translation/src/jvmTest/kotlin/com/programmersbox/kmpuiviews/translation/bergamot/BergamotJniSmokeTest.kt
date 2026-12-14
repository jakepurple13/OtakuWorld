package com.programmersbox.kmpuiviews.translation.bergamot

import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Downloads this computer's pinned JNI library from the GitHub release and runs a real ja→en translation. Opt-in:
 *
 * `BERGAMOT_INSTALL_SMOKE=1 BERGAMOT_MODEL_DIR=/dir/with/jaen/files ./gradlew --no-daemon :kmpuiviews:feature:translation:jvmTest --tests '*BergamotJniSmokeTest'`
 *
 * The dir holds Firefox's ja→en files (`model*.bin`, `lex*.bin`, `vocab*.spm`). Use `--no-daemon`: a reused Gradle
 * daemon may not pass these variables to the test JVM.
 */
class BergamotJniSmokeTest {
    private fun jaEnModel(): BergamotModelFiles {
        val dir = File(requireNotNull(System.getenv("BERGAMOT_MODEL_DIR")) { "BERGAMOT_MODEL_DIR not set" })
        fun find(prefix: String, suffix: String) = requireNotNull(
            dir.listFiles().orEmpty().singleOrNull { it.name.startsWith(prefix) && it.name.endsWith(suffix) }
        ) { "no single $prefix*$suffix in $dir" }
        val vocab = find("vocab", ".spm")
        return BergamotModelFiles("ja-en", find("model", ".bin"), find("lex", ".bin"), vocab, vocab)
    }

    @Test
    fun `installs the pinned library and translates`() = runTest {
        assumeTrue("set BERGAMOT_INSTALL_SMOKE=1 to run", System.getenv("BERGAMOT_INSTALL_SMOKE") == "1")
        val root = Files.createTempDirectory("bergamot-jni").toFile()
        try {
            val runtime = BergamotJniRuntime(installRoot = root, libraryOverride = null)
            assertTrue(runtime.isSupported, "no pinned library for ${bergamotPlatformKey()}")

            var last = 0L to 0L
            val start = System.nanoTime()
            runtime.install { done, total -> last = done to total }
            println("installed ${last.first} bytes in ${(System.nanoTime() - start) / 1_000_000} ms")
            assertEquals(runtime.libraryBytes, last.first)
            assertTrue(runtime.isInstalled())

            val translateStart = System.nanoTime()
            val english = runtime.translate("彼は静かに剣を抜いた。", jaEnModel())
            println("bergamot ja→en: \"$english\" in ${(System.nanoTime() - translateStart) / 1_000_000} ms")
            assertTrue("sword" in english.lowercase(), english)

            val missing = File(root, "missing")
            val error = assertFailsWith<IOException> {
                runtime.translate("テスト", BergamotModelFiles("missing", File(missing, "model.bin"), null, File(missing, "vocab.spm"), File(missing, "vocab.spm")))
            }
            println("missing model: ${error.message}")
            runtime.release("ja-en")
        } finally {
            root.deleteRecursively()
        }
    }
}
