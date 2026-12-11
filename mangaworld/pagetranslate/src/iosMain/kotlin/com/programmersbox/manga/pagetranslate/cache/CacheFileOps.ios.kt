package com.programmersbox.manga.pagetranslate.cache

private fun unsupported(): Nothing = throw UnsupportedOperationException("Page translation is not supported on iOS")

internal actual fun readFileBytes(path: String): ByteArray? = unsupported()
internal actual fun writeFileAtomically(path: String, bytes: ByteArray): Unit = unsupported()
internal actual fun fileExists(path: String): Boolean = unsupported()
internal actual fun deleteRecursively(path: String): Unit = unsupported()
internal actual fun sha1Hex(text: String): String = unsupported()
internal actual fun listFileNames(dir: String): List<String> = unsupported()
internal actual fun currentTimeMillis(): Long = unsupported()
internal actual fun touch(path: String, millis: Long): Unit = unsupported()
internal actual fun totalBytes(dir: String): Long = unsupported()
internal actual fun usableSpace(path: String): Long = unsupported()
internal actual fun lastModified(path: String): Long = unsupported()
internal actual fun listDirNames(dir: String): List<String> = unsupported()
internal actual fun <T> synchronizedOn(lock: Any, block: () -> T): T = unsupported()
