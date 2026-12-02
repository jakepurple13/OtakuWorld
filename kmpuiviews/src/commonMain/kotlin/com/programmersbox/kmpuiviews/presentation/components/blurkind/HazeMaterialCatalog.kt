package com.programmersbox.kmpuiviews.presentation.components.blurkind

enum class TintSource { Surface, Gray, Accent }

data class HazeMaterial(
    val id: String,
    val name: String,
    val blurRadius: Float,
    val tint: Float,
    val noise: Float,
    val tintSource: TintSource,
    val api: String,
)

data class HazeMaterialFamily(
    val id: String,
    val name: String,
    val blurb: String,
    val defaultId: String,
    val materials: List<HazeMaterial>,
)

object HazeMaterialCatalog {
    private fun haze(id: String, name: String, tint: Float, call: String) =
        HazeMaterial("Haze.$id", name, 24f, tint, 0.15f, TintSource.Surface, "HazeMaterials.$call()")

    private fun cupertino(id: String, name: String, tint: Float, call: String) =
        HazeMaterial("Cupertino.$id", name, 24f, tint, 0.15f, TintSource.Gray, "CupertinoMaterials.$call()")

    private fun acrylic(id: String, name: String, tint: Float, source: TintSource, call: String) =
        HazeMaterial("Fluent.$id", name, 60f, tint, 0.02f, source, "FluentMaterials.$call()")

    private fun mica(id: String, name: String, tint: Float, call: String) =
        HazeMaterial("Fluent.$id", name, 240f, tint, 0f, TintSource.Surface, "FluentMaterials.$call()")

    private val m3 = HazeMaterial("M3", "Material 3", 20f, 0f, 0.15f, TintSource.Surface, "HazeBlurStyle.Material3()")

    val families: List<HazeMaterialFamily> = listOf(
        HazeMaterialFamily(
            id = "M3",
            name = "Material 3",
            blurb = "Plain blur with no tint. Today's look.",
            defaultId = "M3",
            materials = listOf(m3),
        ),
        HazeMaterialFamily(
            id = "Haze",
            name = "Haze",
            blurb = "Surface tint over a 24 dp blur.",
            defaultId = "Haze.Regular",
            materials = listOf(
                haze("UltraThin", "Ultra thin", 0.35f, "ultraThin"),
                haze("Thin", "Thin", 0.6f, "thin"),
                haze("Regular", "Regular", 0.73f, "regular"),
                haze("Thick", "Thick", 0.83f, "thick"),
                haze("UltraThick", "Ultra thick", 0.92f, "ultraThick"),
            ),
        ),
        HazeMaterialFamily(
            id = "Cupertino",
            name = "Cupertino",
            blurb = "iOS materials: gray tint with a color-dodge pass that brightens what's behind.",
            defaultId = "Cupertino.Regular",
            materials = listOf(
                cupertino("UltraThin", "Ultra thin", 0.44f, "ultraThin"),
                cupertino("Thin", "Thin", 0.7f, "thin"),
                cupertino("Regular", "Regular", 0.82f, "regular"),
                cupertino("Thick", "Thick", 0.97f, "thick"),
            ),
        ),
        HazeMaterialFamily(
            id = "Fluent",
            name = "Fluent",
            blurb = "Windows materials. Acrylic is a wide 60 dp blur with light grain; Mica is near-opaque.",
            defaultId = "Fluent.Acrylic",
            materials = listOf(
                acrylic("Acrylic", "Acrylic", 0.85f, TintSource.Surface, "acrylicDefault"),
                acrylic("AcrylicBase", "Acrylic base", 0.9f, TintSource.Surface, "acrylicBase"),
                acrylic("ThinAcrylic", "Thin acrylic", 0.44f, TintSource.Surface, "thinAcrylic"),
                acrylic("AccentAcrylic", "Accent acrylic", 0.9f, TintSource.Accent, "accentAcrylicDefault"),
                acrylic("AccentAcrylicBase", "Accent base", 0.8f, TintSource.Accent, "accentAcrylicBase"),
                mica("Mica", "Mica", 0.92f, "mica"),
                mica("MicaAlt", "Mica alt", 0.96f, "micaAlt"),
            ),
        ),
    )

    private val all = families.flatMap { it.materials }.associateBy { it.id }

    fun byId(id: String): HazeMaterial = all[id] ?: m3

    fun familyOf(id: String): HazeMaterialFamily =
        families.firstOrNull { f -> f.materials.any { it.id == id } } ?: families.first()
}
