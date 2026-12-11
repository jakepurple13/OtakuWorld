package com.programmersbox.manga.shared.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.isRunning
import com.programmersbox.kmpuiviews.utils.ToolbarExtra

const val TRANSLATE_QUEUE_PILL_TAG = "translate_queue_pill"
const val TRANSLATE_QUEUE_POPOVER_TAG = "translate_queue_popover"

private val Lemon = Color(0xFFFFD93B)
private val LemonInk = Color(0xFF1D1800)
private val Amber = Color(0xFF8A6A00)
private val FailedPill = Color(0xFFFFB4AB)
private val FailedInk = Color(0xFF5D1410)
private val DoneGreen = Color(0xFF8FD18F)

/** The toolbar pill's text: "Translating 2 of 5" while any chapter runs, then "1 failed" or "Translated 4". */
data class QueuePill(val kind: Kind, val count: Int, val of: Int, val progress: Float) {
    enum class Kind { Running, Failed, Finished }

    val label: String
        get() = when (kind) {
            Kind.Running -> "Translating $count of $of"
            Kind.Failed -> "$count failed"
            Kind.Finished -> "Translated $count"
        }
}

/** Null when the queue is empty. [QueuePill.progress] is translated pages over all pages, finished rows counted full. */
fun queuePill(rows: List<ChapterTranslateProgress>): QueuePill? {
    if (rows.isEmpty()) return null
    val done = rows.count { it.state is ChapterTranslationUiState.Translated }
    val failed = rows.count { it.state is ChapterTranslationUiState.Failed }
    val total = rows.sumOf { it.total }
    val pages = rows.sumOf { if (it.state is ChapterTranslationUiState.Translated) it.total else it.done }
    val progress = if (total == 0) 0f else pages.toFloat() / total
    return when {
        rows.any { it.state.isRunning } -> QueuePill(QueuePill.Kind.Running, minOf(rows.size, done + failed + 1), rows.size, progress)
        failed > 0 -> QueuePill(QueuePill.Kind.Failed, failed, rows.size, progress)
        else -> QueuePill(QueuePill.Kind.Finished, done, rows.size, 1f)
    }
}

/** The desktop toolbar's translation queue: a lemon pill while the queue has rows, opening [TranslateQueuePanel]. */
class TranslateQueueToolbarExtra(private val queue: DesktopChapterTranslateQueue) : ToolbarExtra {
    @Composable
    override fun Content(modifier: Modifier) {
        val rows by remember(queue) { queue.observe() }.collectAsState(emptyList())
        TranslateQueuePanel(
            rows = rows,
            onCancel = queue::cancel,
            onRetry = queue::retry,
            onClearFinished = queue::clearFinished,
            modifier = modifier,
        )
    }
}

@Composable
fun TranslateQueuePanel(
    rows: List<ChapterTranslateProgress>,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pill = queuePill(rows)
    // Keeps the last pill on screen while it scales out.
    val last = remember { LastPill() }
    if (pill != null) last.pill = pill
    val shown = pill ?: last.pill
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(pill == null) { if (pill == null) open = false }

    AnimatedVisibility(
        visible = pill != null,
        enter = scaleIn(initialScale = 0.4f, transformOrigin = TransformOrigin(1f, 0.5f)) + fadeIn(),
        exit = scaleOut(targetScale = 0.4f, transformOrigin = TransformOrigin(1f, 0.5f)) + fadeOut(),
        modifier = modifier,
    ) {
        Box {
            shown?.let { QueuePillButton(it, open = open, onClick = { open = !open }) }
            QueuePopover(
                open = open,
                rows = rows,
                onDismiss = { open = false },
                onCancel = onCancel,
                onRetry = onRetry,
                onClearFinished = onClearFinished,
            )
        }
    }
}

private class LastPill {
    var pill: QueuePill? = null
}

@Composable
private fun QueuePillButton(pill: QueuePill, open: Boolean, onClick: () -> Unit) {
    val failed = pill.kind == QueuePill.Kind.Failed
    val container by animateColorAsState(if (failed) FailedPill else Lemon)
    val ink = if (failed) FailedInk else LemonInk
    val progress by animateFloatAsState(pill.progress)
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(container)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "${pill.label}. ${if (open) "Close" else "Open"} queue" }
            .testTag(TRANSLATE_QUEUE_PILL_TAG),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 10.dp, end = 14.dp),
        ) {
            Text("文A", color = ink, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold, color = ink)
                when (pill.kind) {
                    QueuePill.Kind.Running -> {
                        Text("Translating ", style = style)
                        RollingCount(pill.count, style)
                        Text(" of ", style = style)
                        RollingCount(pill.of, style)
                    }

                    QueuePill.Kind.Failed -> {
                        RollingCount(pill.count, style)
                        Text(" failed", style = style)
                    }

                    QueuePill.Kind.Finished -> {
                        Text("Translated ", style = style)
                        RollingCount(pill.count, style)
                    }
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .background(ink.copy(alpha = 0.45f)),
        )
    }
}

@Composable
private fun RollingCount(value: Int, style: androidx.compose.ui.text.TextStyle) {
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            if (targetState > initialState) {
                slideInVertically { it } + fadeIn() togetherWith slideOutVertically { -it } + fadeOut()
            } else {
                slideInVertically { -it } + fadeIn() togetherWith slideOutVertically { it } + fadeOut()
            }
        },
        label = "queue count",
    ) { Text("$it", style = style) }
}

@Composable
private fun QueuePopover(
    open: Boolean,
    rows: List<ChapterTranslateProgress>,
    onDismiss: () -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearFinished: () -> Unit,
) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = open
    if (!visible.currentState && !visible.targetState) return
    val gap = with(LocalDensity.current) { 44.dp.roundToPx() }
    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(0, gap),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = visible,
            enter = scaleIn(initialScale = 0.85f, transformOrigin = TransformOrigin(1f, 0f)) + fadeIn(),
            exit = scaleOut(targetScale = 0.85f, transformOrigin = TransformOrigin(1f, 0f)) + fadeOut(),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 8.dp,
                modifier = Modifier.width(320.dp).testTag(TRANSLATE_QUEUE_POPOVER_TAG),
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
                    ) {
                        Text("Translating chapters", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.weight(1f))
                        Text(
                            "One at a time",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (rows.isEmpty()) {
                        Text(
                            "Nothing queued",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 360.dp).padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            items(rows, key = { it.chapterUrl }) { row ->
                                QueueRow(row, onCancel = onCancel, onRetry = onRetry, modifier = Modifier.animateItem())
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
                    ) {
                        Text(
                            "Not kept after you quit",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = onClearFinished,
                            enabled = rows.any { it.state is ChapterTranslationUiState.Translated },
                        ) { Text("Clear finished") }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    row: ChapterTranslateProgress,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = row.state
    val finished = state is ChapterTranslationUiState.Translated || state is ChapterTranslationUiState.Failed
    val dark = MaterialTheme.colorScheme.surfaceContainerHigh.luminance() < 0.5f
    val barColor = when (state) {
        is ChapterTranslationUiState.Translated -> DoneGreen
        is ChapterTranslationUiState.Failed -> MaterialTheme.colorScheme.error
        else -> if (dark) Lemon else Amber
    }
    val fraction = when {
        state is ChapterTranslationUiState.Translated -> 1f
        row.total == 0 -> 0f
        else -> row.done.toFloat() / row.total
    }
    val bar by animateFloatAsState(fraction)
    val count = when {
        state is ChapterTranslationUiState.Translated -> "${row.total} / ${row.total}"
        state is ChapterTranslationUiState.Queued && (state.downloading || row.done == 0) -> ""
        row.total == 0 -> ""
        else -> "${row.done} / ${row.total}"
    }
    val (line, lineColor) = when (state) {
        is ChapterTranslationUiState.Queued -> (if (state.downloading) "Downloading" else "Queued") to MaterialTheme.colorScheme.onSurfaceVariant
        is ChapterTranslationUiState.Translating -> "Translating" to MaterialTheme.colorScheme.onSurfaceVariant
        is ChapterTranslationUiState.WaitingForWifi -> "Waiting for Wi-Fi" to MaterialTheme.colorScheme.onSurfaceVariant
        is ChapterTranslationUiState.Failed -> "Failed · ${state.message}" to MaterialTheme.colorScheme.error
        is ChapterTranslationUiState.Translated -> "Done · ${languageCode(state.target)}" to (if (dark) DoneGreen else MaterialTheme.colorScheme.onSurface)
        ChapterTranslationUiState.None -> "" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.chapterName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    " · ${row.mangaTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val barModifier = Modifier.weight(1f).height(5.dp)
                if (state is ChapterTranslationUiState.Queued && state.downloading) {
                    LinearProgressIndicator(modifier = barModifier, color = barColor, trackColor = MaterialTheme.colorScheme.outlineVariant)
                } else {
                    LinearProgressIndicator(
                        progress = { bar },
                        modifier = barModifier,
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                        drawStopIndicator = {},
                    )
                }
                Text(
                    count,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 40.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(line, style = MaterialTheme.typography.labelMedium, color = lineColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (state is ChapterTranslationUiState.Failed) {
                    Text(
                        "Retry",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (dark) Lemon else Amber,
                        modifier = Modifier.clickable { onRetry(row.chapterUrl) },
                    )
                }
            }
        }
        val action = if (finished) "Remove" else "Cancel"
        IconButton(onClick = { onCancel(row.chapterUrl) }, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Default.Close, contentDescription = "$action ${row.chapterName}", modifier = Modifier.size(16.dp))
        }
    }
}

/** "en-US" ⇒ "EN". */
private fun languageCode(target: String): String = target.split('-', '_').first().uppercase()
