package com.programmersbox.manga.shared.reader.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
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

internal const val TRANSLATE_OPTIONS_TAG = "translateOptions"
internal const val TRANSLATE_FROM_TAG = "translateFrom"
internal const val TRANSLATE_TO_TAG = "translateTo"
internal const val TRANSLATE_SWAP_TAG = "translateSwap"
internal const val TRANSLATE_SEARCH_TAG = "translateSearch"
internal const val TRANSLATE_REMEMBER_TAG = "translateRemember"
internal const val TRANSLATE_SFX_TAG = "translateSfx"
internal const val TRANSLATE_SIZE_TAG = "translateSize"
internal const val TRANSLATE_RETRANSLATE_PAGE_TAG = "translateRetranslatePage"
internal const val TRANSLATE_SHOW_ORIGINAL_TAG = "translateShowOriginal"
internal const val FROM_OPTION_TAG = "fromOption:"
internal const val TO_OPTION_TAG = "toOption:"
internal const val AUTO_DETECT_KEY = "auto"
internal const val FROM_ADD_READER_TAG = "fromAddReader"
internal const val FROM_LIST_TAG = "fromList"

// The popover grows from the button, like the chip's reveal timing.
private const val GROW_MILLIS = 200
private const val LIST_MILLIS = 150
private const val INITIAL_SCALE = .85f

/**
 * The 文A options popover, anchored to the button it is placed next to (see [TranslateAnchor]):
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
    val origin = remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val positioner = remember { AnchoredPositionProvider(origin) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(GROW_MILLIS, easing = FastOutSlowInEasing)) }
    Popup(
        popupPositionProvider = positioner,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        ElevatedCard(
            modifier = Modifier.graphicsLayer {
                val p = grow.value
                transformOrigin = origin.value
                scaleX = INITIAL_SCALE + (1 - INITIAL_SCALE) * p
                scaleY = scaleX
                alpha = p
            }
        ) {
            TranslateOptionsContent(translation, visibleUrl = visibleUrl, onAddReader = onAddReader, onDismiss = onDismiss)
        }
    }
}

/** Below the button when it fits, else above; right edges lined up. [origin] is set to the button's corner. */
private class AnchoredPositionProvider(private val origin: MutableState<TransformOrigin>) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val below = anchorBounds.bottom
        val fitsBelow = below + popupContentSize.height <= windowSize.height
        val y = if (fitsBelow) below else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
        val originX = if (popupContentSize.width > 0) {
            ((anchorBounds.center.x - x).toFloat() / popupContentSize.width).coerceIn(0f, 1f)
        } else {
            1f
        }
        origin.value = TransformOrigin(originX, if (fitsBelow) 0f else 1f)
        return IntOffset(x, y)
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LanguageButton(
                label = "From",
                value = languages.source?.let(::languageName) ?: "Auto-detect",
                tag = TRANSLATE_FROM_TAG,
                onClick = { open = if (open == OpenList.From) OpenList.None else OpenList.From },
                modifier = Modifier.weight(1f),
            )
            val swapFrom = languages.source ?: languages.detected
            // The old target becomes From, so a reader has to read it.
            val targetReadable = readers.any { it.code == languages.target?.substringBefore('-') }
            IconButton(
                onClick = { pick(languages.target, swapFrom) },
                enabled = swapFrom != null && targetReadable,
                modifier = Modifier
                    .testTag(TRANSLATE_SWAP_TAG)
                    .semantics { contentDescription = "Swap languages" },
            ) { Icon(Icons.Default.SwapHoriz, contentDescription = null) }
            LanguageButton(
                label = "To",
                value = languages.target?.let(::languageName) ?: "Not set",
                tag = TRANSLATE_TO_TAG,
                onClick = { open = if (open == OpenList.To) OpenList.None else OpenList.To },
                modifier = Modifier.weight(1f),
            )
        }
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

                OpenList.To -> ToList(translation, languages) { code ->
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

@Composable
private fun OptionSwitchRow(
    title: String,
    sub: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (sub != null) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Lemon, checkedThumbColor = OnLemon),
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun LanguageButton(label: String, value: String, tag: String, onClick: () -> Unit, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) {
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
    }
}

/**
 * Auto-detect first, then **Your readers** (languages a user reader owns, named by it), **Built in**
 * (the rest), then a line to add a reader in Settings ([onAddReader]). [headerColor] is the
 * surface behind the list, so the sticky headers hide the rows passing under them.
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
    val sections = remember(readers) { fromSections(readers) }
    // A pick is applied together with a target; without one there is nothing to apply it to.
    val enabled = languages.target != null
    Column {
        if (!enabled) {
            Text(
                "Set a target first",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        LazyColumn(Modifier.heightIn(max = 240.dp).testTag(FROM_LIST_TAG)) {
            item(key = AUTO_DETECT_KEY) {
                OptionRow(
                    text = autoLabel,
                    selected = languages.source == null,
                    tag = FROM_OPTION_TAG + AUTO_DETECT_KEY,
                    onClick = { onPick(null) },
                    enabled = enabled,
                    modifier = Modifier.animateItem(),
                )
            }
            for ((title, rows) in listOf("Your readers" to sections.yours, "Built in" to sections.builtIn)) {
                if (rows.isEmpty()) continue
                stickyHeader(key = "header:$title") {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .background(headerColor)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                items(rows, key = { it.code }) { row ->
                    OptionRow(
                        text = languageName(row.code),
                        sub = row.readerName?.let { name ->
                            if (row.code == languages.titleSource) "$name \u00b7 source language" else name
                        },
                        selected = languages.source == row.code,
                        tag = FROM_OPTION_TAG + row.code,
                        onClick = { onPick(row.code) },
                        enabled = enabled,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            item(key = FROM_ADD_READER_TAG) {
                Text(
                    "Need another script? Add a reader in Settings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onAddReader)
                        .testTag(FROM_ADD_READER_TAG)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                )
            }
        }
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

/** Search, recent targets, then every language the translator supports; "pack needed" where it must download one. */
@Composable
private fun ToList(translation: ReaderTranslation, languages: PageLanguages, onPick: (String) -> Unit) {
    val all = remember { TranslationLanguages.all }
    // Null until loaded: the list waits for it, so Recent doesn't push the list down once shown.
    var recent by remember { mutableStateOf<List<String>?>(null) }
    var packs by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(translation) {
        recent = translation.recentTargets().filter { code -> all.any { it.code == code } }
        packs = translation.packsNeeded(all.map { it.code })
    }
    var query by remember { mutableStateOf("") }
    val shown = remember(query, recent) { recent?.let { toListRows(query, it) }.orEmpty() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search languages") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(TRANSLATE_SEARCH_TAG),
        )
        LazyColumn(Modifier.heightIn(max = 240.dp)) {
            items(shown, key = { it.key }) { row ->
                when (row) {
                    is ToRow.Header -> Text(
                        row.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.animateItem().padding(top = 8.dp, bottom = 4.dp),
                    )

                    is ToRow.Language -> OptionRow(
                        text = languageName(row.code),
                        selected = languages.target == row.code,
                        tag = TO_OPTION_TAG + row.code,
                        trailing = if (row.code in packs) "pack needed" else null,
                        onClick = { onPick(row.code) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

internal sealed interface ToRow {
    val key: String

    data class Header(val title: String) : ToRow {
        override val key get() = "header:$title"
    }

    /** [recent]: in the Recent section, so its key differs from the same language under All. */
    data class Language(val code: String, val recent: Boolean = false) : ToRow {
        override val key get() = if (recent) "recent:$code" else code
    }
}

/** Without a [query]: Recent then All languages. With one: the languages whose name or code matches. */
internal fun toListRows(query: String, recent: List<String>): List<ToRow> {
    val q = query.trim()
    if (q.isNotEmpty()) {
        return TranslationLanguages.all
            .filter {
                it.englishName.contains(q, ignoreCase = true) ||
                    it.nativeName.contains(q, ignoreCase = true) ||
                    it.code.equals(q, ignoreCase = true)
            }
            .map { ToRow.Language(it.code) }
    }
    return buildList {
        if (recent.isNotEmpty()) {
            add(ToRow.Header("Recent"))
            recent.forEach { add(ToRow.Language(it, recent = true)) }
            add(ToRow.Header("All languages"))
        }
        TranslationLanguages.all.forEach { add(ToRow.Language(it.code)) }
    }
}

@Composable
internal fun OptionRow(
    text: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    enabled: Boolean = true,
    sub: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (sub != null) {
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f),
                )
            }
        }
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
