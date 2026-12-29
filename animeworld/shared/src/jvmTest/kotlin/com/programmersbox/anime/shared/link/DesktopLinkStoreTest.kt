package com.programmersbox.anime.shared.link

import com.google.crypto.tink.aead.AeadConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
            for (content in listOf("", "{", "not what was there", "\u00FF").map { it.toByteArray(Charsets.ISO_8859_1) }) {
                withLinks { it.add(tv) }
                File(folder, name).writeBytes(content)
                withLinks {
                    assertEquals(emptyList(), it.tvs.first(), "$name with ${content.decodeToString()}")
                    it.add(tv)
                }
                withLinks { assertEquals(listOf(tv), it.tvs.first(), "$name with ${content.decodeToString()}") }
            }
        }
    }

    @Test
    fun aKeyThatCannotBeReadIsKept() {
        withLinks { it.add(tv) }
        val key = File(folder, LINK_KEY_FILE).readBytes()

        // As while a virus scanner has it open
        var tries = 0
        val aead = openKey(folder) { if (++tries == 1) throw IOException("Locked") else Files.readAllBytes(it) }
        assertEquals("text", openKey(folder).decrypt(aead.encrypt("text".encodeToByteArray(), null), null).decodeToString())

        assertFailsWith<IOException> { openKey(folder) { throw IOException("Locked") } }
        assertContentEquals(key, File(folder, LINK_KEY_FILE).readBytes())
        withLinks { assertEquals(listOf(tv), it.tvs.first()) }
    }

    @Test
    fun worksWhereNothingCanBeLocked() {
        folder.mkdirs()
        AeadConfig.register()
        val aead = openKey(folder, lock = { throw IOException("No locks available") })
        assertEquals("text", openKey(folder).decrypt(aead.encrypt("text".encodeToByteArray(), null), null).decodeToString())
    }

    /** The app can run twice. */
    @Test
    fun copiesOfTheAppMakeOneKey() {
        folder.mkdirs()
        // They all wait for it, so that they start at the same moment
        val lock = FileChannel.open(File(folder, LINK_LOCK_FILE).toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val copies = lock.use {
            it.lock()
            List(3) {
                ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, OtherCopy::class.java.name, folder.path)
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .apply { environment()["CLASSPATH"] = System.getProperty("java.class.path") }
                    .start()
            }.onEach { copy -> assertEquals('r'.code, copy.inputStream.read()) }
        }
        try {
            val sealed = copies.map { it.inputStream.readBytes().decodeToString() }
            val aead = openKey(folder)
            for (text in sealed) assertEquals("text", aead.decrypt(Base64.getDecoder().decode(text), null).decodeToString())
        } finally {
            copies.forEach { it.destroyForcibly() }
        }
    }

    object OtherCopy {
        @JvmStatic
        fun main(args: Array<String>) {
            AeadConfig.register()
            print('r')
            System.out.flush()
            print(Base64.getEncoder().encodeToString(openKey(File(args.single())).encrypt("text".encodeToByteArray(), null)))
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
