package com.programmersbox.animeworldtv.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * Whether the TV shows notifications of this app, and the way to change it. A page whose [ask] may open the TV's settings
 * needs the [NotificationPagePanel] too.
 *
 * @param isRefused whether Android may not ask anymore. It says the same when its first question was closed with Back.
 */
@Stable
internal class NotificationAccess(private val context: Context, isRefused: MutableState<Boolean>) {
    var isAllowed by mutableStateOf(areAllowed())
        private set

    /** While Android's question is open, or about to be. */
    var isAsking by mutableStateOf(false)
        private set

    private var isRefused by isRefused

    /** Says what the next [ask] does, for when Android may not have shown its question. */
    val hint get() = "Android didn't allow it. Press again to open the settings.".takeIf { isRefused && !isAllowed }

    var isPageMissing by mutableStateOf(false)
        private set

    /** Shows Android's question. */
    var question: () -> Unit = {}
    private var onAnswer: (() -> Unit)? = null

    private fun areAllowed() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * Shows Android's question, or the TV's page for it once that isn't possible anymore.
     *
     * @param mayOpenPage false to only ask the question, if Android has one
     * @param onAnswer runs after either, whatever the answer. Not if Android ends the activity meanwhile.
     */
    fun ask(mayOpenPage: Boolean = true, onAnswer: () -> Unit = {}) {
        if (isAsking) return
        val hasQuestion = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isAllowed
        this.onAnswer = onAnswer
        when {
            hasQuestion && !(isRefused && mayOpenPage) -> {
                isAsking = true
                question()
            }

            mayOpenPage -> isPageMissing = !context.openNotificationPage()
            else -> answered()
        }
    }

    fun onQuestionClosed(canAskAgain: Boolean) {
        isAllowed = areAllowed()
        isRefused = !isAllowed && !canAskAgain
        answered()
    }

    fun closePanel() {
        isPageMissing = false
        answered()
    }

    /** The user is back from wherever they were. */
    fun onResume() {
        isAllowed = areAllowed()
        // Its panel is on this page
        if (!isPageMissing) answered()
    }

    private fun answered() {
        isAsking = false
        val answer = onAnswer
        onAnswer = null
        answer?.invoke()
    }
}

/** Looks again on every resume. */
@Composable
internal fun rememberNotificationAccess(): NotificationAccess {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val isRefused = rememberSaveable { mutableStateOf(false) }
    val access = remember(context) { NotificationAccess(context, isRefused) }
    // Only launched where Android knows this permission
    val permission = Manifest.permission.POST_NOTIFICATIONS
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access.onQuestionClosed(canAskAgain = activity?.shouldShowRequestPermissionRationale(permission) == true)
    }
    access.question = { question.launch(permission) }
    LifecycleResumeEffect(access) {
        access.onResume()
        onPauseOrDispose {}
    }
    return access
}

/** Says where to allow notifications, or not to, on a TV without a page for it. Put it last in a box that fills the screen. */
@Composable
internal fun NotificationPagePanel(access: NotificationAccess) = TvPanel(
    visible = access.isPageMissing,
    title = "Notifications are in the TV's settings",
    subtitle = "This TV can't open the page for it from here. Open the TV's own Settings and look for \"Notifications\", " +
        "often under Apps. Choose there whether AnimeWorldTV may show them, then come back.",
    items = listOf(TvPanelItem("close", "Close", icon = Icons.Default.Close) {}),
    onDismiss = access::closePanel,
)

/** False if this TV has no page where the user can allow notifications. */
private fun Context.openNotificationPage(): Boolean = openFirst(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
)
