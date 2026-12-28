package com.programmersbox.animeworldtv.extensions

import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus

internal class FakeSource(name: String) : KmpApiService {
    override val baseUrl = "https://$name.example"
    override val serviceName = name
}

internal class UntrustedSource(name: String, override val reason: String, override val canTrust: Boolean) :
    KmpUntrustedApiService, KmpApiService by FakeSource(name) {
    override val notWorking = true
    override suspend fun trust() = error("Only the view model may call this")
}

internal fun remote(name: String, version: String = "1", link: String = "https://repo.example/$name.apk") =
    KmpRemoteSources(name, "package.$name", version, "", link, emptyList(), lang = "en")

internal fun remoteItem(
    name: String,
    state: RemoteItemState = RemoteItemState.NotInstalled,
    catalog: String = "Aniyomi",
    remote: KmpRemoteSources = remote(name),
) = RemoteItem(remote, catalog, state)

internal fun installedItem(
    name: String,
    update: KmpRemoteSources? = null,
    installing: DownloadAndInstallStatus? = null,
    packageName: String = "package.$name",
    source: KmpApiService = FakeSource(name),
) = InstalledItem(KmpSourceInformation(source, name, null, packageName), "1", update, installing)
