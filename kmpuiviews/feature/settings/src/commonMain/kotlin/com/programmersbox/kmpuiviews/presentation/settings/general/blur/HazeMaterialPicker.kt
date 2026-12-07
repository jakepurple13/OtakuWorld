package com.programmersbox.kmpuiviews.presentation.settings.general.blur

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeMaterial
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeMaterialCatalog
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeMaterialFamily
import kotlin.math.roundToInt

internal fun materialHelp(family: HazeMaterialFamily, material: HazeMaterial, edited: Boolean): String {
    val base = if (family.id == "M3") {
        family.blurb
    } else {
        val noise = (material.noise * 100).roundToInt()
        val noisePart = if (noise != 15) ", $noise% noise" else ""
        "${material.blurRadius.roundToInt()} dp blur, ${(material.tint * 100).roundToInt()}% tint$noisePart."
    }
    return if (edited) "$base Edited in More options." else base
}

@Composable
fun HazeMaterialPicker(
    materialId: String,
    edited: Boolean,
    onSelect: (String) -> Unit,
) {
    val material = HazeMaterialCatalog.byId(materialId)
    val family = HazeMaterialCatalog.familyOf(material.id)
    val families = HazeMaterialCatalog.families

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            families.forEachIndexed { index, f ->
                SegmentedButton(
                    selected = f.id == family.id,
                    onClick = { if (f.id != family.id) onSelect(f.defaultId) },
                    shape = SegmentedButtonDefaults.itemShape(index, families.size),
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    Text(
                        f.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        AnimatedVisibility(family.materials.size > 1) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                family.materials.forEach { m ->
                    FilterChip(
                        selected = m.id == material.id,
                        onClick = { onSelect(m.id) },
                        label = { Text(m.name) },
                    )
                }
            }
        }
        Text(
            materialHelp(family, material, edited),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            material.api,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
