package com.programmersbox.favoritesdatabase

import androidx.room3.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

fun <T : RoomDatabase> getRoomDatabase(
    builder: RoomDatabase.Builder<T>,
): RoomDatabase.Builder<T> {
    return builder.setQueryCoroutineContext(Dispatchers.IO)
}

fun <T : RoomDatabase> createDatabase(builder: RoomDatabase.Builder<T>) = getRoomDatabase(builder)

expect class DatabaseBuilder {
    inline fun <reified T : RoomDatabase> build(name: String): RoomDatabase.Builder<T>

    /** Deletes a closed database from the folder [build] creates it in. Throws if a file is left. */
    fun delete(name: String)
}

/** The exact files a database called [name] can leave behind. */
internal fun databaseFiles(name: String) = listOf("", "-wal", "-shm", "-journal", ".lck").map { name + it }
