package com.programmersbox.animeworldtv.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sd
import androidx.compose.material.icons.filled._4k
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadState
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.videochoice.Qualities
import com.programmersbox.anime.shared.videochoice.getQualityFromName
import com.programmersbox.anime.shared.videochoice.groupedByServer
import com.programmersbox.anime.shared.videochoice.serverLabels
import com.programmersbox.anime.shared.videoplayer.formatPlayerTime
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvCover
import com.programmersbox.animeworldtv.ui.TvCoverBackground
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.rememberWhile
import com.programmersbox.kmpmodels.KmpStorage
import kotlinx.coroutines.flow.filterNotNull

private const val FADE_MILLIS = 200

/** A second press of the OK that led to a step must not choose something in it. */
private const val IGNORE_OK_MILLIS = 500L

// Focus keys
private const val CANCEL = "cancel"
private const val RETRY = "retry"
private const val OTHER = "other"
private const val BACK = "back"

/** What [LoadingHost] shows, and whether the pages under it may react to anything. */
@Stable
internal class LoadingHostState(private val loader: EpisodeLoader, private val topPage: () -> NavKey) {

    private var opened by mutableStateOf<EpisodeLoadState?>(null)

    /** Where the load was cancelled. A source that blocks its thread keeps the loader busy with it for up to minutes. */
    private var cancelled by mutableStateOf<EpisodeLoadState?>(null)

    /**
     * The load to show. Null once its player page is open, although the loader waits there for the first picture. It
     * stays null then, so that leaving the player in the meantime doesn't bring the loading screen back. Null too once
     * the load is cancelled, although the loader may still be busy with it.
     */
    val load: EpisodeLoadState?
        get() = loader.state?.takeIf { it.action == EpisodeAction.Play && it !== opened && !hasPlayer(it) && !isCancelled(it) }

    /** Set by [LoadingHost] once it has drawn its last change. */
    internal var isShown by mutableStateOf(false)

    /**
     * While true the pages refuse focus and the remote. True as soon as there is a [load], but false only after
     * [LoadingHost] has let go of focus, or the page couldn't take it back.
     */
    val coversPages: Boolean get() = load != null || isShown

    fun decide(decision: EpisodeLoadDecision) {
        if (decision == EpisodeLoadDecision.Cancel) cancelled = loader.state
        loader.decide(decision)
    }

    suspend fun rememberOpened() = snapshotFlow { loader.state?.takeIf(::hasPlayer) }.filterNotNull().collect { opened = it }

    /** Has to run all the time, or the load after a cancelled one would count as cancelled too. */
    suspend fun forgetCancelled() = snapshotFlow {
        // Not a Boolean: when the loader ends the load at once, that would never change
        cancelled.takeIf { loader.state?.let(::isCancelled) != true }
    }.filterNotNull().collect { cancelled = null }

    /** A cancelled load may still get to another step before the loader ends it. Only a new one starts with its sources. */
    private fun isCancelled(load: EpisodeLoadState) =
        cancelled != null && (load === cancelled || load.step != EpisodeLoadStep.FetchingSources)

    private fun hasPlayer(load: EpisodeLoadState) =
        load.step == EpisodeLoadStep.OpeningPlayer && (topPage() as? VideoScreen)?.episodeUrl == load.episodeUrl
}

@Composable
internal fun rememberLoadingHostState(loader: EpisodeLoader, topPage: () -> NavKey): LoadingHostState {
    val currentTopPage by rememberUpdatedState(topPage)
    val state = remember(loader) { LoadingHostState(loader) { currentTopPage() } }
    LaunchedEffect(state) { state.rememberOpened() }
    LaunchedEffect(state) { state.forgetCancelled() }
    return state
}

/** What is between pressing Play and the player: the choice of a server, and a full screen for everything else. */
@Composable
internal fun LoadingHost(state: LoadingHostState) {
    val load = state.load
    val choice = load?.step as? EpisodeLoadStep.ChooseSource
    fun cancel() = state.decide(EpisodeLoadDecision.Cancel)

    // After the panel's own effects
    SideEffect { state.isShown = load != null }
    // Added for each load, so that it comes before the handlers of the page and the side menu
    if (load != null) BackHandler { cancel() }
    LoadingScreen(load.takeIf { choice == null }, state::decide)
    TvPanel(
        visible = choice != null,
        title = "Play ${load?.episodeName.orEmpty()}",
        subtitle = "Choose a stream",
        items = remember(choice) {
            choice?.sources.orEmpty().toPanelItems { state.decide(EpisodeLoadDecision.Pick(it)) }
        },
        onDismiss = ::cancel,
        ignoreOkMillis = IGNORE_OK_MILLIS,
    )
}

private fun List<KmpStorage>.toPanelItems(onPick: (KmpStorage) -> Unit): List<TvPanelItem> {
    val groups = groupedByServer()
    val labels = groups.serverLabels()
    // A list of pairs, because two streams may be equal
    val streams = groups.flatMap { (_, streams) ->
        streams.mapIndexed { index, stream -> stream to labels[stream].takeIf { index == 0 } }
    }
    return streams.mapIndexed { index, (stream, server) ->
        val quality = stream.quality?.takeIf { it.isNotBlank() }
        TvPanelItem(
            key = "$index",
            title = quality ?: "Stream ${index + 1}",
            detail = if (stream.subtitles.isEmpty()) null else "With subtitles",
            icon = when (getQualityFromName(quality.orEmpty())) {
                Qualities.Unknown -> Icons.Default.PlayArrow
                Qualities.P360, Qualities.P480 -> Icons.Default.Sd
                Qualities.P720, Qualities.P1080, Qualities.P1440 -> Icons.Default.Hd
                Qualities.P2160 -> Icons.Default._4k
            },
            header = server,
            // Closing it would cancel the load. The next step replaces it.
            closes = false,
        ) { onPick(stream) }
    }
}

/** Covers everything while there is a [load]. While it fades out it lets go of focus. */
@Composable
private fun LoadingScreen(load: EpisodeLoadState?, onDecision: (EpisodeLoadDecision) -> Unit) {
    val active by rememberUpdatedState(load != null)
    val shown = rememberWhile(load != null, load)
    AnimatedVisibility(load != null, enter = fadeIn(tween(FADE_MILLIS)), exit = fadeOut(tween(FADE_MILLIS))) {
        if (shown == null) return@AnimatedVisibility
        CompositionLocalProvider(LocalIsTopPage provides remember { { active } }) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    // An air mouse could click the page underneath
                    .then(if (load != null) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier)
                    .ignoreHeldOk(load, IGNORE_OK_MILLIS)
                    .focusProperties { onExit = { if (active) cancelFocusChange() } }
                    .focusGroup(),
            ) {
                TvCoverBackground(shown.posterUrl, shown.posterHeaders)
                LoadingContent(shown, onDecision)
            }
        }
    }
}

@Composable
private fun LoadingContent(load: EpisodeLoadState, onDecision: (EpisodeLoadDecision) -> Unit) {
    val failed = load.step as? EpisodeLoadStep.Failed
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .padding(horizontal = TvSizes.SafeX, vertical = TvSizes.SafeY)
            .widthIn(max = 640.dp),
    ) {
        TvCover(
            imageUrl = load.posterUrl.orEmpty(),
            headers = load.posterHeaders,
            modifier = Modifier.size(140.dp, 208.dp).clip(RoundedCornerShape(14.dp)),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                failed?.message ?: load.episodeName,
                style = MaterialTheme.typography.headlineSmall,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                load.showTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = dim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = if (failed != null) failed.detail else resumingAt(load.episodeUrl)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = dim,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (failed == null) ProgressRing()
        LoadingButtons(failed, onDecision)
    }
}

/** Where the player will start, if the episode was started before. */
@Composable
private fun resumingAt(episodeUrl: String): String? {
    val context = LocalContext.current
    return remember(context, episodeUrl) {
        context.streamPositions().getLong(episodeUrl, 0).takeIf { it > 0 }?.let { "Resuming at ${formatPlayerTime(it)}" }
    }
}

@Composable
private fun LoadingButtons(failed: EpisodeLoadStep.Failed?, onDecision: (EpisodeLoadDecision) -> Unit) {
    val memory = rememberTvFocusMemory()
    // Cancel and Back do the same, but as two buttons, so that focus goes to Try again after a failure
    val buttons = when {
        failed == null -> listOf(CANCEL)
        failed.canPickOther -> listOf(RETRY, OTHER, BACK)
        else -> listOf(RETRY, BACK)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        buttons.forEach { button ->
            key(button) {
                TvButton(
                    text = when (button) {
                        RETRY -> "Try again"
                        OTHER -> "Other server"
                        BACK -> "Back"
                        else -> "Cancel"
                    },
                    primary = button == RETRY,
                    onClick = {
                        onDecision(
                            when (button) {
                                RETRY -> EpisodeLoadDecision.Retry
                                OTHER -> EpisodeLoadDecision.PickOther
                                else -> EpisodeLoadDecision.Cancel
                            }
                        )
                    },
                    modifier = Modifier.focusMemory(memory, button),
                )
            }
        }
    }
    RestoreFocus(memory, buttons, buttons.first())
}

@Composable
internal fun ProgressRing() {
    val color = MaterialTheme.colorScheme.tertiary
    val turn = rememberInfiniteTransition(label = "ring").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "turn",
    )
    Canvas(
        Modifier
            .size(54.dp)
            .progressSemantics()
            .graphicsLayer { rotationZ = turn.value }
    ) {
        val stroke = Stroke(5.dp.toPx())
        val topLeft = Offset(stroke.width / 2, stroke.width / 2)
        val arc = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(Color.White.copy(alpha = .19f), 0f, 360f, useCenter = false, topLeft, arc, style = stroke)
        drawArc(color, -135f, 90f, useCenter = false, topLeft, arc, style = stroke)
    }
}
