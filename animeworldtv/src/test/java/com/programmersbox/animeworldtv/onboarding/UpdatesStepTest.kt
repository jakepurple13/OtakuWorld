package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.textsOf
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.allowNotifications
import com.programmersbox.animeworldtv.ui.answerNotifications
import com.programmersbox.animeworldtv.ui.askedForNotifications
import com.programmersbox.animeworldtv.ui.whileAway
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.MediaCheckerSettings
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val CHECK = "Check for new episodes"
private const val INTERVAL = "How often"
private const val NOTIFY = "Show notifications"

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class UpdatesStepTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)
    private val navigation = Navigation3Actions(TvHome)
    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = stored
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also { stored.value = it }
        }
    )
    private val reports = object : UpdateCheckReportStore {
        override val report = MutableStateFlow<UpdateCheckReport?>(null)
        override suspend fun current() = report.value
        override suspend fun save(report: UpdateCheckReport) = error("unused")
    }
    private val installer = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExtensionInstaller::class.java)) { _, method, _ ->
        error(method.name)
    } as ExtensionInstaller
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        compose.allowNotifications(false)
    }

    private fun show(fontScale: Float = 1f, cardSize: TvCardSize = TvCardSize.Normal) {
        onboarding = TvOnboarding(
            navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer),
            SourceRepository(), setOf(OnboardingStep.Data, OnboardingStep.Updates, OnboardingStep.Tips),
        )
        onboarding.start(withPhone = false)
        onboarding.next()
        val steps = testSteps() + (OnboardingStep.Updates to UpdatesStep)
        val koin = koinApplication {
            modules(
                module {
                    single { onboarding }
                    single { settings }
                    single<InAppNotifier> { DefaultInAppNotifier() }
                    viewModel {
                        NotificationSettingsViewModel(DataStoreHandling(), settings, DateTimeFormatHandler(compose.activity), TestWork(), reports)
                    }
                }
            )
        }
        restoration.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNav3Actions provides navigation,
                    LocalReducedMotionOverride provides true,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(cardSize = cardSize) { Box(Modifier.focusGroup()) { OnboardingScreen(onboarding, steps) } }
                }
            }
        }
        compose.waitForIdle()
        compose.passTime(500)
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun exists(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun up() = compose.press(Key.DirectionUp)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)
    private fun checks(): MediaCheckerSettings = runBlocking { settings.mediaCheckerSettings.get() }
    private fun setCheck(isOn: Boolean) = runBlocking { settings.mediaCheckerSettings.set(checks().copy(shouldRun = isOn)) }

    private fun assertStep(step: OnboardingStep) {
        compose.waitForIdle()
        assertEquals(step, onboarding.step.value)
    }

    /** Back to this step from the one after it, until presses count again. */
    private fun backAgain() {
        compose.passTime(500)
        compose.pressBack()
        assertStep(OnboardingStep.Updates)
        compose.passTime(500)
        row("Next").assertIsFocused()
    }

    @Test
    fun the_check_hides_its_rows() {
        show()
        compose.onNodeWithText("Never miss an episode").assertIsDisplayed()
        up()
        row(CHECK).assertIsFocused().assertIsOn()
        down()
        row(INTERVAL).assertIsFocused()
        val hours = checks().interval
        compose.press(Key.DirectionRight)
        compose.runUntil { checks().interval > hours }
        row(INTERVAL).assert(hasText("${checks().interval} hours"))
        down()
        row(NOTIFY).assertIsFocused().assert(hasText("Not allowed"))
        compose.press(Key.DirectionUp, times = 2)
        ok()
        compose.runUntil { !checks().shouldRun && !exists(INTERVAL) && !exists(NOTIFY) }
        row(CHECK).assertIsFocused().assertIsOff()
        ok()
        compose.runUntil { checks().shouldRun && exists(INTERVAL) && exists(NOTIFY) }
        row(CHECK).assertIsFocused()
    }

    @Test
    fun next_asks_once() {
        show()
        ok()
        val question = compose.askedForNotifications()
        assertStep(OnboardingStep.Updates)
        compose.passTime(500)
        // One press too many, before Android's question has covered the page
        ok()
        assertStep(OnboardingStep.Updates)
        assertSame(question, compose.askedForNotifications())
        compose.answerNotifications(isAllowed = false)
        assertStep(OnboardingStep.Tips)
        row("Next").assertIsFocused()

        backAgain()
        ok()
        assertStep(OnboardingStep.Tips)
        assertSame(question, compose.askedForNotifications())
    }

    @Test
    fun allowed_on_next() {
        show()
        ok()
        compose.answerNotifications(isAllowed = true)
        assertStep(OnboardingStep.Tips)
        backAgain()
        row(NOTIFY).assert(hasText("Allowed"))
    }

    @Test
    fun back_out_of_the_question() {
        show()
        ok()
        compose.answerNotifications(isAllowed = null)
        assertStep(OnboardingStep.Tips)
    }

    @Test
    fun the_question_comes_again_in_another_setup() {
        show()
        ok()
        compose.answerNotifications(isAllowed = false)
        assertStep(OnboardingStep.Tips)
        val question = compose.askedForNotifications()
        compose.runOnUiThread {
            onboarding.start(withPhone = false)
            onboarding.next()
        }
        assertStep(OnboardingStep.Updates)
        compose.passTime(500)
        ok()
        assertTrue(question !== compose.askedForNotifications())
    }

    @Test
    fun no_question_with_the_check_off() {
        setCheck(false)
        show()
        ok()
        assertStep(OnboardingStep.Tips)
        assertNull(compose.askedForNotifications())
        // Not asked yet, so it still can be
        setCheck(true)
        backAgain()
        ok()
        assertStep(OnboardingStep.Updates)
        compose.answerNotifications(isAllowed = false)
        assertStep(OnboardingStep.Tips)
    }

    @Test
    fun no_question_when_it_is_allowed() {
        compose.allowNotifications(true)
        show()
        ok()
        assertStep(OnboardingStep.Tips)
        assertNull(compose.askedForNotifications())
    }

    @Test
    @Config(sdk = [31])
    fun android_12_has_nothing_to_ask() {
        show()
        ok()
        assertStep(OnboardingStep.Tips)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test
    fun refused_for_good() {
        show()
        up()
        down(2)
        ok()
        val question = compose.askedForNotifications()
        compose.answerNotifications(isAllowed = false)
        row(NOTIFY).assertIsFocused()
        assertStep(OnboardingStep.Updates)
        ok()
        assertEquals(ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(compose.activity).nextStartedActivity.action)
        compose.whileAway { }
        row(NOTIFY).assertIsFocused().assert(hasText("Not allowed"))
        compose.press(Key.DirectionLeft)
        row("Next").assertIsFocused()
        ok()
        assertStep(OnboardingStep.Tips)
        assertSame(question, compose.askedForNotifications())
    }

    @Test
    fun a_tv_without_a_page_for_it() {
        show()
        up()
        down(2)
        ok()
        compose.answerNotifications(isAllowed = false)
        shadowOf(compose.activity.application).checkActivities(true)
        ok()
        compose.onNodeWithText("Notifications are in the TV's settings").assertIsDisplayed()
        ok()
        row(NOTIFY).assertIsFocused()
    }

    @Test
    fun answered_after_a_new_activity() {
        show()
        ok()
        val question = compose.askedForNotifications()
        restoration.emulateSavedInstanceStateRestore()
        compose.answerNotifications(isAllowed = false)
        assertStep(OnboardingStep.Updates)
        row("Next").assertIsFocused()
        row(NOTIFY).assert(hasText("Not allowed"))
        compose.passTime(500)
        ok()
        assertStep(OnboardingStep.Tips)
        assertSame(question, compose.askedForNotifications())
    }

    @Test
    fun the_row_is_right_after_a_new_activity() {
        show()
        up()
        down(2)
        ok()
        restoration.emulateSavedInstanceStateRestore()
        compose.answerNotifications(isAllowed = true)
        row(NOTIFY).assert(hasText("Allowed")).assertIsFocused()
        assertStep(OnboardingStep.Updates)
    }

    @Test
    fun an_answer_after_the_step() {
        show()
        ok()
        compose.passTime(500)
        compose.pressBack()
        assertStep(OnboardingStep.Data)
        compose.answerNotifications(isAllowed = true)
        assertStep(OnboardingStep.Data)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun large_text_and_large_cards() {
        show(fontScale = 1.3f, TvCardSize.Large)
        val next = row("Next").getBoundsInRoot()
        val text = compose.onNodeWithText(UpdatesStep.text).getBoundsInRoot()
        assertTrue("$text $next", text.bottom <= next.top && next.bottom <= 542.dp - TvSizes.SafeY)
        up()
        down(2)
        // The longest that the row can say
        ok()
        compose.answerNotifications(isAllowed = false)
        compose.textsOf(NOTIFY).forEach { assertFalse(it, compose.isCutOff(it)) }
        compose.press(Key.DirectionUp, times = 2)
        for (title in listOf(CHECK, INTERVAL, NOTIFY)) {
            val bounds = row(title).assertIsFocused().getBoundsInRoot()
            assertTrue("$title $bounds", bounds.top >= 0.dp && bounds.bottom <= 542.dp - TvSizes.SafeY)
            down()
        }
        assertFalse(onboarding.isEnding)
    }
}
