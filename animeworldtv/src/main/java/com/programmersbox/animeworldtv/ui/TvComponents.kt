package com.programmersbox.animeworldtv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Switch
import androidx.tv.material3.SwitchDefaults
import androidx.tv.material3.Text
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuImageElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement

internal val CoverShape = RoundedCornerShape(9.dp)
internal val WideCardShape = RoundedCornerShape(12.dp)

internal fun Modifier.cardBorder(focused: Boolean, shape: Shape) = if (focused) border(2.5.dp, Color.White, shape) else this

/** Grows to [focusedScale] with a small overshoot. Read it in a graphics layer, so growing only redraws. */
@Composable
internal fun focusScale(focused: Boolean, focusedScale: Float): State<Float> = animateFloatAsState(
    targetValue = if (focused) focusedScale else 1f,
    animationSpec = spring(dampingRatio = .65f, stiffness = 600f),
    label = "focusScale",
)

/**
 * Reacts to OK, and to holding it.
 *
 * Not the tv-material `Surface`: after a long press it waits for the key-up to reset itself. When the long press opens
 * a panel the key-up goes there, and the next OK on the surface does nothing.
 */
internal fun Modifier.remoteClickable(
    interactions: MutableInteractionSource,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
): Modifier = this
    .trackFocus()
    // Otherwise nothing can have focus once an air mouse has put the TV in touch mode
    .focusProperties { canFocus = true }
    .combinedClickable(
        interactionSource = interactions,
        indication = null,
        role = Role.Button,
        onLongClick = onHold,
        onClick = onClick,
    )

/**
 * A portrait cover with its title.
 *
 * @param onHold runs when OK is held
 * @param sharedKey the title it stands for, so that the cover can fly to a page about it
 * @param onImage gets the cover once it has loaded
 */
@Composable
fun TvCoverCard(
    title: String,
    imageUrl: String,
    headers: Map<String, Any>,
    onClick: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
    badge: ImageVector? = null,
    sharedKey: SharedItemKey? = null,
    onImage: (ImageBitmap) -> Unit = {},
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val scale = focusScale(focused, 1.08f)
    val size = LocalCardSize.current
    Column(
        verticalArrangement = Arrangement.spacedBy(CaptionGap),
        modifier = modifier
            .width(size.cover.width)
            .remoteClickable(interactions, onClick, onHold)
    ) {
        Box(
            Modifier
                .customSharedElement(sharedKey?.let(::OtakuImageElement))
                .size(size.cover)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .cardBorder(focused, CoverShape)
                .clip(CoverShape)
        ) {
            TvCover(imageUrl, headers, Modifier.fillMaxSize(), onImage)
            if (badge != null) {
                Icon(
                    badge,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(4.dp)
                        .size(14.dp),
                )
            }
        }
        Text(
            title,
            style = captionStyle(size),
            color = if (focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val CaptionGap = 9.dp

@Composable
private fun captionStyle(size: TvCardSize) =
    if (size == TvCardSize.Large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall

/** Where a [TvCoverCard] will be, and just as tall. */
@Composable
internal fun TvCoverPlace() {
    val size = LocalCardSize.current
    Column(verticalArrangement = Arrangement.spacedBy(CaptionGap)) {
        Box(Modifier.size(size.cover).background(NoCover, CoverShape))
        Text("", style = captionStyle(size))
    }
}

/**
 * A flat card with a small cover, for going on with an episode.
 *
 * @param progress how much of it was watched, from 0 to 1. Null while unknown.
 * @param onHold runs when OK is held
 */
@Composable
fun TvWideCard(
    title: String,
    detail: String,
    imageUrl: String,
    headers: Map<String, Any>,
    progress: Float?,
    onClick: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val scale = focusScale(focused, 1.05f)
    val size = LocalCardSize.current.wide
    Row(
        modifier
            .size(size)
            .remoteClickable(interactions, onClick, onHold)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .cardBorder(focused, WideCardShape)
            .clip(WideCardShape)
            .background(NoCover)
    ) {
        TvCover(imageUrl, headers, Modifier.width(size.height * 2 / 3).fillMaxHeight())
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            if (progress != null) WatchedBar(progress)
        }
    }
}

/** The last card of a row of covers, for what the row leaves out. As big as a cover. */
@Composable
fun TvMoreCard(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val scale = focusScale(focused, 1.08f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        modifier = modifier
            .size(LocalCardSize.current.cover)
            .remoteClickable(interactions, onClick, onHold = null)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .cardBorder(focused, CoverShape)
            .clip(CoverShape)
            .background(NoCover)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** @param progress from 0 to 1 */
@Composable
internal fun WatchedBar(progress: Float, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.tertiary
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = .19f))
            .drawBehind { drawRect(color, size = size.copy(width = size.width * progress)) }
    )
}

/** With no [text] this is a round icon button; describe it with `Modifier.semantics { contentDescription = ... }`. */
@Composable
fun TvButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
) {
    FocusSurface(
        onClick = onClick,
        shape = CircleShape,
        color = if (primary) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = .14f),
        contentColor = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        focusedScale = 1.06f,
        minHeight = 40.dp,
        padding = PaddingValues(horizontal = if (text == null) 10.dp else 18.dp),
        spacing = 8.dp,
        modifier = modifier,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TvChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = .1f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        focusedScale = 1.05f,
        minHeight = 34.dp,
        padding = PaddingValues(horizontal = 14.dp),
        spacing = 6.dp,
        modifier = modifier.semantics { this.selected = selected },
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A key of an on-screen keyboard. For one with an [icon], describe it with `Modifier.semantics`. It is as wide as [modifier] says. */
@Composable
fun TvKey(onClick: () -> Unit, modifier: Modifier = Modifier, text: String? = null, icon: ImageVector? = null) {
    FocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = Color.White.copy(alpha = .1f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        focusedScale = 1.12f,
        minHeight = 38.dp,
        padding = PaddingValues(),
        spacing = 0.dp,
        modifier = modifier,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        if (text != null) Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
    }
}

/**
 * One full-width line of a list.
 *
 * @param image in place of [leading]
 * @param onHold runs when OK is held
 * @param end goes before [trailing]
 */
@Composable
fun TvRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    leading: ImageVector? = null,
    trailing: ImageVector? = null,
    selected: Boolean = false,
    onHold: (() -> Unit)? = null,
    image: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    FocusSurface(
        onClick = onClick,
        onHold = onHold,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = .07f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        focusedScale = 1.02f,
        minHeight = 46.dp,
        padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        spacing = 14.dp,
        modifier = modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.semantics { this.selected = true } else Modifier),
    ) {
        if (leading != null) Icon(leading, contentDescription = null, modifier = Modifier.size(20.dp))
        if (image != null) image()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalContentColor.current.copy(alpha = .75f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (end != null) end()
        if (trailing != null) Icon(trailing, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

/** What a page shows when it has nothing else, in the middle of the space it is given. [button] says what to do about it. */
@Composable
fun TvMessage(title: String, text: String?, modifier: Modifier = Modifier, button: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        modifier = modifier
            .fillMaxSize()
            .padding(end = TvSizes.SafeX, bottom = TvSizes.SafeY),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (text != null) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        button()
    }
}

/** [TvMessage] in the middle of a page beside the menu. */
@Composable
fun TvPageMessage(title: String, text: String?, button: @Composable () -> Unit) =
    TvMessage(title, text, Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY), button)

/**
 * Shows whether something is on. What it is in reacts to the press.
 *
 * The colors are the library's own, but made here: it makes its default ones only once, and [MaterialTheme] keeps them when
 * the theme changes. `Checkbox` and `RadioButton` have the same fault.
 */
@Composable
internal fun TvSwitch(checked: Boolean, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    fun Color.disabled(alpha: Float) = copy(alpha = alpha).compositeOver(colors.surface)
    Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            uncheckedThumbColor = colors.border,
            uncheckedTrackColor = colors.surfaceVariant,
            uncheckedBorderColor = colors.border,
            disabledCheckedThumbColor = colors.surface,
            disabledCheckedTrackColor = colors.onSurface.disabled(.12f),
            disabledUncheckedThumbColor = colors.onSurface.disabled(.38f),
            disabledUncheckedTrackColor = colors.surfaceVariant.disabled(.12f),
            disabledUncheckedBorderColor = colors.onSurface.disabled(.12f),
        ),
    )
}

/** What buttons, chips and rows share: near-white with dark content while focused. */
@Composable
internal fun FocusSurface(
    onClick: () -> Unit,
    shape: Shape,
    color: Color,
    contentColor: Color,
    focusedScale: Float,
    minHeight: Dp,
    padding: PaddingValues,
    spacing: Dp,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val scale = focusScale(focused, focusedScale)
    CompositionLocalProvider(
        LocalContentColor provides if (focused) MaterialTheme.colorScheme.inverseOnSurface else contentColor
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .background(if (focused) MaterialTheme.colorScheme.inverseSurface else color, shape)
                .remoteClickable(interactions, onClick, onHold)
                .defaultMinSize(minHeight = minHeight)
                .padding(padding),
            content = content,
        )
    }
}
