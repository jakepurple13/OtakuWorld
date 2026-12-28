package com.programmersbox.animeworldtv.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.FocusSurface
import com.programmersbox.animeworldtv.ui.TvCover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val UNDO_MILLIS = 8_000L

/**
 * Keeps a removed row's place in a list as an Undo row for [UNDO_MILLIS].
 *
 * The page shows its rows without the ones that are [isGone], and with those of [waiting], which its view model hides.
 *
 * @param remove hides the row. Gives what [undo] and [commit] need, or null when it is hidden already.
 * @param commit deletes the row for good. Whatever runs it must outlive the page.
 * @param scope for the timers
 */
@Stable
class Removals<T, B : Any>(
    private val remove: (T) -> B?,
    private val undo: (B) -> Unit,
    private val commit: (B) -> Unit,
    private val scope: CoroutineScope,
) {
    private class Removal<T, B>(val item: T, val batch: B) {
        var timer: Job? = null
    }

    private val removals = mutableStateListOf<Removal<T, B>>()
    private val committed = mutableStateListOf<T>()

    /** The removed rows that can still come back. */
    val waiting: List<T> get() = removals.map { it.item }

    fun isWaiting(item: T) = removals.any { it.item == item }

    /** Whether it was removed for good. The database may take a moment longer, and the row would show once more. */
    fun isGone(item: T) = item in committed

    fun remove(item: T) {
        val batch = remove.invoke(item) ?: return
        val removal = Removal(item, batch)
        removals.add(removal)
        removal.timer = scope.launch {
            delay(UNDO_MILLIS)
            finish(removal)
        }
    }

    fun undo(item: T) {
        val removal = removals.find { it.item == item } ?: return
        removal.timer?.cancel()
        removals.remove(removal)
        undo(removal.batch)
    }

    /** Doesn't wait any longer, because nobody can press Undo anymore. */
    fun finishAll() = removals.toList().forEach(::finish)

    /** For when everything was deleted, these rows too. */
    fun forgetAll() {
        removals.forEach { it.timer?.cancel() }
        removals.clear()
    }

    private fun finish(removal: Removal<T, B>) {
        removal.timer?.cancel()
        committed.add(removal.item)
        removals.remove(removal)
        commit(removal.batch)
    }
}

/** [Removals] that are finished when the page or the tab goes, also when another page covers it. */
@Composable
internal fun <T, B : Any> rememberRemovals(remove: (T) -> B?, undo: (B) -> Unit, commit: (B) -> Unit): Removals<T, B> {
    val scope = rememberCoroutineScope()
    val removals = remember { Removals(remove, undo, commit, scope) }
    DisposableEffect(removals) { onDispose(removals::finishAll) }
    return removals
}

/**
 * A full-width line with a small cover, which turns into the Undo row while it is [removed]. One row for both, so that it
 * keeps focus.
 *
 * @param end what is at the end, such as the time
 */
@Composable
internal fun RemovableRow(
    title: String,
    detail: String?,
    imageUrl: String,
    removed: Boolean,
    onClick: () -> Unit,
    onHold: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    end: @Composable RowScope.() -> Unit,
) = LineSurface(
    onClick = if (removed) onUndo else onClick,
    onHold = onHold.takeUnless { removed },
    modifier = modifier,
) {
    if (removed) {
        // As wide as the cover, so that the text stays in line
        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(width = 30.dp, height = 20.dp))
        Texts("Removed. Press OK to undo", title)
    } else {
        SmallCover(imageUrl)
        Texts(title, detail)
        end()
    }
}

/** The same line for what isn't removed that way. */
@Composable
internal fun SavedRow(
    title: String,
    detail: String?,
    imageUrl: String,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    modifier: Modifier = Modifier,
) = LineSurface(onClick, onHold, modifier) {
    SmallCover(imageUrl)
    Texts(title, detail)
}

/** The line itself, with any [content]. */
@Composable
internal fun LineSurface(
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit,
) = FocusSurface(
    onClick = onClick,
    onHold = onHold,
    shape = RoundedCornerShape(12.dp),
    color = Color.White.copy(alpha = .07f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    focusedScale = 1.02f,
    minHeight = 54.dp,
    padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    spacing = 14.dp,
    modifier = modifier.fillMaxWidth(),
    content = content,
)

@Composable
private fun SmallCover(imageUrl: String) =
    TvCover(imageUrl, emptyMap(), Modifier.size(width = 30.dp, height = 42.dp).clip(RoundedCornerShape(5.dp)))

@Composable
private fun RowScope.Texts(title: String, detail: String?) = Column(Modifier.weight(1f)) {
    Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (detail != null) {
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            color = LocalContentColor.current.copy(alpha = .75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
