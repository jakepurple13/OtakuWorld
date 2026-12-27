package com.programmersbox.kmpuiviews.utils

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.encrypted.EncryptedDataStoreFactory
import com.programmersbox.datastore.encrypted.EncryptedDataStoreHandling
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aimodel.ModelChoiceMigration
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.utils.backupproccesor.EncryptedBackupSettingsProcessor
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.sharedtools.ProcessorResult
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class BackupTest {
    private val encrypted = EncryptedDataStoreHandling(
        EncryptedDataStoreFactory(Files.createTempDirectory("backup").toString())
    )

    @Test
    fun `createBackup rethrows and logs on zipper failure`() = runBlocking {
        // Uses a real Zipper with no registered processors and a bogus path to force failure.
        val exceptionDao = FakeExceptionDao()
        val zipper = Zipper(backupProcessors = emptyList())
        val backup = Backup(exceptionDao, zipper, migration(createTestDataStoreHandling()), null)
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
        // Later than the settings
        val modelChoice = ModelChoiceMigration { dataStore.aiModel.set("after ${dataStore.dailyOverviewEngine.get()}") }
        val backup = Backup(FakeExceptionDao(), Zipper(backupProcessors = emptyList()), migration(dataStore), modelChoice)

        assertFailsWith<Exception> {
            backup.restoreBackup(PlatformFile("/nonexistent/path/backup.zip"), setOf("a.json")) { }
        }

        assertEquals("Automatic", dataStore.dailyOverviewEngine.get())
        assertEquals("after Automatic", dataStore.aiModel.get())
    }

    @Test
    fun `a cancelled restore still moves old ai settings`() = runBlocking {
        val dataStore = createTestDataStoreHandling()
        val apiKey = AiSettingsMigration.API_KEY
        val processor = object : BackupProcessor() {
            override val fileName = "a.json"
            override suspend fun backup(sink: BufferedSink) = ProcessorResult(successCount = 1)
            override suspend fun restore(json: String, bufferedSource: BufferedSource): ProcessorResult {
                // What an old backup writes back
                dataStore.dailyOverviewEngine.set("Template")
                encrypted.dataStore.edit { it[apiKey] = "secret" }
                return ProcessorResult(successCount = 1)
            }
        }
        val backup = Backup(FakeExceptionDao(), Zipper(backupProcessors = listOf(processor)), migration(dataStore), null)
        val file = PlatformFile(Files.createTempFile("backup", ".zip").toString())
        backup.createBackup(file, setOf("a.json")) { }

        launch {
            val restore = currentCoroutineContext().job
            backup.restoreBackup(file, setOf("a.json")) {
                restore.cancel()
                yield()
            }
        }.join()

        assertEquals("Automatic", dataStore.dailyOverviewEngine.get())
        assertNull(encrypted.dataStore.data.first()[apiKey])
    }

    @Test
    fun `encrypted settings of this device stay out of backups`() = runBlocking {
        val phones = stringPreferencesKey(DataStoreHandling.TV_LINKED_PHONES)
        val other = stringPreferencesKey("other")
        val processor = EncryptedBackupSettingsProcessor(encrypted)
        encrypted.dataStore.edit {
            it[phones] = "this TV's phones"
            it[other] = "from the backup"
        }

        val backup = Buffer().also { processor.backup(it) }.readUtf8()
        assertFalse("phones" in backup.lowercase())
        assertEquals(listOf("Preferences" to "1 entries"), processor.currentSummary().details)

        // Nor does a backup that has them anyway replace them
        encrypted.dataStore.edit { it.remove(other) }
        processor.restore(backup.replace("\"other\":", "\"${phones.name}\":\"another TV's\",\"other\":"), Buffer())
        assertEquals("this TV's phones", encrypted.dataStore.data.first()[phones])
        assertEquals("from the backup", encrypted.dataStore.data.first()[other])
    }

    private fun migration(dataStore: DataStoreHandling) = AiSettingsMigration(
        dataStore,
        { encrypted },
        DataStoreAiSettings(dataStore),
        AiNotices(dataStore),
    )
}
