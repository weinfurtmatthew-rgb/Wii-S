package app.wiis.designsystem

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Matrix
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp

/** Drawing helpers in 24-unit grid coordinates. */
private class Grid(val scope: DrawScope, val color: Color, strokeUnits: Float) {
    val u = scope.size.minDimension / 24f
    val stroke = Stroke(width = strokeUnits * u, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
        scope.drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = stroke)

    fun fillRect(x: Float, y: Float, w: Float, h: Float, r: Float) =
        scope.drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u))

    fun circle(cx: Float, cy: Float, r: Float) = scope.drawCircle(color, r * u, Offset(cx * u, cy * u), style = stroke)

    fun dot(cx: Float, cy: Float, r: Float) = scope.drawCircle(color, r * u, Offset(cx * u, cy * u))

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        scope.drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), stroke.width, StrokeCap.Round)

    fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float) =
        scope.drawArc(color, startDeg, sweepDeg, false, Offset((cx - r) * u, (cy - r) * u), Size(2 * r * u, 2 * r * u), style = stroke)
}

/** A console's line drawing (see ConsoleArt.kt) in one colour; [strokeUnits] is the line of the small drawing. */
@Composable
fun ConsoleIcon(systemId: String, size: Dp, color: Color, modifier: Modifier = Modifier, strokeUnits: Float = 1.7f) =
    ConsoleGlyph(systemId, size, color, modifier, strokeUnits)

/** Icons for the three sections: "games" (home), "apps" and "system". */
@Composable
fun SectionIcon(sectionId: String, size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        with(Grid(this, color, 1.8f)) {
            when (sectionId) {
                "games" -> {
                    val p = Path().apply {
                        moveTo(4f * u, 11.5f * u); lineTo(12f * u, 4.5f * u); lineTo(20f * u, 11.5f * u); lineTo(20f * u, 20f * u)
                        lineTo(14.5f * u, 20f * u); lineTo(14.5f * u, 14.5f * u); lineTo(9.5f * u, 14.5f * u); lineTo(9.5f * u, 20f * u)
                        lineTo(4f * u, 20f * u); close()
                    }
                    scope.drawPath(p, color, style = stroke)
                }
                "apps" -> { rect(4f, 4f, 6.5f, 6.5f, 1.6f); rect(13.5f, 4f, 6.5f, 6.5f, 1.6f); rect(4f, 13.5f, 6.5f, 6.5f, 1.6f); rect(13.5f, 13.5f, 6.5f, 6.5f, 1.6f) }
                // Collections: a card in front of another, the back one's edge showing above and to the right.
                "collections" -> {
                    rect(3.5f, 8.5f, 12.5f, 12f, 2f)
                    val back = Path().apply {
                        moveTo(7.5f * u, 8.5f * u); lineTo(7.5f * u, 6.2f * u)
                        quadraticTo(7.5f * u, 4f * u, 9.7f * u, 4f * u); lineTo(18.3f * u, 4f * u)
                        quadraticTo(20.5f * u, 4f * u, 20.5f * u, 6.2f * u); lineTo(20.5f * u, 14.3f * u)
                        quadraticTo(20.5f * u, 16.5f * u, 18.3f * u, 16.5f * u); lineTo(16f * u, 16.5f * u)
                    }
                    scope.drawPath(back, color, style = stroke)
                }
                else -> { line(5f, 7f, 19f, 7f); line(5f, 12f, 19f, 12f); line(5f, 17f, 19f, 17f); dot(9f, 7f, 2f); dot(15f, 12f, 2f); dot(10f, 17f, 2f) }
            }
        }
    }
}

@Composable
fun WifiIcon(size: Dp, color: Color, connected: Boolean, modifier: Modifier = Modifier) {
    val c = if (connected) color else color.copy(alpha = color.alpha * 0.35f)
    Canvas(modifier.size(size)) {
        with(Grid(this, c, 2f)) {
            arc(12f, 19f, 13f, -135f, 90f)
            arc(12f, 19f, 8.5f, -135f, 90f)
            arc(12f, 19f, 4f, -135f, 90f)
            dot(12f, 19f, 1.2f)
        }
    }
}

@Composable
fun BatteryIcon(size: Dp, color: Color, percent: Int?, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        with(Grid(this, color, 1.6f)) {
            rect(2.5f, 7.5f, 17f, 9f, 2f)
            line(21.5f, 10.5f, 21.5f, 13.5f)
            val level = (percent ?: 0).coerceIn(0, 100) / 100f
            if (level > 0f) fillRect(4.5f, 9.5f, 13f * level, 5f, 1f)
        }
    }
}

/**
 * A console's drawing, as consoleGlyph() in design/workbench.html draws it: with its details from
 * 28 dp up, the simple one below. [brush] (a gradient) wins over [color] when given.
 */
@Composable
fun ConsoleGlyph(systemId: String, size: Dp, color: Color, modifier: Modifier = Modifier, strokeUnits: Float = 2.0f, brush: Brush? = null) {
    val (strokes, outline) = consoleDrawing(systemId, size.value, strokeUnits)
    Spacer(
        modifier.size(size).drawWithCache {
            // The shapes are scaled, not the canvas: a caller's gradient then runs over the drawing's own box.
            val u = this.size.minDimension / 24f
            val scaled = strokes.map { s ->
                val path = Path().apply { addPath(s.path); transform(Matrix().apply { scale(u, u) }) }
                path to Stroke(width = (s.width ?: outline) * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            }
            val paint: Brush = brush ?: SolidColor(color)
            onDrawBehind { scaled.forEach { (path, stroke) -> drawPath(path, paint, style = stroke) } }
        },
    )
}

private val GLYPH_SHADOW_ROOM = 6.dp

/**
 * A console as a solid, toy-like shape for a coloured tile: its body filled with [ink] and its screens and buttons cut
 * out in the [tile]'s colour, over a soft shadow.
 */
@Composable
fun ConsoleSolidGlyph(systemId: String, size: Dp, ink: Color, tile: Color, modifier: Modifier = Modifier) {
    val (body, cuts) = consoleSolidDrawing(systemId)
    Spacer(
        // One group: while a page fades, fill, line and cuts must not show through each other. The layer is the glyph's own,
        // wider than the glyph all round so that its little shadow isn't cut.
        modifier.size(size).bleed(GLYPH_SHADOW_ROOM, GLYPH_SHADOW_ROOM).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
            val room = GLYPH_SHADOW_ROOM.toPx()
            val u = (this.size.minDimension - 2 * room) / 24f
            fun Path.scaled() = Path().also { it.addPath(this); it.transform(Matrix().apply { scale(u, u) }) }
            val solid = body.map { it.path.scaled() }
            val inner = cuts.map { Triple(it.path.scaled(), Stroke((it.width ?: 1.15f) * u, cap = StrokeCap.Round, join = StrokeJoin.Round), it.closed) }
            val line = Stroke(1.5f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val drop = 2.dp.toPx()
            val shadow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(51, 0, 0, 0)
                style = android.graphics.Paint.Style.FILL_AND_STROKE
                strokeWidth = 1.5f * u
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeCap = android.graphics.Paint.Cap.ROUND
                maskFilter = android.graphics.BlurMaskFilter(1.5.dp.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            val cast = solid.map { it.asAndroidPath() }
            onDrawBehind {
                drawIntoCanvas { canvas ->
                    canvas.save()
                    canvas.translate(room, room)
                    canvas.nativeCanvas.translate(0f, drop)
                    cast.forEach { canvas.nativeCanvas.drawPath(it, shadow) }
                    canvas.nativeCanvas.translate(0f, -drop)
                }
                solid.forEach { drawPath(it, ink); drawPath(it, ink, style = line) }
                inner.forEach { (path, stroke, closed) ->
                    if (closed) drawPath(path, tile)
                    drawPath(path, tile, style = stroke)
                }
                drawIntoCanvas { it.restore() }
            }
        },
    )
}


/**
 * Line icons for the tiles below Home (original drawings on the 24-unit grid, the same path data
 * as tileIcon() in design/workbench.html): "wifi", "bluetooth", "display", "sound", "settings",
 * "clock", "week", "trophy", "dice", "play", "plus", "restart", "code" (HTML widgets), "widget" (Android widgets); and for
 * Settings: "phone", "gamepad", "battery", "storage", "palette", "music", "image", "folder", "screens", "home", "report", "info", "lock", "chevron", "external", "check", "moon", and the Bluetooth kinds "headphones" and "keyboard".
 */
val TILE_ICON_PATHS: Map<String, String> = mapOf(
    "wifi" to "M3.2 9.2a12.5 12.5 0 0 1 17.6 0M6.3 12.4a8 8 0 0 1 11.4 0M9.4 15.6a3.6 3.6 0 0 1 5.2 0M12 19.2h.01",
    "bluetooth" to "M7 7.5l10 9-5 4.5V3l5 4.5-10 9",
    "display" to "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8M12 2.8v2.2M12 19v2.2M2.8 12H5M19 12h2.2M5.5 5.5l1.6 1.6M16.9 16.9l1.6 1.6M5.5 18.5l1.6-1.6M16.9 7.1l1.6-1.6",
    "sound" to "M4 9.5h3.5L12 5.5v13l-4.5-4H4zM15.5 9a4.2 4.2 0 0 1 0 6M18.2 6.4a8 8 0 0 1 0 11.2",
    "settings" to "M4 7h8.5M16.5 7H20M4 17h3.5M11.5 17H20M14.5 5v4M9.5 15v4",
    "clock" to "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17M12 7.5V12l3 2",
    "week" to "M5.5 19.5v-5M10 19.5v-9M14.5 19.5v-7M19 19.5V6",
    "trophy" to "M8 4.5h8v5a4 4 0 0 1-8 0zM8 6.5H5.5a2.5 2.5 0 0 0 2.6 4M16 6.5h2.5a2.5 2.5 0 0 1-2.6 4M12 13.5v3.5M8.5 19.5h7",
    "dice" to "M8 4.5h8a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1-3.5 3.5H8A3.5 3.5 0 0 1 4.5 16V8A3.5 3.5 0 0 1 8 4.5zM9 9h.01M12 12h.01M15 15h.01",
    "play" to "M8.5 5.8v12.4a1 1 0 0 0 1.5.9l9.6-6.2a1 1 0 0 0 0-1.7L10 4.9a1 1 0 0 0-1.5.9z",
    "plus" to "M12 6v12M6 12h12",
    "code" to "M8.5 8l-4 4 4 4M15.5 8l4 4-4 4M13.5 5.5l-3 13",
    "widget" to "M4 4h6.5v6.5H4zM13.5 4H20v6.5h-6.5zM4 13.5h6.5V20H4zM16.75 13.5v6.5M13.5 16.75H20",
    // Settings (0.7.0): row icons and small marks.
    "phone" to "M8.5 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM10.8 17.8h2.4",
    "gamepad" to "M7.5 7h9a4.5 4.5 0 0 1 4.4 3.6l.9 4.6a2.4 2.4 0 0 1-4.1 2.1L15.6 15H8.4l-2.1 2.3a2.4 2.4 0 0 1-4.1-2.1l.9-4.6A4.5 4.5 0 0 1 7.5 7zM7.5 9.5v3.5M5.75 11.25h3.5M15.5 10.5h.01M18 12h.01",
    "battery" to "M5 7.5h12a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-5a2 2 0 0 1 2-2zM21.5 10.5v3M6.5 10.5v3M9.5 10.5v3M12.5 10.5v3",
    "storage" to "M8 3.5h7.5l3.5 3.5v12a1.5 1.5 0 0 1-1.5 1.5h-9.5A1.5 1.5 0 0 1 6.5 19V5A1.5 1.5 0 0 1 8 3.5zM9.5 6.5v2.5M12 6.5v2.5M14.5 6.5v2.5M9.5 16.5h5",
    "palette" to "M12 3.5a8.5 8.5 0 0 0 0 17c1.4 0 2-1 1.4-2.1-.7-1.2 0-2.4 1.4-2.4h2a3.7 3.7 0 0 0 3.7-3.7C20.5 7.3 16.7 3.5 12 3.5zM8 11h.01M10.5 7.5h.01M14.5 7.5h.01M7.8 15h.01",
    "music" to "M9 17.5V6l10-2v11.5M9 9.2l10-2M9 17.5a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0zM19 15.5a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0z",
    "image" to "M6 4.5h12A1.5 1.5 0 0 1 19.5 6v12a1.5 1.5 0 0 1-1.5 1.5H6A1.5 1.5 0 0 1 4.5 18V6A1.5 1.5 0 0 1 6 4.5zM4.5 16l4.5-4.5 4 4 2.5-2.5 4 4M15.5 8.5h.01",
    "folder" to "M3.5 7.5V6A1.5 1.5 0 0 1 5 4.5h4.5l2 2.5H19a1.5 1.5 0 0 1 1.5 1.5V18a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18zM3.5 10h17",
    "screens" to "M7 2.5h10a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2zM6 13h12a2.5 2.5 0 0 1 2.5 2.5v3.5a2.5 2.5 0 0 1-2.5 2.5H6A2.5 2.5 0 0 1 3.5 19v-3.5A2.5 2.5 0 0 1 6 13zM9.5 16.5h5v2h-5z",
    "home" to "M4 11 12 4l8 7M6 9.3V20h12V9.3M10 20v-5h4v5",
    "report" to "M7 3.5h7l4.5 4.5v11a1.5 1.5 0 0 1-1.5 1.5H7A1.5 1.5 0 0 1 5.5 19V5A1.5 1.5 0 0 1 7 3.5zM14 3.5V8h4.5M8.5 12h7M8.5 15h7M8.5 18h4",
    "info" to "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17M12 11v5.5M12 7.8h.01",
    "lock" to "M7.5 10.5h9a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2v-5.5a2 2 0 0 1 2-2zM8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5",
    "chevron" to "M9.5 6l6 6-6 6",
    "external" to "M10 5H6.5A1.5 1.5 0 0 0 5 6.5v11A1.5 1.5 0 0 0 6.5 19h11a1.5 1.5 0 0 0 1.5-1.5V14M13.5 4.5h6v6M19.5 4.5 11 13",
    "check" to "M5 12.5l4.5 4.5L19 7.5",
    "moon" to "M19.5 14.6A8 8 0 0 1 9.4 4.5a8 8 0 1 0 10.1 10.1z",
    // Bluetooth device kinds (headphones, keyboard); the other kinds reuse "gamepad", "sound" and "bluetooth".
    "headphones" to "M4.5 15v-3a7.5 7.5 0 0 1 15 0v3M4.5 14.5H7a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1H6A1.5 1.5 0 0 1 4.5 18zM19.5 14.5H17a1 1 0 0 0-1 1v3a1 1 0 0 0 1 1h1a1.5 1.5 0 0 0 1.5-1.5z",
    // What a Select menu line does.
    "pin" to "M9 3.5h6l-1 6 3.5 3.5v2h-11v-2L10 9.5zM12 15v5.5",
    "collectionAdd" to "M8.5 4H18a2 2 0 0 1 2 2v9.5M4 10a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM10 11.5v5M7.5 14h5",
    "collectionRemove" to "M8.5 4H18a2 2 0 0 1 2 2v9.5M4 10a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2zM7.5 14h5",
    "open" to "M5 12h13M12.5 6l6 6-6 6",
    "move" to "M12 3.5v17M3.5 12h17M9.5 6L12 3.5 14.5 6M9.5 18l2.5 2.5 2.5-2.5M6 9.5L3.5 12 6 14.5M18 9.5l2.5 2.5-2.5 2.5",
    "resize" to "M4.5 4.5h15v15h-15zM4.5 12H12v7.5M12.5 11.5l4-4M13.5 7.5h3v3",
    "trash" to "M5 7h14M10 7V4.5h4V7M6.5 7l1 13h9l1-13M10.5 10.5v6M13.5 10.5v6",
    "rename" to "M4.5 19.5l1-4.5L16 4.5l3.5 3.5L9 18.5zM13.5 7l3.5 3.5",
    "hide" to "M3 12s3.5-6 9-6 9 6 9 6-3.5 6-9 6-9-6-9-6zM5 19L19 5",
    "restart" to "M5.5 9a7 7 0 1 1-.5 4M5 4.5V9h4.5",
    "keyboard" to "M4.5 6.5h15A2 2 0 0 1 21.5 8.5v7a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2zM6.5 10h.01M9.5 10h.01M12.5 10h.01M15.5 10h.01M18 10h.01M8 14h8",
)

@Composable
fun TileIcon(id: String, size: Dp, color: Color, modifier: Modifier = Modifier, strokeUnits: Float = 1.8f) {
    val d = TILE_ICON_PATHS[id] ?: TILE_ICON_PATHS.getValue("settings")
    val path = androidx.compose.runtime.remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val p = Path().apply { addPath(path) }
        p.transform(androidx.compose.ui.graphics.Matrix().apply { scale(u, u) })
        drawPath(p, color, style = Stroke(width = strokeUnits * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
