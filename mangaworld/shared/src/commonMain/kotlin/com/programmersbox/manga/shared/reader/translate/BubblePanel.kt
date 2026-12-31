package com.programmersbox.manga.shared.reader.translate

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.kmpuiviews.translation.packLanguageName
import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.Bubble
import com.programmersbox.manga.pagetranslate.model.lettering
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation

internal const val BUBBLE_PANEL_TAG = "bubblePanel"

/** Followed by the bubble's index: its row in the panel. */
internal const val BUBBLE_ROW_TAG = "bubbleRow:"
internal const val BUBBLE_PANEL_FIELD_TAG = "bubblePanelField"

/** Followed by the bubble's index: the grey number of a bubble kept as art. */
internal const val BUBBLE_KEPT_CHIP_TAG = "bubbleKeptChip:"

/** Whether a panel row shows as hovered, for tests. Not read by accessibility services. */
internal val BubbleRowHighlightKey = SemanticsPropertyKey<Boolean>("BubbleRowHighlight")

private val NUMBER_SIZE = 18.dp

/**
 * Desktop: the bubbles of the page at [url], one row each (number, original, lettering). A bubble
 * kept as art gets a grey number and "Kept as art"; it can't be edited and its hover reports
 * nothing (it has no ring). [hovered] (from the page or a row) lights its row; a hover from the
 * page scrolls the row into view. Hovering a row reports it to [onHover].
 * Double-click a row to edit its lettering in place: Enter saves (the sheet's rule), Shift+Enter is
 * a new line, Esc or a click anywhere else cancels. [onEditingChange] says whether a field is open.
 */
@Composable
internal fun BubblePanel(
    translation: ReaderTranslation,
    url: String?,
    hovered: BubbleRef?,
    onHover: (BubbleRef?) -> Unit,
    onEditingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Opens Manga page translation in Settings, where readers are added. */
    onAddReader: () -> Unit = {},
) {
    val stage = if (url != null) remember(translation, url) { translation.pageState(url) }.collectAsState().value else null
    // The bubbles a field can be open on. A page that stops being done or gets a new reading
    // closes the field, so a draft never saves into another bubble.
    val bubbleSet = (stage as? PageStage.Done)?.result?.bubbles?.map { it.text }
    // The bubble whose field is open.
    var editing by remember(url, bubbleSet) { mutableStateOf<Int?>(null) }
    val isEditing = editing != null
    val currentOnEditingChange by rememberUpdatedState(onEditingChange)
    DisposableEffect(isEditing) {
        currentOnEditingChange(isEditing)
        onDispose { if (isEditing) currentOnEditingChange(false) }
    }
    // Plain holders: read only when a press comes in.
    val panelCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val fieldCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .testTag(BUBBLE_PANEL_TAG)
            .onGloballyPositioned { panelCoords[0] = it }
            // A press in the panel but outside the open field cancels the edit.
            .pointerInput(isEditing) {
                if (!isEditing) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        val panel = panelCoords[0]
                        val field = fieldCoords[0]
                        val inField = panel != null && field != null && field.isAttached &&
                                panel.localBoundingBoxOf(field).contains(event.changes.first().position)
                        if (!inField) editing = null
                    }
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            Text(
                "Bubbles on this page",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )
            Text(
                "Double-click a translation to edit it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
            )
            if (url != null) {
                when (val s = stage) {
                    is PageStage.Done -> {
                        val rows = remember(s) { s.result.bubbles.withIndex().filter { it.value.isLettered || it.value.isKept } }
                        if (rows.isEmpty()) {
                            StageLine("No text on this page")
                        } else {
                            BubbleRows(
                                translation = translation,
                                url = url,
                                rows = rows,
                                hovered = hovered,
                                onHover = onHover,
                                editing = editing,
                                onEdit = { editing = it },
                                fieldCoords = fieldCoords,
                            )
                        }
                    }

                    PageStage.Finding, is PageStage.Found, is PageStage.DownloadingPack, is PageStage.Translating, PageStage.Lettering ->
                        StageLine("Translating this page…")

                    PageStage.NoText -> {
                        val languages by translation.languages.collectAsState()
                        val readers by translation.fromRows.collectAsState()
                        StageLine(if (languages.readByUserReader(readers)) NO_TEXT_USER_READER else "No text on this page")
                    }

                    is PageStage.NoReader -> {
                        StageLine("No reader for ${packLanguageName(s.language)}")
                        TextButton(onClick = onAddReader, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Add a reader") }
                    }
                    is PageStage.Failed -> StageLine(s.message)
                    PageStage.SameLanguage, null -> Unit
                }
            }
        }
    }
}

@Composable
private fun StageLine(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BubbleRows(
    translation: ReaderTranslation,
    url: String,
    rows: List<IndexedValue<Bubble>>,
    hovered: BubbleRef?,
    onHover: (BubbleRef?) -> Unit,
    editing: Int?,
    onEdit: (Int?) -> Unit,
    fieldCoords: Array<LayoutCoordinates?>,
) {
    val work by remember(translation, url) { translation.bubbleWork(url) }.collectAsState()
    val working = work?.takeIf { it.failure == null }?.index
    val listState = rememberLazyListState()
    // The hover this panel reported itself; only a hover from the page scrolls.
    var ownHover by remember { mutableStateOf<BubbleRef?>(null) }
    val currentRows by rememberUpdatedState(rows)
    LaunchedEffect(hovered) {
        val target = hovered?.takeIf { it.url == url && it != ownHover } ?: return@LaunchedEffect
        val position = currentRows.indexOfFirst { it.index == target.index }
        if (position >= 0 && !listState.fullyShows(position)) listState.animateScrollToItem(position)
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.index }) { (i, bubble) ->
            val ref = BubbleRef(url, i)
            val hover = rememberHoverReport { on ->
                if (on) {
                    ownHover = ref
                    onHover(ref)
                } else if (ownHover == ref) {
                    ownHover = null
                    onHover(null)
                }
            }
            val kept = bubble.isKept
            val highlighted = !kept && hovered == ref
            val rowEditing = editing == i
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .testTag(BUBBLE_ROW_TAG + i)
                    .semantics { set(BubbleRowHighlightKey, highlighted) }
                    .background(if (highlighted) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                    .then(if (kept) Modifier else Modifier.hoverable(hover))
                    .then(
                        if (rowEditing || kept) Modifier else Modifier.combinedClickable(onClick = {}, onDoubleClick = { onEdit(i) })
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                NumberChip(
                    number = i + 1,
                    kept = kept,
                    modifier = if (kept) Modifier.testTag(BUBBLE_KEPT_CHIP_TAG + i) else Modifier,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        bubble.source + if (bubble.balloon == null) " · outside bubbles" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (kept) {
                        Text(
                            "Kept as art",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (rowEditing) {
                        EditField(
                            bubble = bubble,
                            onSave = { draft ->
                                saveBubbleEdit(translation, ref, bubble, draft)
                                onEdit(null)
                            },
                            onCancel = { onEdit(null) },
                            modifier = Modifier.onGloballyPositioned { fieldCoords[0] = it },
                        )
                    } else {
                        val muted = MaterialTheme.colorScheme.onSurfaceVariant
                        Text(
                            buildAnnotatedString {
                                append(bubble.lettering)
                                if (bubble.edit != null) withStyle(SpanStyle(color = muted)) { append(" · edited") }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (working == i) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp).align(Alignment.CenterVertically))
                }
            }
        }
    }
}

/** Whether item [index] is laid out wholly inside the viewport. */
private fun LazyListState.fullyShows(index: Int): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    return item.offset >= info.viewportStartOffset && item.offset + item.size <= info.viewportEndOffset
}

/** Has text but was left as the page's art: a grey row in the panel, no ring. */
private val Bubble.isKept: Boolean get() = keepOriginal && !(source.isBlank() && lettering.isBlank())

/** Amber with dark text; grey for a bubble [kept] as art. */
@Composable
private fun NumberChip(number: Int, kept: Boolean, modifier: Modifier = Modifier) {
    val container = if (kept) MaterialTheme.colorScheme.surfaceVariant else Lemon
    val content = if (kept) MaterialTheme.colorScheme.onSurfaceVariant else OnLemon
    Box(modifier.size(NUMBER_SIZE).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            "$number",
            style = TextStyle(color = content, fontSize = 10.sp, fontWeight = FontWeight.Bold, lineHeight = 10.sp),
        )
    }
}

/** The lettering in a focused field. Enter saves, Shift+Enter is a new line, Esc or losing focus cancels. */
@Composable
private fun EditField(bubble: Bubble, onSave: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    var draft by remember { mutableStateOf(TextFieldValue(bubble.lettering, TextRange(bubble.lettering.length))) }
    val focus = remember { FocusRequester() }
    // Losing focus counts only after the field has had it.
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        textStyle = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .fillMaxWidth()
            .testTag(BUBBLE_PANEL_FIELD_TAG)
            .focusRequester(focus)
            .onFocusChanged {
                if (it.isFocused) hadFocus = true else if (hadFocus) onCancel()
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    (event.key == Key.Enter || event.key == Key.NumPadEnter) && !event.isShiftPressed -> {
                        onSave(draft.text)
                        true
                    }

                    event.key == Key.Escape -> {
                        onCancel()
                        true
                    }

                    else -> false
                }
            },
    )
}
