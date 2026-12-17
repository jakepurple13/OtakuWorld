package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.datetime.LocalDate

object ChangelogParser {
    private val versionRegex = Regex("""^## \[([^\]]+)](?:\s*-\s*(\d{4}-\d{2}-\d{2}))?""")
    private val prRegex = Regex("""\[#(\d+)]\([^)]*\)""")
    private val prGroupRegex = Regex("""\s*\(\[[^\]]+]\([^)]*\)(?:,\s*\[[^\]]+]\([^)]*\))*\)""")
    private val linkRegex = Regex("""\[([^\]]*)]\([^)]*\)""")
    private val spaceRegex = Regex("""\s+""")

    fun parse(markdown: String): List<ChangelogVersion> {
        val versions = mutableListOf<ChangelogVersion>()
        var current: VersionBuilder? = null
        var app: ChangelogApp? = null
        var platform = ChangelogPlatform.All
        var kind = ChangeKind.Other
        var inHighlights = false
        var item: ItemBuilder? = null
        var note: StringBuilder? = null

        fun flushItem() {
            val i = item ?: return
            item = null
            val v = current ?: return
            val text = i.toText()
            when {
                inHighlights -> v.highlights += text
                app != null -> v.entries += ChangelogEntry(text, app!!, platform, kind)
            }
        }

        fun flushNote() {
            note?.let { current?.notes?.add(clean(it.toString())) }
            note = null
        }

        fun flushVersion() {
            flushItem()
            flushNote()
            current?.let { versions += it.build() }
            current = null
        }

        for (raw in markdown.lines()) {
            val line = raw.trimEnd()
            val versionMatch = versionRegex.find(line)
            when {
                versionMatch != null -> {
                    flushVersion()
                    current = VersionBuilder(
                        name = versionMatch.groupValues[1],
                        date = versionMatch.groupValues[2].takeIf { it.isNotEmpty() }
                            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    )
                    app = null
                    platform = ChangelogPlatform.All
                    kind = ChangeKind.Other
                    inHighlights = false
                }

                current == null -> Unit

                line.startsWith("## ") -> {
                    flushItem()
                    flushNote()
                    inHighlights = false
                    val title = line.removePrefix("## ").trim()
                    app = when {
                        title.startsWith("Shared") -> ChangelogApp.Shared
                        title.startsWith("Manga") -> ChangelogApp.MangaWorld
                        title.startsWith("Anime") -> ChangelogApp.AnimeWorld
                        title.startsWith("Novel") -> ChangelogApp.NovelWorld
                        else -> null
                    }
                    platform = ChangelogPlatform.All
                    kind = ChangeKind.Other
                }

                line.startsWith("### ") -> {
                    flushItem()
                    flushNote()
                    val title = line.removePrefix("### ").trim()
                    inHighlights = app == null && title == "Highlights"
                    when {
                        title.startsWith("Android") -> {
                            platform = ChangelogPlatform.Android
                            kind = ChangeKind.Other
                        }

                        title.startsWith("Desktop") -> {
                            platform = ChangelogPlatform.Desktop
                            kind = ChangeKind.Other
                        }

                        title == "Under the Hood" -> {
                            platform = ChangelogPlatform.All
                            kind = ChangeKind.UnderTheHood
                        }

                        else -> {
                            platform = ChangelogPlatform.All
                            kind = ChangeKind.Other
                        }
                    }
                }

                line.startsWith("#### ") -> {
                    flushItem()
                    kind = when (line.removePrefix("#### ").trim()) {
                        "New Features" -> ChangeKind.New
                        "Improvements" -> ChangeKind.Improved
                        "Bug Fixes" -> ChangeKind.Fixed
                        "Removed" -> ChangeKind.Removed
                        else -> ChangeKind.Other
                    }
                }

                line.startsWith(">") -> {
                    flushItem()
                    val content = line.removePrefix(">").trim()
                    when {
                        content.startsWith("**") -> {
                            flushNote()
                            note = StringBuilder(content)
                        }

                        content.isNotEmpty() -> note?.append(' ')?.append(content)
                    }
                }

                line.isBlank() -> if (item?.paragraph == true) flushItem()

                line.startsWith("_") || line.startsWith("---") || line.startsWith("#") -> Unit

                line.startsWith("- ") -> {
                    flushItem()
                    if (inHighlights || app != null) item = ItemBuilder().also { it.main.append(line.drop(2)) }
                }

                line.startsWith("  - ") -> item?.let {
                    it.nested += StringBuilder(line.drop(4))
                }

                line.startsWith("    ") -> item?.let { i ->
                    (i.nested.lastOrNull() ?: i.main).append(' ').append(line.trim())
                }

                line.startsWith("  ") -> item?.main?.append(' ')?.append(line.trim())

                else -> {
                    if (item?.paragraph == true) {
                        item!!.main.append(' ').append(line.trim())
                    } else {
                        flushItem()
                        if (app != null && !inHighlights) {
                            item = ItemBuilder(paragraph = true).also { it.main.append(line.trim()) }
                        }
                    }
                }
            }
        }
        flushVersion()
        return versions
    }

    private fun clean(s: String): String = s
        .replace(prGroupRegex, "")
        .replace(linkRegex, "$1")
        .replace(spaceRegex, " ")
        .trim()

    private class ItemBuilder(val paragraph: Boolean = false) {
        val main = StringBuilder()
        val nested = mutableListOf<StringBuilder>()

        fun toText(): ChangelogText {
            val prs = (listOf(main) + nested)
                .flatMap { sb -> prRegex.findAll(sb).map { it.groupValues[1].toInt() }.toList() }
                .distinct()
            return ChangelogText(
                text = clean(main.toString()),
                nested = nested.map { clean(it.toString()) },
                prs = prs,
            )
        }
    }

    private class VersionBuilder(val name: String, val date: LocalDate?) {
        val highlights = mutableListOf<ChangelogText>()
        val notes = mutableListOf<String>()
        val entries = mutableListOf<ChangelogEntry>()
        fun build() = ChangelogVersion(name, date, highlights, notes, entries)
    }
}
