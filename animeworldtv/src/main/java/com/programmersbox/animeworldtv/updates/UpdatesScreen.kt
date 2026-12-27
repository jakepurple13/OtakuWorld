package com.programmersbox.animeworldtv.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.library.Removals
import com.programmersbox.animeworldtv.library.RemovableRow
import com.programmersbox.animeworldtv.library.rememberRemovals
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.goToDailyOverview
import com.programmersbox.animeworldtv.shell.goToMenuPage
import com.programmersbox.animeworldtv.shell.goToUpdateErrors
import com.programmersbox.animeworldtv.titles.AddToListPanel
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.TitlePanel
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.titles.updateText
import com.programmersbox.animeworldtv.ui.AiText
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationDay
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationScreenViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.bucketByDay
import com.programmersbox.kmpuiviews.presentation.quickactions.ManualCheckState
import com.programmersbox.kmpuiviews.presentation.quickactions.manualCheckState
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.WorkRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

// Focus keys. A row's begins with a prefix, so it can't be one of these.
private const val CHECK = "check"
private const val ERRORS = "errors"
private const val YESTERDAY = "yesterday"
private const val REMOVE_ALL = "removeAll"
private const val BROWSE = "browse"
private const val SUMMARY = "summary"

/** The buttons above the list, and where focus is before it is anywhere. */
private val ButtonKeys = setOf(null, CHECK, ERRORS, YESTERDAY, REMOVE_ALL)

private fun rowKey(item: NotificationItem) = "update:${item.url}"
private fun headerKey(day: NotificationDay) = "header:${day.name}"

private val NotificationDay.label
    get() = when (this) {
        NotificationDay.Today -> "Today"
        NotificationDay.Yesterday -> "Yesterday"
        NotificationDay.ThisWeek -> "This week"
        NotificationDay.Older -> "Older"
    }

private val ManualCheckState.label
    get() = when {
        this !is ManualCheckState.Running -> "Check now"
        waitingToStart -> "Waiting to start"
        total == null -> "Checking"
        else -> "Checking $checked of $total"
    }

/** What the button to the errors says. Null when there are none. */
private val UpdateCheckReport.errorsLabel: String?
    get() = when {
        !hasProblems -> null
        itemFailures.isNotEmpty() -> if (itemFailures.size == 1) "1 error" else "${itemFailures.size} errors"
        else -> "Check stopped early"
    }

class SavedUpdates(val updates: List<NotificationItem>, val hasFavorites: Boolean)

/** What Updates shows, and the check. Removing is up to the shared [NotificationScreenViewModel]. */
class UpdatesViewModel(
    itemDao: ItemDao,
    favoritesRepository: FavoritesRepository,
    reportStore: UpdateCheckReportStore,
    private val workRepository: WorkRepository,
) : ViewModel() {
    /** Null until the database has answered. The shared view model can't tell that from having no updates. */
    val saved: StateFlow<SavedUpdates?> = combine(
        itemDao.getAllNotificationsFlow(),
        favoritesRepository.getAllFavoritesFlow(),
    ) { updates, favorites -> SavedUpdates(updates.filterNot { it.isDeleted }, favorites.isNotEmpty()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val report: StateFlow<UpdateCheckReport?> = reportStore.report.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val work: StateFlow<ManualCheckState> = combine(
        workRepository.manualCheck,
        workRepository.allWorkCheck,
    ) { manual, scheduled ->
        val running = (manual + scheduled).filter { it.state == "RUNNING" }
        // The scheduled one is always waiting for its next time
        manualCheckState(running.ifEmpty { manual }, report = null, sawRunning = false)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ManualCheckState.Idle)

    /** From OK until [work] knows about the check. */
    private val starting = MutableStateFlow(false)

    /** Idle or running. */
    val check: StateFlow<ManualCheckState> = combine(work, starting) { work, starting ->
        if (starting && work == ManualCheckState.Idle) ManualCheckState.Running(null, null, waitingToStart = true) else work
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ManualCheckState.Idle)

    /** Does nothing while a check runs or waits to start. */
    fun checkNow() {
        if (starting.value || work.value != ManualCheckState.Idle) return
        starting.value = true
        viewModelScope.launch {
            // It waits for WorkManager
            withContext(Dispatchers.IO) { workRepository.checkManually() }
            // It may be over before anyone saw it
            withTimeoutOrNull(5.seconds) { work.first { it != ManualCheckState.Idle } }
            starting.value = false
        }
    }
}

/**
 * An update as something to remove. Equal as long as it tells about the same episodes: a check that saves a title again
 * gives it a new time.
 */
private class Update(val item: NotificationItem) {
    override fun equals(other: Any?) =
        other is Update && other.item.url == item.url && other.item.summaryText == item.summaryText

    override fun hashCode() = item.url.hashCode()
}

private class HeldUpdate(val item: NotificationItem, val card: TitleCard)

/** The new episodes of the favorites, by day. */
@Composable
fun UpdatesScreen(
    viewModel: UpdatesViewModel = koinViewModel(),
    notificationsViewModel: NotificationScreenViewModel = koinViewModel(),
    titlesViewModel: TitlesViewModel = koinViewModel(),
) {
    val saved by viewModel.saved.collectAsState()
    val check by viewModel.check.collectAsState()
    val errors = viewModel.report.collectAsState().value?.errorsLabel
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val opener = titlesViewModel.opener
    val actions = rememberTitleActions(opener)
    val memory = rememberTvFocusMemory()
    val hasOverview = koinInject<DailyOverviewSettings>().stored { prefs }?.enabled != false
    val removals = rememberRemovals<Update, _>(
        remove = { notificationsViewModel.deleteWithUndo(listOf(it.item)) },
        undo = notificationsViewModel::undoDeletion,
        commit = notificationsViewModel::commitDeletion,
    )
    val rows = saved?.updates.orEmpty().filterNot { removals.isGone(Update(it)) }
    val days = remember(rows) { bucketByDay(rows, Clock.System.now(), TimeZone.currentSystemDefault()) }
    val waiting = removals.waiting
    LaunchedEffect(saved, waiting) {
        // Deleting goes by the title, so it would take along what a check found since
        waiting.filter { old -> rows.any { it.url == old.item.url && Update(it) != old } }.forEach(removals::undo)
    }

    // Not while it is being written, or the rows would keep moving
    val summary = (notificationsViewModel.updateSummary.collectAsState().value as? AiTextState.Done)?.text
    val listState = rememberLazyListState()
    var askingToRemoveAll by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<HeldUpdate?>(null) }
    // The card itself, because it may leave the page while its panel is open
    var addingToList by remember { mutableStateOf<TitleCard?>(null) }

    fun card(item: NotificationItem) = TitleCard(
        key = rowKey(item),
        title = item.notiTitle,
        description = "",
        url = item.url,
        imageUrl = item.imageUrl.orEmpty(),
        sourceName = item.source,
        source = sources.find { it.apiService.serviceName == item.source }?.apiService,
        openedFrom = OpenedFrom.NOTIFICATION,
    )

    val covered by rememberUpdatedState(opener.state != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }

    val showsBrowse = saved?.hasFavorites == false && rows.isEmpty()
    val keys = remember(days, errors != null, showsBrowse, hasOverview) {
        buildList {
            if (hasOverview) add(YESTERDAY)
            // Before Check now, so that focus goes there when this one disappears
            if (errors != null) add(ERRORS)
            add(CHECK)
            if (days.isNotEmpty()) add(REMOVE_ALL)
            days.forEach { (_, items) -> items.mapTo(this, ::rowKey) }
            if (showsBrowse) add(BROWSE)
        }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
            ) {
                Text("Updates", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvButton(
                        text = check.label,
                        icon = Icons.Default.Refresh,
                        primary = true,
                        onClick = viewModel::checkNow,
                        modifier = Modifier.focusMemory(memory, CHECK),
                    )
                    if (errors != null) {
                        TvButton(errors, navActions::goToUpdateErrors, Modifier.focusMemory(memory, ERRORS))
                    }
                    // Before the button that comes and goes with the rows, so that it stays in place
                    if (hasOverview) TvButton("Yesterday", navActions::goToDailyOverview, Modifier.focusMemory(memory, YESTERDAY))
                    if (days.isNotEmpty()) {
                        TvButton("Remove all", { askingToRemoveAll = true }, Modifier.focusMemory(memory, REMOVE_ALL))
                    }
                }
                when {
                    saved == null -> Unit

                    days.isNotEmpty() -> Rows(
                        days = days,
                        summary = summary,
                        listState = listState,
                        memory = memory,
                        removals = removals,
                        onClick = { actions.open(card(it)) },
                        onHold = { held = HeldUpdate(it, card(it)) },
                    )

                    showsBrowse -> TvMessage("Nothing new yet", "Add favorites to see their new episodes here") {
                        TvButton(
                            text = "Browse titles",
                            icon = Icons.Default.Explore,
                            onClick = { navActions.goToMenuPage(TvDestination.Browse.key) },
                            modifier = Modifier.focusMemory(memory, BROWSE),
                        )
                    }

                    else -> TvMessage("Nothing new", "New episodes of your favorites appear here") {}
                }
            }

            TvPanel(
                visible = askingToRemoveAll,
                title = "Remove all updates?",
                subtitle = "Favorites and lists stay as they are.",
                items = listOf(
                    TvPanelItem("cancel", "Cancel", icon = Icons.Default.Close) {},
                    TvPanelItem("remove", "Remove", icon = Icons.Default.Delete) {
                        // Or the shared view model would delete these titles again when the page closes
                        removals.finishAll()
                        notificationsViewModel.viewModelScope.launch {
                            withContext(NonCancellable) { notificationsViewModel.deleteAllNotifications() }
                        }
                    },
                ),
                onDismiss = { askingToRemoveAll = false },
            )
            val heldUpdate = held
            val favorites by opener.favorites.collectAsState()
            TitlePanel(
                card = heldUpdate?.card,
                favorite = heldUpdate?.card?.url in favorites,
                actions = actions,
                onAddToList = { addingToList = heldUpdate?.card },
                extra = if (heldUpdate == null) emptyList() else listOf(
                    TvPanelItem("remove", "Remove this update", icon = Icons.Default.Close) {
                        removals.remove(Update(heldUpdate.item))
                    }
                ),
                onDismiss = { held = null },
            )
            AddToListPanel(addingToList, onDismiss = { addingToList = null })

            val fallback = remember { FocusFallback(whileEmpty = CHECK) }
            RestoreFocus(
                memory = memory,
                keys = keys,
                first = fallback.update(
                    newKeys = keys,
                    // Unobserved, or every focus move would run this page again
                    last = Snapshot.withoutReadObservation { memory.lastKey },
                    start = CHECK,
                ),
            )
        }
        TitleHost(opener.state, actions)
    }
}

@Composable
private fun Rows(
    days: List<Pair<NotificationDay, List<NotificationItem>>>,
    summary: String?,
    listState: LazyListState,
    memory: TvFocusMemory,
    removals: Removals<Update, *>,
    onClick: (NotificationItem) -> Unit,
    onHold: (NotificationItem) -> Unit,
) {
    // Comes and goes only while focus is on a button above, or it would move the row with focus
    var shownSummary by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(summary) {
        snapshotFlow { memory.lastKey in ButtonKeys }.first { it }
        shownSummary = summary
    }
    KeepFocusInView(
        state = listState,
        memory = memory,
        keys = remember(days, shownSummary != null) {
            listOfNotNull(SUMMARY.takeIf { shownSummary != null }) +
                days.flatMap { (day, items) -> listOf(headerKey(day)) + items.map(::rowKey) }
        },
    )
    remember(days, shownSummary) {
        Snapshot.withoutReadObservation {
            // With focus on a button above, the list would stay at the row that was its first and hide the new ones
            if (memory.lastKey in ButtonKeys) listState.requestScrollToItem(0)
        }
    }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 4.dp, bottom = TvSizes.SafeY),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .padding(end = TvSizes.SafeX - RowGrowth * 2)
            .offset(x = -RowGrowth)
            .fillMaxSize(),
    ) {
        shownSummary?.let { text ->
            item(key = SUMMARY) { AiText(text, Modifier.animateItem().padding(horizontal = 4.dp, vertical = 4.dp)) }
        }
        days.forEach { (day, items) ->
            item(key = headerKey(day)) {
                Text(
                    day.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.animateItem().padding(vertical = 4.dp),
                )
            }
            items(items, key = ::rowKey) { item ->
                RemovableRow(
                    title = item.notiTitle,
                    detail = updateText(item.notiTitle, item.summaryText),
                    imageUrl = item.imageUrl.orEmpty(),
                    removed = removals.isWaiting(Update(item)),
                    onClick = { onClick(item) },
                    onHold = { onHold(item) },
                    onUndo = { removals.undo(Update(item)) },
                    modifier = Modifier.animateItem().focusMemory(memory, rowKey(item)),
                ) {}
            }
        }
    }
}
