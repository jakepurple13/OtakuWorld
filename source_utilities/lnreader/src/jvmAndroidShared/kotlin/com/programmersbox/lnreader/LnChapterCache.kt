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

/** Room for the chapters of dozens of long novels. */
private const val MAX_CACHE_BYTES = 20L * 1024 * 1024

/**
 * The chapter pages that were fetched before: `dir/<sha256(novel path)>/<page>.json`. [dir] holds at most [maxBytes].
 * For more room, the novels that were saved the longest ago are dropped. Use one folder per plugin and one instance per
 * folder. A problem with the files only costs the saved pages.
 */
class LnChapterCache internal constructor(
    private val dir: File,
    private val maxBytes: Long,
    private val rename: (from: File, to: File) -> Boolean,
) {
    constructor(dir: File, maxBytes: Long = MAX_CACHE_BYTES) : this(dir, maxBytes, File::renameTo)

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()

    // Both are only used under the lock.
    /** The bytes in [dir], or null before they were counted. */
    private var size: Long? = null
    /** Folders with outdated pages that could not be deleted. */
    private val outdated = mutableSetOf<File>()
    private var deleted = false

    /** The saved chapters by page. */
    suspend fun load(novelPath: String): Map<String, List<LnChapter>> = withContext(Dispatchers.IO) {
        lock.withLock {
            val folder = folder(novelPath)
            if (folder in outdated) delete(folder)
            if (folder in outdated) return@withLock emptyMap()
            folder.listFiles { file -> file.extension == "json" }.orEmpty()
                .mapNotNull { file -> read(file)?.let { file.nameWithoutExtension to it } }
                .toMap()
        }
    }

    /**
     * [page] is a number. Also finishes when the caller is cancelled, because fetching the page again costs more.
     */
    suspend fun save(novelPath: String, page: String, chapters: List<LnChapter>): Unit =
        withContext(Dispatchers.IO + NonCancellable) {
            require(page.toIntOrNull() != null) { "Not a page number: $page" }
            lock.withLock {
                val folder = folder(novelPath)
                if (deleted || folder in outdated) return@withLock
                val file = File(folder, "$page.json")
                val otherBytes = (size ?: dir.bytes()) - file.length()
                try {
                    file.writeAtomically(json.encodeToString(chapters))
                    size = otherBytes + file.length()
                    makeRoom(folder)
                    if (size!! > maxBytes) deletePage(file)
                } catch (e: IOException) {
                    println("LnChapterCache: could not write $file: ${e.message}")
                    size = null
                    // The other pages would make an old version of this one look up to date.
                    deletePage(file)
                }
            }
        }

    suspend fun clear(novelPath: String): Unit = withContext(Dispatchers.IO) {
        lock.withLock { delete(folder(novelPath)) }
    }

    /** Deletes [dir], and keeps a load that still runs from filling it again. */
    suspend fun deleteAll(): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            deleted = true
            if (!dir.deleteRecursively()) println("LnChapterCache: could not delete $dir")
        }
    }

    private fun folder(novelPath: String) = File(dir, novelPath.sha256Hex())

    private fun read(file: File): List<LnChapter>? = try {
        json.decodeFromString<List<LnChapter>>(file.readText())
    } catch (e: Exception) {
        println("LnChapterCache: could not read $file: ${e.message}")
        null
    }

    private fun deletePage(file: File) {
        val bytes = file.length()
        if (file.delete()) size = size?.minus(bytes) else if (file.exists()) outdated += file.parentFile
    }

    /** Deletes the novels that were saved the longest ago, but not the one in [current]. */
    private fun makeRoom(current: File) {
        if (size!! <= maxBytes) return
        // The times are read once, because sorting fails when they change in between.
        val oldestFirst = dir.listFiles().orEmpty().filter { it != current }.map { it to it.lastModified() }.sortedBy { it.second }
        for ((folder) in oldestFirst) {
            delete(folder)
            if (size!! <= maxBytes) return
        }
    }

    /** Renames the folder first, so that a deletion that is cut off cannot leave some of the pages. */
    private fun delete(folder: File) {
        if (!folder.exists()) {
            outdated -= folder
            return
        }
        val deleted = File(dir, "${folder.name.take(64)}.${System.nanoTime()}.deleted")
        if (!rename(folder, deleted)) {
            println("LnChapterCache: could not delete $folder")
            outdated += folder
            return
        }
        outdated -= folder
        val bytes = deleted.bytes()
        deleted.deleteRecursively()
        size = size?.minus(bytes - deleted.bytes())
    }

    private fun File.bytes(): Long = walk().filter { it.isFile }.sumOf { it.length() }
}
