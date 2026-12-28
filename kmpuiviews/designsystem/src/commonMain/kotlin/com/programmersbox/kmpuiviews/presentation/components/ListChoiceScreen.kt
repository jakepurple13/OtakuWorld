package com.programmersbox.kmpuiviews.presentation.components

import com.programmersbox.kmpuiviews.utils.isLocked
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateSet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggester
import com.programmersbox.kmpuiviews.domain.moodtags.ListSuggestions
import com.programmersbox.kmpuiviews.domain.moodtags.TitleRef
import com.programmersbox.kmpuiviews.presentation.components.ai.Spark
import com.programmersbox.kmpuiviews.presentation.components.ai.aiOutlineSegment
import com.programmersbox.kmpuiviews.presentation.components.ai.aiShimmer
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPills
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.add_to_lists_button
import otakuworld.kmpuiviews.generated.resources.add_to_lists_title
import otakuworld.kmpuiviews.generated.resources.added_to_lists
import otakuworld.kmpuiviews.generated.resources.added_to_n_lists
import otakuworld.kmpuiviews.generated.resources.already_in_lists
import otakuworld.kmpuiviews.generated.resources.already_in_this_list
import otakuworld.kmpuiviews.generated.resources.create
import otakuworld.kmpuiviews.generated.resources.current_list
import otakuworld.kmpuiviews.generated.resources.list_name
import otakuworld.kmpuiviews.generated.resources.lists_all
import otakuworld.kmpuiviews.generated.resources.lists_finding
import otakuworld.kmpuiviews.generated.resources.lists_selected
import otakuworld.kmpuiviews.generated.resources.lists_suggested
import otakuworld.kmpuiviews.generated.resources.new_list
import otakuworld.kmpuiviews.generated.resources.pick_lists_hint
import otakuworld.kmpuiviews.generated.resources.shortcuts_close
import otakuworld.kmpuiviews.generated.resources.some_already_here
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Space between rows; the Suggested box's sides bridge it. */
private val RowGap = 2.dp

/** About how long `animateItem` takes to move a row into the Suggested box. */
private const val LiftMillis = 500L

/**
 * Multi-select sheet content for adding [titles] to one or more lists.
 *
 * Lists that already hold every url, and the [currentListUuid] list, are shown disabled. Up to 2 lists
 * whose moods match the titles move up into a Suggested box; they are never checked for the user.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalUuidApi::class)
@Composable
fun ListChoiceScreen(
    titles: List<TitleRef>,
    subtitle: String,
    currentListUuid: String? = null,
    navigationIcon: @Composable () -> Unit = {
        val navController = LocalNavActions.current
        IconButton(
            onClick = { navController.popBackStack() }
        ) { Icon(Icons.Default.Close, stringResource(Res.string.shortcuts_close)) }
    },
    onConfirm: (List<CustomList>) -> Unit,
) {
    val listRepository = koinInject<ListRepository>()
    val suggester = koinInject<ListSuggester>()
    val listMoodRepository = koinInject<ListMoodRepository>()
    val scope = rememberCoroutineScope()
    val urls = remember(titles) { titles.map { it.url }.toSet() }
    val loadedLists by listRepository
        .getAllLists()
        .collectAsStateWithLifecycle(null)
    val lists = loadedLists.orEmpty()
    val moodsByList by listMoodRepository.lists.collectAsStateWithLifecycle(emptyMap())
    val picked: SnapshotStateSet<String> = remember { SnapshotStateSet() }

    // Worked out once, when the lists first load, so list changes don't restart matching
    val exclude = remember(loadedLists != null) {
        loadedLists?.let { all ->
            all.filter { list -> urls.all { url -> list.list.any { it.url == url } } }
                .map { it.item.uuid }
                .toSet() + listOfNotNull(currentListUuid)
        }
    }
    // Null until the suggester reports, so the box doesn't flash on every open
    val suggestions by remember(titles, exclude) {
        exclude?.let { suggester.suggestions(titles, it) } ?: flowOf(null)
    }.collectAsStateWithLifecycle(null)
    val (suggested, rest) = sheetSections(lists, suggestions)
    val titleMoods = (suggestions as? ListSuggestions.Ready)?.titleMoods.orEmpty()
    val showBox = showSuggestedBox(suggestions, suggested)
    val lifting = rememberLifting(suggested.map { it.item.uuid }, rest.map { it.item.uuid })

    @Composable
    fun ChoiceRow(list: CustomList, lifted: Boolean) {
        ListChoiceRow(
            list = list,
            urls = urls,
            isCurrent = list.item.uuid == currentListUuid,
            checked = list.item.uuid in picked,
            moods = moodsByList[list.item.uuid]?.takeUnless { it.locked || list.item.isLocked() }?.all.orEmpty(),
            titleMoods = titleMoods,
            lifted = lifted,
            onCheckedChange = { if (it) picked.add(list.item.uuid) else picked.remove(list.item.uuid) },
        )
    }

    Column(modifier = Modifier.navigationBarsPadding()) {
        TopAppBar(
            windowInsets = WindowInsets.statusBars,
            title = {
                Column {
                    Text(stringResource(Res.string.add_to_lists_title))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            navigationIcon = navigationIcon,
        )
        HorizontalDivider()

        // One list so a suggested row keeps its key and animateItem moves it up into the box
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(RowGap),
            contentPadding = PaddingValues(8.dp),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            if (showBox) {
                item(key = "suggested") {
                    SuggestedHeader(
                        loading = suggestions is ListSuggestions.Loading,
                        closed = suggested.isEmpty(),
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            itemsIndexed(suggested, key = { _, list -> list.item.uuid }) { index, list ->
                val last = index == suggested.lastIndex
                val lifted = list.item.uuid in lifting
                Box(
                    Modifier
                        .zIndex(if (lifted) 1f else 0f)
                        .animateItem()
                        .aiOutlineSegment(top = false, bottom = last, gap = RowGap)
                        .padding(start = 4.dp, end = 4.dp, bottom = if (last) 4.dp else 0.dp)
                ) { ChoiceRow(list, lifted = lifted) }
            }

            item(key = "new list") {
                Column(Modifier.animateItem()) {
                    var showAdd by remember { mutableStateOf(false) }
                    if (showAdd) {
                        var name by remember { mutableStateOf("") }
                        val focusRequester = remember { FocusRequester() }
                        val create = {
                            scope.launch {
                                val uuid = Uuid.random().toString()
                                listRepository.createList(CustomListItem(uuid = uuid, name = name.trim()))
                                picked.add(uuid)
                                showAdd = false
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text(stringResource(Res.string.list_name)) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester)
                            )
                            LaunchedEffect(Unit) { focusRequester.requestFocus() }
                            Button(
                                onClick = { create() },
                                enabled = name.isNotBlank()
                            ) { Text(stringResource(Res.string.create)) }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { showAdd = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Text(stringResource(Res.string.new_list))
                        }
                    }
                }
            }

            if (showBox) {
                item(key = "all lists") {
                    Text(
                        stringResource(Res.string.lists_all).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .animateItem()
                            .padding(start = 12.dp, top = 8.dp, bottom = 4.dp)
                    )
                }
            }

            items(rest, key = { it.item.uuid }) { list ->
                Box(Modifier.animateItem()) { ChoiceRow(list, lifted = false) }
            }
        }

        HorizontalDivider()
        val pickedLists = lists.filter { it.item.uuid in picked }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                if (pickedLists.isEmpty()) {
                    stringResource(Res.string.pick_lists_hint)
                } else {
                    pluralStringResource(Res.plurals.lists_selected, pickedLists.size, pickedLists.size)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { onConfirm(pickedLists) },
                enabled = pickedLists.isNotEmpty()
            ) {
                val slide = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
                AnimatedContent(
                    targetState = pickedLists.size,
                    transitionSpec = {
                        (slideInVertically(slide) { it } + fadeIn()) togetherWith
                            (slideOutVertically(slide) { -it } + fadeOut()) using SizeTransform(clip = false)
                    },
                    label = "addToListsCount",
                ) { count ->
                    Text(
                        if (count == 0) {
                            stringResource(Res.string.add_to_lists_title)
                        } else {
                            pluralStringResource(Res.plurals.add_to_lists_button, count, count)
                        }
                    )
                }
            }
        }
    }
}

/** The top of the Suggested box: the ✦ label, and 2 shimmer rows while matching runs. */
@Composable
private fun SuggestedHeader(loading: Boolean, closed: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .aiOutlineSegment(top = true, bottom = closed)
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = if (closed) 4.dp else 0.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Spark(spinning = loading)
            Crossfade(loading, label = "suggestedLabel") {
                Text(
                    stringResource(if (it) Res.string.lists_finding else Res.string.lists_suggested),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        AnimatedVisibility(loading) {
            Column {
                repeat(2) {
                    Spacer(
                        Modifier
                            .padding(2.dp)
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .aiShimmer()
                    )
                }
            }
        }
    }
}

/**
 * The uuids of rows moving up from [rest] into [suggested], lifted for about the length of
 * `animateItem`'s move (lazy items can't expose their placement animation). Rows already in the box
 * when the sheet shows them don't lift. Kept here, not in the row: a row's remembered state is lost
 * when it moves between the two lazy sections.
 */
@Composable
internal fun rememberLifting(suggested: List<String>, rest: List<String>): Set<String> {
    val lifting = remember { SnapshotStateSet<String>() }
    val previousRest = remember { mutableSetOf<String>() }
    LaunchedEffect(suggested, rest) {
        val moved = suggested.filter { it in previousRest }
        previousRest.clear()
        previousRest += rest
        if (moved.isEmpty()) return@LaunchedEffect
        lifting += moved
        try {
            delay(LiftMillis)
        } finally {
            lifting -= moved.toSet()
        }
    }
    return lifting
}

/**
 * One list in the sheet. Shows the "already here" or "current list" note when it applies, else the
 * list's mood pills with the ones shared with the title tinted.
 *
 * A [lifted] row, one moving into the box, shows a shadow that fades as it lands.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ListChoiceRow(
    list: CustomList,
    urls: Set<String>,
    isCurrent: Boolean,
    checked: Boolean,
    moods: List<String>,
    titleMoods: List<String>,
    lifted: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val elevation by animateDpAsState(
        if (lifted) 6.dp else 0.dp,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "liftElevation",
    )

    val alreadyHere = urls.count { url -> list.list.any { it.url == url } }
    val full = alreadyHere == urls.size
    val enabled = !isCurrent && !full
    val isChecked = full || checked
    ListItem(
        checked = isChecked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        leadingContent = { Checkbox(checked = isChecked && !isCurrent, onCheckedChange = null, enabled = enabled) },
        supportingContent = when {
            isCurrent -> ({ Text(stringResource(Res.string.current_list)) })
            full -> ({ Text(stringResource(Res.string.already_in_this_list)) })
            alreadyHere > 0 -> ({ Text(stringResource(Res.string.some_already_here, alreadyHere, urls.size)) })
            moods.isNotEmpty() -> ({ MoodPills(moods, shared = titleMoods, max = 2) })
            else -> null
        },
        trailingContent = { Text("${list.list.size}") },
        content = { Text(list.item.name) },
        modifier = Modifier.shadow(elevation, RoundedCornerShape(16.dp), clip = false),
    )
}

/** Snackbar text for the lists something was newly added to. */
suspend fun addedToListsMessage(added: List<CustomList>): String = when {
    added.isEmpty() -> getString(Res.string.already_in_lists)
    added.size <= 2 -> getString(Res.string.added_to_lists, added.joinToString { it.item.name })
    else -> getPluralString(Res.plurals.added_to_n_lists, added.size, added.size)
}
