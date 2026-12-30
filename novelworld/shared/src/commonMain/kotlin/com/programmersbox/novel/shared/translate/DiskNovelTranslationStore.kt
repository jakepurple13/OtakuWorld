package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.translation.files.deleteRecursively
import com.programmersbox.kmpuiviews.translation.files.fileExists
import com.programmersbox.kmpuiviews.translation.files.lastModified
import com.programmersbox.kmpuiviews.translation.files.listDirNames
import com.programmersbox.kmpuiviews.translation.files.listFileNames
import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.kmpuiviews.translation.files.sha1Hex
import com.programmersbox.kmpuiviews.translation.files.totalBytes
import com.programmersbox.kmpuiviews.translation.files.touch
import com.programmersbox.kmpuiviews.translation.files.writeFileAtomically
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

private const val INDEX = "index.json"

/**
 * Saved translations in `<dir>/chapters/<sha1(itemUrl)>/<sha1(chapterUrl)>.<target>.json`, with an
 * `index.json` in each title's folder listing its complete chapters. Past [maxBytes] of chapter
 * files, the least recently loaded or saved go first.
 *
 * The folders are walked once, on first need; after that the sizes, their order and the indexes are
 * kept in memory, so a save only touches the files it changes.
 */
class DiskNovelTranslationStore(
    dir: String,
    private val maxBytes: Long = 100_000_000,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : NovelTranslationStore {
    private val root = "$dir/chapters"
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val indexSerializer = MapSerializer(String.serializer(), SetSerializer(String.serializer()))
    private val lock = Mutex()
    private val changes = MutableStateFlow(0)

    /** A chapter file, `<root>/<title>/<name>`. */
    private data class Key(val title: String, val name: String)

    /** Bytes of every chapter file, least recently used first; null until [files] walks the folders. */
    private var sizes: LinkedHashMap<Key, Long>? = null
    private var total = 0L
    private val indexes = mutableMapOf<String, Map<String, Set<String>>>()

    override suspend fun load(itemUrl: String, chapterUrl: String, target: String): SavedChapter? = locked {
        val key = key(itemUrl, chapterUrl, target)
        val chapter = read(path(key))
        if (chapter == null) {
            // A damaged or lost file isn't translated any more
            bestEffort { if (unindex(key, chapterUrl)) changed() }
        } else {
            touch(path(key))
            sizes?.let { files -> files.remove(key)?.let { files[key] = it } }
            // A process killed, or a write that failed, after the chapter's write left it unlisted
            if (chapter.complete) bestEffort { if (addToIndex(key, chapterUrl)) changed() }
        }
        chapter
    }

    override suspend fun save(chapter: SavedChapter) = locked {
        val files = files()
        val key = key(chapter.itemUrl, chapter.chapterUrl, chapter.target)
        val bytes = json.encodeToString(SavedChapter.serializer(), chapter).encodeToByteArray()
        try {
            // The index never lists more than is on disk: out before the write, in after it.
            if (!chapter.complete) unindex(key, chapter.chapterUrl)
            writeFileAtomically(path(key), bytes)
            total += bytes.size - (files.remove(key) ?: 0)
            files[key] = bytes.size.toLong()
            if (chapter.complete) addToIndex(key, chapter.chapterUrl)
            while (total > maxBytes) {
                val oldest = files.keys.first()
                // The one just written is last, so it is only first when nothing else is left
                if (oldest == key) break
                remove(oldest)
            }
        } finally {
            // A write that failed may have followed one that didn't
            changed()
        }
    }

    override suspend fun delete(itemUrl: String, chapterUrl: String, target: String) = locked {
        files()
        remove(key(itemUrl, chapterUrl, target), chapterUrl)
        changed()
    }

    override fun completeTargets(itemUrl: String): Flow<Map<String, Set<String>>> =
        changes.map { locked { index(sha1Hex(itemUrl)) } }.distinctUntilChanged()

    override val usage: Flow<StoreUsage> =
        changes.map {
            locked {
                // One file per target language, so a chapter may have several
                val chapters = files().keys.distinctBy { it.title to it.name.substringBefore('.') }.size
                StoreUsage(chapters, total)
            }
        }.distinctUntilChanged()

    override suspend fun clear() = locked {
        deleteRecursively(root)
        // Walked again on next need, so whatever couldn't be deleted is still counted
        sizes = null
        indexes.clear()
        changed()
    }

    /** All disk work: one at a time, on [io]. Nothing in [block] suspends, so cancelling can't stop it halfway. */
    private suspend fun <T> locked(block: () -> T): T = lock.withLock { withContext(io) { block() } }

    private fun changed() = changes.update { it + 1 }

    private fun key(itemUrl: String, chapterUrl: String, target: String) =
        Key(sha1Hex(itemUrl), "${sha1Hex(chapterUrl)}.$target.json")

    private fun path(key: Key) = "$root/${key.title}/${key.name}"

    private fun chapterNames(title: String) = listFileNames("$root/$title").filter { it != INDEX && it.endsWith(".json") }

    private fun read(path: String): SavedChapter? = runCatching {
        json.decodeFromString(SavedChapter.serializer(), readFileBytes(path)?.decodeToString() ?: return null)
    }.getOrNull()

    private fun files(): LinkedHashMap<Key, Long> = sizes ?: LinkedHashMap<Key, Long>().also { files ->
        val titles = listDirNames(root)
        // Left by a write that was cut short: never read, and not part of the total
        titles.forEach { title ->
            listFileNames("$root/$title").filter { it.endsWith(".tmp") }.forEach { deleteRecursively("$root/$title/$it") }
        }
        titles
            .flatMap { title -> chapterNames(title).map { Key(title, it) } }
            .sortedBy { lastModified(path(it)) }
            .forEach { files[it] = totalBytes(path(it)) }
        total = files.values.sum()
        sizes = files
    }

    private fun remove(key: Key, chapterUrl: String? = null) {
        unindex(key, chapterUrl)
        deleteRecursively(path(key))
        total -= sizes?.remove(key) ?: 0
    }

    /** The title's complete chapters, read once. A damaged or missing index is made again from its chapter files. */
    private fun index(title: String): Map<String, Set<String>> = indexes[title] ?: run {
        val saved = runCatching {
            readFileBytes("$root/$title/$INDEX")?.let { json.decodeFromString(indexSerializer, it.decodeToString()) }
        }.getOrNull()
        saved?.also { indexes[title] = it } ?: rebuild(title)
    }

    private fun rebuild(title: String): Map<String, Set<String>> {
        val names = chapterNames(title)
        val index = names.mapNotNull { read("$root/$title/$it") }
            .filter { it.complete }
            .groupBy({ it.chapterUrl }, { it.target })
            .mapValues { it.value.toSet() }
        // A title with nothing saved gets no folder
        indexes[title] = index
        // Read by the flows, which a failed write mustn't end: it is made again next time
        if (names.isNotEmpty() || fileExists("$root/$title/$INDEX")) bestEffort { writeIndex(title, index) }
        return index
    }

    private fun writeIndex(title: String, index: Map<String, Set<String>>) {
        writeFileAtomically("$root/$title/$INDEX", json.encodeToString(indexSerializer, index).encodeToByteArray())
        indexes[title] = index
    }

    private fun Key.target() = name.substringAfter('.').removeSuffix(".json")

    /** Lists [key]'s target under [chapterUrl] in the title's index; false when it already was. */
    private fun addToIndex(key: Key, chapterUrl: String): Boolean {
        val index = index(key.title)
        val targets = index[chapterUrl].orEmpty()
        if (key.target() in targets) return false
        writeIndex(key.title, index + (chapterUrl to targets + key.target()))
        return true
    }

    /**
     * Takes [key]'s target off its chapter in the title's index; false when it wasn't listed.
     * Without [chapterUrl] (trimming only has the file) every listed URL is hashed to find it.
     */
    private fun unindex(key: Key, chapterUrl: String?): Boolean {
        val index = index(key.title)
        val url = chapterUrl ?: key.name.substringBefore('.').let { hash -> index.keys.firstOrNull { sha1Hex(it) == hash } }
            ?: return false
        val targets = index[url] ?: return false
        if (key.target() !in targets) return false
        val left = targets - key.target()
        writeIndex(key.title, if (left.isEmpty()) index - url else index + (url to left))
        return true
    }

    private fun bestEffort(write: () -> Unit) {
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("novel translations: index not written: $e")
        }
    }
}
