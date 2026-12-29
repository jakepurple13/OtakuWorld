package com.programmersbox.animeworldtv.details

import com.programmersbox.animeworldtv.settings.turnOn
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Writes what the user keeps about a title. The shared view models do the same, but stop when their page closes. */
class TitleEdits(
    private val bookmarks: BookmarkRepository,
    private val moods: MoodRepository,
    private val favorites: FavoritesRepository,
    private val incognito: IncognitoRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** A blank [text] deletes the note. */
    fun saveNote(notes: DetailsNotesViewModel, text: String) {
        scope.launch { notes.persist(text) }
    }

    fun addBookmark(show: KmpItemModel, episode: KmpChapterModel) {
        scope.launch {
            bookmarks.insertBookmark(
                BookmarkedChapter(
                    chapterUrl = episode.url,
                    chapterName = episode.name,
                    parentUrl = show.url,
                    parentTitle = show.title,
                    parentImageUrl = show.imageUrl,
                    source = show.source.serviceName,
                )
            )
        }
    }

    fun removeBookmark(episodeUrl: String) {
        scope.launch { bookmarks.deleteBookmark(episodeUrl) }
    }

    fun toggleMood(url: String, mood: String) {
        scope.launch { moods.toggle(url, mood) }
    }

    fun createMood(url: String, name: String) {
        scope.launch { moods.create(url, name) }
    }

    fun setIncognito(url: String, title: String, on: Boolean) {
        scope.launch { if (on) incognito.turnOn(url, title) else incognito.removeIncognito(url) }
    }

    fun setUpdatesOff(favorite: DbModel, off: Boolean) {
        scope.launch { favorites.toggleNotify(favorite.copy(shouldCheckForUpdate = !off)) }
    }
}
