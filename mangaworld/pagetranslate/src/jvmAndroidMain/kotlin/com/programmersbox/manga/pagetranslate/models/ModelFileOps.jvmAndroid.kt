package com.programmersbox.manga.pagetranslate.models

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal actual fun fileLength(path: String): Long = File(path).let { if (it.isFile) it.length() else -1L }

internal actual fun deleteFile(path: String) {
    File(path).delete()
}

internal actual fun makeDirs(path: String) {
    File(path).mkdirs()
}

internal actual fun openSink(path: String): ByteSink {
    val out = FileOutputStream(path)
    return object : ByteSink {
        override fun write(bytes: ByteArray, offset: Int, length: Int) = out.write(bytes, offset, length)
        override fun close() = out.close()
    }
}

internal actual fun sha256Hex(path: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    File(path).inputStream().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            digest.update(buf, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal actual fun moveAtomically(from: String, to: String) {
    Files.move(
        File(from).toPath(), File(to).toPath(),
        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
    )
}
