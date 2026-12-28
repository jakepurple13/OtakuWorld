package com.programmersbox.animeworldtv.setup

import com.programmersbox.supabaseintegration.credentials.CredentialManager
import com.programmersbox.supabaseintegration.credentials.SupabaseCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.security.GeneralSecurityException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class SavedCredentialsTest {

    private val project = SupabaseCredentials("https://project.example", "hidden-key")

    /** Reads as the real one: a file that can't be decrypted throws at whoever asks. */
    private inner class Store : CredentialManager {
        @Volatile
        var isBroken = true
        private fun read() = if (isBroken) throw GeneralSecurityException("hidden-key") else project
        override fun hasCredentials() = flow { emit(read() == project) }
        override suspend fun getCredentials() = read()
        override suspend fun saveCredentials(credentials: SupabaseCredentials) {
            isBroken = false
        }

        override suspend fun clearCredentials() = Unit
    }

    // The app's sync asks for it on its own, where nobody would catch it
    @Test
    fun a_file_that_cannot_be_read_counts_as_none() = runBlocking(Dispatchers.Default) {
        withTimeout(30.seconds) {
            val credentials = credentialManager { Store() }
            assertEquals(false, credentials.hasCredentials().first())
            assertNull(credentials.getCredentials())
            assertTrue(ShadowLog.getLogs().any { "GeneralSecurityException" in it.msg })
            assertTrue(ShadowLog.getLogs().none { "hidden-key" in it.msg || it.throwable != null })
        }
    }

    // The one who asked first hears of it, as with the real one
    @Test
    fun saving_makes_it_good_again() = runBlocking(Dispatchers.Default) {
        withTimeout(30.seconds) {
            val credentials = credentialManager { Store() }
            val heard = AtomicInteger()
            credentials.hasCredentials().first {
                if (!it && heard.getAndIncrement() == 0) credentials.saveCredentials(project)
                it
            }
            assertEquals(project, credentials.getCredentials())
        }
    }
}
