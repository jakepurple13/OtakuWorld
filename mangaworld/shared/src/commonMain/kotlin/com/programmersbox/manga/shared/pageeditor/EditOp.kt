package com.programmersbox.manga.shared.pageeditor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color

enum class EditorTool { Crop, Pen, Marker, Eraser, Text, Arrow, Blur }

enum class CropAspect(val label: String) {
    Free("Free"),
    Page("Page"),
    Square("1:1"),
    Portrait("4:5"),
    Wide("16:9")
}

enum class CropCorner { TopLeft, TopRight, BottomLeft, BottomRight }

sealed interface EditOp {
    /** [tool] is one of Pen, Marker or Eraser. Points are in image pixels. */
    data class Stroke(val tool: EditorTool, val color: Color, val size: Float, val points: List<Offset>) : EditOp
    data class Arrow(val start: Offset, val end: Offset, val color: Color, val size: Float) : EditOp
    data class Text(val position: Offset, val text: String, val color: Color, val size: Float) : EditOp

    /** Normalized rect (positive width and height). */
    data class Blur(val rect: Rect) : EditOp
    data class Crop(val rect: Rect) : EditOp
}

val EditorColors: List<Color> = listOf(
    Color(0xFF111111),
    Color(0xFFFFFFFF),
    Color(0xFFFF4D4F),
    Color(0xFFFFB020),
    Color(0xFF2ECC71),
    Color(0xFF3B82F6),
    Color(0xFFB56CFF),
)
