package com.programmersbox.kmpuiviews.releasenotes

import com.programmersbox.datastore.IosPaths
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalForeignApi::class)
class FileReleaseNotesStoreTest {
    private val path = "${IosPaths.applicationSupport()}/release-notes-test.json"
    private val store = FileReleaseNotesStore(path)

    @AfterTest
    fun deleteFile() = FileSystem.SYSTEM.delete(path.toPath(), mustExist = false)

    @Test
    fun readsWhatWasWritten() = runTest {
        assertNull(store.read())

        store.write(SavedReleaseNotes("# 1.0 “first” ✓", 1))
        store.write(SavedReleaseNotes("# 2.0 “second” ✓", 2))

        assertEquals(SavedReleaseNotes("# 2.0 “second” ✓", 2), FileReleaseNotesStore(path).read())
    }

    @Test
    fun aDamagedFileIsNoSavedCopy() = runTest {
        FileSystem.SYSTEM.write(path.toPath()) { writeUtf8("{\"markdown\":") }

        assertNull(store.read())
    }
}
