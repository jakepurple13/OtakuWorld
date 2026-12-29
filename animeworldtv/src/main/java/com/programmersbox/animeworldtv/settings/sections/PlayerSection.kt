package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.allowedUpscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.effective
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerUpscaling
import com.programmersbox.animeworldtv.player.UpscalingProbe
import com.programmersbox.animeworldtv.player.ignoreSslSetting
import com.programmersbox.animeworldtv.player.tvDetail
import com.programmersbox.animeworldtv.settings.ChoiceRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.PlayerStyleKey
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SubtitleStyleKey
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

internal object PlayerSection : SectionContent {
    @Composable
    override fun state(): String? = videoPlayerStyle.stored { asFlow() }?.label

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val markDownloads = koinInject<NewSettingsHandling>().markReadOnDownload
        val autoplay = koinInject<DataStoreHandling>().autoplayNextEpisode
        val ignoreSsl = remember { ignoreSslSetting() }
        val save = rememberSave()
        val style = videoPlayerStyle.stored { asFlow() }
        val autoplays = autoplay.stored { asFlow() }
        val ignoresSsl = ignoreSsl.stored { asFlow() }
        val upscaling = videoPlayerUpscaling.stored { asFlow() }
        val marksDownloads = markDownloads.stored { asFlow() }
        val probe = koinInject<UpscalingProbe>()
        val upscalingSupport by produceState(UpscalingSupport.None, probe) { value = probe.support() }
        SettingsRows(
            if (style == null || autoplays == null || ignoresSsl == null || upscaling == null || marksDownloads == null) emptyList() else listOfNotNull(
                OpenRow("style", "Player style", icon = Icons.Default.ViewCarousel, value = style.label) { navActions.navigate(PlayerStyleKey) },
                OpenRow("subtitles", "Subtitles", "Size, color, edge and language", Icons.Default.Subtitles) { navActions.navigate(SubtitleStyleKey) },
                ChoiceRow(
                    key = "upscaling",
                    title = "Upscaling",
                    detail = "Makes video of a low resolution look sharper",
                    icon = Icons.Default.Hd,
                    options = allowedUpscaling(upscalingSupport),
                    selected = upscaling.effective(upscalingSupport),
                    label = { it.label },
                    optionDetail = { it.tvDetail },
                ) { save { videoPlayerUpscaling.set(it) } }.takeIf { upscalingSupport != UpscalingSupport.None },
                SwitchRow(
                    key = "autoplay",
                    title = "Autoplay next episode",
                    detail = "Counts down near the end of an episode, then plays the next one",
                    icon = Icons.Default.SkipNext,
                    on = autoplays,
                ) { save { autoplay.set(it) } },
                SwitchRow(
                    key = "ignoreSsl",
                    title = "Ignore SSL errors",
                    detail = "Streams from servers with a broken security certificate too. Downloads always need a valid one.",
                    icon = Icons.Default.LockOpen,
                    on = ignoresSsl,
                ) { save { ignoreSsl.set(it) } },
                SwitchRow(
                    key = "markDownloads",
                    title = "Mark as watched when downloaded",
                    detail = "As soon as the download of an episode is done",
                    icon = Icons.Default.DownloadDone,
                    on = marksDownloads,
                ) { save { markDownloads.set(it) } },
            ),
            modifier,
        )
    }
}
