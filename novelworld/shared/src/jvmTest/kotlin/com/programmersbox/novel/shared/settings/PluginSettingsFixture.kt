package com.programmersbox.novel.shared.settings

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.lnreader.LnOption
import com.programmersbox.lnreader.LnPluginSetting
import com.programmersbox.lnreader.LnSettingsAccess
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

internal const val SERVICE = "lnreader:lantern"

internal val url = LnPluginSetting.Text("url", "Server address", "https://library.example")
internal val password = LnPluginSetting.Text("pass", "Password", "lantern")
internal val adult = LnPluginSetting.Switch("adult", "Hide adult novels", true)
internal val sort = LnPluginSetting.Select("sort", "Sort by", "new", listOf(LnOption("Latest update", "new"), LnOption("Rating", "top")))
internal val genres = LnPluginSetting.CheckboxGroup(
    "genres", "Genres to include", listOf("f", "m"), listOf(LnOption("Action", "a"), LnOption("Fantasy", "f"), LnOption("Mystery", "m")),
)

/** Keeps values like the catalog: [settings] has a new one as soon as [save] returns. */
internal class FakeSettingsAccess(vararg settings: LnPluginSetting) : LnSettingsAccess {
    /** By the name of their source. */
    @Volatile
    var installed: Map<String, List<LnPluginSetting>> = mapOf(SERVICE to settings.toList())
    val saves = CopyOnWriteArrayList<Pair<String, JsonElement>>()
    val saveThreads = CopyOnWriteArrayList<Thread>()

    /** Runs before a value is kept. */
    @Volatile
    var onSave: suspend (JsonElement) -> Unit = {}

    override fun settings(serviceName: String): List<LnPluginSetting>? = installed[serviceName]

    override suspend fun save(serviceName: String, key: String, value: JsonElement) {
        saves += key to value
        saveThreads += Thread.currentThread()
        onSave(value)
        installed = installed + (serviceName to installed.getValue(serviceName).map { if (it.key == key) it.with(value) else it })
    }

    private fun LnPluginSetting.with(value: JsonElement) = when (this) {
        is LnPluginSetting.Text -> copy(value = value.jsonPrimitive.content)
        is LnPluginSetting.Switch -> copy(value = value.jsonPrimitive.boolean)
        is LnPluginSetting.Select -> copy(value = value.jsonPrimitive.content)
        is LnPluginSetting.CheckboxGroup -> copy(value = value.jsonArray.map { it.jsonPrimitive.content })
    }
}

internal class PluginSettingsFixture(val access: FakeSettingsAccess?) {
    val notifier: InAppNotifier = DefaultInAppNotifier()
    val sources = SourceRepository()
    val store = PluginSettingsStore(access, notifier)

    fun viewModel(serviceName: String = SERVICE) = PluginSettingsViewModel(serviceName, sources, store)

    fun load(name: String? = "Lantern Library") = sources.setSources(
        listOfNotNull(name).map {
            val service = object : KmpApiService {
                override val baseUrl = "https://library.example"
                override val serviceName = SERVICE
                override val displayName = it
            }
            KmpSourceInformation(service, it, null, "lnreader.lantern")
        },
    )
}
