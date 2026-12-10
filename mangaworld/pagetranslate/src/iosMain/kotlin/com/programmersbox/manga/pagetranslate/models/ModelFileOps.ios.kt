package com.programmersbox.manga.pagetranslate.models

private fun unsupported(): Nothing = throw UnsupportedOperationException("Page translation is not supported on iOS")

internal actual fun fileLength(path: String): Long = unsupported()
internal actual fun deleteFile(path: String): Unit = unsupported()
internal actual fun makeDirs(path: String): Unit = unsupported()
internal actual fun openSink(path: String): ByteSink = unsupported()
internal actual fun sha256Hex(path: String): String = unsupported()
internal actual fun moveAtomically(from: String, to: String): Unit = unsupported()
