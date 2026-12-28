package com.programmersbox.kmpuiviews.utils.composables

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/**
 * Shows [content] for [layout], the choice between layouts for different window sizes, and keeps what a layout saves,
 * like its scroll position, while another one is shown. Rotating lays out in place, so a layout would start over otherwise.
 */
@Composable
fun SaveableLayout(layout: Any, content: @Composable () -> Unit) =
    rememberSaveableStateHolder().SaveableStateProvider(layout, content)
