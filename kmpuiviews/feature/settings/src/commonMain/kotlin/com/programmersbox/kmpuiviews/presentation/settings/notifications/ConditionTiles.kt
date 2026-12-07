package com.programmersbox.kmpuiviews.presentation.settings.notifications

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.programmersbox.datastore.MediaCheckerNetworkType
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ns_battery
import otakuworld.kmpuiviews.generated.resources.ns_battery_off
import otakuworld.kmpuiviews.generated.resources.ns_battery_on
import otakuworld.kmpuiviews.generated.resources.ns_charging
import otakuworld.kmpuiviews.generated.resources.ns_charging_off
import otakuworld.kmpuiviews.generated.resources.ns_charging_on
import otakuworld.kmpuiviews.generated.resources.ns_network
import otakuworld.kmpuiviews.generated.resources.ns_network_any
import otakuworld.kmpuiviews.generated.resources.ns_network_mobile
import otakuworld.kmpuiviews.generated.resources.ns_network_wifi

@Composable
fun ConditionTiles(
    networkType: MediaCheckerNetworkType,
    requiresCharging: Boolean,
    requiresBatteryNotLow: Boolean,
    onNetwork: () -> Unit,
    onCharging: (Boolean) -> Unit,
    onBattery: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        ConditionTile(
            icon = Icons.Default.Wifi,
            title = stringResource(Res.string.ns_network),
            value = stringResource(
                when (networkType) {
                    MediaCheckerNetworkType.Connected -> Res.string.ns_network_any
                    MediaCheckerNetworkType.Unmetered -> Res.string.ns_network_wifi
                    MediaCheckerNetworkType.Metered -> Res.string.ns_network_mobile
                }
            ),
            on = networkType != MediaCheckerNetworkType.Connected,
            role = Role.Button,
            onClick = onNetwork,
            modifier = Modifier.weight(1f),
        )
        ConditionTile(
            icon = Icons.Default.BatteryChargingFull,
            title = stringResource(Res.string.ns_charging),
            value = stringResource(if (requiresCharging) Res.string.ns_charging_on else Res.string.ns_charging_off),
            on = requiresCharging,
            role = Role.Switch,
            onClick = { onCharging(!requiresCharging) },
            modifier = Modifier.weight(1f),
        )
        ConditionTile(
            icon = Icons.Default.Battery5Bar,
            title = stringResource(Res.string.ns_battery),
            value = stringResource(if (requiresBatteryNotLow) Res.string.ns_battery_on else Res.string.ns_battery_off),
            on = requiresBatteryNotLow,
            role = Role.Switch,
            onClick = { onBattery(!requiresBatteryNotLow) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ConditionTile(
    icon: ImageVector,
    title: String,
    value: String,
    on: Boolean,
    role: Role,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (on) 26.dp else 18.dp, MaterialTheme.motionScheme.fastSpatialSpec())
    val container by animateColorAsState(
        if (on) colors.tertiaryContainer else colors.surfaceContainerHighest,
        MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    val content by animateColorAsState(
        if (on) colors.onTertiaryContainer else colors.onSurfaceVariant,
        MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = content,
        modifier = modifier.semantics {
            this.role = role
            stateDescription = value
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
        ) {
            Icon(icon, contentDescription = null)
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.labelSmall)
        }
    }
}
