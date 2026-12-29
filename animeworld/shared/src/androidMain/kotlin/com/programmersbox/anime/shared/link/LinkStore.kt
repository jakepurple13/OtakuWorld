package com.programmersbox.anime.shared.link

import android.content.Context
import androidx.core.content.edit
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.dataStoreFile
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesFileSerializer
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.integration.android.AndroidKeystore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.security.KeyStore

// The backup rules of both apps leave out these two files
private const val FILE = "link.json"
private const val KEYSET_FILE = "link_keyset"

private const val KEYSET = "keyset"
private const val MASTER_KEY = "link_master_key"
private const val TEST_KEY = "link_test_key"

/**
 * The encrypted file with the secrets of the link. It is apart from the encrypted settings, because it stays on this
 * device: the master key never leaves it, so nobody else could open the file.
 */
class LinkStore(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    /** Whether something was saved. Asking makes no key. */
    val hasFile get() = context.dataStoreFile(FILE).exists()

    /** Fails if the key store doesn't work. The next use tries again. */
    val dataStore: DataStore<Preferences> by lazy(::open)

    private fun open(): DataStore<Preferences> {
        val file = context.dataStoreFile(FILE)
        val keyset = context.getSharedPreferences(KEYSET_FILE, Context.MODE_PRIVATE)
        if ((file.exists() || KEYSET in keyset) && isMasterKeyMissing()) {
            // They came from somewhere else and can never be opened again
            file.delete()
            keyset.edit(commit = true) { clear() }
        }
        val isNew = KEYSET !in keyset
        AeadConfig.register()
        val keys = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET, KEYSET_FILE)
            .withKeyTemplate(KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM))
            .withMasterKeyUri("android-keystore://$MASTER_KEY")
            .build()
        if (!keys.isUsingKeystore) {
            // Tink then keeps the new key without encryption
            if (isNew) keyset.edit(commit = true) { clear() }
            error("The key store doesn't work")
        }
        val aead = keys.keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        return DataStoreFactory.create(AeadSerializer(aead, PreferencesFileSerializer, FILE.encodeToByteArray()), scope = scope) { file }
    }

    /** Throws if the key store can't say. */
    private fun isMasterKeyMissing(): Boolean {
        // Newer versions of Android throw after an error. Its containsAlias would say no.
        fun isMissing(alias: String) = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias, null) == null
        if (!isMissing(MASTER_KEY)) return false
        // Up to Android 11 an error looks the same, so the answer only counts if the key store works
        AndroidKeystore.generateNewAes256GcmKey(TEST_KEY)
        check(!isMissing(TEST_KEY)) { "The key store doesn't work" }
        AndroidKeystore.deleteKey(TEST_KEY)
        return isMissing(MASTER_KEY)
    }
}
