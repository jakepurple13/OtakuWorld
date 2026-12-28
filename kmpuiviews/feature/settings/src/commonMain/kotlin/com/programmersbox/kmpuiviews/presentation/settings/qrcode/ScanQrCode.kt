package com.programmersbox.kmpuiviews.presentation.settings.qrcode

import androidx.compose.animation.AnimatedContent
import com.programmersbox.telemetry.events.OpenedFrom
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpuiviews.painterLogo
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.ExtraQrCode
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.kmpuiviews.utils.composables.imageloaders.ImageLoaderChoice
import com.programmersbox.kmpuiviews.utils.dispatchIo
import com.programmersbox.sharedcomponents.qrcode.CameraView
import com.programmersbox.sharedcomponents.qrcode.QrCamera
import com.programmersbox.sharedcomponents.qrcode.ScanQrCode
import com.programmersbox.sharedcomponents.qrcode.qrDockTransform
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import com.programmersbox.kmpuiviews.presentation.components.LoadingDialog
import com.programmersbox.kmpuiviews.presentation.components.QrCodeInfo

private enum class QrDockAction { None, Open, SaveForLater }

@Composable
fun ScanQrCode() = ScanQrCode { onScan, torch, unavailable, overlay, modifier ->
    CameraView(onScan, torch, unavailable, overlay, modifier)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ScanQrCode(camera: QrCamera) {
    val extraCode = getKoin().getOrNull<ExtraQrCode>()
    val navController = LocalNavActions.current
    val dao: ItemDao = koinInject()
    val info = LocalSourcesRepository.current
    val scope = rememberCoroutineScope()
    var showLoadingDialog by remember { mutableStateOf(false) }

    LoadingDialog(
        showLoadingDialog = showLoadingDialog,
        onDismissRequest = { showLoadingDialog = false }
    )

    ScanQrCode<QrCodeInfo>(
        onRemove = { navController.remove(Screen.ScanQrCodeScreen) },
        hint = extraCode?.hint ?: "Point at a shared QR code",
        invalidCodeText = "Not an OtakuWorld QR code. Scan one from a Details share.",
        openOther = { text ->
            val accepted = extraCode?.accepts(text) == true
            if (accepted) {
                navController.remove(Screen.ScanQrCodeScreen)
                extraCode.open(text, navController)
            }
            accepted
        },
        camera = camera,
        dockContent = { qrCodeInfo, scanAgain ->
            val sourceInstalled = qrCodeInfo
                ?.apiService
                ?.let { info.toSourceByApiServiceName(it) } != null

            AnimatedContent(
                targetState = qrCodeInfo,
                transitionSpec = { qrDockTransform() },
                contentKey = { it?.url },
            ) { target ->
                QrScanResultRow(
                    info = target,
                    sourceInstalled = target == null || sourceInstalled,
                )
            }

            AnimatedContent(
                targetState = when {
                    qrCodeInfo == null -> QrDockAction.None
                    sourceInstalled -> QrDockAction.Open
                    else -> QrDockAction.SaveForLater
                },
                transitionSpec = { qrDockTransform() },
            ) { action ->
                if (action == QrDockAction.None) {
                    Button(
                        onClick = {},
                        enabled = false,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Open") }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = scanAgain,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f)
                        ) { Text("Scan again") }

                        if (action == QrDockAction.Open) {
                            Button(
                                onClick = {
                                    val qr = qrCodeInfo ?: return@Button
                                    scope.launch {
                                        info.toSourceByApiServiceName(qr.apiService)
                                            ?.apiService
                                            ?.getSourceByUrlFlow(qr.url)
                                            ?.dispatchIo()
                                            ?.onStart { showLoadingDialog = true }
                                            ?.catch { showLoadingDialog = false }
                                            ?.onEach { m ->
                                                showLoadingDialog = false
                                                navController.remove(Screen.ScanQrCodeScreen)
                                                navController.details(m, OpenedFrom.DEEP_LINK)
                                            }
                                            ?.collect()
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f)
                            ) { Text("Open") }
                        } else {
                            Button(
                                onClick = {
                                    val qr = qrCodeInfo ?: return@Button
                                    scope.launch {
                                        dao.insertNotification(
                                            NotificationItem(
                                                id = qr.toString().hashCode(),
                                                url = qr.url,
                                                summaryText = "Waiting for source",
                                                notiTitle = qr.title,
                                                imageUrl = qr.imageUrl,
                                                source = qr.apiService,
                                                contentTitle = qr.title
                                            )
                                        )
                                    }.invokeOnCompletion { navController.remove(Screen.ScanQrCodeScreen) }
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f)
                            ) { Text("Save for later") }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun QrScanResultRow(
    info: QrCodeInfo?,
    sourceInstalled: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        val coverModifier = Modifier
            .size(44.dp, 66.dp)
            .clip(MaterialTheme.shapes.small)

        if (info == null) {
            Box(coverModifier.background(MaterialTheme.colorScheme.surfaceContainer))
            Column {
                Text(
                    "Nothing scanned yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "The title shows up here",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ImageLoaderChoice(
                imageUrl = info.imageUrl,
                name = info.title,
                placeHolder = { painterLogo() },
                modifier = coverModifier
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(
                    color = if (sourceInstalled) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = if (sourceInstalled) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = MaterialTheme.shapes.extraSmall,
                ) {
                    Text(
                        if (sourceInstalled) info.apiService else "${info.apiService} · not installed",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Text(
                    info.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    info.url,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
