package com.programmersbox.lnreader

import com.programmersbox.lnreader.runtime.LnStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Room for one plugin's values, as much as a browser gives a site. */
private const val MAX_STORAGE_LENGTH = 5_000_000

/**
 * Keeps the values in memory and writes them to [file] in the background, because a plugin can save thousands of
 * values at once and its thread must not wait for each write. Use one instance per file.
 */
internal class LnFileStorage(private val file: File) : LnStorage {
    private val scope = CoroutineScope(Dispatchers.IO)

    // These change only under the lock.
    private val lock = Any()
    private var length = 0
    private val values by lazy(lock) {
        read().toMutableMap().also { values -> length = values.entries.sumOf { it.key.length + it.value.length } }
    }
    private var changed = false
    private var writing = false

    /** Held while the file is written or deleted. */
    private val fileLock = Any()
    private var deleted = false

    override fun get(key: String): String? = synchronized(lock) { values[key] }

    override fun set(key: String, value: String) = synchronized(lock) {
        val old = values[key]
        val newLength = length + value.length - (old?.length ?: -key.length)
        if (newLength > MAX_STORAGE_LENGTH) throw IOException("The plugin's storage is full")
        values[key] = value
        length = newLength
        saveLater()
    }

    override fun remove(key: String): Unit = synchronized(lock) {
        val old = values.remove(key) ?: return
        length -= key.length + old.length
        saveLater()
    }

    override fun keys(): List<String> = synchronized(lock) { values.keys.toList() }

    override fun flush() = write()

    /** Deletes the file, and keeps a plugin that still runs from writing it again. */
    fun delete() = synchronized(fileLock) {
        deleted = true
        file.delete()
    }

    private fun saveLater() {
        changed = true
        if (writing) return
        writing = true
        scope.launch {
            while (true) {
                synchronized(lock) {
                    if (!changed) {
                        writing = false
                        return@launch
                    }
                    changed = false
                }
                try {
                    write()
                } catch (e: IOException) {
                    println("LnFileStorage: could not write $file: ${e.message}")
                }
            }
        }
    }

    /** Writes the values of this moment, so that the last write has the newest ones. */
    private fun write() = synchronized(fileLock) {
        if (!deleted) file.writeAtomically(Json.encodeToString(synchronized(lock) { values.toMap() }))
    }

    private fun read(): Map<String, String> = try {
        if (file.exists()) Json.decodeFromString(file.readText()) else emptyMap()
    } catch (e: Exception) {
        println("LnFileStorage: could not read $file: ${e.message}")
        emptyMap()
    }
}

/** Replaces the file in one step. Only one thread may write a file at a time. */
internal fun File.writeAtomically(text: String) {
    val temp = File("$path.tmp")
    temp.parentFile?.mkdirs()
    try {
        temp.writeText(text)
        Files.move(temp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temp.delete()
    }
}
