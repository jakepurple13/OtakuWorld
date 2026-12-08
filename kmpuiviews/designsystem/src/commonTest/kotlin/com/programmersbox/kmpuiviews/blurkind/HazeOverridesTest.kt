package com.programmersbox.kmpuiviews.blurkind

import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeBlurOptionsInfo
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeMaterialCatalog
import com.programmersbox.kmpuiviews.presentation.components.blurkind.HazeOverrides
import com.programmersbox.kmpuiviews.presentation.components.blurkind.hazeOverrides
import kotlin.test.Test
import kotlin.test.assertEquals

class HazeOverridesTest {
    private val none = HazeOverrides(radius = false, noise = false, tint = false, opacity = false)

    @Test
    fun untouchedMaterialOverridesNothing() {
        val o = HazeBlurOptionsInfo().withMaterial("Fluent.Acrylic")
        assertEquals(none, hazeOverrides(o, HazeMaterialCatalog.byId(o.materialId)))
    }

    @Test
    fun driftWithinToleranceOverridesNothing() {
        val o = HazeBlurOptionsInfo().withMaterial("Haze.Regular")
        val drifted = o.copy(blurRadius = o.blurRadius + 0.001f, noise = o.noise + 0.001f, tint = o.tint + 0.001f, opacity = 0.999f)
        assertEquals(none, hazeOverrides(drifted, HazeMaterialCatalog.byId(o.materialId)))
    }

    @Test
    fun onlyEditedFieldsOverride() {
        val o = HazeBlurOptionsInfo().withMaterial("Haze.Regular")
        val m = HazeMaterialCatalog.byId(o.materialId)
        assertEquals(none.copy(radius = true), hazeOverrides(o.copy(blurRadius = 50f), m))
        assertEquals(none.copy(noise = true), hazeOverrides(o.copy(noise = 0.4f), m))
        assertEquals(none.copy(tint = true), hazeOverrides(o.copy(tint = 0.1f), m))
        assertEquals(none.copy(opacity = true), hazeOverrides(o.copy(opacity = 0.5f), m))
    }
}
