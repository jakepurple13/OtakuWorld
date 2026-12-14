package com.programmersbox.manga.shared.reader.translate

import com.programmersbox.manga.pagetranslate.PageStage
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.pagetranslate.model.builtInReaderLanguages
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.reader.BubbleWork
import com.programmersbox.manga.pagetranslate.reader.PageLanguages
import com.programmersbox.manga.pagetranslate.reader.ReaderTranslation
import com.programmersbox.manga.pagetranslate.reader.SetupNeed
import com.programmersbox.manga.pagetranslate.readers.FromRow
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
    /** "rendered:<url>", with ":<target>" added for targets other than English. */
    override fun displayUrl(url: String): String {
        val done = state(url).value as? PageStage.Done
        if (!enabled.value || done == null) return url
        val target = done.result.targetLang
        return if (target == "en") "rendered:$url" else "rendered:$url:$target"
    }

    override fun open(itemUrl: String, sourceLang: String?) { calls += "open" }
    override fun toggle() { calls += "toggle" }
    override fun start() { calls += "start" }
    override fun dismissSetup() { calls += "dismissSetup" }
    override fun pickFirstRunSource(source: String?) { calls += "pickFirstRunSource:$source" }
    override fun retry(url: String) { calls += "retry:$url" }
    override fun onPageVisible(urls: List<String>, index: Int) { calls += "visible:$index" }
    override fun downloadModels(): Flow<ModelDownload> = emptyFlow<ModelDownload>().also { calls += "download" }
    override fun close() { calls += "close" }

    override val languages = MutableStateFlow<PageLanguages?>(PageLanguages(null, "en", "en", null, true))
    override val fromRows = MutableStateFlow(builtInReaderLanguages.map { FromRow(it, null) })
    var recent = emptyList<String>()
    var packs = emptySet<String>()

    override fun setLanguages(source: String?, target: String, remember: Boolean) {
        calls += "setLanguages:$source:$target:$remember"
        languages.value = languages.value?.copy(source = source, target = target, remember = remember)
    }

    override suspend fun recentTargets() = recent
    override suspend fun packsNeeded(codes: List<String>) = packs.intersect(codes.toSet())

    private val works = mutableMapOf<String, MutableStateFlow<BubbleWork?>>()
    fun work(url: String) = works.getOrPut(url) { MutableStateFlow(null) }
    override fun bubbleWork(url: String) = work(url)
    override fun editBubble(url: String, index: Int, text: String?) { calls += "edit:$url:$index:$text" }
    override fun retranslateBubble(url: String, index: Int) { calls += "retranslate:$url:$index" }

    override val style = MutableStateFlow<LetterStyle?>(LetterStyle())
    override fun setStyle(style: LetterStyle) {
        calls += "style:${style.size}:${style.sfx}"
        this.style.value = style
    }

    override fun setRemember(remember: Boolean) {
        calls += "remember:$remember"
        languages.value = languages.value?.copy(remember = remember)
    }

    override val showOriginal = MutableStateFlow(false)
    override fun setShowOriginal(show: Boolean) {
        calls += "showOriginal:$show"
        showOriginal.value = show
    }

    override fun retranslatePage(url: String) { calls += "retranslatePage:$url" }
}
