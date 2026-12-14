package com.programmersbox.manga.pagetranslate.readers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HfLinkTest {

    @Test
    fun parsesHfVariants() {
        assertEquals(HfLink("someone/ppocr-onnx", "main", "korean", true), parseHfLink("https://huggingface.co/someone/ppocr-onnx/tree/main/korean/"))
        assertEquals(HfLink("someone/ppocr-onnx", "main", "korean/rec.onnx", false), parseHfLink("https://huggingface.co/someone/ppocr-onnx/blob/main/korean/rec.onnx"))
        assertEquals(HfLink("someone/ppocr-onnx", "main", "rec.onnx", false), parseHfLink("https://www.huggingface.co/someone/ppocr-onnx/resolve/main/rec.onnx?download=true"))
        assertEquals(HfLink("someone/ppocr-onnx", "main", "", true), parseHfLink("https://huggingface.co/someone/ppocr-onnx"))
        assertNull(parseHfLink("https://example.com/rec.onnx"))
    }

    @Test
    fun rejectsOtherRepoPages() {
        assertNull(parseHfLink("https://huggingface.co/someone"))
        assertNull(parseHfLink("https://huggingface.co/someone/ppocr-onnx/discussions/1"))
        assertNull(parseHfLink("https://huggingface.co/someone/ppocr-onnx/tree"))
    }

    @Test
    fun buildsResolveAndTreeUrls() {
        val link = HfLink("someone/ppocr-onnx", "main", "korean", true)
        assertEquals("https://huggingface.co/someone/ppocr-onnx/resolve/main/korean/rec.onnx", link.resolveUrl("korean/rec.onnx"))
        assertEquals("https://huggingface.co/api/models/someone/ppocr-onnx/tree/main/korean", link.treeUrl)
        assertEquals("https://huggingface.co/api/models/someone/ppocr-onnx/tree/main", link.copy(path = "").treeUrl)
    }
}
