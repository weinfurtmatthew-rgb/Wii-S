package app.wiis.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser

/**
 * A line drawing for Settings (original art, on a 160 × 120 grid): [lines] in the text colour,
 * [accent] in the theme's accent. The same path data as ILLUSTRATIONS in design/workbench.html.
 */
class LineArt(val lines: String, val accent: String = "")

/**
 * Settings' drawings: the three cards ("thor", "wiis", "help") and row details ("wifi",
 * "bluetooth", "controllers", "screen", "sound", "battery", "storage", "time", "theme", "art",
 * "widgets", "games", "bottom", "ra", "report", "about").
 *
 * PLACEHOLDERS until the drawings are made.
 */
val ILLUSTRATIONS: Map<String, LineArt> = mapOf(
    "thor" to LineArt(
        "M44 14h72a8 8 0 0 1 8 8v36H36V22a8 8 0 0 1 8-8zM36 62h88v34a8 8 0 0 1-8 8H44a8 8 0 0 1-8-8z",
        "M48 24h64v26H48z",
    ),
    "wiis" to LineArt("M30 30h40v30H30zM80 30h50v30H80zM30 68h60v30H30zM98 68h32v30H98z", "M80 30h50v30H80z"),
    "help" to LineArt("M80 20a34 34 0 1 0 0.1 0M68 50a12 12 0 1 1 18 10c-4 2-6 5-6 9M80 82h.1", ""),
)

@Composable
fun Illustration(id: String, modifier: Modifier, color: Color, accent: Color, strokeUnits: Float = 2.2f) {
    val art = ILLUSTRATIONS[id] ?: ILLUSTRATIONS.getValue("help")
    val lines = remember(art) { PathParser().parsePathString(art.lines).toPath() }
    val accentPath = remember(art) { art.accent.takeIf { it.isNotEmpty() }?.let { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier) {
        val u = minOf(size.width / 160f, size.height / 120f)
        val dx = (size.width - 160f * u) / 2f
        val dy = (size.height - 120f * u) / 2f
        val m = Matrix().apply { translate(dx, dy); scale(u, u) }
        val stroke = Stroke(width = strokeUnits * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        accentPath?.let { drawPath(Path().apply { addPath(it); transform(m) }, accent, style = stroke) }
        drawPath(Path().apply { addPath(lines); transform(m) }, color, style = stroke)
    }
}
