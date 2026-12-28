package com.programmersbox.animeworldtv.setup

import android.app.Application
import android.content.Context
import androidx.startup.AppInitializer
import androidx.startup.Initializer
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.programmersbox.animeworldtv.AnimeWorldTV
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** With all that the app does by itself when it starts. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NewTvTest {

    @Before
    fun start() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        // Both come before the app on a device
        val initializer = Class.forName("dev.jordond.connectivity.tools.ContextProviderInitializer")
        @Suppress("UNCHECKED_CAST")
        AppInitializer.getInstance(context).initializeComponent(initializer as Class<Initializer<Any>>)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val app = AnimeWorldTV()
        ReflectionHelpers.callInstanceMethod<Unit>(Application::class.java, app, "attach", ClassParameter.from(Context::class.java, context))
        app.onCreate()
    }

    @After
    fun stop() = stopKoin()

    // One test, because the app keeps its files open
    @Test
    fun what_the_app_makes_itself_is_not_use() = runBlocking(Dispatchers.Default) {
        withTimeout(60.seconds) {
            val koin = GlobalContext.get()
            val use = koin.get<TvUse>()
            // Whether or not the list is there yet
            assertFalse(use.isUsed())
            while (koin.get<ListDao>().getAllCustomListItemsSync().isEmpty()) delay(1.milliseconds)
            assertEquals(listOf("For Later"), koin.get<ListDao>().getAllCustomListItemsSync().map { it.name })
            assertFalse(use.isUsed())

            val lists = koin.get<ListRepository>()
            lists.addToList(AppConfig.forLaterUuid!!, "Harbor", "", "https://hoshi.example/harbor", "", "hoshi")
            assertTrue(use.isUsed())
            lists.removeItem(koin.get<ListDao>().getAllCustomListInfoSync().single())
            assertFalse(use.isUsed())
            // Empty too, but somebody made it
            lists.create("Rainy days")
            assertTrue(use.isUsed())
        }
    }
}
