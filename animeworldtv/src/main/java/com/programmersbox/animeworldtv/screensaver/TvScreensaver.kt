package com.programmersbox.animeworldtv.screensaver

import android.animation.ValueAnimator
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.ColorVisionBox
import com.programmersbox.animeworldtv.ui.TvColorVision
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.NewSettingsHandling.Companion.COLOR_VISION_STRENGTH_DEFAULT
import com.programmersbox.datastore.ScreensaverType
import com.programmersbox.datastore.Settings
import com.programmersbox.kmpuiviews.screensaver.CoverCarouselViewModel
import com.programmersbox.kmpuiviews.screensaver.HistoryFeedViewModel
import com.programmersbox.kmpuiviews.screensaver.StatsDashboardViewModel
import com.programmersbox.kmpuiviews.theme.colorvision.colorVisionSupported
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the screensaver can show besides the clock. The phone has more kinds. */
enum class TvScreensaverKind(val stored: ScreensaverType, val label: String, val detail: String) {
    Covers(ScreensaverType.CoverCarousel, "Covers", "New episodes, or your favorites"),
    Statistics(ScreensaverType.StatsDashboard, "Statistics", "What you watched, in numbers"),
    History(ScreensaverType.HistoryFeed, "History", "What you watched last"),
}

val Settings.tvScreensaver: TvScreensaverKind
    get() = TvScreensaverKind.entries.find { it.stored == screensaverType } ?: TvScreensaverKind.Covers

/** How long a title shows. */
private const val SLIDE_MILLIS = 20_000L
private const val FADE_MILLIS = 1_500L

/** How long before it shows a cover loads. */
private const val AHEAD_MILLIS = 5_000L

/** More would load covers all night. */
private const val MAX_SLIDES = 30

/** All of it goes round in a circle that is this wide, this fast. After 2 minutes it is on the other side. */
private val DriftSize = 64.dp
private const val DRIFT_MILLIS = 240_000L

/** Enough for a movement of less than 1 dp in a second. */
private const val TICK_MILLIS = 200L
private const val FADE_TICK_MILLIS = 33L

/** Black over everything, which leaves 60% of white. */
private const val DIM = .4f

/** Everything fits up to this one. */
private const val MAX_FONT_SCALE = 1.3f

/** How long a cover that failed isn't tried again. The network can be back by then. */
private const val FORGET_MILLIS = 60 * 60 * 1_000L

/**
 * A clock, and what [TvScreensaverKind] says. The clock alone while there is nothing to show, or it isn't known what is private.
 *
 * Everything is computed from the time, without Compose's animations: they do nothing if the user has turned animations off,
 * and it has to move even then to protect the screen.
 *
 * @param moves false if the user has turned animations off. Then it fades out, and comes back at another place.
 * @param now what time it is
 * @param cover loads a cover, and calls the last parameter if that fails
 */
@Composable
internal fun TvScreensaver(
    moves: Boolean = remember { ValueAnimator.areAnimatorsEnabled() },
    now: () -> Long = System::currentTimeMillis,
    cover: @Composable (String, Modifier, () -> Unit) -> Unit = { url, modifier, onFail -> ScreensaverCover(url, modifier, onFail) },
) {
    val settings = koinInject<NewSettingsHandling>().preferences.stored { data }
    val time = rememberTime()
    TvTheme(colorVision = rememberColorVision(settings)) {
        LimitFontScale {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    // Over the color vision correction, which can make colors brighter
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black, alpha = DIM)
                    }
            ) {
                ColorVisionBox(overVideo = false, modifier = Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val millis = time.longValue
                                val place = drift(if (moves) millis else millis - millis % SLIDE_MILLIS)
                                translationX = place.x * DriftSize.toPx()
                                translationY = place.y * DriftSize.toPx()
                                if (!moves) alpha = slideAlpha(millis)
                            }
                            .padding(horizontal = TvSizes.SafeX, vertical = TvSizes.SafeY)
                            // Absolute, as the movement is
                            .absolutePadding(right = DriftSize, bottom = DriftSize)
                    ) {
                        val kind = settings?.tvScreensaver
                        // Two kinds can have the same title, with another text
                        key(kind) {
                            val slides = when (kind) {
                                TvScreensaverKind.Covers -> newEpisodes()
                                TvScreensaverKind.History -> lastWatched(now)
                                TvScreensaverKind.Statistics -> {
                                    Statistics()
                                    emptyList()
                                }
                                null -> emptyList()
                            }
                            ClockAndSlides(slides, time, moves, now, cover)
                        }
                    }
                }
            }
        }
    }
}

/** Milliseconds since the start. Only read it while drawing: it changes all the time. */
@Composable
private fun rememberTime(): LongState {
    val time = remember { mutableLongStateOf(0) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) {
            delay(if (time.longValue.fades()) FADE_TICK_MILLIS else TICK_MILLIS)
            time.longValue = withFrameMillis { it } - start
        }
    }
    return time
}

/** Whether the next tick can be part of a fade. */
private fun Long.fades() = this % SLIDE_MILLIS !in FADE_MILLIS..SLIDE_MILLIS - FADE_MILLIS - 2 * TICK_MILLIS

/** From 0 to 1 in both directions. */
private fun drift(millis: Long): Offset {
    val turn = 2 * PI * (millis % DRIFT_MILLIS) / DRIFT_MILLIS
    return Offset((1 + cos(turn).toFloat()) / 2, (1 + sin(turn).toFloat()) / 2)
}

private fun slideAlpha(millis: Long): Float = fade(minOf(millis % SLIDE_MILLIS, SLIDE_MILLIS - millis % SLIDE_MILLIS))
private fun fade(millis: Long): Float = (millis.toFloat() / FADE_MILLIS).coerceIn(0f, 1f)

@Composable
private fun rememberColorVision(settings: Settings?): TvColorVision {
    val vision = remember { TvColorVision() }
    val type = settings?.colorBlindnessType
    val mode = settings?.colorVisionMode
    val strength = settings?.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT
    LaunchedEffect(type, mode, strength) {
        if (type != null && mode != null && colorVisionSupported()) vision.update(type, mode, strength)
    }
    return vision
}

/** @param line stands below the title */
private class Slide(val url: String, val title: String, val imageUrl: String, val line: () -> String?)

@Composable
private fun newEpisodes(): List<Slide> {
    val updates by koinViewModel<CoverCarouselViewModel>().items.collectAsStateWithLifecycle()
    return remember(updates) {
        updates.filterNot { it.isDeleted }.sortedByDescending { it.createdAt }.take(MAX_SLIDES).map { update ->
            Slide(update.url, update.notiTitle, update.imageUrl.orEmpty()) { newEpisodes(update.notiTitle, update.summaryText) }
        }
    }
}

/** "3 new episodes" out of "Title · 3 new episodes: Part 1 - Part 3". Null for an update that was saved by hand. */
private fun newEpisodes(title: String, summary: String): String? {
    val start = "$title · "
    return if (summary.startsWith(start)) summary.removePrefix(start).substringBefore(':') else null
}

@Composable
private fun lastWatched(now: () -> Long): List<Slide> {
    val history by koinViewModel<HistoryFeedViewModel>().recentlyViewed.collectAsStateWithLifecycle()
    return remember(history) {
        history.take(MAX_SLIDES).map { item ->
            Slide(item.url, item.title, item.imageUrl) {
                DateUtils.getRelativeTimeSpanString(item.timestamp, now(), DateUtils.MINUTE_IN_MILLIS).toString()
            }
        }
    }
}

/** The clock keeps its place, whatever is below it. */
@Composable
private fun BoxScope.ClockAndSlides(
    slides: List<Slide>,
    time: LongState,
    moves: Boolean,
    now: () -> Long,
    cover: @Composable (String, Modifier, () -> Unit) -> Unit,
) {
    val number by remember { derivedStateOf { time.longValue / SLIDE_MILLIS } }
    val isNextNeeded by remember { derivedStateOf { time.longValue % SLIDE_MILLIS >= SLIDE_MILLIS - AHEAD_MILLIS } }
    val isEmpty = slides.isEmpty()
    val start = remember(isEmpty) { Snapshot.withoutReadObservation { time.longValue } }
    fun slideAt(number: Long) = if (slides.isEmpty()) null else slides[(number % slides.size).toInt()]
    // A list that changes only counts from the next one, but what has left it goes at once
    val slide = remember(number, isEmpty) { slideAt(number) }?.takeIf { shown -> slides.any { it.url == shown.url } }
    val next = if (isNextNeeded) slideAt(number + 1) else null
    val isAlone = slides.size == 1
    fun alpha(): Float {
        val millis = time.longValue
        return minOf(fade(millis - start), if (isAlone) 1f else slideAlpha(millis))
    }

    val hour by remember { derivedStateOf { time.longValue / FORGET_MILLIS } }
    val failed = remember(hour) { mutableStateSetOf<String>() }
    listOfNotNull(slide, next).distinctBy { it.url }.forEach { shown ->
        key(shown.url) {
            if (shown.imageUrl.isNotBlank() && shown.imageUrl !in failed) {
                cover(
                    shown.imageUrl,
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .aspectRatio(2f / 3, matchHeightConstraintsFirst = true)
                        .graphicsLayer { alpha = if (shown === slide) alpha() else 0f }
                        .drawWithContent {
                            drawContent()
                            // Dark on the side of the text
                            val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width
                            drawRect(Brush.linearGradient(listOf(Color.Black, Color.Transparent), Offset(start, 0f), Offset(size.width / 2, 0f)))
                        },
                ) { failed += shown.imageUrl }
            }
        }
    }

    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(.6f)) {
        Clock(now)
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.height(110.dp).padding(top = 8.dp).graphicsLayer { alpha = alpha() },
        ) {
            if (slide != null) {
                Text(slide.title, fontSize = 20.sp, lineHeight = 26.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                slide.line()?.let { Text(it, fontSize = 16.sp, color = Color.White.copy(alpha = .8f), maxLines = 1) }
            }
        }
    }
}

@Composable
private fun Clock(now: () -> Long) {
    val context = LocalContext.current
    // Made anew each time, for a TV that gets another time zone or format
    fun text() = DateFormat.getTimeFormat(context).format(Date(now()))
    val text by produceState(remember { text() }) {
        while (true) {
            delay(1_000)
            value = text()
        }
    }
    // As big as it can be next to a cover, so larger letters must not make it grow
    ShrinkingText(text, with(LocalDensity.current) { 92.dp.toSp() })
}

@Composable
private fun BoxScope.Statistics() {
    val viewModel = koinViewModel<StatsDashboardViewModel>()
    Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.align(Alignment.CenterEnd).fillMaxWidth(.35f)) {
        if (viewModel.activity.isNotEmpty() && viewModel.activity != "0s") Statistic(viewModel.activity, "Time watched")
        Count(viewModel.favoritesCount, "Favorite", "Favorites")
        Count(viewModel.recentHistoryCount, "Title in History", "Titles in History")
        Count(viewModel.customListsCount, "List", "Lists")
    }
}

/** Nothing for 0, which is also what it is before it is known. */
@Composable
private fun Count(count: Int, one: String, more: String) {
    if (count > 0) Statistic("$count", if (count == 1) one else more)
}

@Composable
private fun Statistic(value: String, label: String) = Column {
    ShrinkingText(value, 36.sp)
    Text(label, fontSize = 16.sp, color = Color.White.copy(alpha = .8f), maxLines = 1)
}

/**
 * One line, in smaller letters if it is too long. It stays as high as with [size].
 * All digits are as wide, or the clock would move with its minutes.
 */
@Composable
private fun ShrinkingText(text: String, size: TextUnit) = BasicText(
    text,
    style = LocalTextStyle.current.copy(color = Color.White, fontWeight = FontWeight.Light, lineHeight = size * 1.15f, fontFeatureSettings = "tnum"),
    maxLines = 1,
    softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = size / 4, maxFontSize = size, stepSize = 1.sp),
)

@Composable
private fun LimitFontScale(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_FONT_SCALE)),
        content = content,
    )
}

@Composable
internal fun ScreensaverCover(url: String, modifier: Modifier, onFail: () -> Unit) = ImageLoaderChoice(
    imageUrl = url,
    name = "",
    placeHolder = { ColorPainter(Color.Transparent) },
    error = {
        LaunchedEffect(Unit) { onFail() }
        ColorPainter(Color.Transparent)
    },
    contentScale = ContentScale.Crop,
    modifier = modifier,
)
