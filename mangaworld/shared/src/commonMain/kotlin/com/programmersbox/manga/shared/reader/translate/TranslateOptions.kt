package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.translation.languageName
import com.programmersbox.kmpuiviews.translation.statedLanguage
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import com.programmersbox.manga.pagetranslate.readers.FromRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt
import com.programmersbox.kmpuiviews.presentation.components.translate.FromLanguageList
import com.programmersbox.kmpuiviews.presentation.components.translate.LanguagePairRow
import com.programmersbox.kmpuiviews.presentation.components.translate.LanguageRow
import com.programmersbox.kmpuiviews.presentation.components.translate.LanguageSection
import com.programmersbox.kmpuiviews.presentation.components.translate.OptionSwitchRow
import com.programmersbox.kmpuiviews.presentation.components.translate.ToLanguageList
import com.programmersbox.kmpuiviews.presentation.components.translate.TranslatePopover

internal const val TRANSLATE_OPTIONS_TAG = "translateOptions"
internal const val TRANSLATE_REMEMBER_TAG = "translateRemember"
internal const val TRANSLATE_SFX_TAG = "translateSfx"
internal const val TRANSLATE_SIZE_TAG = "translateSize"
internal const val TRANSLATE_RETRANSLATE_PAGE_TAG = "translateRetranslatePage"
internal const val TRANSLATE_SHOW_ORIGINAL_TAG = "translateShowOriginal"
internal const val FROM_ADD_READER_TAG = "fromAddReader"

private const val LIST_MILLIS = 150

/**
 * The 文A options popover, anchored to the button it is placed next to (see
 * [TranslateAnchor][com.programmersbox.kmpuiviews.presentation.components.translate.TranslateAnchor]):
 * From ⇄ To, sound effects, lettering size, *Remember for this title*, *Retranslate page* and *Show original*. It grows from the button's corner. Picks apply at
 * once through [ReaderTranslation.setLanguages] and never turn translation on.
 */
@Composable
internal fun TranslateOptionsPopup(
    translation: ReaderTranslation,
    visibleUrl: () -> String? = { null },
    /** Opens Manga page translation in Settings, where readers are added. */
    onAddReader: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    TranslatePopover(onDismiss) {
        TranslateOptionsContent(translation, visibleUrl = visibleUrl, onAddReader = onAddReader, onDismiss = onDismiss)
    }
}

private enum class OpenList { None, From, To }

@Composable
internal fun TranslateOptionsContent(
    translation: ReaderTranslation,
    modifier: Modifier = Modifier,
    visibleUrl: () -> String? = { null },
    onAddReader: () -> Unit = {},
    /** Closes the popover after Retranslate page, so the page's scan sweep shows. */
    onDismiss: () -> Unit = {},
) {
    val languages = translation.languages.collectAsState().value ?: return
    val readers by translation.fromRows.collectAsState()
    val style = translation.style.collectAsState().value ?: LetterStyle()
    val on by translation.enabled.collectAsState()
    val showOriginal by translation.showOriginal.collectAsState()
    var rememberTitle by remember { mutableStateOf(languages.remember) }
    var open by remember { mutableStateOf(OpenList.None) }

    fun pick(source: String?, target: String?) {
        if (target == null) return
        translation.setLanguages(source, target, rememberTitle)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .testTag(TRANSLATE_OPTIONS_TAG)
            .width(320.dp)
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        val swapFrom = languages.source ?: languages.detected
        // The old target becomes From, so a reader has to read it.
        val targetReadable = readers.any { it.code == languages.target?.substringBefore('-') }
        LanguagePairRow(
            from = languages.source?.let(::languageName) ?: "Auto-detect",
            to = languages.target?.let(::languageName) ?: "Not set",
            swapEnabled = swapFrom != null && targetReadable,
            onFrom = { open = if (open == OpenList.From) OpenList.None else OpenList.From },
            onSwap = { pick(languages.target, swapFrom) },
            onTo = { open = if (open == OpenList.To) OpenList.None else OpenList.To },
        )
        AnimatedContent(
            targetState = open,
            transitionSpec = {
                (fadeIn(tween(LIST_MILLIS)) + expandVertically(tween(LIST_MILLIS))) togetherWith
                    (fadeOut(tween(LIST_MILLIS)) + shrinkVertically(tween(LIST_MILLIS)))
            },
            label = "translateOptionsList",
        ) { list ->
            when (list) {
                OpenList.None -> Unit
                OpenList.From -> FromList(
                    languages,
                    readers,
                    onAddReader = {
                        onDismiss()
                        onAddReader()
                    },
                ) { code ->
                    open = OpenList.None
                    pick(code, languages.target)
                }

                OpenList.To -> ToLanguageList(
                    selected = languages.target,
                    recentTargets = translation::recentTargets,
                    packsNeeded = translation::packsNeeded,
                ) { code ->
                    open = OpenList.None
                    pick(languages.source, code)
                }
            }
        }
        HorizontalDivider()
        OptionSwitchRow(
            title = "Translate sound effects",
            sub = "Text outside the bubbles",
            checked = style.sfx,
            onCheckedChange = { translation.setStyle(style.copy(sfx = it)) },
            tag = TRANSLATE_SFX_TAG,
        )
        var dragSize by remember(style.size) { mutableFloatStateOf(style.size) }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Lettering size", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    "${(dragSize * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Slider(
                value = dragSize,
                // Snapped to the nearest size so float noise never reads as a change.
                onValueChange = { v -> dragSize = LetterStyle.SIZES.minBy { abs(it - v) } },
                // Applied on release only: each change re-letters the pages.
                onValueChangeFinished = { if (dragSize != style.size) translation.setStyle(style.copy(size = dragSize)) },
                valueRange = 0.5f..1f,
                steps = 4,
                colors = SliderDefaults.colors(thumbColor = Lemon, activeTrackColor = Lemon),
                modifier = Modifier.testTag(TRANSLATE_SIZE_TAG),
            )
        }
        OptionSwitchRow(
            title = "Remember for this title",
            sub = "Keeps ${languages.source?.let(::languageName) ?: "Auto-detect"} \u2192 ${languages.target?.let(::languageName) ?: "Not set"} here",
            checked = rememberTitle,
            // Only changes how the next pick is kept; the controller saves or forgets the pair.
            onCheckedChange = {
                rememberTitle = it
                translation.setRemember(it)
            },
            tag = TRANSLATE_REMEMBER_TAG,
        )
        OptionSwitchRow(
            title = "Show original",
            sub = null,
            checked = showOriginal,
            onCheckedChange = { translation.setShowOriginal(it) },
            tag = TRANSLATE_SHOW_ORIGINAL_TAG,
            enabled = on,
        )
        val pageUrl = visibleUrl()
        val pageStage by remember(pageUrl) { pageUrl?.let(translation::pageState) ?: MutableStateFlow(null) }.collectAsState()
        // Only a finished page can be read again; the controller ignores it otherwise.
        val canRetranslate = on && pageUrl != null && pageStage.isFinished()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = canRetranslate, role = Role.Button) {
                    translation.retranslatePage(pageUrl ?: return@clickable)
                    onDismiss()
                }
                .testTag(TRANSLATE_RETRANSLATE_PAGE_TAG),
        ) {
            val alpha = if (canRetranslate) 1f else .38f
            Text(
                "Retranslate page",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
            Text(
                "Reads this page again. Edits on it are lost.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

private fun PageStage?.isFinished() = when (this) {
    is PageStage.Done, PageStage.NoText, is PageStage.NoReader, PageStage.SameLanguage, is PageStage.Failed -> true
    else -> false
}

/**
 * The shared From list with page translation's groups: **Your readers** (languages a user reader
 * owns, named by it), **Built in** (the rest), then a line to add a reader in Settings ([onAddReader]).
 */
@Composable
internal fun FromList(
    languages: PageLanguages,
    readers: List<FromRow>,
    autoLabel: String = "Auto-detect",
    headerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onAddReader: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val sections = remember(readers, languages.titleSource) {
        val (yours, builtIn) = fromSections(readers)
        listOf(
            LanguageSection(
                "Your readers",
                yours.map { row ->
                    LanguageRow(
                        row.code,
                        row.readerName?.let { name -> if (row.code == languages.titleSource) "$name \u00b7 source language" else name },
                    )
                },
            ),
            LanguageSection("Built in", builtIn.map { LanguageRow(it.code) }),
        )
    }
    FromLanguageList(
        selected = languages.source,
        // A pick is applied together with a target; without one there is nothing to apply it to.
        enabled = languages.target != null,
        sections = sections,
        onPick = onPick,
        autoLabel = autoLabel,
        headerColor = headerColor,
    ) { modifier ->
        Text(
            "Need another script? Add a reader in Settings",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onAddReader)
                .testTag(FROM_ADD_READER_TAG)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        )
    }
}

/** The From list's two groups, each sorted by language name. */
internal data class FromSections(val yours: List<FromRow>, val builtIn: List<FromRow>)

/** Languages a user reader owns go under Your readers only; the rest are built in. */
internal fun fromSections(rows: List<FromRow>): FromSections {
    val (yours, builtIn) = rows.sortedBy { languageName(it.code) }.partition { it.readerName != null }
    return FromSections(yours, builtIn)
}

/** True when the page's language (From, else the detected one) is read by a user reader. */
internal fun PageLanguages?.readByUserReader(rows: List<FromRow>): Boolean {
    val code = statedLanguage(this?.source ?: this?.detected) ?: return false
    return rows.any { it.code == code && it.readerName != null }
}

