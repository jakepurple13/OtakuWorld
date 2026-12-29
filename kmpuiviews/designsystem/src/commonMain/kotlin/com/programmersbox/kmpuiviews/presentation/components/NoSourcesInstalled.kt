package com.programmersbox.kmpuiviews.presentation.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.utils.ComposableUtils
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.adaptiveGridCell
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.browse_add_extensions
import otakuworld.kmpuiviews.generated.resources.browse_add_repo_link
import otakuworld.kmpuiviews.generated.resources.browse_empty_body
import otakuworld.kmpuiviews.generated.resources.browse_get_extensions
import kotlin.math.PI
import kotlin.math.cos

/** More than any window shows. The grid only composes the ones on screen. */
private const val GHOST_SLOTS = 200
private const val BREATH_MILLIS = 3000
private const val BREATH_STEP_MILLIS = 160
private const val MIN_GHOST_ALPHA = .45f

/**
 * A breathing grid of empty cover slots with a card that says how to fill it.
 * [contentPadding] is the space the top bar and the navigation bar cover.
 * A null [onAddRepo] leaves its button out, for apps that can't read repo links.
 * Without catalogs in [features] there are no repos, and extensions are added from a file or link.
 */
@Composable
fun NoSourcesInstalled(
    title: String,
    onGetExtensions: () -> Unit,
    onAddRepo: (() -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    features: PlatformFeatures = platformFeatures,
) {
    val compact = LocalWindowSizeClass.current.widthSizeClass == WindowWidthSizeClass.Compact
    Box(modifier) {
        GhostGrid(PaddingValues(top = contentPadding.calculateTopPadding()))
        Box(
            contentAlignment = if (compact) Alignment.BottomCenter else Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(10.dp),
        ) {
            NoSourcesCard(
                title = title,
                onGetExtensions = onGetExtensions,
                onAddRepo = onAddRepo.takeIf { features.packageCatalogs },
                getLabel = if (features.packageCatalogs) Res.string.browse_get_extensions else Res.string.browse_add_extensions,
                modifier = Modifier
                    .then(if (compact) Modifier else Modifier.widthIn(max = 360.dp))
                    .dropShadow(
                        shape = CardShape,
                        // In the middle of the grid the card clears the slots around it instead of casting a shadow
                        shadow = if (compact) {
                            Shadow(radius = 24.dp, color = Color.Black.copy(alpha = .4f), offset = DpOffset(0.dp, 6.dp))
                        } else {
                            Shadow(radius = 60.dp, color = MaterialTheme.colorScheme.background, spread = 40.dp)
                        },
                    )
            )
        }
    }
}

private val CardShape = RoundedCornerShape(28.dp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NoSourcesCard(
    title: String,
    onGetExtensions: () -> Unit,
    onAddRepo: (() -> Unit)?,
    getLabel: StringResource,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = CardShape,
        modifier = modifier
            .fillMaxWidth()
            .testTag("no_sources_card"),
    ) {
        Column(
            Modifier
                // Large text in a short window
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = if (onAddRepo == null) 18.dp else 8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(15.dp)),
                ) {
                    Icon(
                        Icons.Default.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                stringResource(Res.string.browse_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
            )
            Button(
                onClick = onGetExtensions,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) { Text(stringResource(getLabel)) }
            onAddRepo?.let {
                TextButton(
                    onClick = it,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .heightIn(min = 48.dp),
                ) { Text(stringResource(Res.string.browse_add_repo_link)) }
            }
        }
    }
}

@Composable
private fun GhostGrid(contentPadding: PaddingValues) {
    val breath = if (rememberReducedMotion()) {
        null
    } else {
        rememberInfiniteTransition().animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(BREATH_MILLIS, easing = LinearEasing)),
        )
    }
    // Decoration, so screen readers skip all of it
    Box(Modifier.clearAndSetSemantics {}) {
        LazyVerticalGrid(
            columns = adaptiveGridCell(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            userScrollEnabled = false,
            modifier = Modifier
                .fillMaxSize()
                .testTag("ghost_grid"),
        ) { items(GHOST_SLOTS) { GhostSlot(it, breath, Modifier.animateItem()) } }
    }
}

/** An empty [M3CoverCard]. */
@Composable
private fun GhostSlot(index: Int, breath: State<Float>?, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.medium
    val border = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier
            .size(ComposableUtils.IMAGE_WIDTH, ComposableUtils.IMAGE_HEIGHT)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                breath?.let { alpha = ghostAlpha(it.value, index) }
            }
            .background(MaterialTheme.colorScheme.surfaceContainerLow, shape)
            .drawWithCache {
                val width = 2.dp.toPx()
                val outline = shape.createOutline(Size(size.width - width, size.height - width), layoutDirection, this)
                val style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
                onDrawBehind {
                    translate(width / 2, width / 2) { drawOutline(outline, border, style = style) }
                }
            }
    )
}

/** 1 to [MIN_GHOST_ALPHA] and back over one [breath], a little later in each slot. */
private fun ghostAlpha(breath: Float, index: Int): Float {
    val phase = breath - index % 7 * BREATH_STEP_MILLIS / BREATH_MILLIS.toFloat()
    val wave = (cos(2 * PI * phase).toFloat() + 1) / 2
    return MIN_GHOST_ALPHA + (1 - MIN_GHOST_ALPHA) * wave
}
