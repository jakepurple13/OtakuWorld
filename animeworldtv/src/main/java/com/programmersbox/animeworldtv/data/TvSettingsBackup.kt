package com.programmersbox.animeworldtv.data

import androidx.core.net.toUri
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.sharedtools.ProcessorResult
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import okio.BufferedSink
import okio.BufferedSource

const val TV_SETTINGS_KEY = "tv_settings.json"

/** By the names that they are stored with. */
@Serializable
internal data class TvSettings(
    val numbers: Map<String, Int> = emptyMap(),
    val switches: Map<String, Boolean> = emptyMap(),
    val repos: List<String> = emptyList(),
) {
    val size get() = numbers.size + switches.size + repos.size
}

// As for those that a phone sends
private const val MAX_REPOS = 50
private const val MAX_LINK = 8_192

private const val MARK_READ = "markReadOnDownload"

/**
 * The settings that can go from one TV to another. Only what is named here: the rest belongs to this TV, such as its look and
 * its drive, or is a secret. The phone's own two parts have all of them, so a TV neither writes nor reads those.
 */
class TvSettingsBackup(private val settings: NewSettingsHandling) : BackupProcessor() {
    private val stored = DataStoreHandling()

    /** With what each can be. */
    private val numbers = mapOf(
        "history_save" to (stored.historySave to -1..100),
        "dailyOverviewTime" to (stored.dailyOverviewTime to 0..<24 * 60),
    )
    private val switches = mapOf(
        "autoplayNextEpisode" to stored.autoplayNextEpisode,
        "dailyOverviewEnabled" to stored.dailyOverviewEnabled,
        "dailyOverviewNotify" to stored.dailyOverviewNotify,
        "dailyOverviewSkipQuiet" to stored.dailyOverviewSkipQuiet,
    )

    override val fileName get() = TV_SETTINGS_KEY

    override suspend fun backup(sink: BufferedSink): ProcessorResult {
        val all = TvSettings(
            numbers = numbers.mapValues { it.value.first.get() },
            switches = switches.mapValues { it.value.get() } + (MARK_READ to settings.markReadOnDownload.get()),
            repos = settings.customUrls.first().filterNot(::mayHaveSecret),
        )
        sink.writeUtf8(all.toJson())
        return ProcessorResult(all.size)
    }

    override suspend fun restore(json: String, bufferedSource: BufferedSource): ProcessorResult {
        val all = json.fromJson<TvSettings>()
        numbers.forEach { (name, number) ->
            val (setting, range) = number
            all.numbers[name]?.takeIf { it in range }?.let { setting.set(it) }
        }
        switches.forEach { (name, setting) -> all.switches[name]?.let { setting.set(it) } }
        all.switches[MARK_READ]?.let { settings.markReadOnDownload.set(it) }
        all.repos.distinct().take(MAX_REPOS)
            .filter { it.length <= MAX_LINK && (it.startsWith("https://") || it.startsWith("http://")) }
            .minus(settings.customUrls.first().toSet())
            .forEach { settings.addCustomUrl(it) }
        return ProcessorResult(all.size)
    }

    /** The address of a private repo can have a password or a token in it. */
    private fun mayHaveSecret(link: String) = link.toUri().let { it.encodedUserInfo != null || it.encodedQuery != null }
}
