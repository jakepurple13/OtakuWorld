package com.programmersbox.animeworldtv.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.sections.checksRow
import com.programmersbox.animeworldtv.settings.sections.intervalRow
import com.programmersbox.animeworldtv.settings.sections.notificationsRow
import com.programmersbox.animeworldtv.settings.sections.summary
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.NotificationPagePanel
import com.programmersbox.animeworldtv.ui.rememberNotificationAccess
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** What tells about new episodes. The check is on from the start, so Next asks for the permission it needs. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object UpdatesStep : StepContent {
    override val title = "Never miss an episode"
    override val text = "AnimeWorld can look for new episodes of your favorites, also while the app is closed, and tell you about them."
    override val icon = Icons.Default.NotificationsActive
    override val shape = MaterialShapes.Cookie9Sided

    @Composable
    override fun Rows(modifier: Modifier) {
        val viewModel = koinViewModel<NotificationSettingsViewModel>()
        val onboarding = koinInject<TvOnboarding>()
        val checks = viewModel.mediaCheckerSettings.stored { asFlow() }
        val access = rememberNotificationAccess(NotificationChannels.Otaku)
        SettingsRows(
            if (checks == null) emptyList() else listOfNotNull(
                checksRow(checks.shouldRun, viewModel::updateShouldCheck),
                intervalRow("How often", checks, viewModel::stepInterval).takeIf { checks.shouldRun },
                notificationsRow(access) {
                    onboarding.askedToNotify()
                    access.ask()
                }.takeIf { checks.shouldRun },
            ),
            modifier,
        )
        NotificationPagePanel(access)
    }

    @Composable
    override fun summary(): StepSummary? {
        val checks = koinInject<NewSettingsHandling>().mediaCheckerSettings.stored { asFlow() } ?: return null
        val isSilent = checks.shouldRun && !rememberNotificationAccess(NotificationChannels.Otaku).isAllowed
        return StepSummary(if (isSilent) "${checks.summary}. Notifications are off." else checks.summary, isMissing = isSilent)
    }

    @Composable
    override fun onNext(next: () -> Unit): () -> Unit {
        val onboarding = koinInject<TvOnboarding>()
        val checks = koinInject<NewSettingsHandling>().mediaCheckerSettings.stored { asFlow() }
        val access = rememberNotificationAccess()
        return {
            when {
                // A second press, before the question covers the page
                access.isAsking -> Unit
                checks?.shouldRun != true || access.isAllowed || onboarding.hasAskedToNotify -> next()
                else -> {
                    onboarding.askedToNotify()
                    access.ask(mayOpenPage = false, onAnswer = next)
                }
            }
        }
    }
}
