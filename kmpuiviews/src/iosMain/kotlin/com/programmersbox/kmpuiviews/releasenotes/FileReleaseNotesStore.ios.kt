package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

/** Keeps the saved copy in the file at [path], whose folder has to exist. */
@OptIn(ExperimentalForeignApi::class)
class FileReleaseNotesStore(private val path: String) : ReleaseNotesStore {
    // A missing or damaged copy is downloaded again.
    override suspend fun read(): SavedReleaseNotes? = withContext(Dispatchers.IO) {
        val text = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null) ?: return@withContext null
        try {
            Json.decodeFromString<SavedReleaseNotes>(text)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override suspend fun write(saved: SavedReleaseNotes) = withContext(Dispatchers.IO) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        val text = Json.encodeToString(saved) as NSString
        check(text.writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)) {
            "Couldn't save the release notes"
        }
    }
}
