package com.programmersbox.novel.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.translate.LemonButton
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_FROM_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_TO_TAG
import com.programmersbox.kmpuiviews.presentation.components.translate.ToLanguageList
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.fileSize
import com.programmersbox.kmpuiviews.translation.languageName
import com.programmersbox.novel.shared.translate.NovelSetup
import com.programmersbox.novel.shared.translate.NovelTranslation
import kotlinx.coroutines.launch

/** What has to happen before translation can turn on: confirm the languages, or set up a translator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NovelSetupSheet(
    setup: NovelSetup,
    translation: NovelTranslation,
    sendsText: Boolean,
    onOpenModels: () -> Unit,
) {
    // Start can end in "no translator": that is a sheet of its own, not the one that slid away
    key(setup is NovelSetup.NoEngine) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        var starting by remember { mutableStateOf(false) }
        ModalBottomSheet(
            // Once Start is pressed there is nothing left to dismiss
            onDismissRequest = { if (!starting) translation.dismissSetup() },
            sheetState = sheetState,
        ) {
            NovelSetupContent(
                setup = setup,
                translation = translation,
                sendsText = sendsText,
                onOpenModels = onOpenModels,
                onStart = { source, target ->
                    if (!starting) {
                        starting = true
                        scope.launch {
                            try {
                                sheetState.hide()
                            } finally {
                                // Also when a dismiss cuts the slide short
                                translation.start(source, target)
                            }
                        }
                    }
                },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
    }
}

/** [sendsText]: the translator is a server, so chapter text leaves the device. */
@Composable
internal fun NovelSetupContent(
    setup: NovelSetup,
    translation: NovelTranslation,
    sendsText: Boolean,
    onOpenModels: () -> Unit,
    modifier: Modifier = Modifier,
    onStart: (source: String?, target: String) -> Unit = translation::start,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
    ) {
        Text("Translate this novel", style = MaterialTheme.typography.titleLarge)
        when (setup) {
            is NovelSetup.FirstRun -> FirstRun(setup, translation, sendsText, onStart)
            NovelSetup.NoEngine -> {
                Text("No translator set up", style = MaterialTheme.typography.titleSmall)
                Note("Pick a translator in Translation models. With Ollama or a custom server, chapter text is sent there.")
                LemonButton("Open Translation models", onClick = onOpenModels)
            }
        }
    }
}

private enum class SetupList { None, From, To }

/** Picks are held here and go to [NovelTranslation.start]: closing the sheet saves nothing. */
@Composable
private fun FirstRun(
    setup: NovelSetup.FirstRun,
    translation: NovelTranslation,
    sendsText: Boolean,
    onStart: (source: String?, target: String) -> Unit,
) {
    var source by remember(setup.source) { mutableStateOf(setup.source) }
    var target by remember(setup.target) { mutableStateOf(setup.target) }
    var open by remember { mutableStateOf(SetupList.None) }

    val found = setup.detected?.let { " · ${languageName(it)} found" }.orEmpty()
    Field("From", source?.let(::languageName) ?: "Auto-detect$found", TRANSLATE_FROM_TAG) {
        open = if (open == SetupList.From) SetupList.None else SetupList.From
    }
    AnimatedVisibility(open == SetupList.From) {
        NovelFromList(source) {
            source = it
            open = SetupList.None
        }
    }
    Field("To", languageName(target), TRANSLATE_TO_TAG) {
        open = if (open == SetupList.To) SetupList.None else SetupList.To
    }
    AnimatedVisibility(open == SetupList.To) {
        val recent = remember(translation) { suspend { translation.recentTargets() } }
        val needed = remember(translation) { translation::packsNeeded }
        ToLanguageList(
            selected = target,
            recentTargets = recent,
            packsNeeded = needed,
            onPick = {
                target = it
                open = SetupList.None
            },
        )
    }

    // The packs fill in after the sheet shows. The setup's are for the languages offered; another pick is asked for
    val offered = source == setup.source && target == setup.target
    val pick = source to target
    // With the pick it answers, so an earlier one's list is never shown for this one
    val listed by produceState<Pair<Pair<String?, String>, List<TranslatorPack>>?>(null, pick, offered, setup.detected) {
        if (!offered) value = pick to translation.packsFor(pick.first, pick.second)
    }
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Downloads(if (offered) setup.packs else listed?.takeIf { it.first == pick }?.second.orEmpty())
    }
    Note(
        (if (sendsText) "Chapter text is sent to your server." else "Text is translated on this device.") +
            " Later chapters start with one tap."
    )
    LemonButton("Start", onClick = { onStart(source, target) })
}

@Composable
private fun Note(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Field(label: String, value: String, tag: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedCard(
            onClick = onClick,
            // The description takes the place of the card's text, so it says the value too
            modifier = Modifier.fillMaxWidth().testTag(tag)
                .semantics { contentDescription = "Translate ${label.lowercase()}: $value" },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                AnimatedContent(
                    targetState = value,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
                    label = label,
                    modifier = Modifier.weight(1f),
                ) { Text(it, style = MaterialTheme.typography.bodyLarge) }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
    }
}

@Composable
private fun Downloads(packs: List<TranslatorPack>) {
    if (packs.isEmpty()) return
    Text("Downloads once", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    packs.forEach { pack ->
        key(pack.id) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pack.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                pack.bytes?.let { Note(fileSize(it)) }
            }
        }
    }
}
