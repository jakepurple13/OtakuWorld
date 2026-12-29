package com.programmersbox.animeworldtv.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.detail
import com.programmersbox.animeworldtv.titles.progress
import com.programmersbox.animeworldtv.ui.TvCover
import com.programmersbox.animeworldtv.ui.TvCoverBackground
import com.programmersbox.animeworldtv.ui.WatchedBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal val SpotlightHeight = 212.dp
private val TextWidth = 520.dp

/** Long enough that going along a row changes nothing until it stops. */
private const val SETTLE_MILLIS = 150L

private const val SLIDE_MILLIS = 320
private const val LEAVE_MILLIS = 120
private val SlideEasing = CubicBezierEasing(.2f, 0f, 0f, 1f)

/**
 * The card for the Spotlight: the one that [focusedKey] has rested on. A card that is gone from [cards] never stays.
 *
 * @param cards every card of the page by its key. Not empty.
 * @param focusedKey reads snapshot state. It may give a key that isn't in [cards].
 * @param fallbackKey the card to show then
 */
@Composable
internal fun rememberSpotlight(cards: Map<String, TitleCard>, focusedKey: () -> String?, fallbackKey: String): State<TitleCard> {
    val currentCards by rememberUpdatedState(cards)
    val currentFallback by rememberUpdatedState(fallbackKey)
    fun focused() = currentCards[focusedKey()] ?: currentCards.getValue(currentFallback)

    val shown = remember { mutableStateOf(cards.getValue(fallbackKey)) }
    LaunchedEffect(Unit) {
        snapshotFlow(::focused).collectLatest { card ->
            val old = shown.value.key
            if (card.key != old && old in currentCards) delay(SETTLE_MILLIS)
            shown.value = card
        }
    }
    return shown
}

/** The colors of the card's cover, over the whole page. */
@Composable
internal fun SpotlightBackground(card: State<TitleCard>) = TvCoverBackground(card.value.imageUrl, card.value.headers)

/** What the card is about, at the top of the page. */
@Composable
internal fun Spotlight(card: State<TitleCard>, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = card.value,
        transitionSpec = {
            val enter = tween<Float>(SLIDE_MILLIS, easing = SlideEasing)
            (fadeIn(enter) + slideInHorizontally(tween(SLIDE_MILLIS, easing = SlideEasing)) { it / 50 })
                .togetherWith(fadeOut(tween(LEAVE_MILLIS)))
        },
        contentKey = { it.key },
        label = "spotlight",
        modifier = modifier.fillMaxWidth().height(SpotlightHeight),
    ) { shown ->
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.width(TextWidth)) {
                Text(
                    shown.title,
                    style = MaterialTheme.typography.headlineLarge,
                    fontSize = 38.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                shown.detail?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                shown.progress?.let { WatchedBar(it, Modifier.width(240.dp)) }
                val text = shown.news.ifBlank { shown.description }
                if (text.isNotBlank()) {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TvCover(
                shown.imageUrl,
                shown.headers,
                Modifier
                    .padding(start = 20.dp)
                    .size(126.dp, 188.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}
