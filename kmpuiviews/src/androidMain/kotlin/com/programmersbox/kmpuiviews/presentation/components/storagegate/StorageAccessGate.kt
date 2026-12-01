package com.programmersbox.kmpuiviews.presentation.components.storagegate

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import org.koin.compose.koinInject

@Composable
fun StorageAccessGate(
    kind: MediaKind,
    copy: StorageGateCopy,
    frameStyle: FrameStyle,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    topBar: (@Composable () -> Unit)? = null,
    onAccessOpen: () -> Unit = {},
    content: @Composable StorageGateScope.() -> Unit,
) {
    val context = LocalContext.current
    val perms = remember(kind) { storagePermissionSet(kind, Build.VERSION.SDK_INT) }

    fun resolve(previous: StorageAccess, fromRequest: Boolean): StorageAccess {
        val activity = context.findActivity()
        return nextStorageAccess(
            previous = previous,
            fullGranted = perms.full.all { context.isGranted(it) },
            partialGranted = perms.partial?.let { context.isGranted(it) } == true,
            showRationale = activity != null && perms.full.any {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            },
            fromRequest = fromRequest,
        )
    }

    var access by remember(perms) { mutableStateOf(resolve(StorageAccess.Checking, fromRequest = false)) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = resolve(access, fromRequest = true)
    }

    LifecycleResumeEffect(perms) {
        access = resolve(access, fromRequest = false)
        onPauseOrDispose { }
    }

    LaunchedEffect(access.isOpen) { if (access.isOpen) onAccessOpen() }

    val showNavBar = koinInject<ChangingSettingsRepository>().showNavBar
    // Only touch the bar when this gate hid it, so a granted screen never overrides another screen's choice.
    var hiddenByGate by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (hiddenByGate) showNavBar.tryEmit(true) } }

    StorageGate(
        access = access,
        copy = copy.copy(settingsGroup = settingsGroupLabel(Build.VERSION.SDK_INT)),
        frameStyle = frameStyle,
        onPrimary = {
            when (access) {
                StorageAccess.Blocked -> context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.fromParts("package", context.packageName, null))
                )

                StorageAccess.Ask, StorageAccess.Denied -> launcher.launch(perms.request.toTypedArray())
                else -> Unit
            }
        },
        onRequestFullAccess = { launcher.launch(perms.request.toTypedArray()) },
        modifier = modifier,
        contentPadding = contentPadding,
        topBar = topBar,
        onLockedChange = { locked ->
            if (locked) {
                hiddenByGate = true
                showNavBar.tryEmit(false)
            } else if (hiddenByGate) {
                hiddenByGate = false
                showNavBar.tryEmit(true)
            }
        },
        content = content,
    )
}

private fun Context.isGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
