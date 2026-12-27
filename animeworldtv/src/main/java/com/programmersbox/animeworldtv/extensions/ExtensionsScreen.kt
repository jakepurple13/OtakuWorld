package com.programmersbox.animeworldtv.extensions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.isFinished
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvChip
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.keepColumn
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SkippedUpdateSource
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// Keys of what is above the extensions. Theirs have a prefix, so they can't be one of these.
private const val CONTINUE_SETUP = "continue-setup"
private const val NEXT = "next"
private const val REPOS = "repos"
private const val UPDATE_ALL = "update-all"
private val ExtensionTab.key get() = "tab-$name"

private const val COLUMNS = 2
private val ColumnGap = 16.dp

/** @param openInstallPage opens Android's "Install unknown apps" page. False if this TV has none. */
class ExtensionsActions(
    val install: (List<KmpRemoteSources>) -> Unit,
    val uninstall: (KmpSourceInformation) -> Unit,
    val trust: (KmpSourceInformation) -> Unit,
    val retry: (catalog: String) -> Unit,
    val setSkipped: (packageName: String, skipped: Boolean) -> Unit,
    val openPreferences: (KmpApiService) -> Unit,
    val openRepos: () -> Unit,
    val canInstallApks: () -> Boolean,
    val openInstallPage: () -> Boolean,
)

/**
 * What is installed and what the catalogs offer.
 *
 * @param onNext for the first run, which goes on from here
 */
@Composable
fun ExtensionsScreen(viewModel: ExtensionListViewModel = koinViewModel(), onNext: (() -> Unit)? = null) {
    val installs = koinInject<ExtensionInstalls>()
    val itemDao = koinInject<ItemDao>()
    val navActions = checkNotNull(LocalNav3Actions.current)
    val context = LocalContext.current
    val save = rememberSave()
    val actions = remember(viewModel, installs, itemDao, navActions, context) {
        ExtensionsActions(
            install = installs::start,
            uninstall = viewModel::uninstall,
            trust = viewModel::trust,
            retry = viewModel::retry,
            setSkipped = { packageName, skipped ->
                save {
                    if (skipped) {
                        itemDao.insertSkippedUpdateSources(listOf(SkippedUpdateSource(packageName)))
                    } else {
                        itemDao.deleteSkippedUpdateSources(listOf(packageName))
                    }
                }
            },
            openPreferences = { navActions.navigate(Screen.SourcePreferences(it.serviceName)) },
            openRepos = { navActions.navigate(ReposKey) },
            canInstallApks = context.packageManager::canRequestPackageInstalls,
            openInstallPage = context::openInstallPage,
        )
    }
    val rows by remember(viewModel, installs) {
        // Read on the main thread, where the view model changes them in more than one step. Every percent of a download
        // changes them, and a catalog can have hundreds of rows, so those are put together on another one.
        combine(snapshotFlow { viewModel.installedItems to viewModel.catalogs }, installs.states) { (installed, catalogs), states ->
            withContext(Dispatchers.Default) { extensionRows(installed, catalogs, states) }
        }
    }.collectAsState(
        // There from the first frame, so that coming back finds the same scroll position
        initial = remember(viewModel) { extensionRows(viewModel.installedItems, viewModel.catalogs, installs.states.value) },
    )
    val skipped by remember(itemDao) { itemDao.getSkippedUpdateSources().map { it.toSet() } }.collectAsState(emptySet())
    val sources by koinInject<SourceRepository>().sources.collectAsState()
    val pages = koinInject<SetupPages>()
    val setup by pages.shown.collectAsState()
    ExtensionsContent(rows, actions, skipped, sources, onNext, onContinueSetup = pages::openSteps.takeIf { setup?.isFinished == false })
}

/** Opens the page where the user allows this app to install others. False if this TV has none. */
internal fun Context.openInstallPage(): Boolean {
    val allApps = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
    val thisApp = Intent(allApps).setData("package:$packageName".toUri())
    return listOf(thisApp, allApps).any {
        try {
            startActivity(it)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

/**
 * Says where to allow installs on a TV without a page for [openInstallPage].
 *
 * @param then what to do afterwards
 */
@Composable
internal fun InstallPagePanel(visible: Boolean, then: String, onDismiss: () -> Unit) = TvPanel(
    visible = visible,
    title = "Allow installs first",
    subtitle = "This TV can't open the page for it from here. Open the TV's own Settings and look for " +
        "\"Install unknown apps\" or \"Unknown sources\", often under Apps or Security. Allow AnimeWorldTV there, " +
        "then come back and $then.",
    items = listOf(TvPanelItem("close", "Close", icon = Icons.Default.Close) {}),
    onDismiss = onDismiss,
)

/**
 * @param skipped the packages that the update checks leave out
 * @param sources all that are installed
 * @param onNext goes on with the first run, in place of what a TV in use needs
 * @param onContinueSetup opens the steps of a setup that the user left before its end
 */
@Composable
internal fun ExtensionsContent(
    rows: Map<ExtensionTab, List<ExtensionRow>>,
    actions: ExtensionsActions,
    skipped: Set<String> = emptySet(),
    sources: List<KmpSourceInformation> = emptyList(),
    onNext: (() -> Unit)? = null,
    onContinueSetup: (() -> Unit)? = null,
) {
    val memory = rememberTvFocusMemory()
    // Null until there is something to choose from
    var chosenTab by rememberSaveable { mutableStateOf<ExtensionTab?>(null) }
    val tab = chosenTab ?: if (rows[ExtensionTab.Installed].isNullOrEmpty()) ExtensionTab.Catalog else ExtensionTab.Installed
    val shown = rows[tab].orEmpty()
    val hasExtensions = rows.values.any { row -> row.any { it is ExtensionRow.Installed || it is ExtensionRow.Available } }
    // From then on the page stays with it, or the first install would take the catalog away
    LaunchedEffect(hasExtensions) { if (hasExtensions && chosenTab == null) chosenTab = tab }
    val updates = remember(rows) {
        rows[ExtensionTab.Installed].orEmpty().mapNotNull { (it as? ExtensionRow.Installed)?.item?.startableUpdate }
    }
    val hasUpdateAll = updates.size > 1

    // As it was when it was opened, so that the choices don't change under the user's thumb
    var opened by remember { mutableStateOf<ExtensionRow?>(null) }
    var question by remember { mutableStateOf<Question?>(null) }
    var missingInstallPage by remember { mutableStateOf(false) }

    fun install(remotes: List<KmpRemoteSources>) {
        if (remotes.none { it.isApk } || actions.canInstallApks()) {
            actions.install(remotes)
        } else {
            // The row keeps focus, so after allowing it the user only has to press OK again
            missingInstallPage = !actions.openInstallPage()
        }
    }

    fun choose(row: ExtensionRow) {
        when (row) {
            is ExtensionRow.Installed -> {
                val update = row.item.startableUpdate
                if (update == null || row.item.untrusted != null) opened = row else install(listOf(update))
            }

            is ExtensionRow.Available -> if (row.item.canInstall) install(listOf(row.item.remote))
            is ExtensionRow.Failed -> actions.retry(row.catalog)
            is ExtensionRow.Loading, is ExtensionRow.Header -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = TvSizes.SafeY)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TvSizes.ContentStart, end = TvSizes.SafeX),
            ) {
                Column {
                    Text(
                        if (onNext == null) "Extensions" else "Add your first sources",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (onNext != null) {
                        Text(
                            "AnimeWorld plays from extensions that you install.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (onContinueSetup != null) {
                        TvButton(
                            text = "Continue setup",
                            primary = true,
                            onClick = onContinueSetup,
                            modifier = Modifier.focusMemory(memory, CONTINUE_SETUP),
                        )
                    }
                    if (onNext != null) TvButton("Next", onNext, Modifier.focusMemory(memory, NEXT), primary = true)
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = 12.dp, bottom = 8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .focusProperties {
                            onEnter = {
                                val isVertical = requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down
                                // Not the one that happens to be above the row
                                if (isVertical) memory.moveTo(tab.key)
                            }
                        }
                        .focusGroup(),
                ) {
                    ExtensionTab.entries.forEach {
                        TvChip(it.title, selected = it == tab, onClick = { chosenTab = it }, modifier = Modifier.focusMemory(memory, it.key))
                    }
                }
                Spacer(Modifier.weight(1f))
                TvButton("Repos", actions.openRepos, Modifier.focusMemory(memory, REPOS), icon = Icons.Default.AddLink)
                if (hasUpdateAll) {
                    TvButton(
                        text = "Update all (${updates.size})",
                        icon = Icons.Default.Update,
                        onClick = { install(updates) },
                        modifier = Modifier.focusMemory(memory, UPDATE_ALL),
                    )
                }
            }
            if (shown.isEmpty()) {
                Text(
                    if (tab == ExtensionTab.Installed) "Nothing is installed yet. Catalog has what your repos offer."
                    else "Nothing more to install here. Repos can bring more extensions.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = TvSizes.ContentStart, top = 12.dp, end = TvSizes.SafeX),
                )
            } else {
                // Each has its own place in its list
                key(tab) { ExtensionGrid(shown, memory, onClick = ::choose, onHold = { opened = it }) }
            }
        }

        ExtensionPanel(
            row = opened,
            sources = sources,
            isSkipped = { it in skipped },
            actions = actions,
            onInstall = { install(listOf(it)) },
            onAsk = { question = it },
            onDismiss = { opened = null },
        )
        QuestionPanel(question, onDismiss = { question = null })
        InstallPagePanel(missingInstallPage, "press OK on the extension again", onDismiss = { missingInstallPage = false })
    }

    val header = listOfNotNull(CONTINUE_SETUP.takeIf { onContinueSetup != null }, NEXT.takeIf { onNext != null })
    val keys = remember(shown, hasUpdateAll, header) {
        buildList {
            addAll(header)
            ExtensionTab.entries.mapTo(this) { it.key }
            add(REPOS)
            if (hasUpdateAll) add(UPDATE_ALL)
            shown.forEach { if (it !is ExtensionRow.Header) add(it.key) }
        }
    }
    val fallback = remember { FocusFallback(whileEmpty = REPOS) }
    RestoreFocus(
        memory = memory,
        keys = keys,
        first = fallback.update(
            newKeys = keys,
            // Unobserved, or every focus move would run this screen again
            last = Snapshot.withoutReadObservation { memory.lastKey },
            start = shown.firstOrNull { it is ExtensionRow.Installed || it is ExtensionRow.Available }?.key ?: REPOS,
        ),
    )
}

/** Extensions in columns, and everything else as wide as the page. */
@Composable
private fun ExtensionGrid(
    rows: List<ExtensionRow>,
    memory: TvFocusMemory,
    onClick: (ExtensionRow) -> Unit,
    onHold: (ExtensionRow) -> Unit,
) {
    val state = rememberLazyGridState()
    KeepFocusInView(state, memory, remember(rows) { rows.map { it.key } })
    val lines = remember(rows) {
        buildList<List<String>> {
            var isOpen = false
            rows.forEach {
                val isExtension = it is ExtensionRow.Installed || it is ExtensionRow.Available
                if (it !is ExtensionRow.Header) {
                    if (isExtension && isOpen && last().size < COLUMNS) add(removeAt(lastIndex) + it.key) else add(listOf(it.key))
                }
                isOpen = isExtension
            }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        state = state,
        // The top leaves room for a focused row to grow
        contentPadding = PaddingValues(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = 4.dp, bottom = TvSizes.SafeY),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize().keepColumn(state, memory, lines),
    ) {
        items(
            items = rows,
            key = { it.key },
            span = { GridItemSpan(if (it is ExtensionRow.Installed || it is ExtensionRow.Available) 1 else maxLineSpan) },
            contentType = { it is ExtensionRow.Header },
        ) { row ->
            if (row is ExtensionRow.Header) {
                HeaderLine(row, Modifier.animateItem())
            } else {
                ExtensionLine(
                    row = row,
                    onClick = { onClick(row) },
                    onHold = { onHold(row) },
                    modifier = Modifier.animateItem().focusMemory(memory, row.key),
                )
            }
        }
    }
}

@Composable
private fun HeaderLine(row: ExtensionRow.Header, modifier: Modifier) {
    Column(modifier.padding(top = 6.dp, bottom = 4.dp)) {
        Text(row.title, style = MaterialTheme.typography.titleMedium)
        if (row.note != null) {
            Text(
                row.note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExtensionLine(row: ExtensionRow, onClick: () -> Unit, onHold: () -> Unit, modifier: Modifier) {
    when (row) {
        is ExtensionRow.Header -> Unit
        is ExtensionRow.Installed -> TvRow(
            title = row.item.info.name,
            detail = row.item.detail(),
            leading = when {
                row.item.untrusted != null -> Icons.Default.Warning
                row.item.update != null -> Icons.Default.Update
                else -> Icons.Default.Extension
            },
            trailing = Icons.Default.Check.takeIf { row.item.update == null && row.item.untrusted == null },
            end = row.item.action?.takeIf { row.item.untrusted == null }?.let { { ActionText(it) } },
            onClick = onClick,
            onHold = onHold,
            modifier = modifier,
        )

        is ExtensionRow.Available -> TvRow(
            title = row.item.remote.name,
            detail = row.item.detail(),
            image = { ExtensionIcon(row.item.remote.iconUrl) },
            end = row.item.action?.let { { ActionText(it) } },
            onClick = onClick,
            onHold = onHold,
            modifier = modifier,
        )

        // One call for both, or a retry would take focus from the row
        is ExtensionRow.Loading, is ExtensionRow.Failed -> {
            val failed = row as? ExtensionRow.Failed
            TvRow(
                title = if (failed == null) "Loading ${(row as ExtensionRow.Loading).catalog}…" else "Couldn't load ${failed.catalog}",
                detail = failed?.let { listOfNotNull(it.message, "Press OK to try again").joinToString(" · ") },
                leading = if (failed == null) Icons.Default.HourglassEmpty else Icons.Default.CloudOff,
                onClick = onClick,
                modifier = modifier,
            )
        }
    }
}

/** What OK does. */
@Composable
private fun ActionText(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)

/** Has a size of its own, because the image is loaded no larger than it is drawn. */
@Composable
private fun ExtensionIcon(url: String) {
    val placeHolder = rememberVectorPainter(Icons.Default.Extension)
    val size = Modifier.size(24.dp)
    if (url.isBlank()) {
        Icon(Icons.Default.Extension, contentDescription = null, modifier = size)
    } else {
        ImageLoaderChoice(url, name = "", placeHolder = { placeHolder }, contentScale = ContentScale.Fit, modifier = size)
    }
}

/** CloudStream plugins are files that the app loads itself. Everything else goes to Android's installer. */
internal val KmpRemoteSources.isApk
    get() = !downloadLink.substringBefore('?').substringBefore('#').endsWith(".cs3", ignoreCase = true)
