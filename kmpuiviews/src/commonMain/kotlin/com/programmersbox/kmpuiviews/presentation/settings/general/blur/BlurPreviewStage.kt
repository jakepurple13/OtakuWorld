package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.datastore.BlurKind
import com.programmersbox.kmpuiviews.presentation.components.blurkind.BlurKindState
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKind
import com.programmersbox.kmpuiviews.presentation.components.blurkind.setBlurKindSource

private val coverTitles = listOf(
    "Starfall Courier", "Moth & Lantern", "Iron Petal", "Neon Shrine", "Paper Ronin",
    "Tidal Archive", "Ghost Arcade", "Ember Café", "Sky Whale", "Quiet Blade",
    "Lunar Post", "Kite Rebels", "Salt Garden", "Clockwork Fox", "Velvet Static",
)

private const val CoverColumns = 3

/**
 * Pinned preview: a slowly scrolling grid of placeholder covers (the blur source) under a top bar and a bottom nav
 * that both use the current blur. The clip sits on the parent so blur cannot draw past the rounded corners.
 *
 * Reduced motion: common code has no animator-scale/reduced-motion signal, so the feed always scrolls.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlurPreviewStage(
    blurKindState: BlurKindState,
    modifier: Modifier = Modifier,
) {
    val isGlass = blurKindState.showBlur &&
            (blurKindState.blurKind == BlurKind.HazeGlass || blurKindState.blurKind == BlurKind.LiquidGlass)
    // Effects spec: spatial springs overshoot past 0dp when glass turns off, and padding/corners must stay non-negative.
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Dp>()
    val inset by animateDpAsState(if (isGlass) 12.dp else 0.dp, spec, label = "inset")
    val vertical by animateDpAsState(if (isGlass) 8.dp else 0.dp, spec, label = "vertical")
    val corner by animateDpAsState(if (isGlass) 18.dp else 0.dp, spec, label = "corner")
    val barShape = RoundedCornerShape(corner)
    val solid = MaterialTheme.colorScheme.surfaceContainer

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(230.dp)
            .clip(MaterialTheme.shapes.extraLarge)
    ) {
        CoverFeed(
            modifier = Modifier
                .fillMaxSize()
                .setBlurKindSource(blurKindState)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = inset, vertical = vertical)
                .fillMaxWidth()
                .height(48.dp)
                .setBlurKind(
                    blurKindState = blurKindState,
                    liquidGlassShape = { barShape },
                    hazeScope = { progressive(blurKindState.hazeState.progressive(strongAtTop = true)) }
                )
                .then(if (blurKindState.showBlur) Modifier else Modifier.background(solid, barShape))
                .padding(horizontal = 16.dp)
        ) {
            Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = inset, vertical = vertical)
                .fillMaxWidth()
                .height(60.dp)
                .setBlurKind(
                    blurKindState = blurKindState,
                    liquidGlassShape = { barShape },
                    hazeScope = { progressive(blurKindState.hazeState.progressive(strongAtTop = false)) }
                )
                .then(if (blurKindState.showBlur) Modifier else Modifier.background(solid, barShape))
        ) {
            NavItem(Icons.Default.Home, "Recent", selected = true)
            NavItem(Icons.Default.GridView, "All")
            NavItem(Icons.Default.Favorite, "Favorites")
            NavItem(Icons.Default.Settings, "Settings")
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean = false) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = color)
        Text(label, fontSize = 10.sp, color = color)
    }
}

@Composable
private fun CoverFeed(modifier: Modifier = Modifier) {
    var feedHeight by remember { mutableIntStateOf(0) }
    val transition = rememberInfiniteTransition(label = "feed")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(30_000, easing = LinearEasing), RepeatMode.Restart),
        label = "feedProgress"
    )
    Box(modifier = modifier.clip(RoundedCornerShape(0.dp))) {
        // Two copies of the 15 covers; scrolling exactly one copy loops seamlessly.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(align = Alignment.Top, unbounded = true)
                .onSizeChanged { feedHeight = it.height }
                .graphicsLayer { translationY = -progress * feedHeight / 2f }
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(2) {
                coverTitles.chunked(CoverColumns).forEachIndexed { row, titles ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        titles.forEachIndexed { col, title ->
                            PlaceholderCover(
                                title = title,
                                hue = ((row * CoverColumns + col) * 47f) % 360f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceholderCover(title: String, hue: Float, modifier: Modifier = Modifier) {
    val top = Color.hsv(hue, 0.55f, 0.85f)
    val bottom = Color.hsv((hue + 40f) % 360f, 0.65f, 0.45f)
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = modifier
            .height(150.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(top, bottom)))
            .drawBehind {
                val step = 14.dp.toPx()
                var x = -size.height
                while (x < size.width) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.12f),
                        start = Offset(x, size.height),
                        end = Offset(x + size.height, 0f),
                        strokeWidth = 4.dp.toPx()
                    )
                    x += step
                }
            }
    ) {
        Text(
            text = title.first().toString(),
            fontSize = 44.sp,
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.align(Alignment.Center)
        )
        Text(
            text = title,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(8.dp)
        )
    }
}
