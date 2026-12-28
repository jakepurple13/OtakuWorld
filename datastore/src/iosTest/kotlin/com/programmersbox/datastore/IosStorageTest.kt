package com.programmersbox.datastore

import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.encrypted.EncryptedDataStoreFactory
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private object IntSerializer : OkioSerializer<Int> {
    override val defaultValue: Int = 0
    override suspend fun readFrom(source: BufferedSource): Int = source.readInt()
    override suspend fun writeTo(t: Int, sink: BufferedSink) {
        sink.writeInt(t)
    }
}

class IosStorageTest {

    @Test
    fun twoProtoStoresUseTheirOwnFiles() = runBlocking {
        val directory = NSTemporaryDirectory() + NSUUID().UUIDString
        val first = createProtobuf(IntSerializer, "$directory/a.pb")
        val second = createProtobuf(IntSerializer, "$directory/b.pb")

        first.updateData { 1 }
        second.updateData { 2 }

        assertEquals(1, first.data.first())
        assertEquals(2, second.data.first())
        assertTrue(FileSystem.SYSTEM.exists("$directory/a.pb".toPath()))
        assertTrue(FileSystem.SYSTEM.exists("$directory/b.pb".toPath()))
    }

    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun applicationSupportExists() {
        val path = IosPaths.applicationSupport()

        assertTrue(path.endsWith("/Library/Application Support"), path)
        memScoped {
            val isDirectory = alloc<BooleanVar>()
            assertTrue(NSFileManager.defaultManager.fileExistsAtPath(path, isDirectory.ptr))
            assertTrue(isDirectory.value)
        }
    }

    @Test
    fun encryptedStoreIsNotTheMainStore(): Unit = runBlocking {
        val directory = NSTemporaryDirectory() + NSUUID().UUIDString
        DataStoreSettings { "$directory/$it" }
        val encrypted = EncryptedDataStoreFactory().create()
        val key = stringPreferencesKey("secret-${NSUUID().UUIDString}")

        try {
            encrypted.edit { it[key] = "value" }

            assertEquals("value", encrypted.data.first()[key])
            assertNull(otakuDataStore.data.first()[key])
            assertSame(encrypted, EncryptedDataStoreFactory().create())
            assertTrue(FileSystem.SYSTEM.exists("${IosPaths.applicationSupport()}/encrypted.preferences_pb".toPath()))
        } finally {
            // The simulator keeps files between runs.
            encrypted.edit { it.remove(key) }
        }
    }
}
