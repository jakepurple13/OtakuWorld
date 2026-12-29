package com.programmersbox.animeworldtv.about

import android.content.Context
import androidx.core.content.edit
import com.programmersbox.kmpuiviews.appVersion
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.domain.isCachedApkUsable
import com.programmersbox.kmpuiviews.repository.DownloadStateRepository
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import io.ktor.client.HttpClient
import io.ktor.client.request.head
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import java.io.File
import kotlin.time.Duration.Companion.minutes

/**
 * This release, if it has a [file] for the TV: a release can be without one, or name one that isn't there. Without its
 * version if not, which the app takes for nothing new. Null if that couldn't be found out.
 */
internal suspend fun AppUpdate.AppUpdates.forThisTv(
    installed: String,
    file: AppUpdate.AppUpdates.() -> String?,
    client: HttpClient,
): AppUpdate.AppUpdates? {
    if (!AppUpdate.checkForUpdate(installed, updateRealVersion.orEmpty())) return this
    val nothingNew = copy(updateRealVersion = null)
    if (updateUrl.isNullOrBlank() || file().isNullOrBlank()) return nothingNew
    // Not with apkSize, which also gives the size of the page that says "not found", and nothing when the TV is offline
    val response = try {
        client.head(downloadUrl(file))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        return null
    }
    return when {
        response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.Gone -> nothingNew
        !response.status.isSuccess() -> null
        (response.contentLength() ?: 0) <= 0 -> nothingNew
        else -> this
    }
}

/**
 * Whether the user wants the update, but has to allow installs first. Stored, because Android can end the app when that is
 * allowed.
 */
class WantedUpdate(context: Context) {
    private val stored = context.getSharedPreferences("update", Context.MODE_PRIVATE)

    var isWanted: Boolean
        get() = stored.getBoolean("wanted", false)
        // Written at once, for the same reason
        set(value) = stored.edit(commit = true) { putBoolean("wanted", value) }
}

/**
 * Leaves the update of this app for later when [mayUpdate] says no: Android would ask over a video, or end it. The file stays,
 * and the page of the update offers to install it.
 */
class TvInstaller(
    private val context: Context,
    engine: PackageInstallEngine,
    status: InstallStatusRepository,
    private val mayUpdate: () -> Boolean,
) : DownloadAndInstaller(context, engine, status) {
    // The setup and the Extensions page stop waiting on their own, a bit earlier
    override val unansweredAfter = 10.minutes

    override fun mayInstall(file: File): Boolean =
        mayUpdate() || context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName?.let(context::isThisApp) != true
}

/** Also for a debug build of it, which has a part more in its name than the release that it is offered. */
private fun Context.isThisApp(name: String) = "$packageName.".startsWith("$name.")

/** Whether [file] is a newer version of this app, which waits until Android may install it. */
internal fun Context.isWaitingUpdate(file: File): Boolean {
    val update = packageManager.getPackageArchiveInfo(file.path, 0) ?: return false
    return isThisApp(update.packageName) && isCachedApkUsable(update.versionName, appVersion)
}

/** Counts a file that waits for its install only for the version that is offered. A newer one can have come out since. */
class TvDownloads(
    context: Context,
    installer: DownloadAndInstaller,
    statuses: AppUpdateStatusStore,
    private val updates: AppUpdateRepository,
) : DownloadStateRepository(context, installer, statuses) {
    override fun isUsable(archiveVersion: String?): Boolean =
        super.isUsable(archiveVersion) &&
            !AppUpdate.checkForUpdate(archiveVersion.orEmpty(), updates.offered.value?.updateRealVersion.orEmpty())
}
