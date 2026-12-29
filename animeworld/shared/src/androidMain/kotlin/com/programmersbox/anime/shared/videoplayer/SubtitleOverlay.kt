package com.programmersbox.anime.shared.videoplayer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.SubtitleView
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.apply
import com.programmersbox.anime.shared.subtitles.raisable
import com.programmersbox.anime.shared.subtitles.toCaptionSpec

/** [player]'s subtitles in the style from [settings], for a player surface that draws none of its own. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun SubtitleOverlay(player: Player, settings: SubtitleSettingsRepository, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = remember { SubtitleView(context) }
    LaunchedEffect(settings) {
        settings.style.collect { view.apply(it.toCaptionSpec()) }
    }
    // Bottom lines are unset so the raise setting applies.
    DisposableEffect(player) {
        val cueListener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                view.setCues(cueGroup.cues.map { it.raisable() })
            }
        }
        view.setCues(player.currentCues.cues.map { it.raisable() })
        player.addListener(cueListener)
        onDispose { player.removeListener(cueListener) }
    }
    AndroidView(factory = { view }, modifier = modifier)
}
