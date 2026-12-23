package com.programmersbox.kmpuiviews.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotice
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_model_own
import otakuworld.kmpuiviews.generated.resources.ai_model_own_in_sentence
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3_light
import otakuworld.kmpuiviews.generated.resources.ai_notice_check_crashed
import otakuworld.kmpuiviews.generated.resources.ai_notice_gemma_removed
import otakuworld.kmpuiviews.generated.resources.ai_notice_now_slower
import otakuworld.kmpuiviews.generated.resources.ai_notice_open_settings
import otakuworld.kmpuiviews.generated.resources.ai_notice_own_file_crashed
import otakuworld.kmpuiviews.generated.resources.ai_notice_provider_removed
import otakuworld.kmpuiviews.generated.resources.ai_notice_title_crashed
import otakuworld.kmpuiviews.generated.resources.ai_notice_title_memory
import otakuworld.kmpuiviews.generated.resources.ai_notice_title_removed
import otakuworld.kmpuiviews.generated.resources.ai_notice_title_turned_off
import otakuworld.kmpuiviews.generated.resources.ai_notice_try_light
import otakuworld.kmpuiviews.generated.resources.ai_notice_turned_off
import otakuworld.kmpuiviews.generated.resources.ai_notice_turned_off_switched
import otakuworld.kmpuiviews.generated.resources.do_label_nano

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
                title = getString(notice.title()),
                subtitle = notice.text(),
                action = getString(Res.string.ai_notice_open_settings),
                // One key for all of them would let the next notice replace this one unseen.
                key = "ai-notice-$notice",
                durationMillis = NOTICE_MILLIS,
                fullText = true,
            ) { openSettings() }
            notices.shown(notice)
        }
    }
}

/** Longer than other banners: these are one or two sentences, shown once. */
private const val NOTICE_MILLIS = 10_000L

private fun AiNotice.title(): StringResource = when (this) {
    AiNotice.ProviderRemoved, AiNotice.GemmaRemoved -> Res.string.ai_notice_title_removed
    is AiNotice.CheckCrashed, is AiNotice.NowSlower, AiNotice.OwnFileCrashed -> Res.string.ai_notice_title_crashed
    is AiNotice.TurnedOff -> Res.string.ai_notice_title_turned_off
    AiNotice.TryLight -> Res.string.ai_notice_title_memory
}

internal suspend fun AiNotice.text(): String = when (this) {
    AiNotice.ProviderRemoved -> getString(Res.string.ai_notice_provider_removed)
    AiNotice.GemmaRemoved -> getString(Res.string.ai_notice_gemma_removed)
    is AiNotice.CheckCrashed -> getString(Res.string.ai_notice_check_crashed, id.displayName())
    is AiNotice.NowSlower -> getString(Res.string.ai_notice_now_slower, id.displayName())
    is AiNotice.TurnedOff -> switchedTo?.let {
        val other = if (it == AiModelId.Own) getString(Res.string.ai_model_own_in_sentence) else it.displayName()
        getString(Res.string.ai_notice_turned_off_switched, id.displayName(), other)
    } ?: getString(Res.string.ai_notice_turned_off, id.displayName())
    AiNotice.OwnFileCrashed -> getString(Res.string.ai_notice_own_file_crashed)
    AiNotice.TryLight -> getString(Res.string.ai_notice_try_light)
}

private suspend fun AiModelId.displayName(): String = getString(
    when (this) {
        AiModelId.Nano -> Res.string.do_label_nano
        AiModelId.Qwen3 -> Res.string.ai_model_qwen3
        AiModelId.Qwen3Light -> Res.string.ai_model_qwen3_light
        AiModelId.Own -> Res.string.ai_model_own
    }
)
