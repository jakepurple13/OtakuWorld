package com.programmersbox.lnreader

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** A setting that a plugin declares in its `pluginSettings`. */
sealed interface LnPluginSetting {
    val key: String
    val label: String

    data class Text(override val key: String, override val label: String, val value: String) : LnPluginSetting

    data class Switch(override val key: String, override val label: String, val value: Boolean) : LnPluginSetting

    data class Select(
        override val key: String,
        override val label: String,
        val value: String,
        val options: List<LnOption>,
    ) : LnPluginSetting

    data class CheckboxGroup(
        override val key: String,
        override val label: String,
        val value: List<String>,
        val options: List<LnOption>,
    ) : LnPluginSetting
}

data class LnOption(val label: String, val value: String)

/** Reads the `pluginSettings` of a plugin. Settings of an unknown type are skipped. */
fun parsePluginSettings(settings: Map<String, JsonElement>): List<LnPluginSetting> = settings.mapNotNull { (key, element) ->
    val setting = element as? JsonObject ?: return@mapNotNull null
    val label = setting["label"].text() ?: key
    val value = setting["value"]
    when (val type = setting["type"]) {
        null, JsonNull, JsonPrimitive("Text") -> LnPluginSetting.Text(key, label, value.text().orEmpty())
        JsonPrimitive("Switch") -> LnPluginSetting.Switch(key, label, (value as? JsonPrimitive)?.booleanOrNull ?: false)
        JsonPrimitive("Select") -> LnPluginSetting.Select(key, label, value.text().orEmpty(), setting.options())
        JsonPrimitive("CheckboxGroup") ->
            LnPluginSetting.CheckboxGroup(key, label, (value as? JsonArray).orEmpty().mapNotNull { it.text() }, setting.options())

        else -> {
            println("LNReader setting $key has the unknown type $type")
            null
        }
    }
}

private fun JsonObject.options(): List<LnOption> = (get("options") as? JsonArray).orEmpty().mapNotNull { element ->
    val option = element as? JsonObject
    option?.get("value").text()?.let { LnOption(option?.get("label").text() ?: it, it) }
}

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
