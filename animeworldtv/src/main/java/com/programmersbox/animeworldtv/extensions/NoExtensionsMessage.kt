package com.programmersbox.animeworldtv.extensions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPageMessage

/**
 * In place of a page that has nothing to show, because no extension runs.
 *
 * @param wait whether some are installed and wait for the user, who trusts them on the Extensions page
 * @param then what one of them is for, after "Add one"
 * @param modifier of the button
 */
@Composable
internal fun NoExtensionsMessage(title: String, wait: Boolean, then: String, onClick: () -> Unit, modifier: Modifier) = TvPageMessage(
    title = title,
    text = if (wait) {
        "Your extensions are installed, but they don't run until you trust them. Trust one $then"
    } else {
        "Extensions connect the app to sites. Add one $then"
    },
) {
    TvButton(
        text = if (wait) "Trust extensions" else "Get extensions",
        icon = Icons.Default.Extension,
        primary = true,
        onClick = onClick,
        modifier = modifier,
    )
}
