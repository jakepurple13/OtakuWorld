package com.programmersbox.lnreader.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** [url] is the plugin's `resolveUrl` for [path], or null when the plugin has none. */
@Serializable
data class LnNovelItem(
    val name: String = "",
    val path: String,
    val cover: String? = null,
    val url: String? = null,
)

/** [url] is the plugin's `resolveUrl` for [path], or null when the plugin has none. */
@Serializable
data class LnChapter(
    val name: String = "",
    val path: String,
    val releaseTime: String? = null,
    val chapterNumber: Double? = null,
    val page: String? = null,
    val url: String? = null,
)

/** [url] is the plugin's `resolveUrl` for [path], or null when the plugin has none. */
@Serializable
data class LnNovel(
    val name: String = "",
    val path: String,
    val cover: String? = null,
    val summary: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val status: String? = null,
    val genres: String? = null,
    val chapters: List<LnChapter> = emptyList(),
    val totalPages: Int? = null,
    val url: String? = null,
)

@Serializable
data class LnPluginInfo(
    val id: String,
    val name: String,
    val site: String,
    val version: String,
    val settings: Map<String, JsonElement>,
    val imageHeaders: Map<String, String>,
    val hasLatest: Boolean,
    val hasParsePage: Boolean,
)

/** An error from a plugin. [code] is the `code` of the JavaScript error, set by `@libs/pluginError`. */
class LnPluginException(message: String, val code: String? = null) : Exception(message)
