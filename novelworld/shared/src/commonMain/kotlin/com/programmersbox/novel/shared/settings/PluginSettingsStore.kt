package com.programmersbox.novel.shared.settings

import com.programmersbox.lnreader.LnPluginSetting
import com.programmersbox.lnreader.LnSettingsAccess
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * The settings of the plugins, with changes shown from the moment they are made. There is one for the whole app, so
 * that a change is still saved after its screen closes, and all screens of a plugin show the same.
 *
 * @param access null in a build without plugins
 */
class PluginSettingsStore(
    private val access: LnSettingsAccess?,
    private val notifier: InAppNotifier,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    data class Id(val serviceName: String, val key: String)

    private val _unsaved = MutableStateFlow<Map<Id, LnPluginSetting>>(emptyMap())

    /** Changes that are not saved yet. [settings] already has them. */
    val unsaved = _unsaved.asStateFlow()

    /** Null when the source has no settings, or is not installed. */
    fun settings(serviceName: String): List<LnPluginSetting>? {
        // Read first: once a change is gone from here, access has it.
        val changes = _unsaved.value
        return access?.settings(serviceName)?.map { saved ->
            changes[Id(serviceName, saved.key)]?.takeIf { it::class == saved::class } ?: saved
        }
    }

    /** Saves the value of [setting]. The value from before comes back if that fails. */
    fun change(serviceName: String, setting: LnPluginSetting) {
        val current = settings(serviceName)?.find { it.key == setting.key }
        if (current == null || current == setting) return
        val id = Id(serviceName, setting.key)
        val before = _unsaved.getAndUpdate { it + (id to setting) }
        // A save that still runs goes on with this value, so the last one always wins.
        if (id !in before) scope.launch { save(id) }
    }

    private suspend fun save(id: Id) {
        do {
            val setting = _unsaved.value.getValue(id)
            val saved = try {
                access?.save(id.serviceName, id.key, setting.jsonValue())
                true
            } catch (_: Throwable) {
                // An Error too, or the change would stay in unsaved for good.
                currentCoroutineContext().ensureActive()
                false
            }
            val changedAgain = id in _unsaved.updateAndGet { if (it[id] == setting) it - id else it }
            // Nothing comes back when the plugin or its setting is gone.
            val isGone = settings(id.serviceName).orEmpty().none { it.key == id.key }
            // Without the reason, because an error of the plugin could contain a password.
            if (!saved && !changedAgain && !isGone) notifier.error("Couldn't save ${setting.shownLabel}", "The saved value is back")
        } while (changedAgain)
    }
}

/** Labels come from the plugin and can be empty. */
internal val LnPluginSetting.shownLabel: String get() = label.ifBlank { key }

private fun LnPluginSetting.jsonValue(): JsonElement = when (this) {
    is LnPluginSetting.Text -> JsonPrimitive(value)
    is LnPluginSetting.Switch -> JsonPrimitive(value)
    is LnPluginSetting.Select -> JsonPrimitive(value)
    is LnPluginSetting.CheckboxGroup -> JsonArray(value.map(::JsonPrimitive))
}
