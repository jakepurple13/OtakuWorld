package com.programmersbox.kmpuiviews.blurkind

import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeMaterialCatalog
import com.programmersbox.kmpuiviews.presentation.components.blurkind.TintSource
import kotlin.test.Test
import kotlin.test.assertEquals

class HazeMaterialCatalogTest {
    @Test
    fun unknownMaterialFallsBackToM3() {
        assertEquals("M3", HazeMaterialCatalog.byId("Nope.Gone").id)
        assertEquals("M3", HazeMaterialCatalog.familyOf("Nope.Gone").id)
    }

    @Test
    fun catalogMatchesSpec() {
        assertEquals(listOf("M3", "Haze", "Cupertino", "Fluent"), HazeMaterialCatalog.families.map { it.id })
        assertEquals(listOf(0.35f, 0.6f, 0.73f, 0.83f, 0.92f), HazeMaterialCatalog.families[1].materials.map { it.tint })
        assertEquals(listOf(0.44f, 0.7f, 0.82f, 0.97f), HazeMaterialCatalog.families[2].materials.map { it.tint })
        assertEquals("Haze.Regular", HazeMaterialCatalog.families[1].defaultId)
        assertEquals("Fluent.Acrylic", HazeMaterialCatalog.families[3].defaultId)
        assertEquals(TintSource.Accent, HazeMaterialCatalog.byId("Fluent.AccentAcrylic").tintSource)
    }

    @Test
    fun everyDefaultIdBelongsToItsFamily() {
        HazeMaterialCatalog.families.forEach { f ->
            assertEquals(f.id, HazeMaterialCatalog.familyOf(f.defaultId).id)
        }
    }
}
