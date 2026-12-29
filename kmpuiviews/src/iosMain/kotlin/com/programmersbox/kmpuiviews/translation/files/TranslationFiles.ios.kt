package com.programmersbox.kmpuiviews.translation.files

private fun unsupported(): Nothing = throw UnsupportedOperationException("Translation files are not supported on iOS")

actual fun readFileBytes(path: String): ByteArray? = unsupported()
actual fun writeFileAtomically(path: String, bytes: ByteArray): Unit = unsupported()
actual fun fileExists(path: String): Boolean = unsupported()
actual fun deleteRecursively(path: String): Unit = unsupported()
actual fun sha1Hex(text: String): String = unsupported()
actual fun listFileNames(dir: String): List<String> = unsupported()
actual fun currentTimeMillis(): Long = unsupported()
actual fun touch(path: String, millis: Long): Unit = unsupported()
actual fun totalBytes(dir: String): Long = unsupported()
actual fun usableSpace(path: String): Long = unsupported()
actual fun lastModified(path: String): Long = unsupported()
actual fun listDirNames(dir: String): List<String> = unsupported()
actual fun <T> synchronizedOn(lock: Any, block: () -> T): T = unsupported()
