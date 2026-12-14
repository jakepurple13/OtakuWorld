package com.programmersbox.manga.pagetranslate.cache

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal actual fun readFileBytes(path: String): ByteArray? =
    runCatching { File(path).takeIf { it.isFile }?.readBytes() }.getOrNull()

internal actual fun writeFileAtomically(path: String, bytes: ByteArray) {
    val target = File(path)
    val dir = target.absoluteFile.parentFile.apply { mkdirs() }
    // Unique per write, in the same directory so the move stays atomic.
    val tmp = File.createTempFile(target.name, ".tmp", dir)
    try {
        tmp.writeBytes(bytes)
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        tmp.delete() // no-op after a successful move
    }
}

internal actual fun fileExists(path: String): Boolean = File(path).isFile

internal actual fun deleteRecursively(path: String) {
    File(path).deleteRecursively()
}

internal actual fun sha1Hex(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

internal actual fun listFileNames(dir: String): List<String> = File(dir).listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()

internal actual fun currentTimeMillis(): Long = System.currentTimeMillis()

internal actual fun touch(path: String, millis: Long) {
    File(path).setLastModified(millis)
}

internal actual fun totalBytes(dir: String): Long = File(dir).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

internal actual fun usableSpace(path: String): Long =
    generateSequence(File(path).absoluteFile) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace ?: 0L

internal actual fun lastModified(path: String): Long = File(path).lastModified()

internal actual fun listDirNames(dir: String): List<String> = File(dir).listFiles()?.filter { it.isDirectory }?.map { it.name }.orEmpty()

internal actual fun <T> synchronizedOn(lock: Any, block: () -> T): T = synchronized(lock, block)
