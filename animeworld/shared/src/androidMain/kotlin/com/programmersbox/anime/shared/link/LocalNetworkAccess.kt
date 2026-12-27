package com.programmersbox.anime.shared.link

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Android 17 keeps apps off the local network until the user allows it. */
fun mayUseLocalNetwork(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
    context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

/** @param ask shows Android's question, or the app's settings once that isn't possible anymore */
class LocalNetworkAccess internal constructor(val isAllowed: Boolean, val ask: () -> Unit)

/** Looks again on every resume. */
@Composable
fun rememberLocalNetworkAccess(): LocalNetworkAccess {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isAllowed by remember { mutableStateOf(mayUseLocalNetwork(context)) }
    LifecycleResumeEffect(Unit) {
        isAllowed = mayUseLocalNetwork(context)
        onPauseOrDispose {}
    }

    // True after a first refusal, false before it and after the last one
    fun wasRefusedOnce() = activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK) == true
    var wasRefusedOnce by remember { mutableStateOf(false) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        isAllowed = allowed
        // Android didn't ask. After the refusal that was the last one, the settings wait for the next press.
        if (!allowed && !wasRefusedOnce && !wasRefusedOnce()) context.openAppSettings()
    }
    return LocalNetworkAccess(isAllowed) {
        wasRefusedOnce = wasRefusedOnce()
        question.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
}

private fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    } catch (e: ActivityNotFoundException) {
        Log.w("LocalNetworkAccess", "No page for the app's settings", e)
    }
}
