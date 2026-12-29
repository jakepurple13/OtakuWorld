package com.programmersbox.kmpuiviews.presentation.settings.extensions

import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import kotlin.coroutines.cancellation.CancellationException

sealed interface RemoteItemState {
    data object NotInstalled : RemoteItemState
    data class Installed(val installed: KmpSourceInformation) : RemoteItemState
    data class UpdateAvailable(val installed: KmpSourceInformation, val installedVersion: String) : RemoteItemState
    data class Installing(val status: DownloadAndInstallStatus) : RemoteItemState
}

data class RemoteItem(
    val remote: KmpRemoteSources,
    val catalog: String,
    val state: RemoteItemState,
) {
    val key: String get() = "$catalog/${remote.packageName}"
}

data class InstalledItem(
    val info: KmpSourceInformation,
    val version: String,
    /** Remote entry with a newer version, or null when up to date or unmatched. */
    val update: KmpRemoteSources?,
    /** Active or failed download for [update], if any. */
    val installing: DownloadAndInstallStatus?,
) {
    val untrusted: KmpUntrustedApiService? get() = info.apiService as? KmpUntrustedApiService
}

enum class InstalledFilter { None, Updates, Untrusted }

/** Tapping the active filter (or [InstalledFilter.None]) clears it. */
fun InstalledFilter.toggle(tapped: InstalledFilter): InstalledFilter = if (tapped == this) InstalledFilter.None else tapped

data class InstalledSummary(val installed: Int, val updates: Int, val untrusted: Int)

sealed interface CatalogUi {
    data object Loading : CatalogUi
    data class Error(val message: String?) : CatalogUi
    data class Loaded(val items: List<RemoteItem>) : CatalogUi
}

sealed interface ImportState {
    data object Idle : ImportState
    data object Checking : ImportState
    data class ConfirmReplace(val installed: List<ScriptVersion>, val new: ScriptVersion) : ImportState
}

data class ScriptVersion(val name: String, val version: String) {
    override fun toString() = "$name $version"
}

internal data class PickedExtension(val script: PlatformFile, val manifest: PlatformFile?)

/** Null unless these are exactly one script and at most one manifest. */
internal fun List<PlatformFile>.asPickedExtension(): PickedExtension? {
    val (manifests, others) = partition { it.name.endsWith(".manifest.json", ignoreCase = true) }
    val script = others.singleOrNull() ?: return null
    val isScript = script.name.substringAfterLast('.', "").lowercase() in setOf("js", "ts")
    return PickedExtension(script, manifests.firstOrNull()).takeIf { isScript && manifests.size <= 1 }
}

private const val JS_PACKAGE_PREFIX = "js."

/** The id of a JS or TS extension, or null for every other kind of source. */
internal val KmpSourceInformation.jsExtensionId: String?
    get() = packageName.takeIf { it.startsWith(JS_PACKAGE_PREFIX) }?.removePrefix(JS_PACKAGE_PREFIX)

/**
 * Package name first; falls back to the legacy rule of a shared source base URL. Blank keys never match.
 * With [catalogName], installed sources owned by a different catalog never match, and the base-URL fallback is skipped for
 * sources owned by a native catalog (two catalogs can ship a source for the same site).
 */
fun KmpRemoteSources.findInstalled(installed: List<KmpSourceInformation>, catalogName: String? = null): KmpSourceInformation? {
    val candidates = if (catalogName == null) installed else installed.filter { it.catalog == null || it.catalog?.name == catalogName }
    return candidates.find { packageName.isNotBlank() && it.packageName == packageName }
        ?: candidates.find { i ->
            i.catalog !is KmpExternalCustomApiServicesCatalog &&
                    i.apiService.baseUrl.isNotBlank() && sources.any { it.baseUrl == i.apiService.baseUrl }
        }
}

/** Same rule as [findInstalled], applied to this installed source's catalog. */
fun KmpSourceInformation.findRemote(remotes: List<KmpRemoteSources>, catalogName: String? = null): KmpRemoteSources? {
    if (catalogName != null && catalog != null && catalog?.name != catalogName) return null
    return remotes.find { packageName.isNotBlank() && it.packageName == packageName }
        ?: remotes.find { r ->
            catalog !is KmpExternalCustomApiServicesCatalog &&
                    apiService.baseUrl.isNotBlank() && r.sources.any { it.baseUrl == apiService.baseUrl }
        }
}

/** Latest download entry for [url], unless it already finished or was cancelled. Errors stay visible. */
fun List<DownloadAndInstallState>.statusFor(url: String): DownloadAndInstallStatus? =
    if (url.isBlank()) {
        null
    } else {
        lastOrNull { it.url == url }
            ?.status
            ?.takeUnless { it == DownloadAndInstallStatus.Installed || it == DownloadAndInstallStatus.Cancelled }
    }

/** Shown for a requested download whose job is still queued (queued jobs report no url). */
private val Queued = DownloadAndInstallStatus.Downloading(0f)

private fun DownloadAndInstallStatus.isTerminal() =
    this == DownloadAndInstallStatus.Installed || this == DownloadAndInstallStatus.Cancelled ||
        this == DownloadAndInstallStatus.PermissionRequired || this is DownloadAndInstallStatus.Error

/** Whether nothing is under way, so that an install can be started. */
internal fun DownloadAndInstallStatus?.canStart() =
    this == null || this == DownloadAndInstallStatus.PermissionRequired || this is DownloadAndInstallStatus.Error

/** Links that wait for the permission to install apps. Their jobs end, so this keeps them until something new is reported. */
fun refusedAfter(refused: Set<String>, downloads: List<DownloadAndInstallState>): Set<String> =
    (refused + downloads.map { it.url }).filter { url ->
        when (downloads.statusFor(url)) {
            DownloadAndInstallStatus.PermissionRequired -> true
            null -> url in refused
            else -> false
        }
    }.toSet()

/** Requested download links that have not yet reached a terminal status in [downloads]. */
fun pendingAfter(requested: Set<String>, downloads: List<DownloadAndInstallState>): Set<String> =
    requested.filterNot { url -> downloads.lastOrNull { it.url == url }?.status?.isTerminal() == true }.toSet()

fun resolveState(
    remote: KmpRemoteSources,
    installed: List<KmpSourceInformation>,
    versionOf: (KmpSourceInformation) -> String,
    downloads: List<DownloadAndInstallState>,
    requested: Set<String> = emptySet(),
    catalogName: String? = null,
): RemoteItemState {
    downloads.statusFor(remote.downloadLink)?.let { return RemoteItemState.Installing(it) }
    val queued = remote.downloadLink in requested
    val match = remote.findInstalled(installed, catalogName)
        ?: return if (queued) RemoteItemState.Installing(Queued) else RemoteItemState.NotInstalled
    val version = versionOf(match)
    return when {
        !AppUpdate.checkForUpdate(version, remote.version) -> RemoteItemState.Installed(match)
        queued -> RemoteItemState.Installing(Queued)
        else -> RemoteItemState.UpdateAvailable(match, version)
    }
}

fun installedItems(
    installed: List<KmpSourceInformation>,
    remotes: List<KmpRemoteSources>,
    versionOf: (KmpSourceInformation) -> String,
    downloads: List<DownloadAndInstallState>,
    requested: Set<String> = emptySet(),
): List<InstalledItem> = installed
    .distinctBy { it.packageName.ifBlank { it.name } }
    .map { info ->
        val version = versionOf(info)
        val update = info.findRemote(remotes)?.takeIf { AppUpdate.checkForUpdate(version, it.version) }
        val installing = update?.let { downloads.statusFor(it.downloadLink) ?: Queued.takeIf { _ -> it.downloadLink in requested } }
        InstalledItem(info, version, update, installing)
    }

fun List<InstalledItem>.summary() = InstalledSummary(
    installed = size,
    updates = count { it.update != null },
    untrusted = count { it.untrusted != null },
)

fun List<InstalledItem>.filteredBy(filter: InstalledFilter): List<InstalledItem> = when (filter) {
    InstalledFilter.None -> this
    InstalledFilter.Updates -> filter { it.update != null }
    InstalledFilter.Untrusted -> filter { it.untrusted != null }
}

fun List<InstalledItem>.byCatalog(): Map<String?, List<InstalledItem>> = groupBy { it.info.catalog?.name }

/** Download links for every pending update not already downloading/installing; failed ones are retried. */
fun List<InstalledItem>.updateLinks(): List<String> = updateRemotes().map { it.downloadLink }

/** Same selection as [updateLinks], but the remote entries themselves. */
fun List<InstalledItem>.updateRemotes(): List<KmpRemoteSources> =
    filter { it.installing.canStart() }.mapNotNull { it.update }

/**
 * Offers [remote] to each catalog in turn; the first that installs it itself wins. False means fall back to the APK installer.
 * A catalog that throws still counts as the owner (its link is not an APK), so the failure is logged, sent to [onFailure]
 * and no fallback happens.
 */
suspend fun installViaCatalogs(
    catalogs: List<KmpExternalCustomApiServicesCatalog>,
    remote: KmpRemoteSources,
    onFailure: (Exception) -> Unit = {},
): Boolean =
    catalogs.any {
        try {
            it.install(remote)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            onFailure(e)
            true
        }
    }

/**
 * Runs [installViaCatalogs] for every remote in order; ones no catalog claims go to [fallback].
 * True if any was claimed, so the caller reloads sources once.
 */
suspend fun installAllViaCatalogs(
    catalogs: List<KmpExternalCustomApiServicesCatalog>,
    remotes: List<KmpRemoteSources>,
    onFailure: (KmpRemoteSources, Exception) -> Unit = { _, _ -> },
    fallback: (KmpRemoteSources) -> Unit,
): Boolean = remotes
    .map { remote ->
        installViaCatalogs(catalogs, remote) { onFailure(remote, it) }.also { claimed -> if (!claimed) fallback(remote) }
    }
    .any { it }

/** Runs [block], logging an exception instead of letting it crash the caller; cancellation still propagates. */
suspend fun logFailures(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

/** A catalog group can only be uninstalled as a unit when it is one APK (e.g. a bridge). */
fun List<KmpSourceInformation>.canUninstallAll(): Boolean = map { it.packageName }.distinct().size == 1

fun catalogUi(
    states: Map<String, RemoteState>,
    installed: List<KmpSourceInformation>,
    versionOf: (KmpSourceInformation) -> String,
    downloads: List<DownloadAndInstallState>,
    requested: Set<String> = emptySet(),
): Map<String, CatalogUi> = states.mapValues { (name, state) ->
    when (state) {
        is RemoteViewState -> CatalogUi.Loaded(
            state.sources
                .newestPerPackage()
                .map { RemoteItem(it, name, resolveState(it, installed, versionOf, downloads, requested, name)) }
                .shelfOrder()
        )

        is RemoteErrorState -> CatalogUi.Error(state.message)
        RemoteLoadingState -> CatalogUi.Loading
    }
}

/** A catalog can merge several repos that ship the same package; keep one entry (the newest) per package. */
private fun List<KmpRemoteSources>.newestPerPackage(): List<KmpRemoteSources> =
    groupBy { it.packageName.ifBlank { it.downloadLink } }
        .values
        .map { same -> same.reduce { best, next -> if (AppUpdate.checkForUpdate(best.version, next.version)) next else best } }

private fun RemoteItemState.rank() = when (this) {
    is RemoteItemState.UpdateAvailable -> 0
    is RemoteItemState.Installing -> 1
    RemoteItemState.NotInstalled -> 2
    is RemoteItemState.Installed -> 3
}

fun List<RemoteItem>.shelfOrder(): List<RemoteItem> =
    sortedWith(compareBy<RemoteItem> { it.state.rank() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.remote.name })

fun List<RemoteItem>.search(query: String): List<RemoteItem> {
    val q = query.trim()
    return if (q.isEmpty()) this else filter { it.remote.name.contains(q, ignoreCase = true) }
}

/** Distinct non-blank languages, "all" first. */
fun List<RemoteItem>.languages(): List<String> =
    map { it.remote.lang }.filter { it.isNotBlank() }.distinct().sortedWith(compareBy<String> { it != "all" }.thenBy { it })

fun List<RemoteItem>.filterCatalog(lang: String?, hideNsfw: Boolean): List<RemoteItem> =
    filter { (lang == null || it.remote.lang == lang) && !(hideNsfw && it.remote.nsfw) }

fun displayLang(lang: String): String = if (lang == "all") "Multi" else lang
