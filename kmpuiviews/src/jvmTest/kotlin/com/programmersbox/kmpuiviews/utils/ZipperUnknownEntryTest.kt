package com.programmersbox.kmpuiviews.utils

import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.sharedtools.ProcessorResult
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import okio.BufferedSink
import okio.BufferedSource
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ZipperUnknownEntryTest {
    private val tempFile = File.createTempFile("zipper-unknown-entry", ".zip")

    @AfterTest
    fun cleanup() {
        tempFile.delete()
    }

    @Test
    fun `restoring a backup with recommendations json restores the rest without an error`() = runBlocking {
        ZipOutputStream(tempFile.outputStream()).use { zip ->
            listOf(
                "recommendations.json" to """[{"title":"a","description":"b","reason":"c","genre":[]}]""",
                "notes.json" to "notes",
            ).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.encodeToByteArray())
                zip.closeEntry()
            }
        }
        var restoredWith: String? = null
        val notes = object : BackupProcessor() {
            override val fileName = "notes.json"
            override suspend fun backup(sink: BufferedSink) = ProcessorResult(successCount = 0)
            override suspend fun restore(json: String, bufferedSource: BufferedSource): ProcessorResult {
                restoredWith = json
                return ProcessorResult(successCount = 1)
            }
        }

        val results = Zipper(listOf(notes))
            .readZip(PlatformFile(tempFile.absolutePath), setOf("recommendations.json", "notes.json")) { }

        assertEquals("notes", restoredWith)
        val result = results.single()
        assertEquals("notes.json", result.key)
        assertEquals(true, result.success)
        assertNull(result.error)
    }
}
