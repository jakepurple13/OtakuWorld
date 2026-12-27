package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.LinkedPhonesKey
import com.programmersbox.animeworldtv.link.collectPhones
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

internal object AccountSection : SectionContent {
    @Composable
    override fun state(): String? = when (val count = koinInject<LinkedPhones>().collectPhones()?.size) {
        null -> null
        0 -> "No linked phones"
        1 -> "1 linked phone"
        else -> "$count linked phones"
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        SettingsRows(
            listOf(
                OpenRow(
                    key = "linkedPhones",
                    title = "Linked phones",
                    detail = "Phones that can set up this TV, play on it and type for it",
                    icon = Icons.Default.Smartphone,
                ) { navActions.navigate(LinkedPhonesKey) }
            ),
            modifier,
        )
    }
}
