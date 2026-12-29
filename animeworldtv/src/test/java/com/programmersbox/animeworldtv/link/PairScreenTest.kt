package com.programmersbox.animeworldtv.link

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What the code on screen says. Needs native graphics. */
internal fun ComposeTestRule.readInvite(): LinkInvite = LinkInvite.decode(readQrCode())!!

/** As [readInvite], for a code with anything else. */
internal fun ComposeTestRule.readQrCode(): String {
    runUntil { onAllNodesWithContentDescription("QR code").fetchSemanticsNodes().isNotEmpty() }
    val image = onNodeWithContentDescription("QR code").captureToImage().asAndroidBitmap()
    val pixels = IntArray(image.width * image.height).also { image.getPixels(it, 0, image.width, 0, 0, image.width, image.height) }
    // Looking for the code in a picture, zxing misses a few in a thousand
    val hints = mapOf(DecodeHintType.PURE_BARCODE to true)
    val source = RGBLuminanceSource(image.width, image.height, pixels)
    return try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (_: ReaderException) {
        // With the hint, it miscounts the modules of some sizes
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    }
}

/** With a real server on 127.0.0.1, and the phone's real side of the link. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch",
)
class PairScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Volatile
    private var isFull = false
    private val preferences = TestPreferences()
    private val store = object : DataStore<Preferences> {
        override val data = preferences.data
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            if (isFull) throw IOException("No space left") else preferences.updateData(transform)
    }
    private val phones = LinkedPhones { store }
    private val server = LinkServer(phones, "Living room")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val found = MutableStateFlow(emptyList<OpenTv>())
    private val link = TvLink(
        LinkedTvs(TestPreferences().let { store -> { store } }),
        object : TvFinder { override val open = found },
        scope, { "Pixel 9" }, localAddress = { it },
    )

    /** What the page called, in order. */
    private val calls = mutableListOf<String>()

    @After
    fun tearDown() {
        scope.cancel()
        server.stop()
    }

    private fun show(forSetup: Boolean = false) = compose.setContent {
        TvTheme { PairScreen({ calls += "remote" }, { calls += "linked" }, server, phones, forSetup) }
    }

    private fun pass(time: Duration) {
        compose.mainClock.advanceTimeBy(time.inWholeMilliseconds)
        compose.waitForIdle()
    }

    private fun assertFocused(text: String) = compose.onNode(hasText(text) and hasClickAction()).assertIsFocused()
    private fun has(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun hasCode() = compose.onAllNodesWithContentDescription("QR code").fetchSemanticsNodes().isNotEmpty()

    /** Pairing alone may take the phone 10 seconds. */
    private fun waitForLink(condition: () -> Boolean) = compose.waitUntil(30_000) {
        compose.waitForIdle()
        condition()
    }

    private fun read() = compose.readInvite()

    private fun pair(invite: LinkInvite): Deferred<Result<LinkedTv>> = scope.async { link.pair(invite) }

    @Test
    fun shows_a_code_and_how_to_scan_it() {
        server.start("127.0.0.1")
        show()
        val invite = read()
        assertEquals("127.0.0.1", invite.address)
        assertEquals(server.port, invite.port)
        assertEquals(server.tvId, invite.deviceId)
        compose.onNodeWithText("Scan with AnimeWorld on your phone").assertIsDisplayed()
        compose.onNodeWithText("Quick actions, then Scan QR code. Both devices must be on the same Wi-Fi.").assertIsDisplayed()
        assertFocused("Use remote instead")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("remote"), calls)
    }

    // Only then does the phone ask at once what to send
    @Test
    fun a_code_for_the_setup_says_so() {
        server.start("127.0.0.1")
        show(forSetup = true)
        assertTrue(read().forSetup)
        listOf("Extensions and repos", "Favorites, lists and notes", "Watch history and positions", "Your sync account")
            .forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        assertFocused("Use remote instead")
    }

    @Test
    fun any_other_code_only_links() {
        server.start("127.0.0.1")
        show()
        assertFalse(read().forSetup)
        assertTrue(!has("Your sync account"))
    }

    @Test
    fun the_code_is_renewed() {
        server.start("127.0.0.1")
        show()
        val first = read()
        pass(4.minutes + 40.seconds)
        assertEquals(first, read())
        // Before it runs out, or a phone could scan one that is about to
        pass(6.seconds)
        val second = read()
        assertNotEquals(first.code to first.secret, second.code to second.secret)
        assertFocused("Use remote instead")
        val linked = pair(second)
        waitForLink { linked.isCompleted }
        assertTrue(linked.getCompleted().isSuccess)
    }

    @Test
    fun no_network() {
        show()
        assertFocused("Use remote instead")
        pass(3.5.seconds)
        compose.onNodeWithText("Connect the TV to your network first.").assertIsDisplayed()
        assertTrue(!hasCode())
        // It moves only when the user does
        assertFocused("Use remote instead")
        compose.press(Key.DirectionLeft)
        assertFocused("Network settings")
        compose.press(Key.DirectionCenter)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)

        // Back from there, still without a network
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        compose.onNodeWithText("Connect the TV to your network first.").assertIsDisplayed()
        assertFocused("Network settings")

        server.start("127.0.0.1")
        assertEquals(server.port, read().port)
        assertFocused("Use remote instead")
    }

    @Test
    fun a_code_is_never_for_a_dead_port() {
        server.start("127.0.0.1")
        show()
        val first = read()
        server.stop()
        compose.runUntil { !hasCode() }
        assertTrue(!has("Connect the TV to your network first."))
        server.start("127.0.0.1")
        val second = read()
        assertEquals(server.port, second.port)
        assertNotEquals(first.secret, second.secret)
    }

    @Test
    fun coming_back_to_the_app_shows_a_new_code() {
        server.start("127.0.0.1")
        show()
        val first = read()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertNotEquals(first.secret, read().secret)
    }

    @Test
    fun a_linked_phone_moves_on() {
        server.start("127.0.0.1")
        show()
        pair(read())
        waitForLink { has("Linked with Pixel 9") }
        assertTrue(!hasCode())
        assertFocused("Continue")
        assertEquals(emptyList<String>(), calls)
        pass(3.5.seconds)
        assertEquals(listOf("linked"), calls)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("linked"), calls)
    }

    @Test
    fun a_phone_that_was_linked_before_changes_nothing() {
        server.start("127.0.0.1")
        val linked = pair(server.invite()!!)
        waitForLink { linked.isCompleted }
        show()
        val invite = read()
        found.value = listOf(OpenTv(server.tvId!!, "Living room", "127.0.0.1", server.port!!))
        link.setForeground(true)
        waitForLink { server.connected.value.isNotEmpty() }
        assertEquals(invite, read())
        assertEquals(emptyList<String>(), calls)
    }

    // The phone is told to scan the code that is on the TV now
    @Test
    fun a_code_that_was_used_in_vain_is_replaced() {
        server.start("127.0.0.1")
        show()
        val first = read()
        isFull = true
        val failed = pair(first)
        waitForLink { failed.isCompleted }
        assertTrue(failed.getCompleted().isFailure)
        isFull = false
        waitForLink { !server.hasInvite.value }
        pass(5.5.seconds)
        val second = read()
        assertNotEquals(first.secret, second.secret)
        pair(second)
        waitForLink { has("Linked with Pixel 9") }
    }

    @Test
    @Config(sdk = [37])
    fun asks_for_the_local_network() {
        server.start("127.0.0.1")
        show()
        assertTrue(!hasCode())
        assertTrue(!has("Android didn't allow it. Press again to open the settings."))
        assertFocused("Allow")
        compose.press(Key.DirectionCenter)
        // Refused for good, or closed with Back: Android doesn't say which
        compose.answer(isAllowed = false)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithText("Android didn't allow it. Press again to open the settings.").assertIsDisplayed()
        assertFocused("Allow")
        compose.press(Key.DirectionCenter)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
        assertFocused("Allow")

        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertEquals(server.port, read().port)
        assertFocused("Use remote instead")
    }

    @Test
    @Config(sdk = [37])
    fun shows_the_code_once_it_is_allowed() {
        server.start("127.0.0.1")
        show()
        compose.press(Key.DirectionCenter)
        compose.answer(isAllowed = true)
        assertEquals(server.port, read().port)
        assertFocused("Use remote instead")
    }
}

/** Answers the question for [permission] that is on screen. Null for one that was closed without an answer. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.answer(
    isAllowed: Boolean?,
    permission: String = Manifest.permission.ACCESS_LOCAL_NETWORK,
) {
    val question = shadowOf(activity).lastRequestedPermission
    assertEquals(listOf(permission), question.requestedPermissions.toList())
    // Android asks on a page of its own
    while (shadowOf(activity).peekNextStartedActivity() != null) shadowOf(activity).nextStartedActivity
    val result = if (isAllowed == true) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
    runOnUiThread {
        // Android does this too. It refuses a second question while the first is open.
        ReflectionHelpers.setField(Activity::class.java, activity, "mHasCurrentPermissionsRequest", false)
        if (isAllowed == null) {
            activity.onRequestPermissionsResult(question.requestCode, emptyArray(), intArrayOf())
        } else {
            activity.onRequestPermissionsResult(question.requestCode, question.requestedPermissions, intArrayOf(result))
        }
    }
    waitForIdle()
}
