package com.programmersbox.kmpuiviews.utils.backupproccesor

import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.test.runTest
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupSettingsProcessorTest {
    private val processor = BackupSettingsProcessor()

    @Test
    fun `the drive for downloads stays on its TV`() = runTest {
        createTestDataStoreHandling().tvDownloadDrive.set("ABCD-1234")
        assertFalse("ABCD-1234" in Buffer().also { processor.backup(it) }.readUtf8())
    }

    @Test
    fun `settings about model files stay on their device`() = runTest {
        val other = createTestDataStoreHandling()
        other.aiModel.set("Qwen3")
        other.aiOwnModelFile.set("theirs.litertlm")
        other.aiGemmaFilesDeleted.set(false)
        other.aiEnginePreference.set("Nano")
        val backup = Buffer().also { processor.backup(it) }.readUtf8()
        assertFalse("theirs.litertlm" in backup)

        val here = createTestDataStoreHandling()
        here.aiModel.set("Own")
        here.aiOwnModelFile.set("mine.litertlm")
        here.aiGemmaFilesDeleted.set(true)
        // Also from a backup that has them
        val withFiles = """{"stringSettings":{"aiModel":"Qwen3","aiOwnModelFile":"theirs.litertlm","aiEnginePreference":"Gemma"},
            "intSettings":{},"longSettings":{},"booleanSettings":{"aiGemmaFilesDeleted":false},"doubleSettings":{},"byteArraySettings":{}}"""
        for ((json, preference) in listOf(backup to "Nano", withFiles to "Gemma")) {
            processor.restore(json, Buffer())
            assertEquals("Own", here.aiModel.get())
            assertEquals("mine.litertlm", here.aiOwnModelFile.get())
            assertTrue(here.aiGemmaFilesDeleted.get())
            assertEquals(preference, here.aiEnginePreference.get())
        }
    }
}
