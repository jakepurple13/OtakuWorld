package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.serialization.Serializable

@Serializable
data class SavedReleaseNotes(val markdown: String, val fetchedAtMillis: Long)

interface ReleaseNotesStore {
    suspend fun read(): SavedReleaseNotes?
    suspend fun write(saved: SavedReleaseNotes)
}

/** Name, version and channel of the running app, used to pick what to highlight. */
data class ReleaseNotesBuildInfo(val appName: String, val version: String, val isPrerelease: Boolean)

/** Keeps the saved copy in memory only. */
class InMemoryReleaseNotesStore : ReleaseNotesStore {
    private var saved: SavedReleaseNotes? = null
    override suspend fun read() = saved
    override suspend fun write(saved: SavedReleaseNotes) {
        this.saved = saved
    }
}
