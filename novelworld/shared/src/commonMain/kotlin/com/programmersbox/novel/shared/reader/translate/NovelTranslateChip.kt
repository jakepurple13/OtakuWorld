package com.programmersbox.novel.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.translation.languageName
import com.programmersbox.novel.shared.translate.NovelTranslation
import com.programmersbox.novel.shared.translate.RunStatus
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

internal enum class ChipAction { Retry, Cancel, Pick }

/** [fraction] null = no bar. [autoHide]: it leaves after a moment. */
internal data class NovelChip(val text: String, val fraction: Float?, val action: ChipAction?, val autoHide: Boolean)

/** The same while only a count in the text changes. */
private val NovelChip.kind get() = text.filterNot(Char::isDigit) to action

/** What the chip says for [status]; null = no chip. */
internal fun novelChip(status: RunStatus?, target: String?, nextReady: Boolean): NovelChip? {
    fun chip(text: String, fraction: Float? = null, action: ChipAction? = null, autoHide: Boolean = false) =
        NovelChip(text, fraction, action, autoHide)
    return when (status) {
        null -> null
        is RunStatus.DownloadingPack -> chip("Downloading ${status.label}", fraction = status.fraction)
        is RunStatus.WaitingForWifi -> chip("${status.label} is waiting for Wi-Fi", action = ChipAction.Cancel)
        is RunStatus.Translating -> chip(
            "Translating ${status.number} of ${status.total}",
            fraction = status.number.toFloat() / status.total.coerceAtLeast(1),
        )

        RunStatus.Finished -> chip(if (nextReady) "Translated · next chapter ready" else "Translated", autoHide = true)
        is RunStatus.Incomplete -> chip(
            if (status.failed == 1) "1 paragraph was not translated" else "${status.failed} paragraphs were not translated",
            action = ChipAction.Retry,
        )

        is RunStatus.Stopped -> chip(status.message, action = ChipAction.Retry.takeIf { status.retryable })
        RunStatus.SameLanguage -> chip(
            "This chapter is already in ${target?.let(::languageName) ?: "the target language"}",
            autoHide = true,
        )

        RunStatus.UnknownLanguage -> chip("Couldn't tell the language", action = ChipAction.Pick)
    }
}

internal fun NovelTranslation.onChipAction(action: ChipAction, onPick: () -> Unit) {
    when (action) {
        ChipAction.Retry -> retry()
        // Never turns it back on
        ChipAction.Cancel -> if (enabled.value) toggle()
        ChipAction.Pick -> onPick()
    }
}

/**
 * 文A's tap, and T. [turnedOn] counts the taps that asked for a translation: the answer can be the one the chip
 * already gave and hid, such as "already in English", which the status alone doesn't show.
 */
internal class TranslateToggle(private val translation: NovelTranslation) : () -> Unit {
    var turnedOn by mutableIntStateOf(0)
        private set

    override fun invoke() {
        if (!translation.enabled.value) turnedOn++
        translation.toggle()
    }
}

internal const val NOVEL_CHIP_TAG = "novelChip"

/** Between the chip and the bottom edge while the bars are hidden. */
internal val CHIP_EDGE_GAP = 16.dp

private const val SHOWN_MILLIS = 350
private const val MOVE_MILLIS = 300
private val HIDE_AFTER = 3.seconds
private val ChipColor = Color(0xFF2B2930)

/**
 * The status chip, over the page it fills: just above the bottom bar, whose height is [barHeight], and at the
 * bottom edge while the bar is away. A change of [askedAgain] shows a chip that had hidden itself.
 */
@Composable
internal fun NovelTranslateChip(
    chip: NovelChip?,
    barShown: Boolean,
    barHeight: Dp,
    onAction: (ChipAction) -> Unit,
    modifier: Modifier = Modifier,
    askedAgain: Int = 0,
) {
    var timedOut by remember(chip, askedAgain) { mutableStateOf(false) }
    LaunchedEffect(chip, askedAgain) {
        if (chip?.autoHide == true) {
            delay(HIDE_AFTER)
            timedOut = true
        }
    }
    // Kept while it leaves
    var last by remember { mutableStateOf(chip) }
    if (chip != null) last = chip
    val edge = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + CHIP_EDGE_GAP
    val bottom by animateDpAsState(if (barShown) barHeight else edge, tween(MOVE_MILLIS), label = "chipBottom")
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = chip != null && !timedOut,
            enter = fadeIn(tween(SHOWN_MILLIS)) + slideInVertically(tween(SHOWN_MILLIS)) { it / 4 },
            exit = fadeOut(tween(SHOWN_MILLIS)) + slideOutVertically(tween(SHOWN_MILLIS)) { it / 4 },
            modifier = Modifier.padding(bottom = bottom.coerceAtLeast(0.dp), start = 16.dp, end = 16.dp),
        ) {
            // One on its way out takes no presses
            last?.let { shown -> ChipSurface(shown) { if (chip != null && !timedOut) onAction(it) } }
        }
    }
}

@Composable
private fun ChipSurface(chip: NovelChip, onAction: (ChipAction) -> Unit) {
    // What a screen reader is told: the text as a new status began, so a count going up isn't read out
    val announcement = remember(chip.kind) { chip.text }
    Surface(
        color = ChipColor,
        contentColor = Color.White,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 4.dp,
        modifier = Modifier.testTag(NOVEL_CHIP_TAG),
    ) {
        // Beside the content, not around it: its changes aren't announced
        Box(
            Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            }.size(1.dp)
        )
        AnimatedContent(
            targetState = chip,
            // A count going up changes in place
            contentKey = { it.kind },
            transitionSpec = { fadeIn(tween(MOVE_MILLIS)) togetherWith fadeOut(tween(MOVE_MILLIS)) },
            label = "chipContent",
            modifier = Modifier.animateContentSize(),
        ) { shown ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(shown.text, style = MaterialTheme.typography.bodySmall)
                    shown.fraction?.let { fraction ->
                        val progress by animateFloatAsState(fraction, tween(MOVE_MILLIS), label = "chipProgress")
                        LinearProgressIndicator(
                            progress = { progress },
                            color = TranslateLemon,
                            trackColor = Color.White.copy(alpha = .2f),
                            drawStopIndicator = {},
                            modifier = Modifier.width(150.dp),
                        )
                    }
                }
                shown.action?.let { action ->
                    TextButton(
                        onClick = { onAction(action) },
                        colors = ButtonDefaults.textButtonColors(contentColor = TranslateLemon),
                    ) { Text(action.name) }
                }
            }
        }
    }
}
