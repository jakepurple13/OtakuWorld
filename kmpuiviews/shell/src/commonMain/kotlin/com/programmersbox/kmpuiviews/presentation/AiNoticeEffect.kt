package com.programmersbox.kmpuiviews.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotice
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_notice_open_settings
import otakuworld.kmpuiviews.generated.resources.ai_notice_provider_removed

/** Shows each waiting [AiNotice] as a banner, once. Goes beside `InAppBannerHost`. */
@Composable
fun AiNoticeEffect() {
    val notices = koinInject<AiNotices>()
    val notifier = koinInject<InAppNotifier>()
    val navActions = koinInject<NavigationActions>()
    LaunchedEffect(notices) {
        showAiNotices(notices, notifier) { navActions.navigate(Screen.Settings.Ai) }
    }
}

internal suspend fun showAiNotices(notices: AiNotices, notifier: InAppNotifier, openSettings: () -> Unit) {
    notices.pending.collect { pending ->
        pending.forEach { notice ->
            notifier.info(
                title = getString(
                    when (notice) {
                        AiNotice.ProviderRemoved -> Res.string.ai_notice_provider_removed
                    }
                ),
                action = getString(Res.string.ai_notice_open_settings),
                key = "ai-notice",
            ) { openSettings() }
            notices.shown(notice)
        }
    }
}
