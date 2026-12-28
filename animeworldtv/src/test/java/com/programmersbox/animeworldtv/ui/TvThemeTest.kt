package com.programmersbox.animeworldtv.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun contrast(a: Color, b: Color): Float {
    val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
    return (light + .05f) / (dark + .05f)
}

/** Every look of the app by its name, also with custom colors that are nearly black and nearly white. */
internal fun everyLook(): Map<String, ColorScheme> {
    val custom = TvCustomColor.entries.map { it.color } + listOf(Color.Black, Color(0xFF05020A), Color(0xFFFEFFFA), Color.White, Color.Gray)
    val themes = TvThemeColor.entries.flatMap { theme ->
        if (theme == TvThemeColor.Custom) custom.map { theme to it } else listOf(theme to Color.Unspecified)
    }
    return themes.flatMap { (theme, color) ->
        listOf(false, true).map { "$theme $color amoled=$it" to tvColors(theme, color, it) }
    }.toMap()
}

class TvThemeTest {

    @Test
    fun crimson_is_unchanged() = with(tvColors(TvThemeColor.Crimson, Color.Blue, amoled = false)) {
        assertEquals(Color(0xFF111016), background)
        assertEquals(Color(0xFFF3EFF4), onBackground)
        assertEquals(Color(0xFF201E28), surface)
        assertEquals(Color(0xFFF3EFF4), onSurface)
        assertEquals(Color(0xFF1C1A23), surfaceVariant)
        assertEquals(Color(0xFFC9C2CD), onSurfaceVariant)
        assertEquals(Color(0xFFF3EFF4), inverseSurface)
        assertEquals(Color(0xFF17151C), inverseOnSurface)
        assertEquals(Color(0xFFE12D4B), primary)
        assertEquals(Color.White, onPrimary)
        assertEquals(Color(0xFF6B2734), primaryContainer)
        assertEquals(Color(0xFFFFD9DC), onPrimaryContainer)
        assertEquals(Color(0xFFFFB2BA), secondary)
        assertEquals(Color(0xFFFF6D80), tertiary)
    }

    @Test
    fun readable_in_every_color() = everyLook().forEach { (name, colors) ->
        fun check(what: String, text: Color, behind: Color, least: Float = 4.5f) {
            val contrast = contrast(text.compositeOver(behind), behind)
            assertTrue("$name: $what is $contrast", contrast >= least)
        }
        with(colors) {
            listOf("page" to background, "panel" to surface, "menu" to surfaceVariant).forEach { (place, behind) ->
                check("text on the $place", onSurface, behind)
                check("text on the $place", onBackground, behind)
                check("dim text on the $place", onSurfaceVariant, behind)
                val row = Color.White.copy(alpha = .07f).compositeOver(behind)
                check("a row on the $place", onSurface, row)
                check("the detail of a row on the $place", onSurface.copy(alpha = .75f), row)
                check("a button on the $place", onSurface, Color.White.copy(alpha = .14f).compositeOver(behind))
                check("progress on the $place", tertiary, behind, least = 3f)
                check("a main button on the $place", primary, behind, least = 2.5f)
            }
            check("what has focus", inverseOnSurface, inverseSurface)
            check("the detail of what has focus", inverseOnSurface.copy(alpha = .75f), inverseSurface)
            check("the current page in the menu", secondary, surfaceVariant)
            check("the current choice", onPrimaryContainer, primaryContainer)
            check("the current row", onSurface, primaryContainer)
            check("the detail of the current row", onSurface.copy(alpha = .75f), primaryContainer)
            // Crimson always had 4.49
            check("a main button", onPrimary, primary, least = 4.4f)
            // Or nobody sees which of two buttons has focus
            check("focus beside a main button", inverseSurface, primary, least = 3f)
        }
    }

    @Test
    fun amoled_is_black() = everyLook().filterKeys { it.endsWith("amoled=true") }.forEach { (name, colors) ->
        assertEquals(name, Color.Black, colors.background)
        assertEquals(name, Color.Black, colors.surfaceVariant)
        assertNotEquals(name, Color.Black, colors.surface)
        assertTrue(name, contrast(colors.surface, Color.Black) > 1.15f)
    }

    @Test
    fun every_color_looks_different() {
        val primaries = TvThemeColor.entries.map { tvColors(it, Color(0xFFFF8A00), amoled = false).primary }
        assertEquals(primaries.size, primaries.toSet().size)
        assertEquals(TvCustomColor.entries.size, TvCustomColor.entries.map { tvColors(TvThemeColor.Custom, it.color, false).primary }.toSet().size)
    }

    // Beside the closed menu, with room for the last one to grow
    @Test
    fun every_grid_ends_inside_the_safe_area() = TvCardSize.entries.forEach { size ->
        val width = size.cover.width * size.columns + CoverColumnGap * (size.columns - 1)
        val end = TvSizes.ContentStart + width + size.cover.width * .04f
        assertTrue("$size ends at $end", end <= 960.dp - TvSizes.SafeX)
        // No wasted column
        assertTrue("$size", TvSizes.ContentStart + width + CoverColumnGap + size.cover.width > 960.dp - TvSizes.SafeX)
    }
}
