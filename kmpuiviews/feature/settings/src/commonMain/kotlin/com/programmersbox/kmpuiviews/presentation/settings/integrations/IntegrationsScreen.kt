package com.programmersbox.kmpuiviews.presentation.settings.integrations

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.presentation.components.settings.settingsTitleKey
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSummary
import com.programmersbox.kmpuiviews.presentation.settings.ai.summary
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.supabaseintegration.ui.SupabaseIcon
import com.programmersbox.supabaseintegration.ui.SupabaseRoutes
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_settings_summary_no_model
import otakuworld.kmpuiviews.generated.resources.ai_settings_summary_off
import otakuworld.kmpuiviews.generated.resources.ai_settings_summary_on
import otakuworld.kmpuiviews.generated.resources.ai_settings_title

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IntegrationsScreen(
    composeSettingsDsl: ComposeSettingsDsl = koinInject(),
    aiViewModel: AiSettingsViewModel = koinViewModel(),
    features: PlatformFeatures = platformFeatures,
) {
    val navActions = LocalNavActions.current
    val ai by aiViewModel.ui.collectAsStateWithLifecycle()
    val ollama by aiViewModel.ollamaState.collectAsStateWithLifecycle()

    SettingsScaffold(
        title = "Integrations",
        titleKey = settingsTitleKey(Screen.Settings.Integrations, LocalWindowSizeClass.current.widthSizeClass),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CategoryGroupListItem {
            if (features.cloudSync) {
                segmentedListItem(
                    content = { Text("Supabase") },
                    leadingContent = { SupabaseIcon() },
                    onClick = { navActions.navigate(SupabaseRoutes) },
                )
            }
            if (features.aiModels) {
                segmentedListItem(
                    content = { Text(stringResource(Res.string.ai_settings_title)) },
                    leadingContent = { Icon(Icons.Default.AutoAwesome, null) },
                    supportingContent = {
                        Text(
                            when (val summary = ai?.summary(ollama)) {
                                // Keeps the row's height until it is known
                                null -> ""
                                AiSummary.Off -> stringResource(Res.string.ai_settings_summary_off)
                                AiSummary.NeedsModel -> stringResource(Res.string.ai_settings_summary_no_model)
                                is AiSummary.Features -> stringResource(Res.string.ai_settings_summary_on, summary.on, summary.total)
                            }
                        )
                    },
                    onClick = { navActions.navigate(Screen.Settings.Ai) },
                )
            }
            apply(composeSettingsDsl.integrationsSettings)
        }
    }
}
