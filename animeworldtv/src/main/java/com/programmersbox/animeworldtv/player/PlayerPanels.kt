package com.programmersbox.animeworldtv.player

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.episodesOldestFirst
import com.programmersbox.anime.shared.gridItemKeys
import com.programmersbox.anime.shared.subtitles.SubtitleStyle
import com.programmersbox.anime.shared.videoplayer.formatSpeed
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.upscaling.allowedUpscaling
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.kmpmodels.KmpChapterModel
import java.util.Locale

/** The panels over the player. The last four open from [Picture], and go back to it. */
enum class PlayerPanel { Episodes, Subtitles, Picture, Speed, PictureSize, Upscaling, Audio }

/** The panel under this one. */
private val PlayerPanel.parent: PlayerPanel?
    get() = when (this) {
        PlayerPanel.Speed, PlayerPanel.PictureSize, PlayerPanel.Upscaling, PlayerPanel.Audio -> PlayerPanel.Picture
        PlayerPanel.Episodes, PlayerPanel.Subtitles, PlayerPanel.Picture -> null
    }

/** One audio of the video. [trackIndices] are its bitrates in [group], between which the player may switch. */
data class AudioOption(val group: Tracks.Group, val trackIndices: List<Int>, val label: String, val selected: Boolean)

/** The audio that this TV can play. A label is always unique: what has no name, or a repeated one, gets its number. */
fun audioOptions(tracks: Tracks): List<AudioOption> {
    val options = tracks.groups
        .filter { it.type == C.TRACK_TYPE_AUDIO }
        .flatMap { group ->
            (0 until group.length)
                .filter(group::isTrackSupported)
                .groupBy { group.getTrackFormat(it).run { realLabel() to realLanguage() } }
                .map { (name, indices) -> Triple(group, indices, name.first ?: name.second) }
        }
    val names = options.groupingBy { (_, _, name) -> name }.eachCount()
    return options.mapIndexed { position, (group, indices, name) ->
        val number = "Track ${position + 1}"
        AudioOption(
            group = group,
            trackIndices = indices,
            label = if (name == null) number else if (names[name] == 1) name else "$name ($number)",
            selected = indices.any(group::isTrackSelected),
        )
    }
}

private fun Format.realLabel(): String? = label?.takeUnless { it.isBlank() || it.equals("Unknown", ignoreCase = true) }

private fun Format.realLanguage(): String? = language?.takeUnless { it.isBlank() || it == C.LANGUAGE_UNDETERMINED }
    ?.let { Locale.forLanguageTag(it).displayName.ifBlank { it } }

/** How the picture fits the screen. */
enum class TvPictureSize {
    Fit, Fill, Stretch;

    internal val contentScale: ContentScale
        get() = when (this) {
            Fit -> ContentScale.Fit
            Fill -> ContentScale.Crop
            Stretch -> ContentScale.FillBounds
        }
}

val PlaybackSpeeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** Darkens the video only a little, because what is chosen shows on it. */
internal const val DIM = .2f

/**
 * Whichever panel is [open]. The video goes on under it, so nothing here may read the position.
 *
 * @param onOpen gets null to close all of them
 * @param autoplay whether the next episode plays by itself after this one
 * @param onSwitch stops the video and loads the episode, which may be the one that plays
 * @param onOpenStyles opens the page with every option of the subtitles, over these panels
 */
@Composable
internal fun PlayerPanels(
    open: PlayerPanel?,
    onOpen: (PlayerPanel?) -> Unit,
    viewModel: TvPlayerViewModel,
    autoplay: Boolean,
    onAutoplay: (Boolean) -> Unit,
    onSwitch: (KmpChapterModel) -> Unit,
    onOpenStyles: () -> Unit,
) {
    val player: Player? = viewModel.session.player
    val playback = rememberPlayback(player)
    val nowPlaying = viewModel.nowPlaying

    EpisodesPanel(open == PlayerPanel.Episodes, viewModel, onSwitch, onDismiss = { onOpen(null) })
    SubtitlesPanel(open == PlayerPanel.Subtitles, viewModel, playback, onOpenStyles, onDismiss = { onOpen(null) })
    val pictureVisible = open == PlayerPanel.Picture || open?.parent == PlayerPanel.Picture
    LaunchedEffect(pictureVisible) { if (pictureVisible) viewModel.findUpscalingSupport() }
    val upscalingSupport = viewModel.upscalingSupport ?: UpscalingSupport.None
    PicturePanel(
        visible = pictureVisible,
        playback = playback,
        pictureSize = viewModel.pictureSize,
        upscaling = viewModel.upscaling.run { if (this != Upscaling.Off && viewModel.isHdr) "$label, but not for HDR videos" else label }
            .takeIf { upscalingSupport != UpscalingSupport.None },
        nowPlaying = nowPlaying,
        server = viewModel.server,
        autoplay = autoplay,
        onAutoplay = onAutoplay,
        onOpen = onOpen,
        onSwitch = onSwitch,
    )

    // Over the panel above, which stays open
    fun back() = onOpen(open?.parent)
    ChoicePanel(
        visible = open == PlayerPanel.PictureSize,
        title = "Picture size",
        icon = Icons.Default.AspectRatio,
        choices = TvPictureSize.entries,
        label = { it.name },
        isSelected = { it == viewModel.pictureSize },
        onChoose = { viewModel.pictureSize = it },
        onDismiss = ::back,
    )
    ChoicePanel(
        visible = open == PlayerPanel.Speed,
        title = "Speed",
        icon = Icons.Default.Speed,
        choices = PlaybackSpeeds,
        label = ::formatSpeed,
        isSelected = { it == playback.speed },
        onChoose = { player?.setPlaybackSpeed(it) },
        onDismiss = ::back,
    )
    ChoicePanel(
        visible = open == PlayerPanel.Upscaling,
        title = "Upscaling",
        icon = Icons.Default.Hd,
        choices = allowedUpscaling(upscalingSupport),
        label = { it.label },
        detail = { it.tvDetail },
        isSelected = { it == viewModel.upscaling },
        onChoose = viewModel::changeUpscaling,
        onDismiss = ::back,
    )
    ChoicePanel(
        visible = open == PlayerPanel.Audio,
        title = "Audio track",
        icon = Icons.Default.Audiotrack,
        choices = playback.audio,
        label = { it.label },
        isSelected = { it.selected },
        onChoose = { player?.selectAudio(it) },
        onDismiss = ::back,
    )
}

private fun Player.selectAudio(option: AudioOption) {
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndices))
        .build()
}

/** What the panels show about the player. */
@Stable
private class Playback(player: Player?) {
    var tracks by mutableStateOf(player?.currentTracks ?: Tracks.EMPTY)
    var speed by mutableFloatStateOf(player?.playbackParameters?.speed ?: 1f)
    val audio by derivedStateOf { audioOptions(tracks) }

    /** Off, whether or not the video has any. */
    var textIsOff by mutableStateOf(player?.trackSelectionParameters.hasNoText())
}

private fun TrackSelectionParameters?.hasNoText() = this != null && C.TRACK_TYPE_TEXT in disabledTrackTypes

@Composable
private fun rememberPlayback(player: Player?): Playback {
    val playback = remember(player) { Playback(player) }
    DisposableEffect(playback) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                playback.tracks = tracks
            }

            override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                playback.textIsOff = parameters.hasNoText()
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                playback.speed = playbackParameters.speed
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    return playback
}

@Composable
private fun EpisodesPanel(
    visible: Boolean,
    viewModel: TvPlayerViewModel,
    onSwitch: (KmpChapterModel) -> Unit,
    onDismiss: () -> Unit,
) {
    val nowPlaying = viewModel.nowPlaying
    val watched by viewModel.watched.collectAsState()
    TvPanel(
        visible = visible,
        title = "Episodes",
        subtitle = nowPlaying?.show?.title ?: "Open the show again to choose another episode",
        items = remember(visible, nowPlaying, watched) {
            if (visible && nowPlaying != null) episodeItems(nowPlaying, watched, onSwitch) else emptyList()
        },
        onDismiss = onDismiss,
        dim = DIM,
    )
}

/** The newest first, as Details shows them. */
private fun episodeItems(
    nowPlaying: NowPlaying,
    watched: Set<String>,
    onSwitch: (KmpChapterModel) -> Unit,
): List<TvPanelItem> {
    val episodes = nowPlaying.show.episodesOldestFirst().asReversed()
    // A source can list a URL twice, and keys must be unique
    val keys = gridItemKeys(episodes.map { it.url })
    return episodes.mapIndexed { index, episode ->
        val isPlaying = episode.url == nowPlaying.episode.url
        val isWatched = episode.url in watched
        TvPanelItem(
            key = keys[index],
            title = episode.name,
            detail = if (isPlaying) "Playing" else if (isWatched) "Watched" else null,
            icon = when {
                isPlaying -> Icons.Default.Equalizer
                isWatched -> Icons.Default.CheckCircle
                else -> Icons.Default.RadioButtonUnchecked
            },
            selected = isPlaying,
        ) { if (!isPlaying) onSwitch(episode) }
    }
}

@Composable
private fun SubtitlesPanel(
    visible: Boolean,
    viewModel: TvPlayerViewModel,
    playback: Playback,
    onOpenStyles: () -> Unit,
    onDismiss: () -> Unit,
) {
    val session = viewModel.session
    val style by session.subtitleSettings.style.collectAsState(SubtitleStyle())
    val tracks = session.textTracks.filter { it.group.isSupported }
    // Until the tracks are known, one of them may still come on
    val isOff = playback.textIsOff || (!playback.tracks.isEmpty && tracks.none { it.selected })
    TvPanel(
        visible = visible,
        title = "Subtitles",
        subtitle = when {
            tracks.isNotEmpty() -> "Changes show right away"
            playback.tracks.isEmpty -> "The video isn't loaded yet"
            else -> "This video has no subtitles"
        },
        items = buildList {
            tracks.forEachIndexed { index, track ->
                add(choice("track:$index", track.label, Icons.Default.Subtitles, track.selected) { session.selectTextTrack(track) })
            }
            add(
                choice("off", "Off", Icons.Default.SubtitlesOff, isOff) { session.selectTextTrack(null) }
            )
            if (tracks.isNotEmpty()) {
                add(
                    level("size", "Size", style.sizePercent, Icons.Default.FormatSize) { direction ->
                        viewModel.changeSubtitles { it.copy(sizePercent = it.sizePercent + direction * 10) }
                    }
                )
                add(
                    level("raise", "Raise from bottom", style.raisePercent, Icons.Default.VerticalAlignBottom) { direction ->
                        viewModel.changeSubtitles { it.copy(raisePercent = it.raisePercent + direction) }
                    }
                )
                add(
                    TvPanelItem(
                        key = "styles",
                        title = "Font, color and edge",
                        icon = Icons.Default.Palette,
                        trailing = Icons.Default.ChevronRight,
                        closes = false,
                        onClick = onOpenStyles,
                    )
                )
            }
        },
        onDismiss = onDismiss,
        dim = DIM,
    )
}

/** One of several, applied at once. The panel stays open, because the result shows on the video. */
private fun choice(
    key: String,
    title: String,
    icon: ImageVector,
    selected: Boolean,
    detail: String? = null,
    onChoose: () -> Unit,
) = TvPanelItem(
    key = key,
    title = title,
    detail = detail,
    icon = icon,
    // Focus hides the color of the selected row
    trailing = Icons.Default.Check.takeIf { selected },
    selected = selected,
    closes = false,
    onClick = onChoose,
)

/** A percentage. OK does the same as Right. */
private fun level(key: String, title: String, percent: Int, icon: ImageVector, onChange: (direction: Int) -> Unit) = TvPanelItem(
    key = key,
    title = title,
    detail = "$percent%, Left and Right change it",
    icon = icon,
    trailing = Icons.Default.UnfoldMore,
    closes = false,
    onLeftRight = onChange,
) { onChange(1) }

/** @param upscaling the mode. Null when this TV can't upscale, and until that is known. */
@Composable
private fun PicturePanel(
    visible: Boolean,
    playback: Playback,
    pictureSize: TvPictureSize,
    upscaling: String?,
    nowPlaying: NowPlaying?,
    server: String?,
    autoplay: Boolean,
    onAutoplay: (Boolean) -> Unit,
    onOpen: (PlayerPanel?) -> Unit,
    onSwitch: (KmpChapterModel) -> Unit,
) {
    fun opens(panel: PlayerPanel, title: String, value: String?, icon: ImageVector) = TvPanelItem(
        key = panel.name,
        title = title,
        detail = value,
        icon = icon,
        trailing = Icons.Default.ChevronRight,
        closes = false,
    ) { onOpen(panel) }

    val audio = playback.audio
    TvPanel(
        visible = visible,
        title = "Picture and speed",
        subtitle = null,
        items = buildList {
            add(opens(PlayerPanel.PictureSize, "Picture size", pictureSize.name, Icons.Default.AspectRatio))
            add(opens(PlayerPanel.Speed, "Speed", formatSpeed(playback.speed), Icons.Default.Speed))
            if (upscaling != null) add(opens(PlayerPanel.Upscaling, "Upscaling", upscaling, Icons.Default.Hd))
            if (audio.size > 1) {
                add(opens(PlayerPanel.Audio, "Audio track", audio.find { it.selected }?.label, Icons.Default.Audiotrack))
            }
            if (nowPlaying != null) {
                add(
                    TvPanelItem(
                        key = "server",
                        title = "Server",
                        detail = server,
                        icon = Icons.Default.Dns,
                        trailing = Icons.Default.ChevronRight,
                    ) { onSwitch(nowPlaying.episode) }
                )
            }
            add(
                TvPanelItem(
                    key = "autoplay",
                    title = "Autoplay next episode",
                    detail = if (autoplay) "On" else "Off",
                    icon = Icons.Default.SkipNext,
                    closes = false,
                ) { onAutoplay(!autoplay) }
            )
        },
        onDismiss = { onOpen(null) },
        dim = DIM,
    )
}

/** Opens over another panel. */
@Composable
private fun <T> ChoicePanel(
    visible: Boolean,
    title: String,
    icon: ImageVector,
    choices: List<T>,
    label: (T) -> String,
    detail: (T) -> String? = { null },
    isSelected: (T) -> Boolean,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) = TvPanel(
    visible = visible,
    title = title,
    subtitle = "Changes show right away",
    items = choices.mapIndexed { index, choice ->
        choice("$index", label(choice), icon, isSelected(choice), detail(choice)) { onChoose(choice) }
    },
    onDismiss = onDismiss,
    // The panel under it already does
    dim = 0f,
)
