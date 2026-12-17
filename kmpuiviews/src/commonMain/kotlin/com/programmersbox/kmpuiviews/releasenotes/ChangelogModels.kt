package com.programmersbox.kmpuiviews.releasenotes

import kotlinx.datetime.LocalDate

enum class ChangelogApp {
    Shared, MangaWorld, AnimeWorld, NovelWorld;

    companion object {
        fun fromAppName(name: String): ChangelogApp? = when {
            name.contains("Manga", ignoreCase = true) -> MangaWorld
            name.contains("Anime", ignoreCase = true) -> AnimeWorld
            name.contains("Novel", ignoreCase = true) -> NovelWorld
            else -> null
        }
    }
}

enum class ChangelogPlatform { All, Android, Desktop }

enum class ChangeKind { New, Improved, Fixed, UnderTheHood, Removed, Other }

/** [text] and [nested] keep only `**bold**` and `` `code` `` markup. */
data class ChangelogText(
    val text: String,
    val nested: List<String>,
    val prs: List<Int>,
)

data class ChangelogEntry(
    val body: ChangelogText,
    val app: ChangelogApp,
    val platform: ChangelogPlatform,
    val kind: ChangeKind,
)

data class ChangelogVersion(
    val name: String,
    val date: LocalDate?,
    val highlights: List<ChangelogText>,
    val notes: List<String>,
    val entries: List<ChangelogEntry>,
) {
    val isUnreleased: Boolean get() = name == "Unreleased"
}
