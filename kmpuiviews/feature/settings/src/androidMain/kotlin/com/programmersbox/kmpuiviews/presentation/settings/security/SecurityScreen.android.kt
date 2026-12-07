package com.programmersbox.kmpuiviews.presentation.settings.security

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.programmersbox.datastore.PlatformDataStoreHandling
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.SwitchSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.categorySetting
import com.programmersbox.kmpuiviews.utils.rememberBiometricPrompting
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.lock_biometric_summary
import otakuworld.kmpuiviews.generated.resources.lock_biometric_title
import otakuworld.kmpuiviews.generated.resources.lock_credential_summary
import otakuworld.kmpuiviews.generated.resources.lock_credential_title
import otakuworld.kmpuiviews.generated.resources.lock_not_set_up
import otakuworld.kmpuiviews.generated.resources.lock_off
import otakuworld.kmpuiviews.generated.resources.lock_on
import otakuworld.kmpuiviews.generated.resources.lock_ready
import otakuworld.kmpuiviews.generated.resources.lock_sub_biometric
import otakuworld.kmpuiviews.generated.resources.lock_sub_both
import otakuworld.kmpuiviews.generated.resources.lock_sub_credential
import otakuworld.kmpuiviews.generated.resources.lock_sub_off
import otakuworld.kmpuiviews.generated.resources.lock_unlock_with

@SuppressLint("MissingPermission")
@Composable
actual fun ColumnScope.BiometricSettings() {
    val platformDataStoreHandling: PlatformDataStoreHandling = koinInject()
    var useStrongSecurity by platformDataStoreHandling.useStrongSecurity.asState()
    var useDeviceCredentials by platformDataStoreHandling.useDeviceCredentials.asState()

    val context = LocalContext.current
    val biometricManager = remember(context) { BiometricManager.from(context) }
    val keyguardManager = remember(context) { context.getSystemService<KeyguardManager>() }
    val biometricPrompting = rememberBiometricPrompting()

    // Re-check readiness when returning from the system enroll screen.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val biometricStatus = remember(refresh) { biometricManager.canAuthenticate(BIOMETRIC_STRONG) }
    val strongReady = biometricStatus == BiometricManager.BIOMETRIC_SUCCESS
    val strongNeedsSetup = biometricStatus == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
    val credentialReady = remember(refresh) { keyguardManager?.isDeviceSecure == true }

    val enrollIntent = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BIOMETRIC_STRONG
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }
    val securityIntent = remember { Intent(Settings.ACTION_SECURITY_SETTINGS) }

    LockHero(lockSummary(useStrongSecurity, useDeviceCredentials))

    CategoryGroup {
        categorySetting { Text(stringResource(Res.string.lock_unlock_with)) }

        item {
            SwitchSetting(
                value = useStrongSecurity,
                updateValue = { useStrongSecurity = it },
                settingIcon = { Icon(Icons.Default.Fingerprint, null) },
                settingTitle = { Text(stringResource(Res.string.lock_biometric_title)) },
                summaryValue = {
                    MethodSummary(
                        summary = stringResource(Res.string.lock_biometric_summary),
                        ready = strongReady,
                        needsSetup = strongNeedsSetup,
                        onSetUp = {
                            runCatching { context.startActivity(enrollIntent) }
                                .onFailure { runCatching { context.startActivity(securityIntent) } }
                        }
                    )
                }
            )
        }

        item {
            SwitchSetting(
                value = useDeviceCredentials,
                updateValue = { useDeviceCredentials = it },
                settingIcon = { Icon(Icons.Default.Password, null) },
                settingTitle = { Text(stringResource(Res.string.lock_credential_title)) },
                summaryValue = {
                    MethodSummary(
                        summary = stringResource(Res.string.lock_credential_summary),
                        ready = credentialReady,
                        needsSetup = !credentialReady,
                        onSetUp = { runCatching { context.startActivity(securityIntent) } }
                    )
                }
            )
        }
    }

    TryLockCard { onResult ->
        biometricPrompting.authenticate(
            onAuthenticationSucceeded = { onResult(true) },
            onAuthenticationFailed = { onResult(false) },
            title = "Testing",
            subtitle = "Biometrics",
            negativeButtonText = "Cancel"
        )
    }
}

@Composable
private fun LockHero(summary: LockSummary) {
    val on = summary != LockSummary.Off
    val corner by animateDpAsState(
        if (on) 36.dp else 52.dp,
        MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "orbCorner"
    )
    val container by animateColorAsState(
        if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "orbColor"
    )
    val content by animateColorAsState(
        if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "orbContent"
    )

    ElevatedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 22.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .size(104.dp)
                    .clip(RoundedCornerShape(corner))
                    .background(container)
            ) {
                Icon(
                    if (on) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(52.dp)
                )
            }
            Text(
                stringResource(if (on) Res.string.lock_on else Res.string.lock_off),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                stringResource(
                    when (summary) {
                        LockSummary.Off -> Res.string.lock_sub_off
                        LockSummary.Biometric -> Res.string.lock_sub_biometric
                        LockSummary.Credential -> Res.string.lock_sub_credential
                        LockSummary.Both -> Res.string.lock_sub_both
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Shows a "Ready" pill, a "Set up" link when [needsSetup], or nothing (e.g. no hardware). */
@Composable
private fun MethodSummary(
    summary: String,
    ready: Boolean,
    needsSetup: Boolean,
    onSetUp: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(summary)
        when {
            ready -> StatusPill(
                icon = Icons.Default.Check,
                text = stringResource(Res.string.lock_ready),
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer
            )

            needsSetup -> StatusPill(
                icon = Icons.Default.Error,
                text = stringResource(Res.string.lock_not_set_up),
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.clickable(onClick = onSetUp)
            )
        }
    }
}

@Composable
private fun StatusPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Icon(icon, null, tint = content, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = content)
    }
}
