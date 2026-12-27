package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.player.ignoreSslSetting
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.PlayerStyleKey
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

internal object PlayerSection : SectionContent {
    @Composable
    override fun state(): String? = videoPlayerStyle.stored { asFlow() }?.label

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val autoplay = koinInject<DataStoreHandling>().autoplayNextEpisode
        val ignoreSsl = remember { ignoreSslSetting() }
        val save = rememberSave()
        val style = videoPlayerStyle.stored { asFlow() }
        val autoplays = autoplay.stored { asFlow() }
        val ignoresSsl = ignoreSsl.stored { asFlow() }
        SettingsRows(
            if (style == null || autoplays == null || ignoresSsl == null) emptyList() else listOf(
                OpenRow("style", "Player style", icon = Icons.Default.ViewCarousel, value = style.label) { navActions.navigate(PlayerStyleKey) },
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
            ),
            modifier,
        )
    }
}
