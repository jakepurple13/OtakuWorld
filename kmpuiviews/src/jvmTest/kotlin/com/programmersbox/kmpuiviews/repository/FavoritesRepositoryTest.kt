package com.programmersbox.kmpuiviews.repository

import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FixedClock
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class FavoritesRepositoryTest {

    private lateinit var database: ItemDatabase

    private fun repository(
        loggedIn: Boolean = false,
        sourceRepository: SourceRepository = SourceRepository(),
        clock: Clock = Clock.System,
    ) = FavoritesRepository(
        dao = database.itemDao(),
        systemAlerter = SystemAlerter(),
        authManager = FakeAuthManager(loggedIn = loggedIn),
        sourceRepository = sourceRepository,
        clock = clock,
    )

    private fun favorite(url: String) = DbModel(
        title = "Title",
        description = "Description",
        url = url,
        imageUrl = "https://example.com/$url.jpg",
        source = "ExampleService",
    )

    @BeforeTest
    fun setUp() {
        database = createTestItemDatabase()
    }

    @AfterTest
    fun tearDown() {
        database.close()
    }

    @Test fun `addFavorite persists the item`() = runTest {
        repository().addFavorite(favorite("https://example.com/1"))

        val all = repository().getAllFavorites()

        assertEquals(1, all.size)
        assertEquals("https://example.com/1", all[0].url)
    }

    @Test fun `addFavorite stamps createdAt when missing`() = runTest {
        repository().addFavorite(favorite("https://example.com/1"))

        assertTrue(repository().getAllFavorites().single().createdAt > 0)
    }

    @Test fun `addFavorite keeps an existing createdAt`() = runTest {
        repository().addFavorite(favorite("https://example.com/1").copy(createdAt = 123))

        assertEquals(123, repository().getAllFavorites().single().createdAt)
    }

    @Test fun `removeFavorite hard-deletes when logged out`() = runTest {
        val repo = repository(loggedIn = false)
        val item = favorite("https://example.com/1")
        repo.addFavorite(item)

        repo.removeFavorite(item)

        assertEquals(0, repo.getAllFavorites().size)
    }

    @Test fun `removeFavorite soft-deletes when logged in`() = runTest {
        val repo = repository(loggedIn = true)
        val item = favorite("https://example.com/1")
        repo.addFavorite(item)

        repo.removeFavorite(item)

        assertTrue(database.itemDao().getDbModelSync("https://example.com/1")!!.isDeleted)
        assertEquals(1, database.itemDao().getAllFavoritesSync().size) // soft-deleted row still exists
    }

    @Test fun `isIncognito is false for a source with no incognito entry`() = runTest {
        assertEquals(false, repository().isIncognito("ExampleService"))
    }

    // The Incognito settings screen keys source rows by package name, while callers pass the service name
    @Test fun `isIncognito is true for a service whose package is incognito`() = runTest {
        val info = ExampleService.getSourceInformation()
        val sourceRepository = SourceRepository().apply { setSources(listOf(info)) }
        database.itemDao().insertIncognitoSource(
            IncognitoSource(source = info.packageName, name = info.apiService.serviceName, isIncognito = true)
        )

        assertEquals(true, repository(sourceRepository = sourceRepository).isIncognito(info.apiService.serviceName))
    }

    @Test fun `isIncognito is false for a service whose package is toggled off`() = runTest {
        val info = ExampleService.getSourceInformation()
        val sourceRepository = SourceRepository().apply { setSources(listOf(info)) }
        database.itemDao().insertIncognitoSource(
            IncognitoSource(source = info.packageName, name = info.apiService.serviceName, isIncognito = false)
        )

        assertEquals(false, repository(sourceRepository = sourceRepository).isIncognito(info.apiService.serviceName))
    }

    @Test fun `isIncognito is true for an incognito item url`() = runTest {
        database.itemDao().insertIncognitoSource(
            IncognitoSource(source = "https://example.com/1", name = "Title", isIncognito = true)
        )

        assertEquals(true, repository().isIncognito("https://example.com/1"))
    }

    @Test fun `addWatched persists a chapter`() = runTest {
        val repo = repository()
        repo.addFavorite(favorite("https://example.com/1"))

        repo.addWatched(
            ChapterWatched(
                url = "https://example.com/1/ch1",
                name = "Chapter 1",
                favoriteUrl = "https://example.com/1",
            )
        )

        assertEquals(1, database.itemDao().getAllChaptersSync().size)
    }

    @Test fun `addWatched stamps createdAt and updatedAt with now`() = runTest {
        val fixed = Instant.fromEpochMilliseconds(1_762_800_000_000)
        val repo = repository(clock = FixedClock(fixed))
        repo.addWatched(ChapterWatched(url = "c1", name = "Ch 1", favoriteUrl = "f1"))
        val row = database.itemDao().getChapterByUrl("c1")!!
        assertEquals(fixed.toEpochMilliseconds(), row.createdAt)
        assertEquals(fixed.toEpochMilliseconds(), row.updatedAt)
    }

    @Test fun `addWatched without stampReadTime leaves createdAt at 0`() = runTest {
        val repo = repository(clock = FixedClock(Instant.fromEpochMilliseconds(1_762_800_000_000)))
        repo.addWatched(ChapterWatched(url = "c1", name = "Ch 1", favoriteUrl = "f1"), stampReadTime = false)
        assertEquals(0L, database.itemDao().getChapterByUrl("c1")!!.createdAt)
    }

    @Test fun `re-reading a chapter moves createdAt to the latest read`() = runTest {
        val t1 = Instant.fromEpochMilliseconds(1_762_800_000_000)
        val t2 = Instant.fromEpochMilliseconds(1_762_900_000_000)
        val clock = FixedClock(t1)
        val repo = repository(clock = clock)
        val chapter = ChapterWatched(url = "c1", name = "Ch 1", favoriteUrl = "f1")
        repo.addWatched(chapter)
        clock.instant = t2
        repo.addWatched(chapter)
        assertEquals(t2.toEpochMilliseconds(), database.itemDao().getChapterByUrl("c1")!!.createdAt)
    }

    private fun source(service: String, packageName: String) =
        KmpSourceInformation(FakeApiService(service), service, null, packageName)

    private suspend fun mark(source: String, name: String, isIncognito: Boolean = true) =
        database.itemDao().insertIncognitoSource(IncognitoSource(source, name, isIncognito = isIncognito))

    @Test fun `incognitoNames has the titles and every source of a package`() = runTest {
        val sources = SourceRepository().apply {
            setSources(listOf(source("hoshi", "com.hoshi"), source("hoshi-de", "com.hoshi"), source("kitsune", "com.kitsune")))
        }
        mark("com.hoshi", "hoshi")
        mark("com.kitsune", "kitsune", isIncognito = false)
        mark("https://example.com/1", "kitsune")

        val names = repository(sourceRepository = sources).incognitoNames().first()

        assertTrue(names.hides("other", "hoshi"))
        assertTrue(names.hides("other", "hoshi-de"))
        assertTrue(names.hides("https://example.com/1", "kitsune"))
        // A title can have the name of a source
        assertFalse(names.hides("https://example.com/2", "kitsune"))
    }

    @Test fun `incognitoNames hides no title with the address of a source`() = runTest {
        val sources = SourceRepository().apply { setSources(listOf(source("hoshi", "com.hoshi"))) }
        mark("com.hoshi", "hoshi")

        val names = repository(sourceRepository = sources).incognitoNames().first()

        assertFalse(names.hides("hoshi", "kitsune"))
        assertFalse(names.hides("com.hoshi", "kitsune"))
    }

    @Test fun `without a marked package no source that isn't installed is shown`() = runTest {
        val sources = SourceRepository().apply { setSources(listOf(source("kitsune", "com.kitsune"))) }
        val repository = repository(sourceRepository = sources)
        mark("com.hoshi", "hoshi")

        val missing = repository.incognitoNames().first()
        assertTrue(missing.hides("a", "hoshi"))
        // Any of them may be one of its other languages
        assertTrue(missing.hides("a", "hoshi-de"))
        assertFalse(missing.hides("a", "kitsune"))

        sources.setSources(listOf(source("hoshi", "com.hoshi"), source("hoshi-de", "com.hoshi")))
        val installed = repository.incognitoNames().first()
        assertTrue(installed.hides("a", "hoshi-de"))
        assertFalse(installed.hides("a", "kitsune"))

        sources.setSources(emptyList())
        assertTrue(repository.incognitoNames().first().hides("a", "hoshi-de"))
        database.itemDao().updateIncognitoSource("com.hoshi", false)
        assertFalse(repository.incognitoNames().first().hides("a", "hoshi-de"))
    }

    @Test fun `a marked package that is installed but didn't load counts as not installed`() = runTest {
        val placeholder = object : KmpUntrustedApiService, KmpApiService by FakeApiService("com.hoshi") {
            override val reason = "Untrusted"
            override val canTrust = true
            override suspend fun trust() = Unit
        }
        val sources = SourceRepository().apply {
            setSources(listOf(KmpSourceInformation(placeholder, "Hoshi (Untrusted)", null, "com.hoshi"), source("kitsune", "com.kitsune")))
        }
        mark("com.hoshi", "Hoshi (Untrusted)")

        val names = repository(sourceRepository = sources).incognitoNames().first()

        assertTrue(names.hides("a", "hoshi-de"))
        assertFalse(names.hides("a", "kitsune"))
    }

    @Test fun `incognitoNames hides what it can't know after the sources failed to load`() = runTest {
        mark("com.hoshi", "hoshi")
        val repository = repository(sourceRepository = SourceRepository().apply { markLoaded() })

        assertTrue(repository.incognitoNames().first().hides("a", "hoshi-de"))
        // Writing is decided as before
        assertFalse(repository.isIncognito("hoshi-de"))
    }

    @Test fun `a marked title hides no source that isn't installed`() = runTest {
        mark("https://example.com/1", "Title")

        assertFalse(repository(sourceRepository = SourceRepository().apply { markLoaded() }).incognitoNames().first().hides("a", "hoshi"))
    }

    @Test fun `incognitoNames waits for the sources only if one may be marked`() = runTest {
        val sources = SourceRepository()
        val repository = repository(sourceRepository = sources)
        assertEquals(IncognitoNames(), repository.incognitoNames().first())
        mark("https://example.com/1", "Title")
        assertTrue(repository.incognitoNames().first().hides("https://example.com/1", "hoshi"))

        mark("com.hoshi", "hoshi")
        val names = async { repository.incognitoNames().first() }
        // Answers of the database come from another thread
        assertNull(withContext(Dispatchers.Default) { withTimeoutOrNull(200) { names.join() } })
        sources.setSources(listOf(source("hoshi-de", "com.hoshi")))
        assertTrue(names.await().hides("other", "hoshi-de"))
    }

    @Test fun `incognitoNames says nothing twice`() = runTest {
        val heard = Channel<IncognitoNames>(Channel.UNLIMITED)
        val sources = SourceRepository().apply { markLoaded() }
        backgroundScope.launch { repository(sourceRepository = sources).incognitoNames().collect(heard::send) }
        assertEquals(IncognitoNames(), heard.receive())

        mark("https://example.com/1", "Title", isIncognito = false)
        sources.setSources(listOf(source("hoshi", "com.hoshi")))
        mark("https://example.com/2", "Title")

        assertTrue(heard.receive().hides("https://example.com/2", "hoshi"))
    }
}
