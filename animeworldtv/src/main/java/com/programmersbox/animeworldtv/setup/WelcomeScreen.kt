package com.programmersbox.animeworldtv.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory

// Focus keys
private const val PHONE = "phone"
private const val REMOTE = "remote"

/**
 * The first page of a new TV, and of a setup that is run again, with two ways to set it up.
 *
 * @param isUnderWay a phone is at it already, so [onPhone] goes on with that
 */
@Composable
fun WelcomeScreen(isUnderWay: Boolean, onPhone: () -> Unit, onRemote: () -> Unit) {
    val memory = rememberTvFocusMemory()
    Column(Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, top = 112.dp)) {
        Text(
            "AnimeWorld,\non the big screen",
            style = MaterialTheme.typography.displayMedium,
            fontSize = 46.sp,
            lineHeight = 52.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Bring your extensions, favorites and watch history over from your phone, or start fresh here.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp, bottom = 28.dp).widthIn(max = 520.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton(
                text = if (isUnderWay) "Continue setup" else "Set up with phone",
                icon = Icons.Default.Smartphone,
                primary = true,
                onClick = onPhone,
                modifier = Modifier.focusMemory(memory, PHONE),
            )
            TvButton(
                text = "Set up with remote",
                icon = Icons.Default.SettingsRemote,
                onClick = onRemote,
                modifier = Modifier.focusMemory(memory, REMOTE),
            )
        }
    }
    RestoreFocus(memory, listOf(PHONE, REMOTE), PHONE)
}
