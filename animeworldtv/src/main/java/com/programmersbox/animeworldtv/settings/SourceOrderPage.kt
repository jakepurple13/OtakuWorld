package com.programmersbox.animeworldtv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.serialization.Serializable

/** The page behind "Source order" in Settings. */
@Serializable
data object SourceOrderKey : NavKey

/** The order is stored for a package, so all of its sources are one row. */
private fun name(sources: List<KmpSourceInformation>): String {
    val source = sources.first().apiService
    return if (sources.size == 1) source.displayName else source.displayName.removeSuffix(" (${source.language})")
}

private fun List<String>.moved(item: String, by: Int): List<String> {
    val from = indexOf(item)
    val to = from + by
    return if (from < 0 || to !in indices) this else (this - item).toMutableList().apply { add(to, item) }
}

/** OK picks a source up, Up and Down move it, and OK puts it down. Only then the order is stored. */
@Composable
fun SourceOrderPage(sourceRepository: SourceRepository, itemDao: ItemDao) {
    val sources by sourceRepository.sources.collectAsState()
    val packages = remember(sources) { sources.groupBy { it.packageName } }
    val stored = itemDao.stored { getSourceOrder() }
    val save = rememberSave()
    val memory = rememberTvFocusMemory()
    val listState = rememberLazyListState()

    // Not saved, so a source that is still picked up when the page goes is where it was
    var pickedUp by remember { mutableStateOf<String?>(null) }
    /** The order to show in place of the stored one: while a source is moved, and until its new place is stored. */
    var moved by remember { mutableStateOf<List<String>?>(null) }
    // The rows are stored one after the other, and each says so
    LaunchedEffect(stored, pickedUp) {
        val isStored = stored?.sortedBy { it.order }?.map { it.source }?.filter { it in packages } == moved
        if (pickedUp == null && isStored) moved = null
    }

    val order = remember(stored, packages, moved) {
        if (stored == null) return@remember emptyList()
        val places = (moved ?: stored.sortedBy { it.order }.map { it.source }).withIndex().associate { it.value to it.index }
        // One without a place yet comes last, wherever Browse has it until then
        packages.keys.sortedBy { places[it] ?: Int.MAX_VALUE }
    }

    fun cancel() {
        pickedUp = null
        moved = null
    }

    fun putDown() {
        pickedUp = null
        save {
            try {
                moved.orEmpty().filter { it in packages }.forEachIndexed { index, source ->
                    // Only if it isn't there
                    itemDao.insertSourceOrder(SourceOrder(source, packages.getValue(source).first().apiService.serviceName, index))
                    itemDao.updateSourceOrder(source, index)
                }
            } catch (e: Exception) {
                moved = null
                throw e
            }
        }
    }

    if (stored != null && order.isEmpty()) return GoBackMessage("No sources are installed")

    BackHandler(enabled = pickedUp != null, onBack = ::cancel)
    Column(Modifier.padding(top = TvSizes.SafeY)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
        ) {
            Text("Source order", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Browse and Search show your sources in this order.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (order.isNotEmpty()) {
            KeepFocusInView(listState, memory, order)
            LazyColumn(
                state = listState,
                // The top leaves room for a focused row to grow
                contentPadding = PaddingValues(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = 4.dp, bottom = TvSizes.SafeY),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent {
                        val source = pickedUp ?: return@onPreviewKeyEvent false
                        val by = when (it.key) {
                            Key.DirectionUp -> -1
                            Key.DirectionDown -> 1
                            // They would leave the list
                            Key.DirectionLeft, Key.DirectionRight -> 0
                            else -> return@onPreviewKeyEvent false
                        }
                        if (it.type == KeyEventType.KeyDown) moved = moved?.moved(source, by)
                        true
                    },
            ) {
                items(order, key = { it }) { source ->
                    val isPickedUp = source == pickedUp
                    val shift by animateDpAsState(if (isPickedUp) 24.dp else 0.dp)
                    TvRow(
                        title = name(packages.getValue(source)),
                        detail = if (isPickedUp) "Up and Down move it. OK puts it down, and Back leaves it where it was." else null,
                        leading = if (isPickedUp) Icons.Default.UnfoldMore else Icons.Default.DragHandle,
                        selected = isPickedUp,
                        onClick = {
                            if (pickedUp != null) {
                                putDown()
                            } else {
                                moved = order
                                pickedUp = source
                            }
                        },
                        modifier = Modifier
                            .animateItem()
                            .offset { IntOffset(shift.roundToPx(), 0) }
                            .focusMemory(memory, source),
                    )
                }
            }
        }
    }
    val fallback = remember { FocusFallback(whileEmpty = "") }
    RestoreFocus(
        memory = memory,
        keys = order,
        // Not always the first one, or focus would go to what takes its place
        first = order.firstOrNull()?.let {
            // Unobserved, or every focus move would run this page again
            fallback.update(order, last = Snapshot.withoutReadObservation { memory.lastKey }, start = it)
        },
    )
}
