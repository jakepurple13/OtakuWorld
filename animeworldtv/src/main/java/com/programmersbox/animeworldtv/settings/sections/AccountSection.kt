package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.account.AccountKey
import com.programmersbox.animeworldtv.account.StatisticsKey
import com.programmersbox.animeworldtv.account.rememberAccount
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.LinkedPhonesKey
import com.programmersbox.animeworldtv.link.collectPhones
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.setup.SyncAccount
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

internal object AccountSection : SectionContent {
    @Composable
    override fun state(): String? {
        val phones = when (val count = koinInject<LinkedPhones>().collectPhones()?.size) {
            null -> return null
            0 -> "No linked phones"
            1 -> "1 linked phone"
            else -> "$count linked phones"
        }
        return when (koinInject<SyncSignIn>().rememberAccount()) {
            is SyncAccount.SignedIn -> "Signed in · $phones"
            is SyncAccount.Expired -> "Sign in again · $phones"
            else -> phones
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        SettingsRows(
            listOf(
                OpenRow(
                    key = "account",
                    title = "Sync account",
                    detail = "The same favorites, lists and watched episodes on all of your devices",
                    icon = Icons.Default.Sync,
                    value = when (koinInject<SyncSignIn>().rememberAccount()) {
                        is SyncAccount.SignedIn -> "Signed in"
                        is SyncAccount.Expired -> "Sign in again"
                        SyncAccount.SignedOut -> "Not signed in"
                        SyncAccount.Checking, null -> null
                    },
                ) { navActions.navigate(AccountKey) },
                OpenRow(
                    key = "statistics",
                    title = "Statistics",
                    detail = "Favorites, episodes and the days you watched",
                    icon = Icons.Default.BarChart,
                ) { navActions.navigate(StatisticsKey) },
                OpenRow(
                    key = "linkedPhones",
                    title = "Linked phones",
                    detail = "Phones that can set up this TV, play on it and type for it",
                    icon = Icons.Default.Smartphone,
                ) { navActions.navigate(LinkedPhonesKey) },
            ),
            modifier,
        )
    }
}
