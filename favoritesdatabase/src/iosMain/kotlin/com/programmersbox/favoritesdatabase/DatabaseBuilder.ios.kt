package com.programmersbox.favoritesdatabase

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

actual class DatabaseBuilder {
    actual inline fun <reified T : RoomDatabase> build(name: String): RoomDatabase.Builder<T> {
        return getRoomDatabase(getDatabaseBuilder(name))
    }

    @OptIn(ExperimentalForeignApi::class)
    actual fun delete(name: String) {
        val fileManager = NSFileManager.defaultManager
        val left = databaseFiles(name)
            .map { documentDirectory() + "/$it" }
            .filterNot { !fileManager.fileExistsAtPath(it) || fileManager.removeItemAtPath(it, null) }
        check(left.isEmpty()) { "Could not delete $left" }
    }
}

inline fun <reified T : RoomDatabase> getDatabaseBuilder(
    name: String,
): RoomDatabase.Builder<T> {
    val dbFilePath = documentDirectory() + "/$name"
    return Room.databaseBuilder<T>(
        name = dbFilePath,
    ).setDriver(BundledSQLiteDriver())
}


@OptIn(ExperimentalForeignApi::class)
fun documentDirectory(): String {
    val documentDirectory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null,
    )
    return requireNotNull(documentDirectory?.path)
}