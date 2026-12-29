package com.programmersbox.anime.shared.link

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkJsonProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.programmersbox.anime.shared.logWarning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "DesktopLinkStore"
private val READ_AGAIN = 200.milliseconds
internal const val LINK_FILE = "link.pb"
internal const val LINK_KEY_FILE = "link_key.json"
internal const val LINK_LOCK_FILE = "link.lock"

/**
 * Encrypted, in the app's own folder. A file that can't be read is started anew.
 *
 * @param folder only for this store: nobody but the user gets into it. Keep the result, because DataStore refuses to have the
 * same file open twice.
 *
 * Fails with an [IOException] if the key can't be read or saved, and changes nothing then. The next try may work.
 */
fun desktopLinkStore(folder: File): DataStore<Preferences> =
    desktopLinkStore(folder, CoroutineScope(SupervisorJob() + Dispatchers.IO))

internal fun desktopLinkStore(folder: File, scope: CoroutineScope): DataStore<Preferences> {
    AeadConfig.register()
    createPrivateFolder(folder.toPath())
    val aead = openKey(folder)
    return DataStoreFactory.create(
        serializer = AeadSerializer(aead, PreferencesFileSerializer, LINK_FILE.encodeToByteArray()),
        corruptionHandler = ReplaceFileCorruptionHandler {
            logWarning(TAG, "The linked TVs can't be read and are forgotten")
            emptyPreferences()
        },
        scope = scope,
    ) { File(folder, LINK_FILE) }
}

/** The app can run twice, so only one at a time may look for the key and make one. The lock ends with the app at the latest. */
@Synchronized // The lock is only for other processes
internal fun openKey(
    folder: File,
    lock: (FileChannel) -> Unit = { it.lock() },
    read: (Path) -> ByteArray = Files::readAllBytes,
): Aead {
    val key = File(folder, LINK_KEY_FILE).toPath()
    return FileChannel.open(File(folder, LINK_LOCK_FILE).toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use {
        try {
            lock(it)
        } catch (e: IOException) {
            // Some network folders have no locks. Then only a second copy of the app at the same moment could go wrong
            logWarning(TAG, "The key of the linked TVs can't be locked", e)
        }
        readKey(key, read) ?: try {
            newKey(key)
        } catch (e: FileAlreadyExistsException) {
            // By somebody who doesn't know the lock
            readKey(key, read) ?: throw e
        }
    }
}

/** Null if there is none, or a broken one. */
private fun readKey(file: Path, read: (Path) -> ByteArray): Aead? {
    val content = try {
        read(file)
    } catch (_: NoSuchFileException) {
        return null
    } catch (_: IOException) {
        // Windows doesn't let anybody read it while a virus scanner does
        Thread.sleep(READ_AGAIN.inWholeMilliseconds)
        read(file)
    }
    return try {
        TinkJsonProtoKeysetFormat.parseKeyset(content.decodeToString(), InsecureSecretKeyAccess.get()).toAead()
    } catch (e: Exception) {
        // Tink throws several kinds for a file that isn't a key
        logWarning(TAG, "The key of the linked TVs can't be read", e)
        null
    }
}

private fun newKey(file: Path): Aead {
    val key = KeysetHandle.generateNew(KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM))
    Files.deleteIfExists(file)
    createPrivately(file, file.isPosix(), TinkJsonProtoKeysetFormat.serializeKeyset(key, InsecureSecretKeyAccess.get()).encodeToByteArray())
    return key.toAead()
}

private fun KeysetHandle.toAead() = getPrimitive(RegistryConfiguration.get(), Aead::class.java)

private fun Path.isPosix() = "posix" in fileSystem.supportedFileAttributeViews()

private fun onlyForTheUser(permissions: String) = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(permissions))

/** Nobody else can read it at any moment. Without POSIX permissions it has those of its folder, which is in the user's own. */
internal fun createPrivately(file: Path, isPosix: Boolean, content: ByteArray) {
    if (isPosix) Files.createFile(file, onlyForTheUser("rw-------")) else Files.createFile(file)
    Files.write(file, content)
}

private fun createPrivateFolder(folder: Path) {
    Files.createDirectories(folder.toAbsolutePath().parent)
    when {
        !folder.isPosix() -> Files.createDirectories(folder)
        !Files.exists(folder) -> Files.createDirectory(folder, onlyForTheUser("rwx------"))
        // It was there before, so nothing is in it yet or it was private already
        else -> Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwx------"))
    }
}

/** What the user called this computer, without ".local", or "Computer". It can take a moment: not for the main thread. */
fun computerName(): String {
    val system = System.getProperty("os.name").orEmpty()
    return firstComputerName(
        sequence {
            if (system.startsWith("Mac")) yield(outputOf(listOf("/usr/sbin/scutil", "--get", "ComputerName")))
            if (system.startsWith("Linux")) yield(outputOf(listOf("hostnamectl", "--pretty")))
            yield(System.getenv("COMPUTERNAME"))
            // InetAddress.getLocalHost() can wait for a DNS server
            yield(outputOf(listOf("hostname")))
        },
    )
}

internal fun firstComputerName(names: Sequence<String?>): String =
    names.map { cleanDeviceName(it.orEmpty()).removeSuffix(".").removeSuffix(".local") }.firstOrNull(String::isNotEmpty) ?: "Computer"

/** Null if it fails or takes longer than [patience]. Only for a short output. */
internal fun outputOf(command: List<String>, patience: Duration = 1.seconds): String? {
    val process = try {
        ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    } catch (_: IOException) {
        return null
    }
    return try {
        process.outputStream.close()
        if (process.waitFor(patience.inWholeMilliseconds, TimeUnit.MILLISECONDS) && process.exitValue() == 0) {
            process.inputStream.readBytes().decodeToString()
        } else null
    } catch (_: IOException) {
        null
    } finally {
        process.destroyForcibly()
    }
}
