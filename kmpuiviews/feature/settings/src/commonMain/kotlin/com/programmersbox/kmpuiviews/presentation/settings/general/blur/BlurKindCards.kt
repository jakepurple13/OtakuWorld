package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.BlurKind

private data class KindCard(val kind: BlurKind, val title: String, val sentence: String)

private val kindCards = listOf(
    KindCard(BlurKind.Native, "Native", "The system blur. Lightest on battery."),
    KindCard(BlurKind.Haze, "Haze", "Frosted blur drawn by the app. Same look everywhere."),
    KindCard(BlurKind.HazeGlass, "Haze Glass", "Frosted glass with light and refraction at the edges."),
    KindCard(BlurKind.LiquidGlass, "Liquid Glass", "Thick lens glass that bends what is behind it."),
)

/**
 * Dark tonal card (onPrimaryContainer) with primaryContainer text while blur is on;
 * fades to a neutral surface when off. Text colors are set explicitly because a
 * transparent ListItem otherwise keeps its onSurface defaults.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShowBlurHero(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(
        if (checked) colors.onPrimaryContainer else colors.surfaceContainerHigh,
        spec,
        label = "heroContainer"
    )
    val headline by animateColorAsState(
        if (checked) colors.primaryContainer else colors.onSurface,
        spec,
        label = "heroHeadline"
    )
    val supporting by animateColorAsState(
        if (checked) colors.primaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
        spec,
        label = "heroSupporting"
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth()
    ) {
        ListItem(
            headlineContent = { Text("Show blur", style = MaterialTheme.typography.titleLarge) },
            supportingContent = {
                AnimatedContent(targetState = checked, label = "heroSupportingText") { on ->
                    Text(if (on) "Bars and sheets let the page show through" else "Bars and sheets are solid")
                }
            },
            trailingContent = {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.primaryContainer,
                        checkedThumbColor = colors.onPrimaryContainer,
                        checkedBorderColor = colors.primaryContainer,
                    )
                )
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                headlineColor = headline,
                supportingColor = supporting,
            )
        )
    }
}

@Composable
fun BlurKindCarousel(
    selected: BlurKind,
    onSelect: (BlurKind) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
    ) {
        items(kindCards, key = { it.kind }) { card ->
            KindCardItem(
                card = card,
                isSelected = card.kind == selected,
                onClick = { onSelect(card.kind) },
                modifier = Modifier.animateItem()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KindCardItem(
    card: KindCard,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (isSelected) colors.primaryContainer else colors.surfaceContainerHigh,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "cardContainer"
    )
    val border by animateColorAsState(
        if (isSelected) colors.primary else colors.outlineVariant,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "cardBorder"
    )
    val corner: Dp by animateDpAsState(
        if (isSelected) 28.dp else 20.dp,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "cardCorner"
    )
    Surface(
        onClick = onClick,
        color = container,
        shape = RoundedCornerShape(corner),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, border),
        modifier = modifier
            .width(168.dp)
            .semantics(mergeDescendants = true) { selected = isSelected }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box {
                KindSample(card.kind)
                CheckBadge(isSelected, Modifier.align(Alignment.TopEnd))
            }
            Text(card.title, style = MaterialTheme.typography.titleMedium)
            Text(card.sentence, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CheckBadge(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(),
        exit = scaleOut(),
        modifier = modifier.padding(4.dp)
    ) {
        Icon(
            Icons.Default.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.primary, CircleShape)
                .padding(2.dp)
        )
    }
}

/** Tiny stand-in for the kind: a colorful backdrop with a bar styled roughly like the real effect. */
@Composable
private fun KindSample(kind: BlurKind) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(colors.tertiary, colors.primary, colors.secondary)))
    ) {
        val glass = kind == BlurKind.HazeGlass || kind == BlurKind.LiquidGlass
        val barShape = if (glass) RoundedCornerShape(50) else RoundedCornerShape(0.dp)
        val alpha = when (kind) {
            BlurKind.Native -> 0.25f
            BlurKind.Haze -> 0.45f
            BlurKind.HazeGlass -> 0.3f
            BlurKind.LiquidGlass -> 0.2f
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = if (glass) 8.dp else 0.dp, vertical = if (glass) 6.dp else 0.dp)
                .fillMaxWidth()
                .height(18.dp)
                .clip(barShape)
                .background(colors.surface.copy(alpha = alpha))
        )
    }
}
