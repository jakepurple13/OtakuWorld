package com.programmersbox.animeworldtv.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.canStartAgain
import com.programmersbox.animeworldtv.extensions.isBuiltIn
import com.programmersbox.animeworldtv.setup.ExtensionInstall
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.InstallStatus
import com.programmersbox.animeworldtv.setup.SetupState
import com.programmersbox.animeworldtv.setup.isExample
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import org.koin.compose.koinInject

/**
 * How many extensions the user has, and how many are on their way. One of them can have many sources, and counts once.
 *
 * @param working those that run. Only they have something to watch.
 * @param untrusted those that wait for the user's trust
 * @param broken those that can't run on this TV
 * @param installing those that come by themselves
 * @param waiting those that don't go on before the user allows installs
 * @param coming those that the phone sends, before any of them is being installed
 * @param missing those of the phone that aren't here and don't come anymore
 */
internal data class ExtensionCounts(
    val working: Int,
    val untrusted: Int,
    val broken: Int,
    val installing: Int,
    val waiting: Int,
    val coming: Int,
    val missing: Int,
) {
    /** Whether there is something to watch, or will be without the user. */
    val isEnough get() = working + installing + coming > 0

    val workingText get() = "$working installed".takeIf { working > 0 }
    val untrustedText get() = "$untrusted ${if (untrusted == 1) "waits" else "wait"} for your OK".takeIf { untrusted > 0 }
    val brokenText get() = "$broken can't run on this TV".takeIf { broken > 0 }
    val waitingText get() = "$waiting ${if (waiting == 1) "waits" else "wait"} until you allow installs".takeIf { waiting > 0 }
}

/**
 * @param installs those that the user has started, by their links
 * @param fromPhone those of the last setup
 * @param setup the last one from a phone
 * @param isSkipped whether the user doesn't want the phone's extensions
 */
internal fun countExtensions(
    sources: List<KmpSourceInformation>,
    installs: Map<String, DownloadAndInstallStatus>,
    fromPhone: List<ExtensionInstall>,
    needsPermission: Boolean,
    setup: SetupState?,
    isSkipped: Boolean,
): ExtensionCounts {
    val extensions = sources.filter { !it.isExample && !isBuiltIn(it.packageName) }.groupBy { it.packageName.ifBlank { it.name } }.values
    val (working, others) = extensions.partition { it.any { source -> !source.apiService.notWorking && source.apiService !is KmpUntrustedApiService } }
    val untrusted = others.count { it.any { source -> (source.apiService as? KmpUntrustedApiService)?.canTrust == true } }
    val (running, waiting) = fromPhone.filter { it.isOpen }.partition { !needsPermission || it.status == InstallStatus.Installing }
    val packages = sources.mapTo(HashSet()) { it.packageName }
    return ExtensionCounts(
        working = working.size,
        untrusted = untrusted,
        broken = others.size - untrusted,
        installing = installs.values.count { !it.canStartAgain } + running.size,
        waiting = waiting.size,
        coming = setup?.takeIf { it.bringsExtensions && !isSkipped }?.extensions.orEmpty().size,
        missing = fromPhone.count { !it.isOpen && it.packageName !in packages },
    )
}

@Composable
internal fun rememberExtensionCounts(): ExtensionCounts {
    val sources by koinInject<SourceRepository>().sources.collectAsState(emptyList())
    val installs by koinInject<ExtensionInstalls>().states.collectAsState()
    val extensions = koinInject<ExtensionSetup>()
    val fromPhone by extensions.rows.collectAsState()
    val needsPermission by extensions.needsPermission.collectAsState()
    val isSkipped by extensions.isSkipped.collectAsState()
    val setup by koinInject<TvOnboarding>().setup.collectAsState()
    return countExtensions(sources, installs, fromPhone, needsPermission, setup, isSkipped)
}
