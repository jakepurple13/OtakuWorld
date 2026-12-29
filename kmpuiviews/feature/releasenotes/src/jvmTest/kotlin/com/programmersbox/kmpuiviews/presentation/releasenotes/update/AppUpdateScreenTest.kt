package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogText
import com.programmersbox.kmpuiviews.utils.InstallPermission
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppUpdateScreenTest {

    private val entry = ChangelogEntry(
        body = ChangelogText(text = "Something new", nested = emptyList(), prs = emptyList()),
        app = ChangelogApp.Shared,
        platform = ChangelogPlatform.All,
        kind = ChangeKind.New,
    )

    private fun notes(vararg names: String) = names.map { UpdateNotesVersion(it, null, listOf(ChangeKind.New to listOf(entry))) }

    private fun state(
        phase: UpdatePhase = UpdatePhase.Idle,
        notes: List<UpdateNotesVersion> = notes("2.0.0"),
        offered: String? = "2.0.0",
    ) = AppUpdateUiState(
        installedVersion = "1.0.0",
        offeredVersion = offered,
        releaseDate = null,
        sizeBytes = 29_779_558,
        isChecking = false,
        lastCheckedMillis = null,
        skipped = false,
        notes = notes,
        notesAvailable = notes.isNotEmpty(),
        phase = phase,
    )

    private val noActions = AppUpdateActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        state: AppUpdateUiState,
        actions: AppUpdateActions = noActions,
        installGranted: Boolean = true,
        freeBytes: Long = 500_000_000L,
        features: PlatformFeatures = EveryPlatformFeature,
    ) = setContent {
        MaterialTheme {
            CompositionLocalProvider(LocalNavHostPadding provides PaddingValues()) {
                AppUpdateContent(
                    state = state,
                    installPermission = InstallPermission(installGranted) {},
                    alertsPermission = AlertsPermission(true) {},
                    freeBytes = freeBytes,
                    actions = actions,
                    features = features,
                )
            }
        }
    }

    @Test
    fun upToDateShowsMessageAndNoDownload() = runComposeUiTest {
        show(state(UpdatePhase.UpToDate, notes = emptyList(), offered = null))
        onNodeWithText("You're up to date").assertExists()
        onNodeWithText("Download and install", substring = true).assertDoesNotExist()
    }

    @Test
    fun idleShowsDownloadWithSize() = runComposeUiTest {
        show(state())
        onNodeWithText("Download and install · 28.4 MB").assertExists()
    }

    @Test
    fun cancelledOffersInstallAgain() = runComposeUiTest {
        show(state(UpdatePhase.Cancelled))
        onNodeWithText("Install · already downloaded").assertExists()
    }

    @Test
    fun severalVersionsShowBehindChip() = runComposeUiTest {
        show(state(notes = notes("2.0.0", "1.5.0", "1.2.0")))
        onNodeWithText("3 releases behind").assertExists()
    }

    @Test
    fun checkFailedShowsRetry() = runComposeUiTest {
        var checks = 0
        show(
            state(UpdatePhase.CheckFailed, notes = emptyList(), offered = null),
            noActions.copy(onCheck = { checks++ }),
        )
        onNodeWithText("Couldn't check for updates").assertExists()
        onNodeWithText("Retry").performClick()
        assertEquals(1, checks)
    }

    @Test
    fun permissionRequiredHighlightsRowAndButton() = runComposeUiTest {
        show(state(UpdatePhase.PermissionRequired), installGranted = false)
        onNodeWithText("Allow installs to finish").assertExists()
        onNodeWithText("Needed to finish. Opens Android settings, then comes back.").assertExists()
    }

    @Test
    fun storageLowShowsWarning() = runComposeUiTest {
        show(state(), freeBytes = 1_000_000L)
        onNodeWithText("Not enough space.", substring = true).assertExists()
    }

    @Test
    fun downloadingShowsMegabytes() = runComposeUiTest {
        show(state(UpdatePhase.Downloading(0.5f)))
        onNodeWithText("14.2 MB / 28.4 MB").assertExists()
        onNodeWithText("Downloading… 50%").assertExists()
    }

    @Test
    fun withoutSelfUpdateTheReleasePageIsOffered() = runComposeUiTest {
        var opened = 0
        show(state(), noActions.copy(onOpenGithub = { opened++ }), features = NoPlatformFeature)

        onNodeWithText("Download and install", substring = true).assertDoesNotExist()
        onNodeWithText("Before installing").assertDoesNotExist()
        onNodeWithText("28.4 MB").assertDoesNotExist()
        onNodeWithText("Open release page").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun withSelfUpdateTheReleasePageButtonIsNotShown() = runComposeUiTest {
        show(state())
        onNodeWithText("Before installing").assertExists()
        onNodeWithText("Open release page").assertDoesNotExist()
    }
}
