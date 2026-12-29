package com.programmersbox.animeworldtv.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.ChoiceRow
import com.programmersbox.animeworldtv.settings.ItemsRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.RowItems
import com.programmersbox.animeworldtv.settings.RowsPanel
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.sections.lookRows
import com.programmersbox.animeworldtv.settings.selectedLabel
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.CoverShape
import com.programmersbox.animeworldtv.ui.LocalCardSize
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvLook
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.cardBorder
import com.programmersbox.animeworldtv.ui.focusScale
import com.programmersbox.animeworldtv.ui.remoteClickable
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvColors
import com.programmersbox.animeworldtv.ui.tvCustomColor
import com.programmersbox.animeworldtv.ui.tvThemeColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

internal const val SAMPLE_TAG = "sample"
internal const val COLOR_NAME_TAG = "colorName"

/** How long focus has to stay on a color to choose it. Longer than between two presses of somebody who walks past the colors. */
private const val REST_MILLIS = 500L

/** What the app looks like. Every change shows on this page. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object LookStep : StepContent {
    override val title = "Make it yours"
    override val text = "Pick a color. Every change shows up right away."
    override val icon = Icons.Default.Palette
    override val shape = MaterialShapes.Cookie9Sided

    @Composable
    override fun Rows(modifier: Modifier) {
        val appearance = koinInject<TvAppearance>()
        val rows = lookRows()
        var choosesVision by remember { mutableStateOf(false) }
        SettingsRows(
            if (rows == null) emptyList() else listOfNotNull(
                ItemsRow("theme", "Theme", start = appearance.look.theme.name) { items ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        ThemeColors(items, appearance.look, rows.onTheme)
                        SampleCovers()
                    }
                },
                rows.customColor,
                rows.cardSize,
                rows.amoled,
                rows.coverColors,
                rows.colorVision.firstOrNull()?.let { opening(it) { choosesVision = true } },
            ),
            modifier,
        )
        RowsPanel(choosesVision, rows?.colorVision.orEmpty(), onDismiss = { choosesVision = false })
    }

    @Composable
    override fun summary(): StepSummary? {
        val theme = tvThemeColor.stored { asFlow() } ?: return null
        val custom = tvCustomColor.stored { asFlow() } ?: return null
        val cards = tvCardSize.stored { asFlow() } ?: return null
        val color = if (theme == TvThemeColor.Custom) custom.name else theme.name
        return StepSummary("$color, ${cards.name.lowercase()} cards")
    }
}

/** The [row], with a panel of its own behind it. */
private fun opening(row: SettingsRow, onClick: () -> Unit) =
    OpenRow(row.key, row.title, row.detail, row.icon, value = (row as ChoiceRow<*>).selectedLabel(), onClick = onClick)

/** @param onChoose for OK, and for the one on which focus rests */
@Composable
private fun ThemeColors(items: RowItems, look: TvLook, onChoose: (TvThemeColor) -> Unit) {
    // Slow the first time
    val colors by produceState(emptyMap<TvThemeColor, Color>(), look.custom) {
        value = withContext(Dispatchers.Default) {
            TvThemeColor.entries.associateWith { tvColors(it, look.custom.color, amoled = false).primary }
        }
    }
    var focused by remember { mutableStateOf<TvThemeColor?>(null) }
    // A held key moves on every 50 ms, but only after a pause that is about as long as a rest. It can come up in another row,
    // and then this is right again with the next press that gets to a color.
    var isKeyDown by remember { mutableStateOf(false) }
    LaunchedEffect(focused, isKeyDown) {
        val theme = focused?.takeUnless { isKeyDown } ?: return@LaunchedEffect
        delay(REST_MILLIS)
        // Focus can have moved on just now, or be about to
        if (focused == theme && !isKeyDown) onChoose(theme)
    }
    // Leaving the app isn't resting, and neither is coming back to it
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (focused != null) items.goToStart() }

    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.onPreviewKeyEvent {
            if (it.key == Key.DirectionLeft || it.key == Key.DirectionRight) isKeyDown = it.type == KeyEventType.KeyDown
            false
        },
    ) {
        TvThemeColor.entries.forEach { theme ->
            ColorCircle(
                theme = theme,
                color = colors[theme] ?: Color.White.copy(alpha = .07f),
                isSelected = theme == look.theme,
                onClick = {
                    items.press(theme.name)
                    onChoose(theme)
                },
                modifier = items.place(theme.name).onFocusChanged {
                    if (it.isFocused) focused = theme else if (focused == theme) focused = null
                },
            )
        }
    }
    Text(
        (focused ?: look.theme).name,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        // The circles say it themselves
        modifier = Modifier.testTag(COLOR_NAME_TAG).semantics { hideFromAccessibility() },
    )
}

@Composable
private fun ColorCircle(theme: TvThemeColor, color: Color, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    val scale = focusScale(isFocused, 1.12f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(54.dp)
            .semantics {
                contentDescription = theme.name
                selected = isSelected
            }
            .remoteClickable(interactions, onClick, onHold = null)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .cardBorder(isFocused, CircleShape)
            .background(color, CircleShape),
    ) {
        val icon = if (isSelected) Icons.Default.Check else Icons.Default.Colorize.takeIf { theme == TvThemeColor.Custom }
        if (icon != null) Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

/** As many as fit, in the size that covers have now. */
@Composable
private fun SampleCovers() {
    val size = LocalCardSize.current
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        repeat(size.columns - 3) { SampleCover(it, Modifier.testTag(SAMPLE_TAG).size(size.cover)) }
    }
}

/** A moon over hills, in the colors of the theme. */
@Composable
internal fun SampleCover(index: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val (sky, light, hill) = when (index % 3) {
        0 -> Triple(colors.primaryContainer, colors.secondary, colors.primary)
        1 -> Triple(colors.surface, colors.tertiary, colors.primaryContainer)
        else -> Triple(colors.primary, colors.onPrimaryContainer, colors.surface)
    }
    Canvas(modifier.clip(CoverShape)) {
        drawRect(Brush.verticalGradient(listOf(sky, light)))
        val isLeft = index % 2 == 0
        drawCircle(light, radius = size.width * .17f, center = Offset(size.width * if (isLeft) .32f else .7f, size.height * .26f))
        drawOval(hill, Offset(size.width * if (isLeft) -.5f else .1f, size.height * .62f), Size(size.width * 1.4f, size.height * .8f))
    }
}
