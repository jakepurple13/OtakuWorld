package com.programmersbox.novel.shared.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.ListSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.MultiSelectListSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.lnreader.LnOption
import com.programmersbox.lnreader.LnPluginSetting
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The settings that a plugin declares. */
@Composable
fun PluginSettingsScreen(serviceName: String) {
    HideNavBarWhileOnScreen()
    val viewModel = koinViewModel<PluginSettingsViewModel> { parametersOf(serviceName) }
    PluginSettingsContent(viewModel.state, viewModel::change)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginSettingsContent(state: PluginSettingsState, onChange: (LnPluginSetting) -> Unit) {
    OtakuScaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton() },
            )
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.ime),
    ) { padding ->
        if (state.settings.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!state.loading) Text("No settings for this source")
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp)
            ) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                    Text(
                        "Settings from this plugin",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 16.dp),
                    )
                    CategoryGroup {
                        state.settings.forEach { setting ->
                            // An update of the plugin can put another setting in this place.
                            item { key(setting.key) { PluginSetting(setting, onChange) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginSetting(setting: LnPluginSetting, onChange: (LnPluginSetting) -> Unit) = when (setting) {
    is LnPluginSetting.Text -> TextSetting(setting, onSave = { onChange(setting.copy(value = it)) })
    is LnPluginSetting.Switch -> SwitchSetting(
        value = setting.value,
        settingTitle = { Text(setting.shownLabel) },
        updateValue = { onChange(setting.copy(value = it)) },
    )

    is LnPluginSetting.Select -> SelectSetting(setting, onChange)
    is LnPluginSetting.CheckboxGroup -> CheckboxGroupSetting(setting, onChange)
}

/** [onSave] gets the text when editing ends, which is also when this leaves the screen. */
@Composable
private fun TextSetting(setting: LnPluginSetting.Text, onSave: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    val isPassword = "password" in setting.key.lowercase() || "password" in setting.label.lowercase()
    var showPassword by remember { mutableStateOf(false) }
    var labelIsCut by remember { mutableStateOf(false) }
    // Null when there is nothing new to save.
    var edited by remember { mutableStateOf<String?>(null) }
    val save by rememberUpdatedState {
        edited?.let(onSave)
        edited = null
    }
    DisposableEffect(Unit) { onDispose { save() } }
    // The app can be closed from the background without leaving the screen.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { save() }

    OutlinedTextField(
        value = edited ?: setting.value,
        onValueChange = { edited = it },
        singleLine = true,
        label = {
            Text(
                setting.shownLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (it.hasVisualOverflow) labelIsCut = true },
            )
        },
        supportingText = if (labelIsCut) ({ Text(setting.shownLabel) }) else null,
        visualTransformation = if (isPassword && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if (showPassword) "Hide password" else "Show password",
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .onFocusChanged { if (!it.isFocused) save() },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun SelectSetting(setting: LnPluginSetting.Select, onChange: (LnPluginSetting) -> Unit) {
    val current = setting.options.find { it.value == setting.value }
    val summary = current?.shownLabel ?: setting.value
    ListSetting<LnOption?>(
        value = current,
        options = setting.options,
        updateValue = { option, _ -> option?.let { onChange(setting.copy(value = it.value)) } },
        settingTitle = { Text(setting.shownLabel) },
        summaryValue = if (summary.isBlank()) null else ({ Text(summary) }),
        dialogTitle = { DialogTitle(setting.shownLabel) },
        confirmText = { TextButton(onClick = { it.value = false }) { Text("Done") } },
        viewText = { it?.shownLabel.orEmpty() },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
private fun CheckboxGroupSetting(setting: LnPluginSetting.CheckboxGroup, onChange: (LnPluginSetting) -> Unit) {
    val (known, unknown) = setting.value.partition { value -> setting.options.any { it.value == value } }
    val chosen = setting.options.filter { it.value in known }
    MultiSelectListSetting(
        settingTitle = { Text(setting.shownLabel) },
        settingSummary = { Text((chosen.map { it.shownLabel } + unknown).joinToString().ifEmpty { "None" }) },
        values = chosen,
        options = setting.options,
        updateValue = { option, checked ->
            val others = setting.value - option.value
            onChange(setting.copy(value = if (checked) others + option.value else others))
        },
        dialogTitle = { DialogTitle(setting.shownLabel) },
        confirmText = { TextButton(onClick = { it.value = false }) { Text("Done") } },
        viewText = { it.shownLabel },
    )
}

/** Cut, so that a long label leaves room for the options. The row has all of it. */
@Composable
private fun DialogTitle(label: String) = Text(label, maxLines = 3, overflow = TextOverflow.Ellipsis)

private val LnOption.shownLabel: String get() = label.ifBlank { value }
