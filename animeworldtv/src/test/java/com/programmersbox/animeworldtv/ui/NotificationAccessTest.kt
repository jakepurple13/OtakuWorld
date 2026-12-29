package com.programmersbox.animeworldtv.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.programmersbox.animeworldtv.link.answer
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.sections.notificationsRow
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val ROW = "Show notifications"
private const val PRESS_AGAIN = "Android didn't allow it. Press again to open the settings."

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class NotificationAccessTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var answers = 0
    private lateinit var access: NotificationAccess

    private fun show(isAllowed: Boolean = false, mayOpenPage: Boolean = true) {
        compose.allowNotifications(isAllowed)
        compose.setContent {
            TvTheme {
                Box {
                    access = rememberNotificationAccess()
                    SettingsRows(listOf(notificationsRow(access) { access.ask(mayOpenPage) { answers++ } }))
                    NotificationPagePanel(access)
                }
            }
        }
        compose.waitForIdle()
        row().assertIsFocused()
    }

    private fun row() = compose.onNode(hasText(ROW) and hasClickAction())
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun startedPage(): Intent? = shadowOf(compose.activity).nextStartedActivity

    /** With Android's page for it open, also when that is a later question that wasn't shown. */
    private fun refuse() {
        ok()
        compose.answerNotifications(isAllowed = false)
    }

    @Test
    fun the_row_asks() {
        show()
        assertFalse(access.isAllowed)
        ok()
        assertTrue(access.isAsking)
        assertEquals(0, answers)
        compose.answerNotifications(isAllowed = true)
        row().assert(hasText("Allowed")).assertIsFocused()
        assertEquals(1, answers)
        assertFalse(access.isAsking)
        // To turn them off
        ok()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, startedPage()?.action)
    }

    @Test
    fun a_second_press_does_not_ask_again() {
        show()
        ok()
        val question = compose.askedForNotifications()
        ok()
        assertSame(question, compose.askedForNotifications())
        compose.answerNotifications(isAllowed = false)
        assertEquals(1, answers)
    }

    @Test
    fun refused_once() {
        show()
        shadowOf(compose.activity.packageManager)
            .setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, true)
        refuse()
        compose.onNodeWithText(PRESS_AGAIN).assertDoesNotExist()
        val question = compose.askedForNotifications()
        // Android asks a second time
        ok()
        assertTrue(question !== compose.askedForNotifications())
        assertTrue(access.isAsking)
    }

    @Test
    fun refused_for_good() {
        show()
        refuse()
        compose.onNodeWithText(PRESS_AGAIN).assertIsDisplayed()
        assertEquals(1, answers)
        ok()
        val page = startedPage()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, page?.action)
        assertEquals(compose.activity.packageName, page?.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(1, answers)
        compose.whileAway { compose.allowNotifications(true) }
        assertEquals(2, answers)
        row().assert(hasText("Allowed")).assertIsFocused()
        compose.onNodeWithText(PRESS_AGAIN).assertDoesNotExist()
        // Taken back in the settings
        compose.whileAway { compose.allowNotifications(false) }
        row().assert(hasText("Not allowed"))
        assertEquals(2, answers)
    }

    @Test
    fun a_second_press_does_not_open_the_page_again() {
        show()
        refuse()
        ok()
        // Before it covers the app
        ok()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, startedPage()?.action)
        assertNull(startedPage())
        compose.whileAway {}
        ok()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, startedPage()?.action)
    }

    /** Android ends the activity while its question is open, and gives the answer to the next one. */
    @Test
    fun a_new_activity_while_android_asks() {
        compose.allowNotifications(false)
        fun setContent() = compose.runOnUiThread {
            // The rule sets it only once
            compose.activity.setContent {
                TvTheme {
                    Box {
                        access = rememberNotificationAccess()
                        SettingsRows(listOf(notificationsRow(access) { access.ask { answers++ } }))
                        NotificationPagePanel(access)
                    }
                }
            }
        }
        setContent()
        compose.waitForIdle()
        ok()
        val question = compose.askedForNotifications()
        assertTrue(access.isAsking)
        val (first, firstActivity) = access to compose.activity

        compose.activityRule.scenario.recreate()
        assertTrue(compose.activity !== firstActivity)
        setContent()
        compose.waitForIdle()
        assertTrue(access !== first)
        row().assertIsFocused().assert(hasText("Not allowed"))
        compose.runOnUiThread {
            compose.activity.onRequestPermissionsResult(
                question.requestCode, question.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED),
            )
        }
        compose.onNodeWithText(PRESS_AGAIN).assertIsDisplayed()
        // It was for a page that is gone
        assertEquals(0, answers)
        assertFalse(access.isAsking)
        ok()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, startedPage()?.action)
    }

    @Test
    fun a_tv_with_only_the_page_of_the_app() {
        show()
        refuse()
        val app = compose.activity.application
        val page = ComponentName("com.android.tv.settings", "AppPage")
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(page)
            addIntentFilterForActivity(
                page,
                IntentFilter(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    addDataScheme("package")
                    addCategory(Intent.CATEGORY_DEFAULT)
                },
            )
        }
        shadowOf(app).checkActivities(true)
        ok()
        val started = startedPage()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, started?.action)
        assertEquals("package:${app.packageName}", started?.dataString)
    }

    @Test
    fun a_tv_without_a_page() {
        show()
        refuse()
        shadowOf(compose.activity.application).checkActivities(true)
        ok()
        compose.onNodeWithText("Notifications are in the TV's settings").assertIsDisplayed()
        compose.onNodeWithText("Open the TV's own Settings", substring = true).assertIsDisplayed()
        assertEquals(1, answers)
        ok()
        assertEquals(2, answers)
        row().assertIsFocused()
        compose.waitForIdle()
        compose.onNodeWithText("Notifications are in the TV's settings").assertDoesNotExist()
    }

    @Test
    fun a_page_that_other_apps_may_not_open() {
        val locked = object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent?): Unit = throw SecurityException()
        }
        assertFalse(locked.openFirst(Intent(Settings.ACTION_SETTINGS)))
    }

    @Test
    @Config(sdk = [31])
    fun android_12_has_no_question() {
        show()
        row().assert(hasText("Not allowed"))
        ok()
        assertNull(compose.askedForNotifications())
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, startedPage()?.action)
        compose.whileAway { compose.allowNotifications(true) }
        row().assert(hasText("Allowed"))
        assertEquals(1, answers)
    }

    @Test
    @Config(sdk = [31])
    fun android_12_allows_them_by_itself() {
        show(isAllowed = true)
        row().assert(hasText("Allowed"))
    }

    @Test
    @Config(sdk = [31])
    fun without_a_question_and_without_the_page() {
        show(mayOpenPage = false)
        ok()
        assertNull(startedPage())
        assertEquals(1, answers)
    }

    @Test
    fun the_question_even_if_it_was_refused() {
        show(mayOpenPage = false)
        refuse()
        val question = compose.askedForNotifications()
        ok()
        assertTrue(question !== compose.askedForNotifications())
        compose.answerNotifications(isAllowed = false)
        assertEquals(2, answers)
    }

    @Test
    fun manifest() {
        val permissions = compose.activity.run {
            packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        }
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in permissions)
        // The shared code brings them, for what the TV doesn't have
        val phoneOnly = setOf(Manifest.permission.CAMERA, Manifest.permission.USE_BIOMETRIC, "android.permission.USE_FINGERPRINT")
        assertEquals(emptySet<String>(), permissions intersect phoneOnly)
    }
}

internal typealias ActivityRule = AndroidComposeTestRule<out ActivityScenarioRule<out ComponentActivity>, out ComponentActivity>

/** What Android says when the app asks whether it may show notifications. */
internal fun ActivityRule.allowNotifications(isAllowed: Boolean) =
    shadowOf(activity.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(isAllowed)

/** What the user can switch off in the TV's settings for one kind of notifications. */
internal fun ActivityRule.allowChannel(channel: NotificationChannels, isAllowed: Boolean) {
    val manager = activity.getSystemService(NotificationManager::class.java)
    if (manager.getNotificationChannel(channel.id) == null) NotificationChannels.setupNotificationChannels(activity)
    manager.getNotificationChannel(channel.id).importance = if (isAllowed) channel.importance else NotificationManager.IMPORTANCE_NONE
}

/** The last question. Null if there was none. */
internal fun ActivityRule.askedForNotifications() = shadowOf(activity).lastRequestedPermission

/** Null for a question that was closed with Back. */
internal fun ActivityRule.answerNotifications(isAllowed: Boolean?) {
    allowNotifications(isAllowed == true)
    answer(isAllowed, Manifest.permission.POST_NOTIFICATIONS)
}

/** A page of the TV covers the app, and the user comes back from it. */
internal fun ActivityRule.whileAway(block: () -> Unit) {
    activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    block()
    activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    waitForIdle()
}
