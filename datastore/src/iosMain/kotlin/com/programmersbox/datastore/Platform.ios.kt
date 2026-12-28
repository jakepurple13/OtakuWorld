package com.programmersbox.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.okio.OkioSerializer
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

actual fun platform() = "iOS"

actual fun <T> getDataStore(
    serializer: OkioSerializer<T>,
    producePath: () -> Path,
): DataStore<T> = createDataStore(
    fileSystem = FileSystem.SYSTEM,
    producePath = producePath,
    serializer = serializer,
)

/** [fileName] is an absolute path, as on JVM. */
fun <T> createProtobuf(
    serializer: OkioSerializer<T>,
    fileName: String,
): DataStore<T> = getDataStore(
    serializer = serializer,
    producePath = { fileName.toPath() },
)
