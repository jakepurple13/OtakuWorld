package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.ai.spaceBytes
import com.programmersbox.animeworldtv.ai.text
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.animeworldtv.extensions.Question
import com.programmersbox.animeworldtv.extensions.QuestionPanel
import com.programmersbox.animeworldtv.settings.ChoiceRow
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.ai.PanelAction
import com.programmersbox.kmpuiviews.presentation.settings.ai.panelActions
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import dev.jordond.connectivity.Connectivity
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** What the phone calls a feature. Null for the ones that have no place on the TV: it has no reader, and only short notes. */
private val AiToggle.texts: Pair<String, String>?
    get() = when (this) {
        AiToggle.Tldr -> "Short summary" to "Three bullets for long descriptions"
        AiToggle.DescribeSearch -> "Describe to search" to "Search favorites by describing them"
        AiToggle.MoodTags -> "Mood suggestions" to "Picks moods for favorites and lists"
        AiToggle.SuggestedLists -> "Suggested lists" to "Marks the lists that fit when you add a title to one"
        AiToggle.ListSuggestions -> "List suggestions" to "Names for your lists"
        AiToggle.ErrorExplanations -> "Error explanations" to "Plain words for update check errors"
        AiToggle.UpdateSummary -> "Update summary" to "A short summary at the top of Updates"
        AiToggle.DailyOverview -> "Daily overview" to "A model writes about your day. Off only names the titles."
        AiToggle.ChapterRecap, AiToggle.WritingTools -> null
    }

private val FeatureOrder = listOf(
    AiToggle.Tldr, AiToggle.DescribeSearch, AiToggle.MoodTags, AiToggle.SuggestedLists, AiToggle.ListSuggestions,
    AiToggle.ErrorExplanations, AiToggle.UpdateSummary, AiToggle.DailyOverview,
)

/** Null for what the TV doesn't offer. */
private val PanelAction.label: String?
    get() = when (this) {
        PanelAction.Download -> "Download"
        PanelAction.UseMobileData -> "Download now"
        PanelAction.Cancel -> "Cancel download"
        PanelAction.TestSlowerMode -> "Test slower mode"
        PanelAction.CheckModel -> "Test it"
        PanelAction.Use -> "Use this model"
        PanelAction.TryFastMode -> "Try fast mode"
        PanelAction.Remove -> "Delete"
        PanelAction.GetLight -> "Download the smaller model"
        PanelAction.TryAgainAnyway -> "Turn it on again"
        PanelAction.TryAgain -> "Try again"
        PanelAction.RetryNow -> "Try again now"
        PanelAction.Dismiss -> "Don't download"
        PanelAction.TryIt, PanelAction.ChooseFile, PanelAction.ChooseAnotherFile, PanelAction.Replace, PanelAction.WhichModel -> null
    }

private fun ModelTile.stateText(progress: TileState.Downloading?, isOnline: Boolean, isWatching: Boolean): String = when (val state = state) {
    TileState.NotSetUp -> space?.let { "Not downloaded. Takes $it." } ?: "Not downloaded"
    TileState.WaitingForWifi -> if (isOnline) "Waiting for a network that isn't metered" else "Waiting for a network"
    is TileState.Downloading ->
        if (progress == null || progress.total <= 0) "Downloading"
        else "Downloading, ${progress.done * 100 / progress.total}% of ${sizeText(progress.total)}"

    TileState.Checking -> if (isWatching) "Waits for the end of the episode" else "Testing it"
    TileState.Stopping -> "Stopping"
    is TileState.SettingUp -> if (state.downloading) "Android is downloading it" else "Android has to set it up first"
    is TileState.NeedsCheck -> when {
        checkFailed -> "It didn't start on this TV"
        state.crashed -> "Fast mode closed the app. Slower mode may work."
        else -> "Downloaded, but not tested yet"
    }

    is TileState.Ready -> (if (inUse) "In use" else "Downloaded") + if (state.slower) ", in slower mode" else ""
    TileState.TurnedOff -> "Turned off, because it closed the app"
    is TileState.Failed -> state.reason.text
    // Only a file of the user's own is imported, and only a TV without AI has models that it doesn't support
    is TileState.ImportFailed, TileState.Unsupported -> ""
}

/** With what the runtime writes next to it. Null for a model that Android has itself. */
private val ModelTile.space: String? get() = ModelCatalog.spec(id)?.let { sizeText(it.spaceBytes) }

/** @param size and [space] null if they aren't known */
internal fun downloadText(size: String?, space: String?): String = listOfNotNull(
    when {
        size != null && space != null -> "Downloads $size and takes $space of the TV's storage in all."
        size != null -> "Downloads $size."
        space != null -> "Takes $space of the TV's storage in all."
        else -> null
    },
    "The download goes on when you leave this page.",
).joinToString(" ")

internal fun deleteText(space: String?): String =
    listOfNotNull(space?.let { "This frees up to $it." }, "You can download it again.").joinToString(" ")

/** Null until it is known. */
@Composable
private fun TvAi.rememberRuns(): Boolean? = produceState(if (fits) null else false, this) { value = runs() }.value

internal object AiSection : SectionContent {
    @Composable
    override fun state(): String? {
        val isOn = koinInject<DataStoreHandling>().aiEnabled.stored { asFlow() }
        return when (koinInject<TvAi>().rememberRuns()) {
            null -> null
            true -> isOn?.let { if (it) "On" else "Off" }
            false -> if (koinInject<TranslationModelHandler>().isAvailable) "Translation only" else "Not on this TV"
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val ai = koinInject<TvAi>()
        when (ai.rememberRuns()) {
            null -> Unit
            true -> Models(modifier)
            false -> {
                val reason = if (ai.fits) "The AI models don't run on this TV" else "Needs a TV with 4 GB memory"
                SettingsRows(listOf(InfoRow("none", "On-device AI", reason, Icons.Default.AutoAwesome)) + translationRow(), modifier)
            }
        }
    }
}

@Composable
private fun Models(modifier: Modifier) {
    val viewModel = koinViewModel<AiSettingsViewModel>()
    val ui by viewModel.ui.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val asked by viewModel.askMetered.collectAsState()
    var opened by remember { mutableStateOf<AiModelId?>(null) }
    var question by remember { mutableStateOf<Question?>(null) }
    val translation = translationRow()
    val connection by koinInject<ConnectivityMonitor>().isOnline.collectAsState()
    val isWatching by koinInject<TvFront>().watching.collectAsState(false)
    fun ModelTile.stateText() = stateText(progress[id], isOnline = connection != Connectivity.Status.Disconnected, isWatching)
    val tiles = ui?.picker?.tiles.orEmpty()

    val rows = ui?.let { ui ->
        buildList<SettingsRow> {
            add(
                SwitchRow(
                    key = "enabled",
                    title = "Use AI features",
                    detail = "Runs on this TV. Off hides everything of AI.",
                    icon = Icons.Default.AutoAwesome,
                    on = ui.enabled,
                    onChange = viewModel::setEnabled,
                )
            )
            // Also while it is off, or their files couldn't be deleted
            tiles.mapTo(this) { tile ->
                OpenRow(
                    key = "model:${tile.id}",
                    title = tile.name,
                    detail = tile.stateText(),
                    icon = Icons.Default.Memory,
                    busy = tile.busy,
                ) { opened = tile.id }
            }
            if (ui.enabled && ui.featuresReady) {
                FeatureOrder.filter(ui::isAvailable).forEach { feature ->
                    val (title, detail) = feature.texts ?: return@forEach
                    add(
                        SwitchRow("feature:$feature", title, detail, on = feature !in ui.disabled) {
                            viewModel.setFeature(feature, it)
                        }
                    )
                }
            }
            addAll(translation)
        }
    }
    SettingsRows(rows.orEmpty(), modifier)

    val tile = tiles.find { it.id == opened }
    TvPanel(
        visible = tile != null,
        title = tile?.name.orEmpty(),
        subtitle = when {
            tile == null -> null
            tile.state != TileState.NotSetUp -> tile.stateText()
            else -> downloadText(tile.sizeBytes?.let(::sizeText), tile.space)
        },
        items = if (tile == null) emptyList() else panelActions(tile, tiles).mapNotNull { action ->
            val label = action.label ?: return@mapNotNull null
            TvPanelItem(action.name, label) {
                if (action == PanelAction.Remove) {
                    question = Question(
                        title = "Delete ${tile.name}?",
                        text = deleteText(tile.space),
                        yes = "Delete",
                        icon = Icons.Default.Delete,
                    ) { viewModel.onPanelAction(action, tile.id) }
                } else {
                    viewModel.onPanelAction(action, tile.id)
                }
            }
        },
        onDismiss = { opened = null },
    )
    QuestionPanel(question, onDismiss = { question = null })
    TvPanel(
        visible = asked != null,
        title = "Download now?",
        subtitle = "Your connection may charge for data.",
        // The answer closes it. Closing first would forget what was asked.
        items = listOf(
            TvPanelItem("wait", "Wait for another network", closes = false) { viewModel.answerMetered(allow = false) },
            TvPanelItem("now", "Download now", closes = false) { viewModel.answerMetered(allow = true) },
        ),
        onDismiss = viewModel::dismissMetered,
    )
}

/** Empty in a build that can't translate, and until the language is read. */
@Composable
private fun translationRow(): List<SettingsRow> {
    if (!koinInject<TranslationModelHandler>().isAvailable) return emptyList()
    val target = koinInject<NewSettingsHandling>().translationTargetLanguage
    val save = rememberSave()
    val code = target.stored { asFlow() } ?: return emptyList()
    return listOf(
        ChoiceRow(
            key = "translate",
            title = "Translate descriptions to",
            icon = Icons.Default.Translate,
            options = TranslationLanguages.all.map { it.code },
            selected = code,
            label = { TranslationLanguages.byCode(it)?.englishName ?: it },
            optionDetail = { TranslationLanguages.byCode(it)?.nativeName },
        ) { save { target.set(it) } }
    )
}
