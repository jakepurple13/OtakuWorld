package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.videoplayer.ForwardButton
import com.programmersbox.anime.shared.videoplayer.PlayPauseButton
import com.programmersbox.anime.shared.videoplayer.PlayerChromeActions
import com.programmersbox.anime.shared.videoplayer.PlayerChromeState
import com.programmersbox.anime.shared.videoplayer.RewindButton
import com.programmersbox.anime.shared.videoplayer.SeekBar
import com.programmersbox.anime.shared.videoplayer.TimeText
import com.programmersbox.anime.shared.videoplayer.formatPlayerTime
import com.programmersbox.anime.shared.videoplayer.formatSpeed
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import kotlin.math.roundToInt

internal const val PosterTag = "poster"

private val PlayButtonSize = 64.dp

/** The space an icon button takes. */
private val SeekButtonSize = 48.dp

/**
 * The player's controls in a window of their own, 900 x 220 dp, below the screen. They cover nothing, so they always show,
 * the same for every player style.
 *
 * @param buffering how much is loaded in percent, or null while nothing is waiting
 * @param error why playback stopped. The play button is expected to try again.
 * @param posterUrl shown until it is null
 * @param volume from 0 to 1
 * @param actionsEnd has room for five icon buttons and the battery
 */
@Composable
fun SpatialControls(
    state: PlayerChromeState,
    actions: PlayerChromeActions,
    buffering: Int?,
    error: String?,
    posterUrl: String?,
    volume: Float,
    onVolume: (Float) -> Unit,
    modifier: Modifier = Modifier,
    actionsEnd: @Composable RowScope.() -> Unit,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(Modifier.weight(1f)) {
                // Between the two there is room for the time under the pointer
                Column(verticalArrangement = Arrangement.SpaceBetween, modifier = Modifier.weight(1f).fillMaxHeight()) {
                    TitleRow(state.title, buffering, error)
                    SeekRow(state, actions)
                }
                Poster(posterUrl)
            }
            ButtonRow(state.isPlaying, state.speed, actions, volume, onVolume, actionsEnd)
        }
    }
}

/**
 * Play is in the middle of the window, unless [actionsEnd] needs more than its half. It doesn't take the whole state,
 * whose position changes ten times a second.
 */
@Composable
private fun ButtonRow(
    isPlaying: Boolean,
    speed: Float,
    actions: PlayerChromeActions,
    volume: Float,
    onVolume: (Float) -> Unit,
    actionsEnd: @Composable RowScope.() -> Unit,
) {
    BoxWithConstraints {
        val side = (maxWidth - SeekButtonSize * 2 - PlayButtonSize) / 2
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                VolumeAndSkip(speed, actions, volume, onVolume)
            }
            RewindButton(actions)
            PlayPauseButton(isPlaying, actions, filled = true, Modifier.size(PlayButtonSize), iconModifier = Modifier.size(32.dp))
            ForwardButton(actions)
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.widthIn(min = side),
                content = actionsEnd,
            )
        }
    }
}

/** What shows after the title takes the room the title leaves, and at least half of the row if it needs that. */
@Composable
private fun TitleRow(title: String, buffering: Int?, error: String?) {
    Layout(
        content = {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 16.dp),
            )
            when {
                error != null -> ErrorText(error)
                buffering != null -> BufferingText(buffering)
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val titleWidth = measurables.first().maxIntrinsicWidth(constraints.maxHeight)
        val status = measurables.getOrNull(1)
            ?.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = maxOf(width - titleWidth, width / 2)))
        val shownTitle = measurables.first()
            .measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = width - (status?.width ?: 0)))
        val height = maxOf(shownTitle.height, status?.height ?: 0)
        layout(width, height) {
            shownTitle.placeRelative(0, (height - shownTitle.height) / 2)
            status?.placeRelative(width - status.width, (height - status.height) / 2)
        }
    }
}

@Composable
private fun ErrorText(error: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            error,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BufferingText(percent: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularWavyProgressIndicator(progress = { percent / 100f }, modifier = Modifier.size(28.dp))
        Text("Buffering $percent%", style = MaterialTheme.typography.bodyLarge, maxLines = 1)
    }
}

@Composable
private fun SeekRow(state: PlayerChromeState, actions: PlayerChromeActions) {
    val position = formatPlayerTime(state.positionMs)
    val duration = formatPlayerTime(state.durationMs)
    Row(verticalAlignment = Alignment.CenterVertically) {
        // At least, not exactly: hours don't fit with large text
        TimeText(state.positionMs, Modifier.widthIn(min = 56.dp))
        SeekBar(
            state,
            actions,
            modifier = Modifier.weight(1f),
            sliderModifier = Modifier.semantics {
                contentDescription = "Position"
                stateDescription = "$position of $duration"
            },
            pointerTimeModifier = Modifier.widthIn(min = 48.dp),
        )
        TimeText(state.durationMs, Modifier.widthIn(min = 56.dp))
    }
}

@Composable
private fun Poster(url: String?) {
    // Kept for as long as it fades out
    var last by remember { mutableStateOf(url) }
    if (url != null) last = url
    AnimatedVisibility(
        visible = url != null,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        ImageLoaderChoice(
            imageUrl = last.orEmpty(),
            name = "",
            placeHolder = { ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest) },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .testTag(PosterTag)
                .padding(start = 16.dp)
                .fillMaxHeight()
                .aspectRatio(2 / 3f, matchHeightConstraintsFirst = true)
                .clip(MaterialTheme.shapes.medium),
        )
    }
}

/** The slider takes the place of skip and speed: a popup would be cut off at the window's edge. */
@Composable
private fun VolumeAndSkip(speed: Float, actions: PlayerChromeActions, volume: Float, onVolume: (Float) -> Unit) {
    var volumeOpen by remember { mutableStateOf(false) }
    IconButton(onClick = { volumeOpen = !volumeOpen }) {
        Icon(
            when {
                volume <= 0f -> Icons.AutoMirrored.Filled.VolumeOff
                volume < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
                else -> Icons.AutoMirrored.Filled.VolumeUp
            },
            contentDescription = "Volume",
        )
    }
    val fadeIn = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec())
    val fadeOut = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
    AnimatedContent(
        volumeOpen,
        transitionSpec = { fadeIn togetherWith fadeOut },
        contentAlignment = Alignment.CenterStart,
    ) { open ->
        if (open) {
            Slider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier
                    .padding(start = 8.dp, end = 16.dp)
                    .semantics {
                        contentDescription = "Volume level"
                        stateDescription = "${(volume * 100).roundToInt()}%"
                    },
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                TextAction("+1:30", "Skip 1:30", actions.onSkip)
                actions.onSpeed?.let { TextAction(formatSpeed(speed), "Speed ${formatSpeed(speed)}", it) }
            }
        }
    }
}

@Composable
private fun TextAction(text: String, description: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.semantics { contentDescription = description },
    ) { Text(text, maxLines = 1) }
}
