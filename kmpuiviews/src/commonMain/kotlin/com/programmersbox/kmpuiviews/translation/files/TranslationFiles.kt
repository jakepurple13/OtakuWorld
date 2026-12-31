package com.programmersbox.kmpuiviews.translation.files

/**
 * Minimal file IO for the translation caches and prefs. Android and desktop share the actuals in
 * usesJvmMain. On iOS every helper throws [UnsupportedOperationException], so callers must first
 * check that translation is available.
 */
expect fun readFileBytes(path: String): ByteArray?
expect fun writeFileAtomically(path: String, bytes: ByteArray)
expect fun fileExists(path: String): Boolean
expect fun deleteRecursively(path: String)
expect fun sha1Hex(text: String): String

/** Names of the files directly in [dir]; empty when it does not exist. */
expect fun listFileNames(dir: String): List<String>

expect fun currentTimeMillis(): Long

/** Sets [path]'s last-modified time to [millis]. */
expect fun touch(path: String, millis: Long = currentTimeMillis())

/** Bytes of every file under [dir]; 0 when it does not exist. */
expect fun totalBytes(dir: String): Long

/** Free bytes on the volume holding [path] (its nearest existing parent). */
expect fun usableSpace(path: String): Long

/** [path]'s last-modified time; 0 when it does not exist. */
expect fun lastModified(path: String): Long

/** Names of the directories directly in [dir]; empty when it does not exist. */
expect fun listDirNames(dir: String): List<String>

/** Runs [block] holding [lock]'s monitor, so blocking writes from several threads happen one at a time. */
expect fun <T> synchronizedOn(lock: Any, block: () -> T): T
