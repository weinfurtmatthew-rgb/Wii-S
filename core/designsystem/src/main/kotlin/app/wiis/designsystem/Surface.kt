package app.wiis.designsystem

import android.graphics.BlurMaskFilter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.CacheDrawModifierNode
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * The raised, soft look (theme.gloss): a tinted shadow that deepens with focus, a shade on the glass, and a lip and a
 * line of light just inside the edge. Everything a surface needs is built once for its size and look ([cachedDraw]:
 * a recomposition that changes neither keeps it), so no blur or path is built from frame to frame, even mid-focus.
 */

/**
 * drawWithCache that is rebuilt only when [keys] change (drawWithCache itself starts over at every recomposition,
 * as its lambda is new each time). [build] must depend on nothing but [keys] and what it reads as state.
 */
private fun Modifier.cachedDraw(vararg keys: Any?, build: CacheDrawScope.() -> DrawResult): Modifier =
    this then KeyedDraw(keys.asList(), build)

private class KeyedDraw(val keys: List<Any?>, val build: CacheDrawScope.() -> DrawResult) : ModifierNodeElement<KeyedDrawNode>() {
    override fun create() = KeyedDrawNode(build)
    override fun update(node: KeyedDrawNode) {
        node.build = build
        node.cache.invalidateDrawCache()
    }
    override fun equals(other: Any?) = other is KeyedDraw && other.keys == keys
    override fun hashCode() = keys.hashCode()
    override fun InspectorInfo.inspectableProperties() { name = "cachedDraw" }
}

private class KeyedDrawNode(var build: CacheDrawScope.() -> DrawResult) : DelegatingNode() {
    val cache = delegate(CacheDrawModifierNode { build() })
}

/** One CSS shadow of the outline: [dy] down, blurred, [alpha] of the colour. */
private class Drop(val dy: Float, blur: Float, color: Color, val alpha: Int) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        // Skia's blur radius r has sigma 0.57735r + 0.5, and CSS's sigma is half its blur.
        maskFilter = BlurMaskFilter(((blur / 2f - 0.5f) / 0.57735f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
    }
}

/**
 * The shadow of a raised [shape] in [color]: the theme's rest depth, growing to its focused depth with [progress]
 * (the two are cross-faded, so no frame builds a new blur). Drawn only outside the outline, so it never darkens a
 * see-through surface from underneath. Nothing when the theme's shadow is "none" or "hard".
 */
fun Modifier.raisedShadow(style: WiisStyle, shape: Shape, color: Color = style.shadowColor, progress: () -> Float = RESTING): Modifier {
    if (style.spec.shape.shadow != "soft") return this
    val g = style.spec.gloss
    // A see-through shadow colour weakens the shadow by as much; a clear one turns it off.
    if (color.alpha <= 0f) return this
    return cachedDraw("shadow", style, shape, color, progress) {
        val outline = shape.createOutline(size, layoutDirection, this)
        val clip = Path().apply { addOutline(outline) }
        val rounded = (outline as? Outline.Rounded)?.roundRect?.takeIf { it.isSimple }
        fun drops(depth: Float): Array<Drop> {
            val e = depth.dp.toPx()
            return arrayOf(
                Drop(e * 0.22f, e * 0.45f, color, (g.shadowNear * color.alpha * 255).roundToInt()),
                Drop(e * 0.75f, e * 2f, color, (g.shadowFar * color.alpha * 255).roundToInt()),
            )
        }
        val rest = if (g.shadowRest > 0f) drops(g.shadowRest) else emptyArray()
        val lifted = if (g.shadowFocus > 0f) drops(g.shadowFocus) else emptyArray()
        onDrawBehind {
            val p = progress().coerceIn(0f, 1f)
            drawIntoCanvas { canvas ->
                canvas.save()
                canvas.clipPath(clip, ClipOp.Difference)
                fun draw(drops: Array<Drop>, share: Float) {
                    if (share <= 0f) return
                    for (d in drops) {
                        d.paint.alpha = (d.alpha * share).roundToInt()
                        canvas.translate(0f, d.dy)
                        if (rounded != null) {
                            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, rounded.topLeftCornerRadius.x, rounded.topLeftCornerRadius.y, d.paint)
                        } else {
                            canvas.nativeCanvas.drawPath(clip.asAndroidPath(), d.paint)
                        }
                        canvas.translate(0f, -d.dy)
                    }
                }
                draw(rest, 1f - p)
                draw(lifted, p)
                canvas.restore()
            }
        }
    }
}

private val RESTING: () -> Float = { 0f }

private val RoundRect.isSimple: Boolean
    get() = topLeftCornerRadius == topRightCornerRadius && topLeftCornerRadius == bottomLeftCornerRadius && topLeftCornerRadius == bottomRightCornerRadius

/** The area inside [inset] px of [shape]'s edge (CSS's padding box), corners rounded to match. */
private fun CacheDrawScope.inside(shape: Shape, inset: Float): Path {
    val path = Path()
    if (size.width <= 2 * inset || size.height <= 2 * inset) return path
    when (val o = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> {
            fun less(r: CornerRadius) = CornerRadius(max(0f, r.x - inset), max(0f, r.y - inset))
            val r = o.roundRect
            path.addRoundRect(
                RoundRect(
                    r.left + inset, r.top + inset, r.right - inset, r.bottom - inset,
                    less(r.topLeftCornerRadius), less(r.topRightCornerRadius), less(r.bottomRightCornerRadius), less(r.bottomLeftCornerRadius),
                ),
            )
        }
        else -> path.addRect(androidx.compose.ui.geometry.Rect(Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset)))
    }
    return path
}

/** What of [area] is not covered by the same area moved [dy] down: CSS's inset shadow with no blur. */
private fun sliver(area: Path, dy: Float): Path =
    Path.combine(PathOperation.Difference, area, Path().apply { addPath(area, Offset(0f, dy)) })

/** The lip and the line of light inside a raised glass surface's rim. */
private class Bevel(val lip: Path?, val light: Path?, val lipColor: Color, val lightColor: Color) {
    fun DrawScope.draw() {
        lip?.let { drawPath(it, lipColor) }
        light?.let { drawPath(it, lightColor) }
    }
}

private fun CacheDrawScope.bevel(style: WiisStyle, shape: Shape): Bevel {
    val g = style.spec.gloss
    val inner = inside(shape, style.spec.glass.borderWidth.coerceAtLeast(0f).dp.toPx())
    return Bevel(
        if (g.lip > 0f) sliver(inner, -g.lip.dp.toPx()) else null,
        if (g.highlight > 0f) sliver(inner, 1.dp.toPx()) else null,
        style.glassLip,
        style.glassLight,
    )
}

/** The raised glass's own face, under its content: the shade, the lip and the light. The rim is the caller's border. */
internal fun Modifier.glassFace(style: WiisStyle, shape: Shape): Modifier = cachedDraw("face", style, shape) {
    val outline = shape.createOutline(size, layoutDirection, this)
    val shade = style.glassShade
    val bevel = bevel(style, shape)
    onDrawBehind {
        drawOutline(outline, shade)
        with(bevel) { draw() }
    }
}

/** The lip and light again, over content that fills a raised glass tile to its edge. */
internal fun Modifier.glassBevel(style: WiisStyle, shape: Shape): Modifier = cachedDraw("bevel", style, shape) {
    val bevel = bevel(style, shape)
    onDrawWithContent {
        drawContent()
        with(bevel) { draw() }
    }
}

/**
 * The face of a solid console tile over its [color]: a sheen down it, a thicker lip in a darker shade of the colour, a
 * highlight along the top and a fine inner edge. [all] is the cream All games tile, which shines differently.
 */
fun Modifier.colouredFace(style: WiisStyle, shape: Shape, color: Color, all: Boolean = false): Modifier = cachedDraw("coloured", style, shape, color, all) {
    val g = style.spec.gloss
    val outline = shape.createOutline(size, layoutDirection, this)
    val top = if (all) g.allShine else g.tileShine
    val sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = top), 0.45f to Color.White.copy(alpha = 0.02f), 1f to Color.Black.copy(alpha = g.tileShade),
    )
    val inner = inside(shape, 0f)
    val lip = if (g.tileLip > 0f) sliver(inner, -g.tileLip.dp.toPx()) else null
    val lipColor = mix(color, Color.Black, if (all) g.allLip else g.tileLipShade)
    val light = sliver(inner, 1.5.dp.toPx())
    val lightColor = Color.White.copy(alpha = g.tileHighlight)
    val edge = inside(shape, 0.5.dp.toPx())
    val edgeColor = Color.White.copy(alpha = g.tileEdge)
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        drawOutline(outline, sheen)
        drawPath(edge, edgeColor, style = line)
        lip?.let { drawPath(it, lipColor) }
        drawPath(light, lightColor)
    }
}
