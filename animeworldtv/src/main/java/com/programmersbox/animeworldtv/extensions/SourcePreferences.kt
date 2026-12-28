package com.programmersbox.animeworldtv.extensions

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.RowInset
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPageMessage
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.aniyomi.AniyomiApiService
import com.programmersbox.cloudstream.preferences.CloudstreamSettingsActivity
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import org.koin.compose.koinInject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val OPEN = "open"
private const val LOADING = "loading"

/**
 * What a source itself lets the user set.
 *
 * @param patience how long its extension may take before the page says that it doesn't answer
 */
@Composable
fun SourcePreferencesScreen(
    serviceName: String,
    sourceRepository: SourceRepository = koinInject(),
    patience: Duration = 10.seconds,
) {
    val sources by sourceRepository.sources.collectAsState()
    val api = sources.find { it.apiService.serviceName == serviceName }?.apiService
    val source = (api as? AniyomiApiService)?.source as? ConfigurableAnimeSource
    when {
        // The same way to tell them apart as on the phone
        serviceName.startsWith("cloudstream:") -> PluginWindow(serviceName, api?.displayName ?: serviceName)
        api != null && source != null -> AniyomiPreferences(api.displayName, source, patience)
        else -> GoBackMessage("This source has no preferences")
    }
}

/** A plugin of CloudStream draws its own window, made for phones. */
@Composable
private fun PluginWindow(serviceName: String, name: String) {
    val context = LocalContext.current
    val navActions = LocalNavActions.current
    val memory = rememberTvFocusMemory()
    TvPageMessage("Preferences of $name", "The plugin shows its own window, which may be hard to use with a remote.") {
        TvButton(
            text = "Open",
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            primary = true,
            onClick = {
                context.startActivity(CloudstreamSettingsActivity.intent(context, serviceName))
                // So that Back leads from the window to what opened this
                navActions.popBackStack()
            },
            modifier = Modifier.focusMemory(memory, OPEN),
        )
    }
    RestoreFocus(memory, listOf(OPEN), OPEN)
}

@Composable
private fun AniyomiPreferences(name: String, source: ConfigurableAnimeSource, patience: Duration) {
    val context = LocalContext.current
    val preferences = remember(source) { ExtensionPreferences(context, source, patience) }
    DisposableEffect(preferences) { onDispose { preferences.close() } }
    LaunchedEffect(preferences) { preferences.load() }
    val loaded by preferences.entries.collectAsState()
    val stuck by preferences.stuck.collectAsState()
    val entries = loaded?.getOrNull()
    when {
        loaded?.isFailure == true -> GoBackMessage("The preferences of $name can't be shown")
        stuck > 0 -> GoBackMessage("$name doesn't answer")
        entries == null -> LoadingMessage("Loading the preferences of $name…")
        entries.isEmpty() -> GoBackMessage("$name has no preferences")
        else -> PreferenceRows(name, entries, preferences)
    }
}

/** Has focus itself, because a second OK would press a button that comes up so soon. */
@Composable
private fun LoadingMessage(title: String) {
    val memory = rememberTvFocusMemory()
    Box(Modifier.focusMemory(memory, LOADING).focusable()) { TvPageMessage(title, text = null) {} }
    RestoreFocus(memory, listOf(LOADING), LOADING)
}

@Composable
private fun PreferenceRows(name: String, entries: List<PreferenceEntry>, preferences: ExtensionPreferences) {
    val save = rememberSave()
    var opened by remember { mutableStateOf<String?>(null) }
    val open = entries.find { it.key == opened }
    val title = MaterialTheme.typography.headlineMedium
    val top = TvSizes.SafeY + with(LocalDensity.current) { title.lineHeight.toDp() } + 12.dp

    Box(Modifier.fillMaxSize()) {
        Text(
            name,
            style = title,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY, end = TvSizes.SafeX),
        )
        SettingsRows(
            rows = entries.map { entry ->
                entry.toRow(onToggle = { toggle, on -> save { preferences.set(toggle, on) } }, onOpen = { opened = entry.key })
            },
            modifier = Modifier.padding(start = TvSizes.ContentStart - RowInset, top = top, end = TvSizes.SafeX - RowInset),
        )

        val options = open as? PreferenceEntry.Options
        TvPanel(
            visible = options != null,
            title = options?.panelTitle.orEmpty(),
            subtitle = options?.panelText,
            items = options?.options.orEmpty().map { (value, label) ->
                val isSelected = value in options!!.selected
                TvPanelItem(
                    key = value,
                    title = label,
                    selected = isSelected && !options.isSeveral,
                    checked = isSelected.takeIf { options.isSeveral },
                    closes = !options.isSeveral,
                ) { save { preferences.choose(options, value) } }
            },
            onDismiss = { opened = null },
        )

        val text = open as? PreferenceEntry.Text
        TvTextPanel(
            visible = text != null,
            title = text?.panelTitle.orEmpty(),
            subtitle = listOfNotNull(text?.panelText, "The current one isn't shown.".takeIf { text?.text == null && text?.isSet == true })
                .joinToString(" ").ifEmpty { null },
            initial = text?.text.orEmpty(),
            button = "Save",
            singleLine = text?.isSingleLine != false,
            keyboard = text?.keyboard ?: KeyboardType.Text,
            onDone = {
                when {
                    text == null -> null
                    // It looks empty, but saving that would delete it
                    it.isEmpty() && text.text == null && text.isSet -> "Type the new one first."
                    preferences.type(text, it) -> null
                    else -> "The extension doesn't accept this."
                }
            },
            onDismiss = { opened = null },
            icon = Icons.Default.Check,
        )
    }
}

private fun PreferenceEntry.toRow(onToggle: (PreferenceEntry.Toggle, Boolean) -> Unit, onOpen: () -> Unit): SettingsRow = when (this) {
    is PreferenceEntry.Toggle -> SwitchRow(key, title, detail, on = on, enabled = enabled) { onToggle(this, it) }
    is PreferenceEntry.Options -> {
        val value = options.filter { it.first in selected }.joinToString { it.second }.ifEmpty { if (isSeveral) "None" else "Not set" }
        OpenRow(key, title, detail.takeIf { it != value }, value = value, enabled = enabled, onClick = onOpen)
    }

    is PreferenceEntry.Text -> {
        val value = if (!isSet) "Not set" else text ?: "Set"
        OpenRow(key, title, detail.takeIf { it != value }, value = value, enabled = enabled, onClick = onOpen)
    }

    is PreferenceEntry.Note -> InfoRow(key, title, detail)
}
