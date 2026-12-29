package com.programmersbox.animeworldtv.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.anime.shared.downloads.QueuedDownloadState
import com.programmersbox.anime.shared.downloads.formatBytes
import com.programmersbox.anime.shared.downloads.splitEpisodeTitle
import com.programmersbox.anime.shared.downloads.statusLabel
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.details.DeleteDownloadPanel
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.library.LineSurface
import com.programmersbox.animeworldtv.library.SavedColumn
import com.programmersbox.animeworldtv.library.SavedRow
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.goToMenuPage
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.ui.FocusFallback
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
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import java.io.File

@Serializable
data object TvDownloads : NavKey

// Focus keys. A row's begins with a prefix, so it can't be one of these.
private const val SAVE_TO = "saveTo"
private const val FREE_UP = "freeUp"
private const val LIBRARY = "library"
private const val QUEUE = "queue:"
private const val SAVED = "saved:"

private val QueuedDownload.focusKey get() = QUEUE + key
private val SavedEpisode.focusKey get() = SAVED + file.path

/** A second press of the OK that opened a panel must not delete or cancel anything. */
private const val IGNORE_OK_MILLIS = 500L

/** Tells a file from a later one with the same name. */
private data class SavedId(val file: File, val savedAt: Long)

private val SavedDownload.id get() = SavedId(episode.file, episode.savedAt)

/** Without the tenths of a whole number, such as "8 GB". */
internal fun sizeText(bytes: Long) = formatBytes(bytes).replace(".0 ", " ")

private val DownloadDrive.space get() = "${sizeText(freeBytes)} free of ${sizeText(totalBytes)}"

/** The name comes last, because a long one is cut off. */
private val SavedDownload.detail: String
    get() = listOfNotNull(sizeText(episode.sizeBytes), "Watched".takeIf { watched }, episode.sidecar?.chapterName).joinToString()

/** The downloads that run beside the episodes that are saved. */
@Composable
fun DownloadsScreen(viewModel: DownloadsViewModel = koinViewModel()) {
    val ui by viewModel.ui.collectAsState()
    val opener = viewModel.opener
    val covered by rememberUpdatedState(opener.state != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }
    val actions = rememberTitleActions(opener)
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            ui?.let { DownloadsPage(it, viewModel, onDetails = actions.open) }
        }
        TitleHost(opener.state, actions)
    }
}

@Composable
private fun DownloadsPage(ui: DownloadsUi, viewModel: DownloadsViewModel, onDetails: (TitleCard) -> Unit) {
    val anime = koinInject<GenericAnimeTv>()
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val memory = rememberTvFocusMemory()
    // Read only by the rows themselves
    val progress = viewModel.progress.collectAsState()
    val drive = ui.drives.find { it.id == ui.chosenDrive }
    val deletable = remember(ui.saved) { ui.saved.filterNot { it.episode.downloading } }
    val isEmpty = ui.queue.isEmpty() && ui.saved.isEmpty()

    var choosingDrive by remember { mutableStateOf(false) }
    var openedDownload by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableStateOf<SavedId?>(null) }
    var deleting by remember { mutableStateOf<SavedId?>(null) }
    var freeingUp by remember { mutableStateOf<FreeingUp?>(null) }

    val shownDownload = openedDownload?.let { key -> ui.queue.find { it.key == key } }
    val heldEpisode = held?.let { id -> ui.saved.find { it.id == id } }
    val deletedEpisode = deleting?.let { id -> deletable.find { it.id == id } }
    LaunchedEffect(ui) {
        // Or their panels would open by themselves when a drive comes back
        if (shownDownload == null) openedDownload = null
        if (heldEpisode == null) held = null
        if (deletedEpisode == null) deleting = null
        if (deletable.isEmpty()) freeingUp = null
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
    ) {
        Text("Downloads", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Storage(drive, ui.chosenDrive, showsWarning = ui.saved.isNotEmpty())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton(
                text = "Save to: ${drive?.name ?: if (ui.chosenDrive.isEmpty()) "This TV" else "USB drive"}",
                icon = Icons.Default.Storage,
                onClick = { choosingDrive = true },
                modifier = Modifier.focusMemory(memory, SAVE_TO),
            )
            if (deletable.isNotEmpty()) {
                TvButton(
                    text = "Free up space",
                    icon = Icons.Default.DeleteSweep,
                    onClick = { freeingUp = FreeingUp(deletable) },
                    modifier = Modifier.focusMemory(memory, FREE_UP),
                )
            }
        }
        if (isEmpty) {
            TvMessage("Nothing downloaded", "Hold OK on an episode to download it") {
                TvButton(
                    text = "Open Library",
                    icon = Icons.Default.Favorite,
                    onClick = { navActions.goToMenuPage(TvDestination.Library.key) },
                    modifier = Modifier.focusMemory(memory, LIBRARY),
                )
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp - RowGrowth * 2),
                modifier = Modifier
                    .padding(end = TvSizes.SafeX - RowGrowth * 2)
                    .offset(x = -RowGrowth)
                    .fillMaxSize(),
            ) {
                SavedColumn(
                    title = "Queue",
                    empty = "Nothing is downloading",
                    hint = "Hold OK on an episode to download it.",
                    rows = ui.queue,
                    key = { it.focusKey },
                    memory = memory,
                    modifier = Modifier.weight(1f),
                    above = SAVE_TO,
                ) { download, modifier ->
                    QueueRow(download, { progress.value[download.key] ?: download }, { openedDownload = download.key }, modifier)
                }
                SavedColumn(
                    title = "Saved episodes",
                    empty = "No saved episodes yet",
                    hint = "They appear here once they are downloaded.",
                    rows = ui.saved,
                    key = { it.episode.focusKey },
                    memory = memory,
                    modifier = Modifier.weight(1f),
                    above = if (deletable.isEmpty()) SAVE_TO else FREE_UP,
                ) { saved, modifier ->
                    SavedRow(
                        title = saved.title,
                        detail = saved.detail,
                        imageUrl = saved.imageUrl,
                        onClick = { anime.playSaved(saved.episode, navActions) },
                        onHold = { held = saved.id },
                        modifier = modifier,
                    )
                }
            }
        }
    }

    DrivePanel(choosingDrive, ui, onChoose = viewModel::saveTo, onDismiss = { choosingDrive = false })
    QueuePanel(shownDownload, viewModel, onDismiss = { openedDownload = null })
    TvPanel(
        visible = heldEpisode != null,
        title = heldEpisode?.title.orEmpty(),
        subtitle = heldEpisode?.detail,
        items = if (heldEpisode == null) emptyList() else listOfNotNull(
            TvPanelItem("play", "Play", icon = Icons.Default.PlayArrow) { anime.playSaved(heldEpisode.episode, navActions) },
            heldEpisode.episode.sidecar?.let { sidecar ->
                TvPanelItem("details", "Details", icon = Icons.Default.Info) {
                    onDetails(
                        TitleCard(
                            key = heldEpisode.episode.focusKey,
                            title = heldEpisode.title,
                            description = "",
                            url = sidecar.itemUrl,
                            imageUrl = heldEpisode.imageUrl,
                            sourceName = sidecar.source,
                            source = sources.find { it.apiService.serviceName == sidecar.source }?.apiService,
                            episodeUrl = sidecar.chapterUrl,
                        )
                    )
                }
            },
            TvPanelItem("delete", "Delete", icon = Icons.Default.Delete) { deleting = heldEpisode.id }
                .takeUnless { heldEpisode.episode.downloading },
        ),
        onDismiss = { held = null },
    )
    DeleteDownloadPanel(
        subtitle = deletedEpisode?.run { "$title, $detail" },
        onDelete = { if (deletedEpisode != null) viewModel.delete(listOf(deletedEpisode.episode)) },
        onDismiss = { deleting = null },
    )
    FreeUpPanel(freeingUp, deletable, onDelete = viewModel::delete, onDismiss = { freeingUp = null })

    val keys = remember(ui, deletable, isEmpty) {
        listOfNotNull(SAVE_TO, FREE_UP.takeIf { deletable.isNotEmpty() }, LIBRARY.takeIf { isEmpty }) +
            ui.queue.map { it.focusKey } + ui.saved.map { it.episode.focusKey }
    }
    val fallback = remember { FocusFallback(whileEmpty = SAVE_TO) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this page again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = ui.saved.firstOrNull()?.episode?.focusKey ?: ui.queue.firstOrNull()?.focusKey ?: LIBRARY,
            instead = { gone, next ->
                when {
                    !gone.startsWith(QUEUE) || next.startsWith(QUEUE) -> next
                    // It was the last row
                    ui.queue.isNotEmpty() -> ui.queue.last().focusKey
                    // The episode that it saved
                    else -> ui.saved.find { it.episode.isFrom(gone.removePrefix(QUEUE)) }?.episode?.focusKey ?: next
                }
            },
        ),
    )
}

/** How full the [drive] is that downloads go to. Null when the [chosen] one isn't connected. */
@Composable
private fun Storage(drive: DownloadDrive?, chosen: String, showsWarning: Boolean) {
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (drive != null) {
            Text(
                "${drive.space} on ${if (drive.id.isEmpty()) "this TV" else drive.name}",
                style = MaterialTheme.typography.bodyLarge,
            )
            val used = if (drive.totalBytes > 0) 1f - drive.freeBytes.toFloat() / drive.totalBytes else 0f
            ProgressBar({ used }, MaterialTheme.colorScheme.tertiary, Modifier.width(320.dp))
        } else {
            Text(
                if (chosen.isEmpty()) "The TV's storage isn't available" else "The USB drive isn't connected",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "New downloads don't start until it is back. You can also save them somewhere else.",
                style = MaterialTheme.typography.bodyMedium,
                color = dim,
            )
        }
        if (showsWarning) {
            Text("Deleting the app also deletes these episodes.", style = MaterialTheme.typography.bodyMedium, color = dim)
        }
    }
}

/** @param progress from 0 to 1. Read while drawing, so that a change of it recomposes nothing. */
@Composable
private fun ProgressBar(progress: () -> Float, color: Color, modifier: Modifier = Modifier) = Box(
    modifier
        .fillMaxWidth()
        .height(4.dp)
        .clip(CircleShape)
        .background(LocalContentColor.current.copy(alpha = .19f))
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress(), 0f..1f) }
        .drawBehind { drawRect(color, size = size.copy(width = size.width * progress())) }
)

/** @param latest the same row as it is now, for the parts that change all the time */
@Composable
private fun QueueRow(download: QueuedDownload, latest: () -> QueuedDownload, onClick: () -> Unit, modifier: Modifier) =
    LineSurface(onClick, onHold = null, modifier) {
        val title = remember(download.title) { splitEpisodeTitle(download.title) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title.show, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            title.episode?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalContentColor.current.copy(alpha = .75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (download.state == QueuedDownloadState.Running) {
                // Empty while its length isn't known
                ProgressBar({ latest().progress ?: 0f }, LocalContentColor.current)
            }
            QueueStatus(latest)
        }
    }

@Composable
private fun QueueStatus(latest: () -> QueuedDownload) {
    val currentLatest by rememberUpdatedState(latest)
    val label by remember { derivedStateOf { currentLatest().statusLabel() } }
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        color = LocalContentColor.current.copy(alpha = .75f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Where new downloads go. */
@Composable
private fun DrivePanel(visible: Boolean, ui: DownloadsUi, onChoose: (DownloadDrive) -> Unit, onDismiss: () -> Unit) = TvPanel(
    visible = visible,
    title = "Save to",
    subtitle = if (ui.drives.none { it.id.isNotEmpty() }) {
        "No USB drive found. Some TVs don't let apps use them."
    } else {
        "For new downloads. Saved episodes stay where they are."
    },
    items = ui.drives.map { drive ->
        val isChosen = drive.id == ui.chosenDrive
        TvPanelItem(
            key = "drive:${drive.id}",
            title = drive.name,
            detail = drive.space,
            icon = if (drive.id.isEmpty()) Icons.Default.Tv else Icons.Default.Usb,
            selected = isChosen,
            trailing = Icons.Default.Check.takeIf { isChosen },
        ) { onChoose(drive) }
    },
    onDismiss = onDismiss,
)

/** What can be done with a [download] of the queue. Open while it isn't null. */
@Composable
private fun QueuePanel(download: QueuedDownload?, viewModel: DownloadsViewModel, onDismiss: () -> Unit) {
    val title = remember(download?.title) { splitEpisodeTitle(download?.title.orEmpty()) }
    TvPanel(
        visible = download != null,
        title = title.show,
        subtitle = title.episode,
        items = when (download?.state) {
            null -> emptyList()
            QueuedDownloadState.Failed -> listOf(
                TvPanelItem("retry", "Retry", icon = Icons.Default.Refresh) { viewModel.retry(download) },
                TvPanelItem("remove", "Remove", icon = Icons.Default.Delete) { viewModel.remove(download) },
            )
            else -> listOf(
                TvPanelItem("cancel", "Cancel download", icon = Icons.Default.Close) { viewModel.cancel(download) }
            )
        },
        onDismiss = onDismiss,
        ignoreOkMillis = IGNORE_OK_MILLIS,
    )
}

/**
 * What "Free up space" is about to delete, from when it opens. The watched ones come first and are checked. Their order
 * stays, and what is saved later comes last and isn't checked.
 */
@Stable
private class FreeingUp(saved: List<SavedDownload>) {
    private val places = saved.sortedByDescending { it.watched }.withIndex().associate { (index, it) -> it.id to index }
    private var checked by mutableStateOf(saved.filter { it.watched }.mapTo(mutableSetOf()) { it.id }.toSet())

    fun rows(saved: List<SavedDownload>) = saved.sortedBy { places[it.id] ?: Int.MAX_VALUE }

    fun isChecked(saved: SavedDownload) = saved.id in checked

    fun toggle(saved: SavedDownload) {
        checked = if (isChecked(saved)) checked - saved.id else checked + saved.id
    }
}

/** @param saved those that can be deleted now */
@Composable
private fun FreeUpPanel(
    state: FreeingUp?,
    saved: List<SavedDownload>,
    onDelete: (List<SavedEpisode>) -> Unit,
    onDismiss: () -> Unit,
) {
    val rows = state?.rows(saved).orEmpty()
    // What the first row names is what it deletes
    val chosen = rows.filter { state?.isChecked(it) == true }.map { it.episode }
    TvPanel(
        visible = rows.isNotEmpty(),
        title = "Free up space",
        subtitle = "Watched episodes are checked.",
        items = listOf(
            TvPanelItem(
                key = "delete",
                title = when (chosen.size) {
                    0 -> "Choose what to delete"
                    1 -> "Delete 1 episode, ${sizeText(chosen.single().sizeBytes)}"
                    else -> "Delete ${chosen.size} episodes, ${sizeText(chosen.sumOf { it.sizeBytes })}"
                },
                icon = Icons.Default.Delete,
                closes = chosen.isNotEmpty(),
            ) { if (chosen.isNotEmpty()) onDelete(chosen) }
        ) + rows.map {
            TvPanelItem(
                key = it.episode.focusKey,
                title = it.title,
                detail = it.detail,
                checked = state?.isChecked(it) == true,
                closes = false,
            ) { state?.toggle(it) }
        },
        onDismiss = onDismiss,
        ignoreOkMillis = IGNORE_OK_MILLIS,
    )
}
