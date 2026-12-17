package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class FileReleaseNotesStore(private val file: File) : ReleaseNotesStore {
    override suspend fun read(): SavedReleaseNotes? = withContext(Dispatchers.IO) {
        runCatching { Json.decodeFromString<SavedReleaseNotes>(file.readText()) }.getOrNull()
    }

    override suspend fun write(saved: SavedReleaseNotes) = withContext(Dispatchers.IO) {
        val dir = file.absoluteFile.parentFile
        dir?.mkdirs()
        // Unique temp name: the UI and the headless task process may write at the same time.
        val temp = File.createTempFile("release-notes", ".tmp", dir)
        try {
            temp.writeText(Json.encodeToString(saved))
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temp.delete()
        }
        Unit
    }
}
