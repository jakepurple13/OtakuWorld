package com.programmersbox.manga.pagetranslate.models

/** Minimal file IO for [ModelStore]; actuals live in jvmAndroidMain. */
interface ByteSink {
    fun write(bytes: ByteArray, offset: Int, length: Int)
    fun close()
}

internal expect fun fileLength(path: String): Long
internal expect fun deleteFile(path: String)
internal expect fun makeDirs(path: String)
internal expect fun openSink(path: String): ByteSink
internal expect fun sha256Hex(path: String): String
internal expect fun moveAtomically(from: String, to: String)
