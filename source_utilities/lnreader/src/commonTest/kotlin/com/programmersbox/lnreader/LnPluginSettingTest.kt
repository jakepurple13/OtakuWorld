package com.programmersbox.lnreader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class LnPluginSettingTest {
    private fun parse(json: String) = parsePluginSettings(Json.parseToJsonElement(json).jsonObject)

    private val options = """"options":[{"label":"One","value":"1"},{"label":"Two","value":"2"}]"""
    private val parsedOptions = listOf(LnOption("One", "1"), LnOption("Two", "2"))

    @Test
    fun readsAllTypesInOrder() = assertEquals(
        listOf(
            LnPluginSetting.Text("email", "Email", "me"),
            LnPluginSetting.Switch("on", "On", true),
            LnPluginSetting.Select("pick", "Pick", "2", parsedOptions),
            LnPluginSetting.CheckboxGroup("many", "Many", listOf("1", "2"), parsedOptions),
        ),
        parse(
            """{
            "email":{"value":"me","label":"Email","type":"Text"},
            "on":{"value":true,"label":"On","type":"Switch"},
            "pick":{"value":"2","label":"Pick","type":"Select",$options},
            "many":{"value":["1","2"],"label":"Many","type":"CheckboxGroup",$options}
            }""",
        ),
    )

    @Test
    fun aMissingTypeIsText() = assertEquals(
        listOf(LnPluginSetting.Text("a", "A", ""), LnPluginSetting.Text("b", "B", "")),
        parse("""{"a":{"value":"","label":"A"},"b":{"label":"B","type":null}}"""),
    )

    @Test
    fun aSwitchWithoutABooleanIsOff() = assertEquals(
        listOf(LnPluginSetting.Switch("a", "A", false), LnPluginSetting.Switch("b", "B", false)),
        parse("""{"a":{"value":"","label":"A","type":"Switch"},"b":{"label":"B","type":"Switch"}}"""),
    )

    @Test
    fun unknownAndMalformedSettingsAreSkipped() = assertEquals(
        listOf(LnPluginSetting.Text("good", "good", "1")),
        parse("""{"a":{"value":"","label":"A","type":"Slider"},"b":"text","c":{"type":{}},"d":null,"good":{"value":1}}"""),
    )

    @Test
    fun malformedOptionsAndValuesAreDropped() = assertEquals(
        listOf(
            LnPluginSetting.Select("a", "A", "", listOf(LnOption("1", "1"))),
            LnPluginSetting.CheckboxGroup("b", "B", emptyList(), emptyList()),
        ),
        parse(
            """{"a":{"value":[],"label":"A","type":"Select","options":[{"value":"1"},{"label":"no value"},3]},
            "b":{"value":"x","label":"B","type":"CheckboxGroup"}}""",
        ),
    )
}
