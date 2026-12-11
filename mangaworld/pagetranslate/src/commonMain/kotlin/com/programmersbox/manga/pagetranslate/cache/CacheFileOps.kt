package com.programmersbox.manga.pagetranslate.cache

/** Minimal file IO for [PageCache] and [TitlePrefs]; actuals live in jvmAndroidMain. */
internal expect fun readFileBytes(path: String): ByteArray?
internal expect fun writeFileAtomically(path: String, bytes: ByteArray)
internal expect fun fileExists(path: String): Boolean
internal expect fun deleteRecursively(path: String)
internal expect fun sha1Hex(text: String): String

/** Names of the files directly in [dir]; empty when it does not exist. */
internal expect fun listFileNames(dir: String): List<String>

internal expect fun currentTimeMillis(): Long

/** Sets [path]'s last-modified time to [millis]. */
internal expect fun touch(path: String, millis: Long = currentTimeMillis())

/** Bytes of every file under [dir]; 0 when it does not exist. */
internal expect fun totalBytes(dir: String): Long

/** Free bytes on the volume holding [path] (its nearest existing parent). */
internal expect fun usableSpace(path: String): Long

/** [path]'s last-modified time; 0 when it does not exist. */
internal expect fun lastModified(path: String): Long

/** Names of the directories directly in [dir]; empty when it does not exist. */
internal expect fun listDirNames(dir: String): List<String>

/** Runs [block] holding [lock]'s monitor, so blocking writes from several threads happen one at a time. */
internal expect fun <T> synchronizedOn(lock: Any, block: () -> T): T
