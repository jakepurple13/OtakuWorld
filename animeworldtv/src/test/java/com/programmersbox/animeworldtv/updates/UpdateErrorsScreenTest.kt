package com.programmersbox.animeworldtv.updates

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.library.LibraryFixture
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.link.readQrCode
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.updatecheck.FailureKind
import com.programmersbox.kmpuiviews.domain.updatecheck.ItemFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.SourceFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.presentation.Screen
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A check of 42 favorites. */
internal fun report(vararg failures: ItemFailure) = UpdateCheckReport(
    startedAt = 1, finishedAt = 2, favoriteCount = 42, checkedCount = 5, updatedCount = 0,
    sourceFailures = failures.filter { it.sourceFailed }.distinctBy { it.source }
        .map { SourceFailure(it.source, it.kind, it.httpCode, it.detail) },
    itemFailures = failures.toList(),
)

internal fun failure(
    title: String,
    source: String = "hoshi",
    kind: FailureKind = FailureKind.TimedOut,
    httpCode: Int? = null,
    sourceFailed: Boolean = false,
) = ItemFailure("https://$source.example/$title", title, "", source, kind, httpCode, "", sourceFailed)

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class UpdateErrorsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val library by lazy { LibraryFixture(compose) }

    private fun control(text: String) = library.control(text)
    private fun assertFocused(text: String) = library.assertFocused(text)
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun waitForText(text: String) = library.waitFor(hasText(text))

    /** Four of 42 favorites failed: three from a source that is down, and one title of the other. */
    private val fourErrors = report(
        failure("Harbor"),
        failure("Ember", "kitsune", FailureKind.Http, 404, sourceFailed = true),
        failure("Lantern", "kitsune", FailureKind.Http, 404, sourceFailed = true),
        failure("Orchard", "kitsune", FailureKind.Http, 404, sourceFailed = true),
    )

    private fun show(report: UpdateCheckReport?) {
        library.install(library.hoshi, library.kitsune)
        library.lastReport.value = report
        library.show(TvDestination.Updates)
        compose.runOnIdle { library.navigation.navigate(Screen.UpdateCheckErrors) }
        compose.waitForIdle()
    }

    @Test
    fun errors_page() {
        show(fourErrors)
        library.waitForFocus("Retry")
        compose.onNodeWithText("38 of 42 favorites were checked").assertIsDisplayed()
        control("Kitsune TV").assert(hasText("HTTP 404, 3 titles"))
        control("Hoshi Stream").assert(hasText("No response after 15s, 1 title"))
        assertTrue(control("Kitsune TV").getBoundsInRoot().top < control("Hoshi Stream").getBoundsInRoot().top)

        compose.press(Key.DirectionDown)
        assertFocused("Kitsune TV")
        ok()
        assertFocused("Ember")
        control("Lantern").assert(hasText("Not checked: source failed"))
        control("Orchard").assertExists()
        compose.pressBack()
        assertFocused("Kitsune TV")

        compose.press(Key.DirectionDown)
        ok()
        control("Harbor").assert(hasText("No response after 15s"))
        ok()
        assertEquals(listOf("Harbor from Hoshi Stream"), library.opened)
        compose.pressBack()
        assertFocused("Hoshi Stream")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_errors_go_to_the_phone() {
        show(fourErrors)
        library.waitForFocus("Retry")
        compose.press(Key.DirectionRight)
        assertFocused("Send to phone")
        ok()
        assertFocused("Done")
        assertEquals(
            """
            38 of 42 favorites were checked
            Kitsune TV: HTTP 404
            - Ember
            - Lantern
            - Orchard
            Hoshi Stream
            - Harbor: No response after 15s
            """.trimIndent(),
            compose.readQrCode(),
        )
        // A check can solve them meanwhile
        library.lastReport.value = report()
        waitForText("Everything was checked")
        assertFocused("Done")
        compose.pressBack()
        assertFocused("Go back")

        library.lastReport.value = fourErrors
        library.waitForFocus("Retry")
        compose.press(Key.DirectionRight)
        ok()
        ok()
        assertFocused("Send to phone")
    }

    @Test
    fun retry_says_when_a_check_is_already_running() {
        show(fourErrors)
        library.waitForFocus("Retry")
        ok()
        waitForText("Checking 4 titles again")
        assertEquals(1, library.work.retries.get())

        library.work.manualCheck.value = TestWork.info("RUNNING")
        ok()
        waitForText("A check is already running")
        assertEquals(1, library.work.retries.get())
        assertFocused("Retry")
    }

    @Test
    fun a_retry_that_fixes_everything() {
        show(fourErrors)
        library.waitForFocus("Retry")
        library.lastReport.value = report(failure("Harbor"))
        waitForText("41 of 42 favorites were checked")
        control("Kitsune TV").assertDoesNotExist()
        assertFocused("Retry")

        library.lastReport.value = report()
        waitForText("Everything was checked")
        assertFocused("Go back")
        control("Retry").assertDoesNotExist()
        ok()
        assertEquals(TvDestination.Updates.key, library.navigation.backStack.last())
        assertFocused("Check now")
    }

    @Test
    fun everything_is_fixed_while_the_titles_are_listed() {
        show(fourErrors)
        library.waitForFocus("Retry")
        compose.press(Key.DirectionDown)
        ok()
        library.lastReport.value = report()
        waitForText("Everything was checked")
        assertFocused("Ember")
        compose.pressBack()
        assertFocused("Go back")
    }

    @Test
    fun a_source_that_works_again_leaves_the_focus_on_the_page() {
        show(fourErrors)
        library.waitForFocus("Retry")
        compose.press(Key.DirectionDown)
        assertFocused("Kitsune TV")
        library.lastReport.value = report(failure("Harbor"))
        library.waitForFocus("Hoshi Stream")
    }

    @Test
    fun a_check_that_stopped_early() {
        show(report().copy(stoppedEarly = "No space left"))
        library.waitForFocus("Go back")
        compose.onNodeWithText("The check stopped early").assertIsDisplayed()
        compose.onNodeWithText("No space left").assertIsDisplayed()

        library.lastReport.value = fourErrors.copy(stoppedEarly = "No space left")
        library.waitForFocus("Retry")
        compose.onNodeWithText("The check stopped early").assertIsDisplayed()
        control("Kitsune TV").assertExists()
    }

    @Test
    fun without_a_check() {
        show(null)
        library.waitForFocus("Go back")
        compose.onNodeWithText("Nothing was checked yet").assertIsDisplayed()
    }

    /** One that nothing is known about, beside one with a fixed text. */
    private val unknown = report(failure("Harbor"), failure("Ember", kind = FailureKind.Http, httpCode = 418))

    private fun openHoshi() {
        show(unknown)
        library.waitForFocus("Retry")
        compose.press(Key.DirectionDown)
        assertFocused("Hoshi Stream")
        ok()
        assertFocused("Harbor")
    }

    @Test
    fun a_model_explains_an_unknown_error() {
        val ai = TestAi(AiFeature.ExplainError to "The site is a teapot.")
        ai.gate = CompletableDeferred()
        library.aiText = ai
        openHoshi()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Explain the error")
        ok()
        waitForText("Writing…")
        ai.gate!!.complete(Unit)
        waitForText("The site is a teapot.")
        waitForText("Written by AI on this TV")
        assertEquals(1, ai.prompts.size)
        assertTrue("Hoshi Stream" in ai.prompts.single())
        compose.pressBack()
        assertFocused("Hoshi Stream")
    }

    @Test
    fun closing_the_panel_stops_the_explanation() {
        val ai = TestAi(AiFeature.ExplainError to "The site is a teapot.")
        ai.gate = CompletableDeferred()
        library.aiText = ai
        openHoshi()
        compose.press(Key.DirectionDown, times = 2)
        ok()
        compose.runUntil { ai.prompts.isNotEmpty() }
        compose.pressBack()
        compose.runUntil { ai.stopped.get() == 1 }

        ai.gate!!.complete(Unit)
        ok()
        compose.press(Key.DirectionDown, times = 2)
        ok()
        waitForText("The site is a teapot.")
        assertEquals(2, ai.prompts.size)
    }

    @Test
    fun known_errors_need_no_model() {
        library.aiText = TestAi()
        show(fourErrors)
        library.waitForFocus("Retry")
        compose.press(Key.DirectionDown)
        ok()
        compose.press(Key.DirectionDown, times = 4)
        assertFocused("Orchard")
    }

    @Test
    fun an_incognito_title_is_not_explained() {
        library.aiText = TestAi()
        library.hide("Ember")
        openHoshi()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Ember")
    }

    @Test
    fun an_unknown_error_without_a_model() {
        openHoshi()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Ember")
    }
}
