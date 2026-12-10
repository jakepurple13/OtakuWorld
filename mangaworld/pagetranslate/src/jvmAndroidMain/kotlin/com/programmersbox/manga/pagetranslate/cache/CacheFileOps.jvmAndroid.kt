package com.programmersbox.manga.pagetranslate.cache

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal actual fun readFileBytes(path: String): ByteArray? =
    runCatching { File(path).takeIf { it.isFile }?.readBytes() }.getOrNull()

internal actual fun writeFileAtomically(path: String, bytes: ByteArray) {
    val target = File(path)
    target.parentFile?.mkdirs()
    val tmp = File("$path.tmp")
    tmp.writeBytes(bytes)
    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal actual fun fileExists(path: String): Boolean = File(path).isFile

internal actual fun deleteRecursively(path: String) {
    File(path).deleteRecursively()
}

internal actual fun sha1Hex(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
