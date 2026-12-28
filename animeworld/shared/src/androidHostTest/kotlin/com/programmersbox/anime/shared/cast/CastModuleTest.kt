package com.programmersbox.anime.shared.cast

import android.app.Application
import android.content.Context
import android.os.Looper
import com.programmersbox.anime.shared.link.FakeFinder
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.TestPreferences
import com.programmersbox.anime.shared.link.TestTv
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CastModuleTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val linked = LinkedTvs(TestPreferences().let { store -> { store } })
    private val finder = FakeFinder()
    private val tv = TestTv(scope)

    @After
    fun tearDown() {
        scope.cancel()
        tv.stop()
        stopKoin()
    }

    private inline fun <reified T : Any> nothing(): T =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    /** Lets the main thread work, which runs this test. */
    private fun waitUntil(condition: () -> Boolean) {
        val end = System.nanoTime() + 30_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
    }

    // One could otherwise stop what the other one plays
    @Test
    fun chromecast_and_the_tv_have_their_own_servers() {
        val dao = nothing<ItemDao>()
        val koin = koinApplication {
            modules(
                castModule { "127.0.0.1" },
                module {
                    single<Context> { app }
                    single<SubtitleSettingsRepository> { InMemorySubtitleSettingsRepository() }
                    single { TvLink(linked, finder, scope, { "Pixel 9" }, localAddress = { it }) }
                    single { FavoritesRepository(dao, SystemAlerter(dao, app, app.packageName), nothing<AuthManager>(), SourceRepository()) }
                },
            )
        }.koin
        val targets = koin.get<PlaybackTargets>()
        val ofChromecast = koin.get<CastMediaServer>()
        tv.start()
        runBlocking { linked.add(tv.linked) }
        finder.tvs.value = listOf(tv.open)
        koin.get<TvLink>().setForeground(true)
        targets.chooseTv(tv.id)
        waitUntil { targets.state.value.connection == CastConnection.Connected }

        val video = folder.newFile("Episode 1.mp4")
        val request = CastRequest("", "Episode 1", null, video.path, null, emptyMap(), emptyMap(), emptyList(), null, 0, localFile = video)
        val result = CoroutineScope(Dispatchers.Main).async { targets.cast(request) }
        waitUntil { result.isCompleted }
        assertEquals(CastResult.Started, runBlocking { result.await() })
        val sent = assertIs<Play>(runBlocking { tv.received.receive() }).request
        assertTrue(sent.url.startsWith("http://127.0.0.1:"))
        assertNull(ofChromecast.baseUrl)
        // The service runs for as long as the TV plays for this phone
        assertEquals(tv.name, shadowOf(app).nextStartedService.getStringExtra("device"))
        CastSessionService.starting = 0

        ofChromecast.start()
        targets.stop()
        assertNotNull(shadowOf(app).nextStoppedService)
        assertNotNull(ofChromecast.baseUrl)
        ofChromecast.stop()
    }
}
