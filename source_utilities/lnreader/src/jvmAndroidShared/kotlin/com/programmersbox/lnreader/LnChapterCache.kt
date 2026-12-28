package com.programmersbox.lnreader

import com.programmersbox.lnreader.repo.sha256Hex
import com.programmersbox.lnreader.runtime.LnChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** Room for the chapters of dozens of long novels. */
private const val MAX_CACHE_BYTES = 20L * 1024 * 1024

/**
 * The chapter pages that were fetched before, in one file per novel. When [dir] holds more than [maxBytes], the novels
 * that were saved the longest ago are dropped. Use one folder per plugin and one instance per folder.
 */
class LnChapterCache(private val dir: File, private val maxBytes: Long = MAX_CACHE_BYTES) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    /** The saved chapters by page. */
    suspend fun load(novelPath: String): Map<String, List<LnChapter>> = withContext(Dispatchers.IO) {
        lock.withLock { read(file(novelPath)) }
    }

    /** Also finishes when the caller is cancelled, because fetching the page again costs more. */
    suspend fun save(novelPath: String, page: String, chapters: List<LnChapter>): Unit = withContext(Dispatchers.IO + NonCancellable) {
        lock.withLock {
            val file = file(novelPath)
            try {
                file.writeAtomically(json.encodeToString(read(file) + (page to chapters)))
                deleteOldest()
            } catch (e: IOException) {
                println("LnChapterCache: could not write $file: ${e.message}")
                // The other pages would look up to date without this one.
                file.delete()
            }
        }
    }

    suspend fun clear(novelPath: String): Unit = withContext(Dispatchers.IO) {
        lock.withLock { Files.deleteIfExists(file(novelPath).toPath()) }
    }

    private fun file(novelPath: String) = File(dir, "${novelPath.sha256Hex()}.json")

    private fun read(file: File): Map<String, List<LnChapter>> = try {
        if (file.exists()) json.decodeFromString(file.readText()) else emptyMap()
    } catch (e: Exception) {
        println("LnChapterCache: could not read $file: ${e.message}")
        emptyMap()
    }

    private fun deleteOldest() {
        val files = dir.listFiles().orEmpty()
        var size = files.sumOf { it.length() }
        if (size <= maxBytes) return
        // The times are read once, because sorting fails when they change in between.
        files.map { it to it.lastModified() }.sortedBy { it.second }.forEach { (file, _) ->
            if (size <= maxBytes) return
            size -= file.length()
            file.delete()
        }
    }
}
