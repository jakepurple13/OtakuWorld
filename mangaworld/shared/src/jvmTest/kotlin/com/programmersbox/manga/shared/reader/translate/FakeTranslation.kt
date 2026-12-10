package com.programmersbox.manga.shared.reader.translate

import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import com.programmersbox.manga.pagetranslate.reader.SetupNeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Records what the UI asks of it; page states are set by the test. */
internal class FakeTranslation(
    override val available: Boolean = true,
    enabled: Boolean = false,
) : ReaderTranslation {
    val calls = mutableListOf<String>()
    override val enabled = MutableStateFlow(enabled)
    override val needsSetup = MutableStateFlow<SetupNeed?>(null)
    private val states = mutableMapOf<String, MutableStateFlow<PageStage?>>()

    fun state(url: String) = states.getOrPut(url) { MutableStateFlow(null) }

    override fun pageState(url: String) = state(url).also { calls += "pageState:$url" }
    override fun displayUrl(url: String) =
        if (enabled.value && state(url).value is PageStage.Done) "rendered:$url" else url

    override fun open(itemUrl: String, sourceLang: String?) { calls += "open" }
    override fun toggle() { calls += "toggle" }
    override fun start() { calls += "start" }
    override fun dismissSetup() { calls += "dismissSetup" }
    override fun retry(url: String) { calls += "retry:$url" }
    override fun onPageVisible(urls: List<String>, index: Int) { calls += "visible:$index" }
    override fun downloadModels(): Flow<ModelDownload> = emptyFlow<ModelDownload>().also { calls += "download" }
    override fun close() { calls += "close" }
}
