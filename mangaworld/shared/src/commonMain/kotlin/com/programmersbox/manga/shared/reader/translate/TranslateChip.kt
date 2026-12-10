package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** "Translated", "No text" and same-language chips go away after this; work-in-progress and failure stay. */
private const val CHIP_HIDE_MILLIS = 3_000L
private const val CHIP_RISE_MILLIS = 350
private val ChipColor = Color(0xF016181D)

internal data class ChipMessage(
    val text: String,
    val spinner: Boolean = false,
    val retry: Boolean = false,
    val autoHide: Boolean = false,
)

/**
 * The chip for the visible page. [pageNumber] is 1-based; [readyAhead] are the 1-based numbers of
 * the following pages already translated, in order.
 */
internal fun chipMessage(stage: PageStage?, pageNumber: Int, readyAhead: List<Int>): ChipMessage? = when (stage) {
    PageStage.Finding -> ChipMessage("Finding text · page $pageNumber", spinner = true)
    is PageStage.Found -> ChipMessage("Reading ${stage.bubbles.size} ${if (stage.bubbles.size == 1) "bubble" else "bubbles"}", spinner = true)
    PageStage.Lettering -> ChipMessage("Lettering page $pageNumber", spinner = true)
    is PageStage.Done -> ChipMessage(
        text = when (readyAhead.size) {
            0 -> "Translated"
            1 -> "Translated · page ${readyAhead[0]} ready"
            else -> "Translated · pages ${readyAhead[0]} and ${readyAhead[1]} ready"
        },
        autoHide = true,
    )

    PageStage.NoText -> ChipMessage("No text on this page", autoHide = true)
    // Permanent failures (long strip, unsupported device) show the reason only: retrying can't help.
    is PageStage.Failed ->
        if (stage.retryable) ChipMessage("Couldn't translate: ${stage.message} ·", retry = true)
        else ChipMessage(stage.message)

    PageStage.SameLanguage -> ChipMessage("Page is already in the target language", autoHide = true)
    null -> null
}

/** Top-centre status chip for the visible page ([currentPage] is 0-based in [pages]). Only while translation is on. */
@Composable
internal fun TranslateStatusChip(
    translation: ReaderTranslation,
    pages: List<String>,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    val enabled by translation.enabled.collectAsState()
    val url = pages.getOrNull(currentPage)
    val message = if (enabled && url != null) {
        val stage by remember(translation, url) { translation.pageState(url) }.collectAsState()
        val ahead = remember(pages, currentPage) { pages.drop(currentPage + 1).take(2) }
        val aheadDone by remember(ahead) {
            if (ahead.isEmpty()) flowOf(emptyList())
            else combine(ahead.map(translation::pageState)) { states -> states.map { it is PageStage.Done } }
        }.collectAsState(emptyList())
        // Only pages ready in a row from the next one count as "ready ahead".
        val ready = aheadDone.takeWhile { it }.indices.map { currentPage + 2 + it }
        chipMessage(stage, currentPage + 1, ready)
    } else {
        null
    }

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
        val shown = last ?: return@AnimatedVisibility
        Surface(shape = RoundedCornerShape(18.dp), color = ChipColor, contentColor = Color.White) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                if (shown.spinner) {
                    CircularProgressIndicator(color = Lemon, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
                }
                Text(shown.text, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (shown.retry && url != null) {
                    Text(
                        "Retry",
                        color = Lemon,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { translation.retry(url) },
                    )
                }
            }
        }
    }
}
