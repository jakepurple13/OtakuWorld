package com.programmersbox.animeworldtv.shell

import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.programmersbox.animeworldtv.about.WantedUpdate
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.kmpuiviews.EXTRA_CANCEL_NOTIFICATION_ID
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions

/** Opens what the notifications of this app lead to. */
class TvLinks(
    private val context: Context,
    private val info: PlatformGenericInfo,
    private val pages: SetupPages,
    private val navigation: Navigation3Actions,
    private val wanted: WantedUpdate,
) {
    /** Android ends the app when it is allowed to install others, and the update goes on from its page. */
    fun goOnWithUpdate() {
        if (wanted.isWanted) pages.openOnTop(onDropped = { wanted.isWanted = false }) { navigation.goToAppUpdate() }
    }

    fun follow(intent: Intent) {
        // The list of recent apps sends an old intent again, long after somebody chose it
        val isNew = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        // The buttons of a notification don't take it away
        if (isNew && intent.hasExtra(EXTRA_CANCEL_NOTIFICATION_ID)) {
            NotificationManagerCompat.from(context).cancel(intent.getIntExtra(EXTRA_CANCEL_NOTIFICATION_ID, 0))
        }
        when (intent.data ?: return) {
            info.deepLinkDailyOverviewUri() -> pages.openOnTop { navigation.goToDailyOverview() }
            info.deepLinkAppUpdateUri(startDownload = false) -> pages.openOnTop { navigation.goToAppUpdate() }

            info.deepLinkAppUpdateUri(startDownload = true) -> pages.openOnTop {
                // The page starts it, or asks for what is missing. Only stored when it opens, or it would start some other day.
                if (isNew) wanted.isWanted = true
                navigation.goToAppUpdate()
            }
        }
    }
}
