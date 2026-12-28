package com.programmersbox.animeworldtv.player

import android.app.Application
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.SubtitleView
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.SubtitleOverlay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SubtitleOverlayTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** A player that only has subtitles. */
    private class Subtitles(text: String) {
        var cues = cues(text)
        val listeners = mutableListOf<Player.Listener>()
        val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { self, method, args ->
            when (method.name) {
                "getCurrentCues" -> cues
                "addListener" -> listeners.add(args[0] as Player.Listener).let { }
                "removeListener" -> listeners.remove(args[0] as Player.Listener).let { }
                "equals" -> self === args[0]
                "hashCode" -> System.identityHashCode(self)
                else -> error(method.name)
            }
        } as Player

        fun show(text: String) {
            cues = cues(text)
            listeners.toList().forEach { it.onCues(cues) }
        }
    }

    private val settings = InMemorySubtitleSettingsRepository()
    private var player by mutableStateOf<Player?>(null)

    private fun start(first: Player) {
        player = first
        compose.setContent { player?.let { SubtitleOverlay(it, settings) } }
        compose.waitForIdle()
    }

    private fun view(): SubtitleView = compose.activity.window.decorView.find()!!

    private fun View.find(): SubtitleView? = this as? SubtitleView
        ?: (this as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { group.getChildAt(it).find() } }

    /** SubtitleView has no getters. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> read(field: String): T =
        SubtitleView::class.java.getDeclaredField(field).apply { isAccessible = true }.get(view()) as T

    private fun shown() = read<List<Cue>>("cues").map { it.text.toString() }

    @Test
    fun shows_the_cues_of_the_current_player() {
        val first = Subtitles("one")
        val second = Subtitles("three")
        start(first.player)
        assertEquals(listOf("one"), shown())

        compose.runOnIdle { first.show("two") }
        assertEquals(listOf("two"), shown())

        player = second.player
        compose.waitForIdle()
        assertEquals(listOf("three"), shown())
        assertEquals(0, first.listeners.size)

        player = null
        compose.waitForIdle()
        assertEquals(0, second.listeners.size)
    }

    @Test
    fun cues_pinned_to_the_bottom_follow_the_raise_setting() {
        start(Subtitles("one").player)
        assertEquals(Cue.DIMEN_UNSET, read<List<Cue>>("cues").single().line)

        runBlocking { settings.update { it.copy(raisePercent = 20) } }
        compose.waitForIdle()
        assertEquals(0.2f, read<Float>("bottomPaddingFraction"))
    }

    private companion object {
        fun cues(text: String) = CueGroup(
            listOf(
                Cue.Builder().setText(text)
                    .setLine(0.95f, Cue.LINE_TYPE_FRACTION)
                    .setLineAnchor(Cue.ANCHOR_TYPE_END)
                    .build()
            ),
            0,
        )
    }
}
