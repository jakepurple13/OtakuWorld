package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** "Translated", "No text" and same-language chips go away after this; work-in-progress and failure stay. */
private const val CHIP_HIDE_MILLIS = 3_000L
private const val CHIP_RISE_MILLIS = 350
private val ChipColor = Color(0xF016181D)
private val SegmentTrack = Color.White.copy(alpha = .2f)
private const val CHIP_LABEL_MILLIS = 200
private const val CHIP_SEGMENT_MILLIS = 300

/** The four steps the chip shows while a page is worked on, in order. */
internal enum class ChipStep { Find, Read, Translate, Letter }

/**
 * Where the page is: steps before [step] are full, steps after it empty. [fraction] fills [step];
 * null means it has no measurable progress and runs indeterminate.
 */
internal data class ChipProgress(val step: ChipStep, val fraction: Float? = null)

internal data class ChipMessage(
    val text: String,
    val progress: ChipProgress? = null,
    val retry: Boolean = false,
    val autoHide: Boolean = false,
    /** Shows "Add a reader", which opens Manga page translation in Settings. */
    val addReader: Boolean = false,
    /** Shown once per chapter (see [ChipRepeat]): later pages with the same key stay quiet. */
    val onceKey: String? = null,
)

/** How often a chip that carries a [ChipMessage.onceKey] may show. */
internal enum class ChipRepeat { OncePerChapter, Never }

/** The "Translated · page N ready" chip: once per chapter. One-line switch to [ChipRepeat.Never]. */
internal val ReadyChipRepeat = ChipRepeat.OncePerChapter

private const val READY_KEY = "ready"
private const val LONG_STRIP_KEY = "longStrip"

/** "No text" on a page a user reader reads: the text finder, not the reader, may be what missed it. */
internal const val NO_TEXT_USER_READER =
    "No text found on this page. The text finder may not see this script; your reader only runs on text the finder finds."

/**
 * The chip for the visible page. [pageNumber] is 1-based; [readyAhead] are the 1-based numbers of
 * the following pages already translated, in order. [userReader]: a user reader reads the page.
 */
internal fun chipMessage(stage: PageStage?, pageNumber: Int, readyAhead: List<Int>, userReader: Boolean = false): ChipMessage? = when (stage) {
    PageStage.Finding -> ChipMessage("Finding text · page $pageNumber", ChipProgress(ChipStep.Find))
    is PageStage.Found -> ChipMessage(
        "Reading ${stage.bubbles.size} ${if (stage.bubbles.size == 1) "bubble" else "bubbles"}",
        ChipProgress(ChipStep.Read),
    )

    // With a size and bytes done the Translate segment fills by bytes; otherwise (ML Kit) it runs indeterminate.
    is PageStage.DownloadingPack -> {
        val total = stage.pack.bytes?.takeIf { it > 0 }
        val done = stage.doneBytes
        if (total != null && done != null) {
            ChipMessage(
                "Downloading ${stage.pack.label} · ${megabytes(done)} of ${megabytes(total)} MB",
                ChipProgress(ChipStep.Translate, (done.toFloat() / total).coerceIn(0f, 1f)),
            )
        } else {
            ChipMessage("Downloading ${stage.pack.label}", ChipProgress(ChipStep.Translate))
        }
    }

    is PageStage.Translating -> ChipMessage(
        "Translating ${(stage.done + 1).coerceAtMost(stage.total)} of ${stage.total}",
        ChipProgress(ChipStep.Translate, if (stage.total > 0) stage.done.toFloat() / stage.total else 0f),
    )

    PageStage.Lettering -> ChipMessage("Lettering page $pageNumber", ChipProgress(ChipStep.Letter))
    is PageStage.Done -> {
        val ahead = if (ReadyChipRepeat == ChipRepeat.Never) emptyList() else readyAhead
        ChipMessage(
            text = when (ahead.size) {
                0 -> "Translated"
                1 -> "Translated · page ${ahead[0]} ready"
                else -> "Translated · pages ${ahead[0]} and ${ahead[1]} ready"
            },
            autoHide = true,
            onceKey = if (ahead.isEmpty()) null else READY_KEY,
        )
    }

    PageStage.NoText -> ChipMessage(if (userReader) NO_TEXT_USER_READER else "No text on this page", autoHide = true)
    // Stays, like a failure, so its action can be reached.
    is PageStage.NoReader -> ChipMessage("No reader for ${packLanguageName(stage.language)}", addReader = true)
    // Permanent failures (long strip, unsupported device) show the reason only: retrying can't help.
    is PageStage.Failed ->
        if (stage.retryable) ChipMessage(stage.message, retry = true)
        else ChipMessage(stage.message, onceKey = if (stage.message.startsWith("Long-strip")) LONG_STRIP_KEY else null)

    PageStage.SameLanguage -> ChipMessage("Page is already in the target language", autoHide = true)
    null -> null
}

/** [bytes] in decimal megabytes with one decimal, rounded half up: 3_850_000 -> "3.9". */
private fun megabytes(bytes: Long): String {
    val tenths = (bytes + 50_000) / 100_000
    return "${tenths / 10}.${tenths % 10}"
}

/** Top-centre status chip for the visible page ([currentPage] is 0-based in [pages]). Only while translation is on. */
@Composable
internal fun TranslateStatusChip(
    translation: ReaderTranslation,
    pages: List<String>,
    currentPage: Int,
    modifier: Modifier = Modifier,
    onAddReader: () -> Unit = {},
) {
    val enabled by translation.enabled.collectAsState()
    val url = pages.getOrNull(currentPage)
    val shown = if (enabled && url != null) {
        val stage by remember(translation, url) { translation.pageState(url) }.collectAsState()
        val ahead = remember(pages, currentPage) { pages.drop(currentPage + 1).take(2) }
        val aheadDone by remember(ahead) {
            if (ahead.isEmpty()) flowOf(emptyList())
            else combine(ahead.map(translation::pageState)) { states -> states.map { it is PageStage.Done } }
        }.collectAsState(emptyList())
        // Only pages ready in a row from the next one count as "ready ahead".
        val ready = aheadDone.takeWhile { it }.indices.map { currentPage + 2 + it }
        // A failed bubble edit or retranslation is told over the page's own message.
        val bubbleFailure = remember(translation, url) { translation.bubbleWork(url) }.collectAsState().value?.failure
        val languages by translation.languages.collectAsState()
        val readers by translation.fromRows.collectAsState()
        bubbleFailure?.let { ChipMessage(it) } ?: chipMessage(stage, currentPage + 1, ready, languages.readByUserReader(readers))
    } else {
        null
    }
    // Once-only chips: the first page to show one keeps it; other pages of the chapter skip it.
    val chapterKey = pages.firstOrNull()
    val shownOn = remember(chapterKey) { mutableMapOf<String, String?>() }
    val message = shown?.takeIf { m -> m.onceKey == null || shownOn.getOrPut(m.onceKey) { url } == url }

    // Hidden per page: an equal message on another page shows again.
    var hidden by remember { mutableStateOf<Pair<String?, ChipMessage>?>(null) }
    LaunchedEffect(url, message) {
        if (message?.autoHide == true) {
            delay(CHIP_HIDE_MILLIS)
            hidden = url to message
        }
    }
    // Keeps the last message on screen while the chip animates out.
    var last by remember { mutableStateOf<ChipMessage?>(null) }
    if (message != null) last = message
    val rise = with(LocalDensity.current) { 10.dp.roundToPx() }

    AnimatedVisibility(
        visible = message != null && hidden != (url to message),
        enter = fadeIn(tween(CHIP_RISE_MILLIS)) + slideInVertically(tween(CHIP_RISE_MILLIS)) { rise },
        exit = fadeOut(tween(CHIP_RISE_MILLIS)),
        modifier = modifier,
    ) {
        val current = last ?: return@AnimatedVisibility
        Surface(shape = RoundedCornerShape(18.dp), color = ChipColor, contentColor = Color.White) {
            val progress = current.progress
            if (progress != null) {
                ChipSteps(current.text, progress)
                return@Surface
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(current.text, fontSize = 12.5.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (current.retry && url != null) {
                    Text(
                        "Retry",
                        color = Lemon,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { translation.retry(url) },
                    )
                }
                if (current.addReader) {
                    Text(
                        "Add a reader",
                        color = Lemon,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onAddReader),
                    )
                }
            }
        }
    }
}

/** The label over four segments: Find, Read, Translate, Letter. */
@Composable
private fun ChipSteps(text: String, progress: ChipProgress) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        AnimatedContent(
            targetState = text,
            transitionSpec = { fadeIn(tween(CHIP_LABEL_MILLIS)) togetherWith fadeOut(tween(CHIP_LABEL_MILLIS)) },
            label = "translateChipLabel",
        ) { label ->
            Text(label, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ChipStep.entries.forEach { step ->
                val segment = Modifier.width(36.dp).height(3.dp)
                val fraction = progress.fraction
                if (step == progress.step && fraction == null) {
                    LinearProgressIndicator(color = Lemon, trackColor = SegmentTrack, modifier = segment)
                } else {
                    val target = when {
                        step < progress.step -> 1f
                        step > progress.step -> 0f
                        else -> fraction ?: 0f
                    }
                    val fill by animateFloatAsState(target, tween(CHIP_SEGMENT_MILLIS), label = "translateChipSegment")
                    LinearProgressIndicator(
                        progress = { fill },
                        color = Lemon,
                        trackColor = SegmentTrack,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                        modifier = segment,
                    )
                }
            }
        }
    }
}
