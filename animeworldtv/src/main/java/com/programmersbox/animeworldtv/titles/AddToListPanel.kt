package com.programmersbox.animeworldtv.titles

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.repository.ListRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** The user's lists, to put [card] on or take it off. Locked ones are left out. Open while [card] isn't null. */
@Composable
internal fun AddToListPanel(card: TitleCard?, onDismiss: () -> Unit) {
    val repository = koinInject<ListRepository>()
    val scope = rememberCoroutineScope()
    val visible = card != null
    // Null until they are read
    val lists by remember(repository, visible) {
        if (visible) repository.getAllLists().map(::offeredLists) else flowOf(null)
    }.collectAsState(null)
    val listFit = koinInject<ListFit>()
    val fitting by remember(listFit, card?.url) {
        if (card != null) listFit.lists(card) else flowOf(emptySet())
    }.collectAsState(emptySet())
    var naming by remember { mutableStateOf(false) }

    // The title may be on the page only because of a list that gets locked now
    val close by rememberUpdatedState(onDismiss)
    LaunchedEffect(repository, card?.url) {
        if (card == null) return@LaunchedEffect
        val held = mutableSetOf<String>()
        repository.getAllLists().first { lists ->
            val (locked, open) = lists.partition { it.item.useBiometric }
            open.filter { list -> list.list.any { it.url == card.url } }.mapTo(held) { it.item.uuid }
            locked.any { it.item.uuid in held }
        }
        naming = false
        close()
    }

    TvPanel(
        visible = visible,
        title = "Add to list",
        subtitle = card?.title,
        items = if (card == null) emptyList() else lists?.let { lists ->
            lists.map { list ->
                val saved = list.list.filter { it.url == card.url }
                TvPanelItem(
                    key = "list:${list.item.uuid}",
                    title = list.item.name,
                    detail = titles(list.list.size).let {
                        // Marked in place, because the rows must not move
                        if (saved.isEmpty() && list.item.uuid in fitting) "✦ Fits this title, $it" else it
                    },
                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                    checked = saved.isNotEmpty(),
                    closes = false,
                ) {
                    scope.launch {
                        if (saved.isEmpty()) repository.add(card, list.item.uuid) else saved.forEach { repository.removeItem(it) }
                    }
                }
            } + TvPanelItem("new", "New list", icon = Icons.Default.Add, closes = false) { naming = true }
        }.orEmpty(),
        onDismiss = onDismiss,
    )

    // Over the panel above, which then shows the new list
    ListNamePanel(
        visible = visible && naming,
        title = "New list",
        initial = "",
        button = "Create",
        icon = Icons.Default.Add,
        // Back must not leave the list without the title
        onName = { name -> withContext(NonCancellable) { if (card != null) repository.create(name, card) } },
        onDismiss = { naming = false },
    )
}

/** Asks for the name of a list. [onName] never gets a blank one. For [extra] see [TvTextPanel]. */
@Composable
internal fun ListNamePanel(
    visible: Boolean,
    title: String,
    initial: String,
    button: String,
    icon: ImageVector,
    onName: suspend (String) -> Unit,
    onDismiss: () -> Unit,
    extra: (@Composable ColumnScope.(fill: (String) -> Unit) -> Unit)? = null,
) = TvTextPanel(
    visible = visible,
    title = title,
    subtitle = null,
    initial = initial,
    button = button,
    singleLine = true,
    keyboard = KeyboardType.Text,
    onDone = { name ->
        if (name.isEmpty()) "Type a name first." else {
            onName(name)
            null
        }
    },
    onDismiss = onDismiss,
    placeholder = "Name",
    icon = icon,
    extra = extra,
)

/** By name, because the database puts the list that changed last first, and rows must not move away from under OK. */
private fun offeredLists(lists: List<CustomList>) =
    lists.filterNot { it.item.useBiometric }.sortedBy { it.item.name.lowercase() }

private suspend fun ListRepository.add(card: TitleCard, uuid: String) =
    addToList(uuid, card.title, card.description, card.url, card.imageUrl, card.sourceName)

@OptIn(ExperimentalUuidApi::class)
private suspend fun ListRepository.create(name: String, card: TitleCard) {
    val list = CustomListItem(uuid = Uuid.random().toString(), name = name)
    createList(list)
    add(card, list.uuid)
}
