package com.programmersbox.novel.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemonInk
import com.programmersbox.kmpuiviews.presentation.components.translate.FromLanguageList
import com.programmersbox.kmpuiviews.presentation.components.translate.LanguagePairRow
import com.programmersbox.kmpuiviews.presentation.components.translate.LanguageRow
import com.programmersbox.kmpuiviews.presentation.components.translate.LanguageSection
import com.programmersbox.kmpuiviews.presentation.components.translate.OptionSwitchRow
import com.programmersbox.kmpuiviews.presentation.components.translate.ToLanguageList
import com.programmersbox.kmpuiviews.presentation.components.translate.TranslatePopover
import com.programmersbox.kmpuiviews.translation.languageName
import com.programmersbox.novel.shared.novelShowOf
import com.programmersbox.novel.shared.novelTranslateNext
import com.programmersbox.novel.shared.novelTranslationShow
import com.programmersbox.novel.shared.translate.NovelShow
import com.programmersbox.novel.shared.translate.NovelTranslation

/** The narrowest window that offers [NovelShow.SideBySide]. */
internal val SIDE_BY_SIDE_WIDTH = 840.dp

internal const val NOVEL_OPTIONS_TAG = "novelTranslateOptions"

// Also in Settings › Translation
internal const val TRANSLATE_NEXT_TITLE = "Translate the next chapter"
internal const val TRANSLATE_NEXT_SUB = "Gets it ready while you read"

private const val LIST_MILLIS = 150

/** The 文A options, growing from the button they are placed next to. */
@Composable
internal fun NovelTranslateOptionsPopup(translation: NovelTranslation, onDismiss: () -> Unit) {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    var show by novelTranslationShow.asState()
    var translateNext by novelTranslateNext.asState()
    TranslatePopover(onDismiss) {
        NovelTranslateOptionsContent(
            translation = translation,
            show = novelShowOf(show),
            onShow = { show = it.name },
            translateNext = translateNext,
            onTranslateNext = { translateNext = it },
            windowWidth = windowWidth,
            onDismiss = onDismiss,
        )
    }
}

private enum class OpenList { None, From, To }

/** Changes apply at once, and picking languages never turns translation on. */
@Composable
internal fun NovelTranslateOptionsContent(
    translation: NovelTranslation,
    show: NovelShow,
    onShow: (NovelShow) -> Unit,
    translateNext: Boolean,
    onTranslateNext: (Boolean) -> Unit,
    windowWidth: Dp,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val languages = translation.languages.collectAsState().value ?: return
    var open by remember { mutableStateOf(OpenList.None) }
    val on by translation.enabled.collectAsState()

    fun pick(source: String?, target: String?) {
        if (target != null) translation.setLanguages(source, target, languages.remember)
    }

    val from = languages.source?.let(::languageName) ?: "Auto-detect"
    val to = languages.target?.let(::languageName) ?: "Not set"
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .testTag(NOVEL_OPTIONS_TAG)
            .width(320.dp)
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        val swapFrom = languages.source ?: languages.detected
        LanguagePairRow(
            from = from,
            to = to,
            swapEnabled = swapFrom != null && languages.target != null,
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
            label = "novelOptionsList",
        ) { list ->
            when (list) {
                OpenList.None -> Unit
                OpenList.From -> NovelFromList(languages.source) {
                    open = OpenList.None
                    pick(it, languages.target)
                }

                OpenList.To -> {
                    val recent = remember(translation) { suspend { translation.recentTargets() } }
                    val needed = remember(translation) { translation::packsNeeded }
                    ToLanguageList(
                        selected = languages.target,
                        recentTargets = recent,
                        packsNeeded = needed,
                        onPick = {
                            open = OpenList.None
                            pick(languages.source, it)
                        },
                    )
                }
            }
        }
        HorizontalDivider()
        ShowChoice(show, sideBySide = windowWidth >= SIDE_BY_SIDE_WIDTH, onShow = onShow)
        HorizontalDivider()
        OptionSwitchRow(
            title = TRANSLATE_NEXT_TITLE,
            sub = TRANSLATE_NEXT_SUB,
            checked = translateNext,
            onCheckedChange = onTranslateNext,
            tag = "novelTranslateNext",
        )
        OptionSwitchRow(
            title = "Remember for this title",
            sub = "Keeps $from → $to here",
            checked = languages.remember,
            onCheckedChange = translation::setRemember,
            tag = "novelTranslateRemember",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // It drops the saved text, so only where it is translated again
                .clickable(enabled = on, role = Role.Button) {
                    translation.retranslateChapter()
                    onDismiss()
                }
                .heightIn(min = 48.dp)
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            val alpha by animateFloatAsState(if (on) 1f else .38f, label = "retranslate")
            Text(
                "Retranslate chapter",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
            Text(
                "Edits in it are lost",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
private fun ShowChoice(show: NovelShow, sideBySide: Boolean, onShow: (NovelShow) -> Unit) {
    val choices = if (sideBySide) NovelShow.entries else listOf(NovelShow.Translation, NovelShow.Both)
    // A narrow window shows side by side as both
    val selected = if (show in choices) show else NovelShow.Both
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Show", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NovelShowButtons(choices, selected, onShow)
    }
}

/** The display choice, here and in Settings › Translation. */
@Composable
internal fun NovelShowButtons(choices: List<NovelShow>, selected: NovelShow, onShow: (NovelShow) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { index, choice ->
            SegmentedButton(
                selected = selected == choice,
                onClick = { onShow(choice) },
                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = TranslateLemon,
                    activeContentColor = TranslateLemonInk,
                ),
                icon = {},
            ) {
                Text(if (choice == NovelShow.SideBySide) "Side by side" else choice.name)
            }
        }
    }
}

/** Auto-detect, then every language the translator knows, by name. */
@Composable
internal fun NovelFromList(selected: String?, onPick: (String?) -> Unit) {
    val sections = remember {
        listOf(LanguageSection(null, TranslationLanguages.all.sortedBy { it.englishName }.map { LanguageRow(it.code) }))
    }
    FromLanguageList(selected = selected, enabled = true, sections = sections, onPick = onPick)
}
