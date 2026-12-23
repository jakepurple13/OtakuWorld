package com.programmersbox.kmpuiviews.utils

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeleteSavedRecommendationsTest {
    private val folder = Files.createTempDirectory("saved-recommendations").toFile()

    private val builder = DatabaseBuilder(
        object : AppDirs by AppDirs({ appName = "DeleteSavedRecommendationsTest"; appAuthor = "test" }) {
            override fun getUserDataDir(roaming: Boolean): String = folder.absolutePath
        }
    )

    @AfterTest
    fun cleanup() {
        folder.deleteRecursively()
    }

    @Test
    fun `deletes the recommendations database`() = runBlocking {
        val database = File(folder, "recommendations.db").apply { writeText("data") }

        deleteSavedRecommendations(builder)

        assertFalse(database.exists())
    }

    @Test
    fun `a failed delete does not throw`() = runBlocking {
        val locked = File(folder, "recommendations.db").apply { mkdir() }
        File(locked, "held").writeText("held")

        deleteSavedRecommendations(builder)

        assertTrue(locked.exists())
    }
}
