package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class FileReleaseNotesStore(private val file: File) : ReleaseNotesStore {
    override suspend fun read(): SavedReleaseNotes? = withContext(Dispatchers.IO) {
        runCatching { Json.decodeFromString<SavedReleaseNotes>(file.readText()) }.getOrNull()
    }

    override suspend fun write(saved: SavedReleaseNotes) = withContext(Dispatchers.IO) {
        file.absoluteFile.parentFile?.mkdirs()
        val temp = File(file.absolutePath + ".tmp")
        temp.writeText(Json.encodeToString(saved))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        Unit
    }
}
