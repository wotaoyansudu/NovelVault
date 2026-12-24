package com.deepseek.novelvault.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.deepseek.novelvault.ui.theme.LocalNovelColors

enum class Ink(val data: String) {
    SHELF("M3 4h4v16H3zM10 4v16M14 5l4-1 4 15-4 1z"),
    GRID("M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z"),
    STATS("M4 20V10h3v10zM11 20V4h3v16zM18 20v-7h3v7z"),
    SETTINGS("M12 3l8 4.5v9L12 21l-8-4.5v-9zM15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0"),
    MOON("M20 15A9 9 0 0 1 9 3a9 9 0 1 0 11 12Z"),
    SUN("M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5"),
    BATCH("M3 3h18v18H3zM7 12l4 4 6-8"),
    FILTER("M3 7h4m4 0h10M3 17h10m4 0h4M7 5h4v4H7zM13 15h4v4h-4z"),
    LIST("M4 5h1m4 0h11M4 12h1m4 0h11M4 19h1m4 0h11"),
    TAG("M3 3h9l9 9-9 9-9-9ZM8 8h.1"),
    FOLDER("M3 5h7l2 3h9v12H3Z"),
    FILE("M5 3h14v18H5ZM9 8h6M9 12h6M9 16h4"),
    CLOUD("M7 18a5 5 0 0 1-1-10 7 7 0 0 1 13 2 4 4 0 0 1 0 8M12 12v9m-3-6 3-3 3 3"),
    TYPE("M3 19L10 4l7 15M6 13h8M17 11h5m-2 0v8"),
}

@Composable
fun InkIcon(icon: Ink, modifier: Modifier = Modifier, label: String? = null,
            tint: Color = LocalNovelColors.current.textPrimary) {
    val path = remember(icon) { PathParser().parsePathString(icon.data).toPath() }
    Canvas(modifier.size(21.dp).semantics { if (label != null) contentDescription = label }) {
        scale(size.width / 24, size.height / 24, androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, tint, style = Stroke(width = 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun Mountains(modifier: Modifier) {
    val c = LocalNovelColors.current
    val night = c.bg.luminance() < .4f
    val mountain = if (night) Color(0xFFC1A87D) else Color(0xFF827158)
    val sky = if (night) Color(0xFF38342D) else Color(0xFFEDE0C9)
    val layers = remember {
        listOf(
            "M0 90L38 59 55 68 75 55 104 82 130 80 185 112 226 93 239 94 273 66 288 73 325 46 355 68V150H0Z",
            "M0 110L40 92 85 112 132 108 205 134 264 108 273 110 317 82 331 85 355 68V150H0Z",
            "M0 125L52 112 92 128 122 131 153 150H212L270 135 300 113 312 115 355 92V150H0Z",
            "M244 36q6-1 9 4 2-7 9-8m-34 14q4 0 6 3 2-5 6-5m22-24q4 0 6 3 2-5 6-5",
        ).map { PathParser().parsePathString(it).toPath() }
    }
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(c.surfaceVariant, sky)))
        scale(size.width / 355, size.height / 150, androidx.compose.ui.geometry.Offset.Zero) {
            drawCircle(c.accent.copy(.54f), 17f, androidx.compose.ui.geometry.Offset(310f,35f))
            drawPath(layers[0], mountain.copy(.12f))
            drawPath(layers[1], mountain.copy(.19f))
            drawPath(layers[2], mountain.copy(.28f))
            drawPath(layers[3], mountain, style = Stroke(1.3f, cap = StrokeCap.Round))
        }
    }
}
