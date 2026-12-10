package com.programmersbox.manga.pagetranslate.cache

/** Minimal file IO for [PageCache] and [TitlePrefs]; actuals live in jvmAndroidMain. */
internal expect fun readFileBytes(path: String): ByteArray?
internal expect fun writeFileAtomically(path: String, bytes: ByteArray)
internal expect fun fileExists(path: String): Boolean
internal expect fun deleteRecursively(path: String)
internal expect fun sha1Hex(text: String): String

/** Names of the files directly in [dir]; empty when it does not exist. */
internal expect fun listFileNames(dir: String): List<String>
