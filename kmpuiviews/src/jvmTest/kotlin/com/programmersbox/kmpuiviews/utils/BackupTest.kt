package com.programmersbox.kmpuiviews.utils

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.encrypted.EncryptedDataStoreFactory
import com.programmersbox.datastore.encrypted.EncryptedDataStoreHandling
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BackupTest {

    @Test
    fun `createBackup rethrows and logs on zipper failure`() = runBlocking {
        // Uses a real Zipper with no registered processors and a bogus path to force failure.
        val exceptionDao = FakeExceptionDao()
        val zipper = Zipper(backupProcessors = emptyList())
        val backup = Backup(exceptionDao, zipper, migration(createTestDataStoreHandling()))
        val badFile = PlatformFile("/nonexistent/path/backup.zip")

        assertFailsWith<Exception> {
            backup.createBackup(badFile, setOf("a.json")) { }
        }
        assertEquals(1, exceptionDao.insertedExceptions.size)
    }

    @Test
    fun `restoreBackup moves old ai settings, even when the restore fails`() = runBlocking {
        val dataStore = createTestDataStoreHandling()
        dataStore.dailyOverviewEngine.set("Template")
        val backup = Backup(FakeExceptionDao(), Zipper(backupProcessors = emptyList()), migration(dataStore))

        assertFailsWith<Exception> {
            backup.restoreBackup(PlatformFile("/nonexistent/path/backup.zip"), setOf("a.json")) { }
        }

        assertEquals("Automatic", dataStore.dailyOverviewEngine.get())
    }

    private fun migration(dataStore: DataStoreHandling) = AiSettingsMigration(
        dataStore,
        EncryptedDataStoreHandling(EncryptedDataStoreFactory(Files.createTempDirectory("backup").toString())),
        DataStoreAiSettings(dataStore),
        AiNotices(dataStore),
    )
}
