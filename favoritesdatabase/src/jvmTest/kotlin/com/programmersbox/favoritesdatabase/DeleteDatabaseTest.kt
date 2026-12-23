package com.programmersbox.favoritesdatabase

import ca.gosyer.appdirs.AppDirs
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DeleteDatabaseTest {
    private val folder = Files.createTempDirectory("delete-database").toFile()

    private val builder = DatabaseBuilder(
        object : AppDirs by AppDirs({ appName = "DeleteDatabaseTest"; appAuthor = "test" }) {
            override fun getUserDataDir(roaming: Boolean): String = folder.absolutePath
        }
    )

    @AfterTest
    fun cleanup() {
        folder.deleteRecursively()
    }

    private fun create(vararg names: String) = names.forEach { File(folder, it).writeText(it) }

    private fun remaining() = folder.list().orEmpty().toSet()

    @Test
    fun `delete removes the database and its side files`() {
        val neighbors = arrayOf(
            "recommendations.db.bak",
            "recommendations.db-wal.bak",
            "old-recommendations.db",
            "recommendations",
            "favorites.db",
            "favorites.db-wal",
        )
        create(*neighbors)
        create(
            "recommendations.db",
            "recommendations.db-wal",
            "recommendations.db-shm",
            "recommendations.db-journal",
            "recommendations.db.lck",
        )

        builder.delete("recommendations.db")

        assertEquals(neighbors.toSet(), remaining())
    }

    @Test
    fun `delete of a missing database does nothing`() {
        create("favorites.db")

        builder.delete("recommendations.db")

        assertEquals(setOf("favorites.db"), remaining())
    }

    @Test
    fun `a file that cannot be deleted is reported after the others are removed`() {
        // A folder with something in it cannot be deleted
        File(folder, "recommendations.db-wal").mkdir()
        File(folder, "recommendations.db-wal/held").writeText("held")
        create("recommendations.db", "recommendations.db-shm")

        assertFailsWith<IllegalStateException> { builder.delete("recommendations.db") }

        assertEquals(setOf("recommendations.db-wal"), remaining())
    }
}
