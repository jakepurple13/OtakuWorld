package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModelsState
import com.programmersbox.kmpuiviews.presentation.components.ai.AiCard
import com.programmersbox.kmpuiviews.presentation.components.settings.formatModelSize
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_ollama_address
import otakuworld.kmpuiviews.generated.resources.ai_ollama_no_models
import otakuworld.kmpuiviews.generated.resources.ai_ollama_refresh
import otakuworld.kmpuiviews.generated.resources.ai_ollama_running
import otakuworld.kmpuiviews.generated.resources.ai_try_it
import otakuworld.kmpuiviews.generated.resources.do_engine_ollama
import otakuworld.kmpuiviews.generated.resources.do_setup_ollama_not_running

/** Desktop's engine card: the models Ollama has, one of them picked for AI. */
@Composable
internal fun OllamaPanel(
    ollama: OllamaModelsState,
    enabled: Boolean,
    sample: AiTextState,
    onSelect: (String) -> Unit,
    onTry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    sampleModifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.do_engine_ollama),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (ollama is OllamaModelsState.Running) {
                    Text(
                        stringResource(Res.string.ai_ollama_running),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            val url = when (ollama) {
                OllamaModelsState.Loading -> null
                is OllamaModelsState.NotRunning -> ollama.url
                is OllamaModelsState.Running -> ollama.url
            }
            url?.let {
                Text(
                    stringResource(Res.string.ai_ollama_address, it.substringAfter("://")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (ollama) {
                OllamaModelsState.Loading -> Unit
                is OllamaModelsState.NotRunning -> Text(stringResource(Res.string.do_setup_ollama_not_running))
                is OllamaModelsState.Running -> if (ollama.models.isEmpty()) {
                    Text(stringResource(Res.string.ai_ollama_no_models))
                } else {
                    Column(Modifier.selectableGroup()) {
                        ollama.models.forEach { model ->
                            val selected = model.name == ollama.selected
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = selected,
                                        enabled = enabled,
                                        role = Role.RadioButton,
                                        onClick = { onSelect(model.name) },
                                    )
                                    .padding(vertical = 8.dp)
                            ) {
                                RadioButton(selected = selected, onClick = null, enabled = enabled)
                                Text(model.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(
                                    formatModelSize(model.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val picked = (ollama as? OllamaModelsState.Running)?.selected != null
                Button(onClick = onTry, enabled = enabled && picked) { Text(stringResource(Res.string.ai_try_it)) }
                TextButton(onClick = onRefresh) { Text(stringResource(Res.string.ai_ollama_refresh)) }
            }

            if (sample !is AiTextState.Idle) {
                AiCard(label = stringResource(Res.string.ai_try_it), state = sample, modifier = sampleModifier, onRetry = onTry)
            }
        }
    }
}
