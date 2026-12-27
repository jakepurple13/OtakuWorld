package com.programmersbox.animeworldtv.details

import android.app.Application
import com.programmersbox.favoritesdatabase.BookmarkDao
import com.programmersbox.favoritesdatabase.BookmarkedChapter
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TitleEditsTest {

    private val source = object : KmpApiService {
        override val serviceName = "Hoshi"
        override val baseUrl = "https://hoshi.example"
    }
    private val show = KmpItemModel("Lantern", "", "https://hoshi.example/lantern", "https://hoshi.example/cover", source)
    private val episode = KmpChapterModel("Part 5", "https://hoshi.example/lantern/5", "", "", source)

    /** The writes, with what was written. */
    private val writes = LinkedBlockingQueue<Pair<String, Any?>>()
    private fun nextWrite() = checkNotNull(writes.poll(5, TimeUnit.SECONDS)) { "Nothing was written" }

    private val signedOut = proxy<AuthManager> { method, _ -> if (method == "isLoggedIn") false else error(method) }
    private val itemDao = proxy<ItemDao> { method, args ->
        when (method) {
            // Watched as soon as the repository is there
            "favoriteMoodRows", "listMoodsFlow" -> emptyFlow<Any>()
            "updateIncognitoSource" -> writes.put(method to (args[0] to args[1]))
            else -> writes.put(method to args[0])
        }
    }
    private val alerter = SystemAlerter(itemDao, RuntimeEnvironment.getApplication(), "tv")
    private val edits = TitleEdits(
        bookmarks = BookmarkRepository(proxy<BookmarkDao> { method, args -> writes.put(method to args[0]) }, signedOut),
        moods = MoodRepository(itemDao, proxy<AiText> { method, _ -> error(method) }),
        favorites = FavoritesRepository(
            dao = itemDao,
            systemAlerter = alerter,
            authManager = signedOut,
            sourceRepository = SourceRepository(),
        ),
        incognito = IncognitoRepository(itemDao, alerter),
    )

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            answer(method.name, args ?: emptyArray())
        } as T

    @Test
    fun a_bookmark_has_all_that_its_row_shows() {
        edits.addBookmark(show, episode)
        val (method, bookmark) = nextWrite()
        assertEquals("insertBookmark", method)
        bookmark as BookmarkedChapter
        assertEquals(
            listOf(episode.url, "Part 5", show.url, "Lantern", "https://hoshi.example/cover", "Hoshi"),
            with(bookmark) { listOf(chapterUrl, chapterName, parentUrl, parentTitle, parentImageUrl, source) },
        )

        edits.removeBookmark(episode.url)
        assertEquals("deleteBookmarkByUrl" to episode.url, nextWrite())
    }

    @Test
    fun a_title_becomes_incognito_and_back() {
        edits.setIncognito(show.url, "Lantern", on = true)
        val (method, row) = nextWrite()
        assertEquals("insertIncognitoSource", method)
        assertEquals(IncognitoSource(show.url, "Lantern", isIncognito = true), row)
        // For one that has a row already, which adding leaves as it is
        assertEquals("updateIncognitoSource" to (show.url to true), nextWrite())

        edits.setIncognito(show.url, "Lantern", on = false)
        assertEquals("deleteIncognitoSource" to show.url, nextWrite())
    }

    @Test
    fun hidden_from_updates_is_not_checked() {
        val favorite = DbModel(title = "Lantern", description = "", url = show.url, imageUrl = "", source = "Hoshi")
        edits.setUpdatesOff(favorite, off = true)
        val (method, saved) = nextWrite()
        assertEquals("updateFavoriteItem", method)
        assertFalse((saved as DbModel).shouldCheckForUpdate)
    }
}
