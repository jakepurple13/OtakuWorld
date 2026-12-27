package com.programmersbox.anime.shared.cast

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.programmersbox.anime.shared.link.LinkedTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.bind
import org.koin.dsl.module
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** What a page of the casting needs: an activity, and Koin with a Chromecast that isn't there and a [tv]. */
internal class CastUiRule {
    /** Does nothing by itself but connect. */
    open class FakePlayer(start: CastConnection) : RemotePlayer {
        override val state = MutableStateFlow(CastUiState(start))
        override val playbackErrors = MutableSharedFlow<String>()
        val calls = mutableListOf<String>()
        override suspend fun cast(request: CastRequest) = CastResult.Started
        override fun togglePlay() = add("togglePlay")
        override fun seekBy(deltaMs: Long) = add("seekBy $deltaMs")
        override fun seekTo(ms: Long) = add("seekTo $ms")
        override fun selectTrack(id: Long?) = add("selectTrack $id")
        override fun setVolume(v: Float) = add("setVolume")
        override fun stop() = add("stop")
        private fun add(call: String) {
            calls += call
        }
    }

    class FakeTv : FakePlayer(CastConnection.Disconnected), TvTarget {
        override val openTvs = MutableStateFlow(emptyList<LinkedTv>())
        override val knownTvs = MutableStateFlow(emptyList<LinkedTv>())
        val chosen = mutableListOf<String>()
        override fun choose(deviceId: String) {
            chosen += deviceId
            state.value = CastUiState(CastConnection.Connecting, "A TV")
        }
    }

    val chromecast = FakePlayer(CastConnection.NoDevices)
    val tv = FakeTv()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    val targets = PlaybackTargets(chromecast, tv, scope)
    val compose = createAndroidComposeRule<ComponentActivity>()

    val chain: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            // The manifest of a library has none
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
            startKoin { modules(module { single { targets } bind RemotePlayer::class }) }
        }

        override fun after() {
            stopKoin()
            scope.cancel()
        }
    }).around(compose)
}
