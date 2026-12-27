package com.programmersbox.animeworldtv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.LocalIsTopPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import kotlinx.coroutines.delay

/** How long focus rests on a section before its rows open. A remote repeats a held key every 50 ms. */
private const val SETTLE_MILLIS = 100L
private const val ENTER_MILLIS = 220

private val SectionsWidth = 290.dp
private val SectionsStart = TvSizes.ContentStart - RowInset
private val RowsStart = SectionsStart + SectionsWidth + 24.dp

/** The keys that go on in the left pane. */
private val SectionKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft)

/** The sections on the left, and on the right the rows of the one that has focus or had it last. */
@Composable
internal fun SettingsScreen(sections: Map<SettingsSection, SectionContent> = SettingsSections) {
    val listed = remember(sections) { SettingsSection.entries.filter { it in sections } }
    var selected by rememberSaveable { mutableStateOf(listed.first()) }
    var shown by rememberSaveable { mutableStateOf(selected) }
    // A saved one may no longer be listed
    if (selected !in sections) selected = listed.first()
    if (shown !in sections) shown = selected
    // Which pane has focus, or gets it once it has something to focus. Android can move focus to the other one by itself.
    var inRows by rememberSaveable { mutableStateOf(false) }

    val isTopPage = LocalIsTopPage.current
    // While the rows have focus, that of the sections waits as if they were on another page
    val sectionsCanFocus = remember(isTopPage) { { isTopPage() && !inRows } }
    val rowsPane = remember { RowsPane(canFocus = { inRows }, enter = { inRows = true }) }

    fun openRows() {
        shown = selected
        inRows = true
    }

    LaunchedEffect(selected) {
        delay(SETTLE_MILLIS)
        shown = selected
    }
    // Before the panels, whose Back comes first
    BackHandler(enabled = inRows && isTopPage()) { inRows = false }

    val pageTitle = MaterialTheme.typography.headlineMedium
    val rowsTitle = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    // Both titles are one line. The panels need a section to fill the screen, so its rows can't just come below them.
    val density = LocalDensity.current
    val top = TvSizes.SafeY + with(density) { pageTitle.lineHeight.toDp() } + 12.dp
    val rowsTop = top + 4.dp + with(density) { rowsTitle.lineHeight.toDp() } + 8.dp

    Box(Modifier.fillMaxSize()) {
        Text(
            "Settings",
            style = pageTitle,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
        )
        CompositionLocalProvider(LocalIsTopPage provides sectionsCanFocus) {
            SectionList(
                sections = listed,
                selected = selected,
                state = { sections.getValue(it).state() },
                onFocus = { selected = it },
                onOpen = {
                    // An air mouse can press one that has no focus
                    selected = it
                    openRows()
                },
                modifier = Modifier
                    .padding(start = SectionsStart, top = top)
                    .width(SectionsWidth)
                    .onPreviewKeyEvent {
                        // Somebody who goes on no longer waits for the rows
                        if (it.type == KeyEventType.KeyDown && it.key in SectionKeys) inRows = false
                        false
                    }
                    .onKeyEvent {
                        val isRight = it.key == Key.DirectionRight
                        if (isRight && it.type == KeyEventType.KeyDown) openRows()
                        isRight
                    }
                    .focusProperties { onEnter = { if (inRows) cancelFocusChange() } }
                    .focusGroup(),
            )
        }
        CompositionLocalProvider(LocalRowsPane provides rowsPane) {
            // Each section keeps which row had focus
            rememberSaveableStateHolder().SaveableStateProvider(shown.name) {
                val enter = remember { Animatable(0f) }
                LaunchedEffect(enter) { enter.animateTo(1f, tween(ENTER_MILLIS, easing = LinearOutSlowInEasing)) }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = enter.value
                            translationY = (1 - enter.value) * 8.dp.toPx()
                        }
                ) {
                    Text(
                        shown.title,
                        style = rowsTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = RowsStart + RowInset, top = top + 4.dp, end = TvSizes.SafeX),
                    )
                    sections.getValue(shown).Content(
                        Modifier
                            .padding(start = RowsStart, top = rowsTop, end = TvSizes.SafeX - RowInset)
                            .onKeyEvent {
                                val isLeft = it.key == Key.DirectionLeft
                                if (isLeft && it.type == KeyEventType.KeyDown) inRows = false
                                isLeft
                            }
                            .focusProperties { onEnter = { if (!inRows) cancelFocusChange() } }
                            .focusGroup()
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionList(
    sections: List<SettingsSection>,
    selected: SettingsSection,
    state: @Composable (SettingsSection) -> String?,
    onFocus: (SettingsSection) -> Unit,
    onOpen: (SettingsSection) -> Unit,
    modifier: Modifier,
) {
    val memory = rememberTvFocusMemory()
    LazyColumn(
        contentPadding = PaddingValues(start = RowInset, end = RowInset, top = 4.dp, bottom = TvSizes.SafeY),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxHeight(),
    ) {
        items(sections, key = { it.name }) { section ->
            TvRow(
                title = section.title,
                // Its line is there before the text, so that nothing moves
                detail = state(section).orEmpty(),
                leading = section.icon,
                selected = section == selected,
                onClick = { onOpen(section) },
                modifier = Modifier
                    .animateItem()
                    .onFocusChanged { if (it.hasFocus) onFocus(section) }
                    .focusMemory(memory, section.name),
            )
        }
    }
    RestoreFocus(memory, sections.map { it.name }, selected.name)
}
