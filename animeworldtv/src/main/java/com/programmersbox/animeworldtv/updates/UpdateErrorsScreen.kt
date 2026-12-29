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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleHost
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.titles.titles
import com.programmersbox.animeworldtv.ui.AiPanel
import com.programmersbox.animeworldtv.ui.FocusFallback
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPageMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.animeworldtv.ui.rememberWhile
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.updatecheck.ItemFailure
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.failureMessage
import com.programmersbox.kmpuiviews.domain.updatecheck.knownError
import com.programmersbox.kmpuiviews.presentation.updatecheck.FailureGroup
import com.programmersbox.kmpuiviews.presentation.updatecheck.UpdateCheckErrorsMessage
import com.programmersbox.kmpuiviews.presentation.updatecheck.UpdateCheckErrorsViewModel
import com.programmersbox.kmpuiviews.presentation.updatecheck.groupFailures
import com.programmersbox.kmpuiviews.presentation.updatecheck.message
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// Focus keys. A row's begins with a prefix, so it can't be one of these.
private const val RETRY = "retry"
private const val BACK = "back"
private const val SEND = "send"

private fun rowKey(errors: SourceErrors) = "source:${errors.source}"

/**
 * @param detail what the source itself threw. Null when only titles of it failed.
 * @param titles what wasn't checked, each with the reason
 */
internal class SourceErrors(
    val source: String,
    val name: String,
    val reason: String,
    val detail: String?,
    val titles: List<Pair<ItemFailure, String>>,
)

/** @param report null when nothing was checked yet */
private class UpdateErrors(val report: UpdateCheckReport?, val sources: List<SourceErrors>)

private suspend fun FailureGroup.reason(): String {
    val httpCode = if (sourceFailure != null) sourceFailure?.httpCode else items.first { it.kind == dominantKind }.httpCode
    return failureMessage(dominantKind, httpCode)
}

/** What went wrong in the last check, by source. */
@Composable
fun UpdateErrorsScreen(
    viewModel: UpdateCheckErrorsViewModel = koinViewModel(),
    titlesViewModel: TitlesViewModel = koinViewModel(),
) {
    val sourceRepository = koinInject<SourceRepository>()
    val installed by sourceRepository.sources.collectAsState()
    val loaded by viewModel.loaded.collectAsState()
    val report by viewModel.report.collectAsState()
    // All at once, because the messages load. Null until then.
    val errors by produceState<UpdateErrors?>(null, loaded, report, installed) {
        if (!loaded) return@produceState
        value = UpdateErrors(
            report = report,
            sources = report?.groupFailures().orEmpty().map { group ->
                SourceErrors(
                    source = group.source,
                    name = sourceRepository.displayNameFor(group.source),
                    reason = group.reason(),
                    detail = group.sourceFailure?.detail,
                    titles = group.items.map { it to it.message() },
                )
            },
        )
    }

    val notifier = koinInject<InAppNotifier>()
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            when (message) {
                is UpdateCheckErrorsMessage.Rechecking ->
                    notifier.info("Checking ${titles(message.count)} again", key = "retryUpdates")

                UpdateCheckErrorsMessage.AlreadyRunning ->
                    notifier.info("A check is already running", "Try again when it finishes", key = "retryUpdates")

                // Only after sharing, which the TV doesn't offer
                UpdateCheckErrorsMessage.Copied -> Unit
            }
        }
    }

    val navActions = checkNotNull(LocalNav3Actions.current)
    val opener = titlesViewModel.opener
    val actions = rememberTitleActions(opener)
    val memory = rememberTvFocusMemory()
    // The errors themselves, because a check may solve them while their panel is open
    var opened by remember { mutableStateOf<SourceErrors?>(null) }
    var onPhone by remember { mutableStateOf<QrChoice?>(null) }
    val canExplain by viewModel.explainAvailable.collectAsState()
    val incognito = koinInject<FavoritesRepository>().stored { incognitoNames() }
    // Not one that the app has words for, and nothing of an incognito title goes to a model
    val unknown = opened?.titles?.map { it.first }.orEmpty()
        .find { it.knownError() == null && incognito?.hides(it.url, it.source) == false }
    var explaining by remember { mutableStateOf<ItemFailure?>(null) }

    val covered by rememberUpdatedState(opener.state != null)
    val isTopPage = LocalIsTopPage.current
    // Under the loading page this one leaves focus alone, and takes it back afterwards
    val isOnTop = remember(isTopPage) { { isTopPage() && !covered } }

    val shown = errors
    val keys = remember(shown) {
        when {
            shown == null -> emptyList()
            shown.sources.isEmpty() -> listOf(BACK)
            else -> listOf(RETRY, SEND) + shown.sources.map(::rowKey)
        }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalIsTopPage provides isOnTop) {
            when {
                shown == null -> Unit

                shown.sources.isEmpty() -> TvPageMessage(
                    title = when {
                        shown.report == null -> "Nothing was checked yet"
                        shown.report.stoppedEarly != null -> "The check stopped early"
                        else -> "Everything was checked"
                    },
                    text = shown.report?.stoppedEarly,
                ) {
                    TvButton("Go back", navActions::popBackStack, Modifier.focusMemory(memory, BACK))
                }

                else -> Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
                ) {
                    val lastReport = checkNotNull(shown.report)
                    // How many were checked isn't known then
                    val headline = if (lastReport.stoppedEarly != null) "The check stopped early" else {
                        // Not checkedCount, which leaves out those that had nothing new
                        val checked = (lastReport.favoriteCount - lastReport.itemFailures.size).coerceAtLeast(0)
                        "$checked of ${lastReport.favoriteCount} favorites were checked"
                    }
                    Text(
                        headline,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            text = "Retry",
                            icon = Icons.Default.Refresh,
                            primary = true,
                            onClick = viewModel::retryFailed,
                            modifier = Modifier.focusMemory(memory, RETRY),
                        )
                        TvButton(
                            text = "Send to phone",
                            icon = Icons.Default.QrCode,
                            onClick = { onPhone = errorsForPhone(headline, shown.sources) },
                            modifier = Modifier.focusMemory(memory, SEND),
                        )
                    }
                    val listState = rememberLazyListState()
                    KeepFocusInView(listState, memory, keys = remember(shown) { shown.sources.map(::rowKey) })
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 4.dp, bottom = TvSizes.SafeY),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(end = TvSizes.SafeX - RowGrowth * 2)
                            .offset(x = -RowGrowth)
                            .fillMaxSize(),
                    ) {
                        items(shown.sources, key = ::rowKey) { source ->
                            TvRow(
                                title = source.name,
                                detail = "${source.reason}, ${titles(source.titles.size)}",
                                onClick = { opened = source },
                                modifier = Modifier.animateItem().focusMemory(memory, rowKey(source)),
                            )
                        }
                    }
                }
            }

            TvPanel(
                visible = opened != null,
                title = opened?.name.orEmpty(),
                subtitle = opened?.reason,
                items = opened?.titles.orEmpty().map { (item, message) ->
                    TvPanelItem(item.url, item.title, detail = message) {
                        actions.open(
                            TitleCard(
                                key = item.url,
                                title = item.title,
                                description = "",
                                url = item.url,
                                imageUrl = item.imageUrl,
                                sourceName = item.source,
                                source = installed.find { it.apiService.serviceName == item.source }?.apiService,
                            )
                        )
                    }
                } + listOfNotNull(
                    TvPanelItem("explain", "Explain the error", icon = Icons.Default.AutoAwesome) { explaining = unknown }
                        .takeIf { canExplain && unknown != null }
                ),
                onDismiss = { opened = null },
            )
            // Still known when the panel closes, to stop it then
            val explained = rememberWhile(explaining != null, explaining)
            AiPanel(
                visible = explaining != null,
                title = "What this means",
                subtitle = explained?.title,
                state = explained?.let { viewModel.explanation(it).collectAsState().value } ?: AiTextState.Idle,
                onStart = { if (explained != null) viewModel.explain(explained) },
                onStop = { if (explained != null) viewModel.stopExplaining(explained) },
                onDismiss = { explaining = null },
            )
            TvQrPanel(onPhone != null, "Send to phone", listOfNotNull(onPhone), onDismiss = { onPhone = null })

            val fallback = remember { FocusFallback(whileEmpty = RETRY) }
            RestoreFocus(
                memory = memory,
                keys = keys,
                first = fallback.update(
                    newKeys = keys,
                    // Unobserved, or every focus move would run this page again
                    last = Snapshot.withoutReadObservation { memory.lastKey },
                    start = if (shown != null && shown.sources.isEmpty()) BACK else RETRY,
                ),
            )
        }
        TitleHost(opener.state, actions)
    }
}
