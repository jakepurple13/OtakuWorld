package com.programmersbox.kmpuiviews.utils

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@DslMarker
annotation class CategoryGroupMarker

@CategoryGroupMarker
interface CategoryGroupScope {
    fun category(content: @Composable () -> Unit)

    fun item(
        includeDivider: Boolean = true,
        content: @Composable () -> Unit,
    )

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    fun segmentedListItem(
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        leadingContent: @Composable (() -> Unit)? = null,
        trailingContent: @Composable (() -> Unit)? = null,
        overlineContent: @Composable (() -> Unit)? = null,
        supportingContent: @Composable (() -> Unit)? = null,
        verticalAlignment: Alignment.Vertical? = null,
        onLongClick: (() -> Unit)? = null,
        onLongClickLabel: String? = null,
        colors: ListItemColors? = null,
        elevation: ListItemElevation = ListItemDefaults.elevation(),
        contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
        interactionSource: MutableInteractionSource? = null,
        content: @Composable () -> Unit,
    )
}
