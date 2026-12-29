package com.programmersbox.favoritesdatabase

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.datastore.IosPaths
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager

actual class DatabaseBuilder {
    actual inline fun <reified T : RoomDatabase> build(name: String): RoomDatabase.Builder<T> {
        return getRoomDatabase(getDatabaseBuilder(name))
    }

    @OptIn(ExperimentalForeignApi::class)
    actual fun delete(name: String) {
        val fileManager = NSFileManager.defaultManager
        val left = databaseFiles(name)
            .map { databaseDirectory() + "/$it" }
            .filterNot { !fileManager.fileExistsAtPath(it) || fileManager.removeItemAtPath(it, null) }
        check(left.isEmpty()) { "Could not delete $left" }
    }
}

inline fun <reified T : RoomDatabase> getDatabaseBuilder(
    name: String,
): RoomDatabase.Builder<T> {
    val dbFilePath = databaseDirectory() + "/$name"
    return Room.databaseBuilder<T>(
        name = dbFilePath,
    ).setDriver(BundledSQLiteDriver())
}

fun databaseDirectory(): String = IosPaths.applicationSupport()
