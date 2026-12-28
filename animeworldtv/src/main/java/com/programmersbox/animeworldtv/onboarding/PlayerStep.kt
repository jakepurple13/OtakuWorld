package com.programmersbox.animeworldtv.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.settings.ItemsRow
import com.programmersbox.animeworldtv.settings.LanguagesPanel
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.PlayerStyleCards
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SubtitleStyleKey
import com.programmersbox.animeworldtv.settings.autoSubtitlesRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.settings.subtitleLanguagesRow
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

/** How the player looks, and its subtitles. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object PlayerStep : StepContent {
    override val title = "Set up the player"
    override val text = "How the controls look over the video, and when subtitles come on."
    override val icon = Icons.Default.PlayCircle
    override val shape = MaterialShapes.Cookie4Sided

    @Composable
    override fun Rows(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val subtitles = koinInject<SubtitleSettingsRepository>()
        val save = rememberSave()
        val playerStyle = videoPlayerStyle.stored { asFlow() }
        val subtitleStyle = subtitles.stored { style }
        var choosesLanguages by remember { mutableStateOf(false) }
        fun change(transform: (SubtitleStyle) -> SubtitleStyle) = save { subtitles.update(transform) }

        SettingsRows(
            if (playerStyle == null || subtitleStyle == null) emptyList() else listOf(
                ItemsRow("style", "Player style", start = playerStyle.name) { items ->
                    PlayerStyleCards(
                        selected = playerStyle,
                        onSelect = {
                            items.press(it.name)
                            save { videoPlayerStyle.set(it) }
                        },
                        spacing = 12.dp,
                        marksPicture = true,
                        cardModifier = { items.place(it.name) },
                    )
                },
                autoSubtitlesRow("Turn on subtitles by itself", subtitleStyle, ::change),
                subtitleLanguagesRow(subtitleStyle) { choosesLanguages = true },
                OpenRow("subtitles", "Size, font and color", icon = Icons.Default.FormatSize) { navActions.navigate(SubtitleStyleKey) },
            ),
            modifier,
        )
        LanguagesPanel(
            visible = choosesLanguages,
            chosen = subtitleStyle?.preferredLanguages.orEmpty(),
            onChange = { transform -> change { it.copy(preferredLanguages = transform(it.preferredLanguages)) } },
            onDismiss = { choosesLanguages = false },
        )
    }

    @Composable
    override fun summary() = videoPlayerStyle.stored { asFlow() }?.let { StepSummary(it.label) }
}
