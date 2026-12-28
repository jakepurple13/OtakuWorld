package com.programmersbox.anime.shared.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class DesktopLinkStoreTest {

    private val parent = Files.createTempDirectory("link-store").toFile()
    private val folder = File(parent, "app/link")
    private val tv = LinkedTv("tv1", "Living room", "the-token", "the-secret")

    @AfterTest
    fun cleanUp() {
        parent.deleteRecursively()
    }

    /** Opens the store as a new start of the app would. */
    private fun <T> withLinks(use: suspend (LinkedTvs) -> T): T = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        try {
            // LinkedTvs asks for it more than once
            val store by lazy { desktopLinkStore(folder, scope) }
            use(LinkedTvs({ store }))
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    private fun files() = folder.listFiles().orEmpty().toList()

    @Test
    fun savesAndReadsLinks() {
        val id = withLinks {
            it.add(tv)
            it.phoneId()
        }
        withLinks {
            assertEquals(listOf(tv), it.tvs.first())
            assertEquals(id, it.phoneId())
        }
        val saved = files().single { it.name == LINK_FILE }.readBytes().decodeToString()
        assertFalse("the-token" in saved || "the-secret" in saved || "Living room" in saved)
    }

    @Test
    fun aBrokenFileStartsAnew() {
        for (name in listOf(LINK_FILE, LINK_KEY_FILE)) {
            for (content in listOf("", "{", "not what was there")) {
                withLinks { it.add(tv) }
                File(folder, name).writeText(content)
                withLinks {
                    assertEquals(emptyList(), it.tvs.first(), "$name with \"$content\"")
                    it.add(tv)
                }
                withLinks { assertEquals(listOf(tv), it.tvs.first(), "$name with \"$content\"") }
            }
        }
    }

    @Test
    fun aLostKeyStartsAnew() {
        withLinks { it.add(tv) }
        assertTrue(File(folder, LINK_KEY_FILE).delete())
        withLinks { assertEquals(emptyList(), it.tvs.first()) }
    }

    @Test
    fun onlyTheUserCanReadTheKey() {
        assumeTrue("needs POSIX permissions", "posix" in parent.toPath().fileSystem.supportedFileAttributeViews())
        fun permissions(file: File) = PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath()))
        // Somebody else made the folder already
        folder.mkdirs()
        Files.setPosixFilePermissions(folder.toPath(), PosixFilePermissions.fromString("rwxr-xr-x"))

        withLinks { it.add(tv) }

        assertEquals("rw-------", permissions(File(folder, LINK_KEY_FILE)))
        // Nobody else can get at what is in it, whatever DataStore gives its own file
        assertEquals("rwx------", permissions(folder))
    }

    @Test
    fun worksWithoutPosixPermissions() {
        val key = File(parent.apply { mkdirs() }, "key").toPath()
        createPrivately(key, isPosix = false, "content".encodeToByteArray())
        assertEquals("content", Files.readString(key))
    }

    @Test
    fun theComputersName() {
        assertEquals("Ann's MacBook", firstComputerName(sequenceOf(null, " \n", "Ann's MacBook\n", "other")))
        assertEquals("anns-macbook", firstComputerName(sequenceOf("anns-macbook.local")))
        assertEquals("anns-macbook", firstComputerName(sequenceOf("anns-macbook.local.")))
        assertEquals("Computer", firstComputerName(sequenceOf(null, "", ".local", "\u202E")))
        assertEquals(40, firstComputerName(sequenceOf("x".repeat(500))).length)
        assertTrue(computerName().isNotBlank())
    }

    @Test
    fun aProgramThatFailsHasNoOutput() {
        assertEquals(null, outputOf(listOf("no-such-program-here")))
        assumeTrue("needs a shell", File("/bin/sh").exists())
        assertEquals("hello", outputOf(listOf("/bin/sh", "-c", "echo hello"))?.trim())
        assertEquals(null, outputOf(listOf("/bin/sh", "-c", "echo hello; exit 1")))
        val start = System.nanoTime()
        assertEquals(null, outputOf(listOf("/bin/sh", "-c", "exec sleep 60"), patience = 50.milliseconds))
        assertTrue(System.nanoTime() - start < 30.seconds.inWholeNanoseconds)
    }
}
