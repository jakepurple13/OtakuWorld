package com.programmersbox.anime.shared.link

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The key store of the phone, which Robolectric doesn't have. */
private object FakeKeyStore {
    val keys = HashMap<String, SecretKey>()
    var isBroken = false

    /** Android 9 to 11 don't tell errors from keys that aren't there. This many questions get such an answer. */
    var wrongAnswers = 0
    var canGenerate = true

    class Store : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? {
            if (isBroken) throw UnrecoverableKeyException("Try again later")
            return if (wrongAnswers > 0) null.also { wrongAnswers-- } else keys[alias]
        }

        // As in Android: errors look like a key that isn't there
        override fun engineContainsAlias(alias: String) = !isBroken && alias in keys
        override fun engineDeleteEntry(alias: String) {
            keys -= alias
        }

        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String, certificate: Certificate) = Unit
        override fun engineAliases(): Enumeration<String> = Collections.enumeration(keys.keys)
        override fun engineSize() = keys.size
        override fun engineIsKeyEntry(alias: String) = alias in keys
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificateAlias(certificate: Certificate): String? = null
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    }

    class Generator : KeyGeneratorSpi() {
        private lateinit var alias: String

        override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) {
            alias = (params as KeyGenParameterSpec).keystoreAlias
        }

        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(size: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey {
            if (isBroken || !canGenerate) throw ProviderException("Try again later")
            return KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { keys[alias] = it }
        }
    }

    @Suppress("DEPRECATION")
    class TestProvider : Provider("AndroidKeyStore", 1.0, "") {
        init {
            put("KeyStore.AndroidKeyStore", Store::class.java.name)
            put("KeyGenerator.AES", Generator::class.java.name)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LinkStoreTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val file = File(context.filesDir, "datastore/link.json")
    private val livingRoom = LinkedTv("living-room", "Living room", "the-token", "the-secret")

    @Before
    fun setUp() {
        FakeKeyStore.keys.clear()
        FakeKeyStore.isBroken = false
        FakeKeyStore.canGenerate = true
        FakeKeyStore.wrongAnswers = 0
        Security.removeProvider("AndroidKeyStore")
        Security.addProvider(FakeKeyStore.TestProvider())
    }

    @After
    fun tearDown() {
        scope.cancel()
        Security.removeProvider("AndroidKeyStore")
    }

    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** As after a restart of the app: DataStore allows a file only once. */
    private fun restart(): LinkedTvs = runBlocking {
        scope.coroutineContext.job.cancelAndJoin()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        LinkStore(context, scope).let { store -> LinkedTvs({ store.dataStore }, store::hasFile) }
    }

    @Test
    fun it_is_encrypted_with_a_key_of_its_own() = runBlocking {
        restart().add(livingRoom)
        assertEquals(setOf("link_master_key"), FakeKeyStore.keys.keys.toSet())
        assertTrue(file.exists())
        assertFalse("the-secret" in file.readBytes().decodeToString())
        assertFalse("living" in file.readBytes().decodeToString())
        assertEquals(listOf(livingRoom), restart().tvs.first())
    }

    // Most phones never link a TV
    @Test
    fun without_a_tv_there_is_no_key() = runBlocking {
        val tvs = restart()
        assertEquals(emptyList(), tvs.tvs.first())
        val isAsked = CompletableDeferred<Unit>()
        val linked = async(Dispatchers.IO) { tvs.tvs.onEach { isAsked.complete(Unit) }.first { it.isNotEmpty() } }
        isAsked.await()
        assertEquals(emptySet(), FakeKeyStore.keys.keys.toSet())
        assertFalse(file.exists())
        assertEquals(emptyMap(), context.getSharedPreferences("link_keyset", Context.MODE_PRIVATE).all.toMap())

        // Who waits hears of the first one
        tvs.add(livingRoom)
        assertEquals(listOf(livingRoom), linked.await())
        assertEquals(listOf(livingRoom), tvs.tvs.first())
        assertEquals(listOf(livingRoom), restart().tvs.first())
    }

    @Test
    fun without_its_key_it_starts_empty() = runBlocking {
        restart().add(livingRoom)
        val tvs = restart()
        FakeKeyStore.keys.clear()
        assertEquals(emptyList(), tvs.tvs.first())
        tvs.add(livingRoom)
        assertEquals(listOf(livingRoom), tvs.tvs.first())
    }

    @Test
    fun an_error_of_the_key_store_deletes_nothing() = runBlocking {
        restart().add(livingRoom)
        val tvs = restart()
        FakeKeyStore.isBroken = true
        assertFails { tvs.tvs.first() }
        FakeKeyStore.isBroken = false
        assertEquals(listOf(livingRoom), tvs.tvs.first())
    }

    @Test
    fun an_error_that_looks_like_a_missing_key_deletes_nothing() = runBlocking {
        restart().add(livingRoom)
        val key = FakeKeyStore.keys.toMap()
        // Whether new keys can be made or not
        for (canGenerate in listOf(false, true)) {
            val tvs = restart()
            FakeKeyStore.canGenerate = canGenerate
            FakeKeyStore.wrongAnswers = Int.MAX_VALUE
            assertFails { tvs.tvs.first() }
            FakeKeyStore.wrongAnswers = 0
            FakeKeyStore.canGenerate = true
            assertEquals(listOf(livingRoom), tvs.tvs.first())
        }
        // It works again right after the first question
        val tvs = restart()
        FakeKeyStore.wrongAnswers = 1
        assertEquals(listOf(livingRoom), tvs.tvs.first())
        assertEquals(key, FakeKeyStore.keys.toMap())
    }

    // Tink would then save the key as it is
    @Test
    fun without_a_key_store_nothing_is_saved() = runBlocking {
        FakeKeyStore.isBroken = true
        assertFails { restart().add(livingRoom) }
        assertFalse(file.exists())
        assertEquals(emptyMap(), context.getSharedPreferences("link_keyset", Context.MODE_PRIVATE).all.toMap())
        FakeKeyStore.isBroken = false
        restart().add(livingRoom)
    }
}
