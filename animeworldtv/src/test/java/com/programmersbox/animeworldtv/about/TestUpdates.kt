package com.programmersbox.animeworldtv.about

import android.os.Looper
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.releasenotes.InMemoryReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.releasenotes.SavedReleaseNotes
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.lang.reflect.Proxy

internal const val FILE_URL = "https://releases.example/animetv-noFirebase.apk"
internal const val FILE_SIZE = 58_000_000L

internal fun release(
    version: String? = "34.1.0",
    url: String? = "https://releases.example/",
    tvFile: String? = "animetv-noFirebase.apk",
) = AppUpdate.AppUpdates(
    updateVersion = null, updateRealVersion = version, updateUrl = url,
    mangaFile = "manga.apk", animeFile = "anime.apk", novelFile = "novel.apk", animetvFile = "animetv.apk", otakumanagerFile = null,
    mangaNoFirebaseFile = "manga-no.apk", animeNoFirebaseFile = "anime-no.apk", novelNoFirebaseFile = "novel-no.apk",
    animetvNoFirebaseFile = tvFile,
    mangaNoCloudFile = null, animeNoCloudFile = null, novelNoCloudFile = null, animetvNoCloudFile = null,
)

/** Answers every request with [status] and this many bytes. Null for a TV that is offline. */
internal fun site(status: HttpStatusCode?, size: Long? = FILE_SIZE, requests: MutableList<String> = mutableListOf()) = HttpClient(
    MockEngine {
        requests += "${it.method.value} ${it.url}"
        if (status == null) throw IOException("offline")
        respond("", status, if (size == null) headersOf() else headersOf(HttpHeaders.ContentLength, "$size"))
    }
)

/** The app's own look for an update, on a TV with 34.0.0. */
internal fun testUpdates(client: HttpClient = site(HttpStatusCode.OK), offer: () -> AppUpdate.AppUpdates? = { release() }) = AppUpdateRepository(
    AppUpdateCheck(),
    DataStoreHandling(),
    installedVersion = { "34.0.0-noFirebase" },
    fetch = { offer()?.forThisTv("34.0.0-noFirebase", { animetvNoFirebaseFile }, client) },
    client = client,
)

internal val TvFileInfo = Proxy.newProxyInstance(
    KmpGenericInfo::class.java.classLoader, arrayOf(KmpGenericInfo::class.java),
) { self, method, args ->
    val file: AppUpdate.AppUpdates.() -> String? = { animetvNoFirebaseFile }
    when (method.name) {
        "getApkString" -> file
        "equals" -> self === args[0]
        else -> error(method.name)
    }
} as KmpGenericInfo

/** Writes down what it is asked for. */
internal class TestDownloads : DownloadStateInterface {
    val calls = mutableListOf<String>()
    @Volatile var hasFile = false
    var onCancel = {}

    override val downloadList: Flow<List<DownloadAndInstallState>> = flowOf(emptyList())
    override fun cancelDownload(id: String) = error("unused")
    override fun install(url: String): Flow<DownloadAndInstallStatus> = error("unused")
    override fun downloadAndInstall(url: String) = error("unused")
    override fun downloadThenInstall(url: String) = error("unused")
    override fun downloadAndInstallAppUpdate(url: String, targetVersion: String) { calls += "download $url $targetVersion" }
    override fun installAppUpdate(url: String, targetVersion: String) { calls += "install $url $targetVersion" }
    override fun cancelAppUpdate(url: String) {
        calls += "cancel $url"
        onCancel()
    }
    override fun hasDownloadedFile(url: String): Boolean {
        check(Looper.myLooper() != Looper.getMainLooper()) { "It reads the file" }
        return hasFile
    }
}

internal val Changelog = """
# Changelog

## [Unreleased]

### Improvements

- Not out yet

## [34.1.0] - 2026-12-20

## Shared (all apps)

### All Platforms

#### New Features

- **Browse** replaces `Recent`
  - It also searches

### Desktop

#### New Features

- Windows can be tabs

## AnimeWorld

### Android TV

#### Bug Fixes

- Focus stays on its row

### Android

#### Improvements

- Faster downloads

## MangaWorld

### Android

#### New Features

- A page editor

## [34.0.0] - 2026-12-01

## Shared (all apps)

### All Platforms

#### Bug Fixes

- An old fix

## [33.0.0] - 2026-11-01

## Shared (all apps)

### Desktop

#### Bug Fixes

- Only on the desktop
""".trimIndent()

/** Never asks the network. */
internal fun testNotes(changelog: String? = Changelog, client: HttpClient = site(HttpStatusCode.NotFound)): ReleaseNotesRepository {
    val store = InMemoryReleaseNotesStore()
    if (changelog != null) runBlocking { store.write(SavedReleaseNotes(changelog, 1)) }
    return ReleaseNotesRepository(store, client)
}
