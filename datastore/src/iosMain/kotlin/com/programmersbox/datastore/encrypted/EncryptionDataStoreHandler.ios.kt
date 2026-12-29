package com.programmersbox.datastore.encrypted

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.programmersbox.datastore.IosPaths
import okio.Path.Companion.toPath

// DataStore allows one instance per file, so every factory shares this one. The file keeps the
// default iOS data protection.
private val encryptedDataStore by lazy {
    PreferenceDataStoreFactory.createWithPath(
        produceFile = { "${IosPaths.applicationSupport()}/encrypted.preferences_pb".toPath() },
    )
}

actual class EncryptedDataStoreFactory {
    actual fun create(): DataStore<Preferences> = encryptedDataStore
}
