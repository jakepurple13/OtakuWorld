package com.programmersbox.animeworldtv

import androidx.test.core.app.ApplicationProvider
import com.programmersbox.jsextensionloader.JsExtensionImporter
import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.android.get
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The process that WorkManager starts: the real application, and no activity. The phone apps start the same way. */
@RunWith(RobolectricTestRunner::class)
@Config(application = AnimeWorldTV::class, sdk = [34])
class ProcessStartTest {

    @After
    fun close() = stopKoin()

    @Test
    fun saved_scripts_are_loaded_without_an_activity() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<AnimeWorldTV>()

        withTimeout(10_000) {
            app.get<JsExtensionImporter>().hasLoadedInstalled.first { it }
            // Still runs in the background otherwise, and Koin is about to stop
            app.get<SourceRepository>().hasLoaded.first { it }
        }
        assertEquals(emptySet<String>(), app.get<JsExtensionImporter>().importedIds.value)
    }
}
