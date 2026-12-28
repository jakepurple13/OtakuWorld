package com.programmersbox.favoritesdatabase

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class DatabasePathTest {

    private val name = "history.db"

    @Test
    fun databaseIsInApplicationSupport() = runBlocking {
        val inApplicationSupport = "${directory(NSApplicationSupportDirectory)}/$name"
        val inDocuments = "${directory(NSDocumentDirectory)}/$name"
        // The simulator keeps files between runs, so start without any.
        listOf(inApplicationSupport, inDocuments).forEach { path ->
            databaseFiles(path).forEach { NSFileManager.defaultManager.removeItemAtPath(it, null) }
        }

        val database = HistoryDatabase.getInstance(DatabaseBuilder())
        try {
            database.historyDao().getAllHistorySync()

            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(inApplicationSupport), inApplicationSupport)
            assertFalse(NSFileManager.defaultManager.fileExistsAtPath(inDocuments), inDocuments)
        } finally {
            database.close()
        }

        DatabaseBuilder().delete(name)
        assertFalse(NSFileManager.defaultManager.fileExistsAtPath(inApplicationSupport), inApplicationSupport)
    }

    private fun directory(directory: NSSearchPathDirectory): String =
        NSSearchPathForDirectoriesInDomains(directory, NSUserDomainMask, true).first() as String
}
