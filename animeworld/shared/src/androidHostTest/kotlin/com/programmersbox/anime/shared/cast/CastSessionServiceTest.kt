package com.programmersbox.anime.shared.cast

import android.app.Application
import android.content.Intent
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CastSessionServiceTest {
    private val app = RuntimeEnvironment.getApplication()
    private val service: ServiceController<CastSessionService> = Robolectric.buildService(CastSessionService::class.java)
    private val chromecast = "chromecast"
    private val tv = "tv"

    @Before
    fun setUp() {
        // Other tests start it too, and nobody delivers those
        CastSessionService.starting = 0
        startKoin { modules(module { single { NotificationLogo(android.R.drawable.ic_media_play) } }) }
    }

    @After
    fun tearDown() {
        // What a test left behind would be there in the next one
        listOf(chromecast, tv).forEach { CastSessionService.stop(app, it) }
        stopKoin()
    }

    /** Android answers a start some time later. */
    private fun deliver(): Intent = assertNotNull(shadowOf(app).nextStartedService).also { service.get().onStartCommand(it, 0, 1) }

    private fun title() = shadowOf(service.get()).lastForegroundNotification?.extras?.getCharSequence("android.title")?.toString()

    @Test
    fun a_late_end_does_not_stop_the_other_one() {
        for ((first, second) in listOf(chromecast to tv, tv to chromecast)) {
            CastSessionService.start(app, "Bedroom", first)
            deliver()
            CastSessionService.start(app, "Living room", second)
            deliver()
            assertEquals("Casting to Living room", title())
            CastSessionService.stop(app, first)
            assertNull(shadowOf(app).nextStoppedService)
            CastSessionService.stop(app, second)
            assertNotNull(shadowOf(app).nextStoppedService)
        }
    }

    // Android ends the app when a service is stopped that has yet to show its notification
    @Test
    fun an_end_before_it_has_begun() {
        CastSessionService.start(app, "Living room", tv)
        CastSessionService.stop(app, tv)
        assertNull(shadowOf(app).nextStoppedService)
        deliver()
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }

    @Test
    fun a_new_start_after_such_an_end() {
        CastSessionService.start(app, "Living room", tv)
        CastSessionService.stop(app, tv)
        CastSessionService.start(app, "Living room", tv)
        deliver()
        deliver()
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        CastSessionService.stop(app, tv)
        assertNotNull(shadowOf(app).nextStoppedService)
    }
}
