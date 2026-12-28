package com.programmersbox.animeworldtv.titles

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.CoverHandoff

/**
 * What holding OK on a title offers: Resume episode, Details, the favorite row, Add to list, Open on phone, then
 * [extra]. Open while [card] isn't null.
 *
 * @param onAddToList opens [AddToListPanel]. This panel has closed by then.
 * @param handoff of the cover that was held, so that it flies into Details
 * @param isOnPage a title that is no longer there closes its code. Only for pages that show titles of lists, which can be locked.
 */
@Composable
internal fun TitlePanel(
    card: TitleCard?,
    favorite: Boolean,
    actions: TitleActions,
    onAddToList: () -> Unit,
    extra: List<TvPanelItem>,
    onDismiss: () -> Unit,
    handoff: CoverHandoff? = null,
    isOnPage: (TitleCard) -> Boolean = { true },
) {
    // The card itself, because this panel closes first
    var onPhone by remember { mutableStateOf<TitleCard?>(null) }
    val shownOnPhone = onPhone?.takeIf(isOnPage)
    // Otherwise the code would open by itself once the title is back
    if (onPhone != null && shownOnPhone == null) SideEffect { onPhone = null }
    TvPanel(
        visible = card != null,
        title = card?.title.orEmpty(),
        subtitle = card?.detail,
        items = if (card == null) emptyList() else titleItems(
            favorite = favorite,
            onResume = { actions.resume(card) }.takeIf { card.resume != null },
            onDetails = {
                handoff?.handOff()
                actions.open(card)
            },
            onFavorite = { actions.setFavorite(card, !favorite) },
            onAddToList = onAddToList,
            onPhone = { onPhone = card },
        ) + extra,
        onDismiss = onDismiss,
    )
    TitleQrPanel(shownOnPhone, onDismiss = { onPhone = null })
}

/** @param onResume null when there is no episode to go on with */
internal fun titleItems(
    favorite: Boolean,
    onResume: (() -> Unit)?,
    onDetails: () -> Unit,
    onFavorite: () -> Unit,
    onAddToList: () -> Unit,
    onPhone: () -> Unit,
) = listOfNotNull(
    onResume?.let { TvPanelItem("resume", "Resume episode", icon = Icons.Default.PlayArrow, onClick = it) },
    TvPanelItem("details", "Details", icon = Icons.Default.Info, onClick = onDetails),
    TvPanelItem(
        key = "favorite",
        title = if (favorite) "Remove from favorites" else "Add to favorites",
        icon = if (favorite) Icons.Default.FavoriteBorder else Icons.Default.Favorite,
        onClick = onFavorite,
    ),
    TvPanelItem("list", "Add to list", icon = Icons.AutoMirrored.Filled.PlaylistAdd, onClick = onAddToList),
    TvPanelItem("phone", "Open on phone", icon = Icons.Default.QrCode, onClick = onPhone),
)

/** The same menu for a title that a source just gave, on pages that open and save those themselves. */
@Composable
internal fun TitlePanel(
    item: KmpItemModel?,
    favorite: Boolean,
    open: (KmpItemModel) -> Unit,
    setFavorite: (KmpItemModel, favorite: Boolean) -> Unit,
    onAddToList: () -> Unit,
    onDismiss: () -> Unit,
    handoff: CoverHandoff?,
) = TitlePanel(
    card = item?.toTitleCard(),
    favorite = favorite,
    actions = TitleActions(
        open = { if (item != null) open(item) },
        setFavorite = { _, isFavorite -> if (item != null) setFavorite(item, isFavorite) },
        // This menu never calls the rest: these titles have no saved episode
        resume = {},
        cancel = {},
        getExtensions = {},
    ),
    onAddToList = onAddToList,
    extra = emptyList(),
    onDismiss = onDismiss,
    handoff = handoff,
)
