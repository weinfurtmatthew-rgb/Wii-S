package app.wiis.launcher.settings.quick

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.BatteryIcon
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WifiIcon
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.glass
import app.wiis.launcher.settings.PillAnchor
import app.wiis.launcher.settings.PillMorph
import app.wiis.launcher.settings.QuickMorph
import app.wiis.launcher.settings.SettingsMotion
import app.wiis.launcher.ui.PillBatterySize
import app.wiis.launcher.ui.PillWifiSize
import app.wiis.launcher.ui.statusPillText
import kotlin.math.roundToInt

/** The header's battery icon, and its time and percentage. */
internal val PanelBatterySize = 22.dp
// Its own direction: mirrored, "8:52 PM" keeps its order, as in the pill and while it travels.
internal fun panelTimeStyle(style: WiisStyle) =
    TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = style.glassText, textDirection = TextDirection.Content)
internal fun panelBatteryStyle(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = style.glassText)

/** The rectangle of the growing glass at [p], in the root: the pill's bounds to where the panel rests. */
private fun grown(morph: PillMorph, pill: PillAnchor, p: Float): Rect {
    val from = pill.bounds ?: return morph.panelRect ?: Rect.Zero
    return lerp(from, morph.panelRect ?: from, p)
}

private fun Density.grownRadius(pill: PillAnchor, p: Float): Float =
    QuickMorph.radius(pill.bounds?.height ?: 0f, SettingsMotion.PANEL_RADIUS.dp.toPx(), p)

/** The pill's glass growing into the panel's; it starts as exactly the pill. */
@Composable
internal fun QuickGlass(morph: PillMorph, pill: PillAnchor, progress: () -> Float, root: () -> Offset) {
    val style = LocalWiis.current
    val radius = remember { FloatArray(1) }
    val shape = remember {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius[0].coerceIn(0f, minOf(size.width, size.height) / 2f))))
        }
    }
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = progress()
                val rect = grown(morph, pill, p).translate(-root())
                radius[0] = grownRadius(pill, p)
                val placed = measurable.measure(Constraints.fixed(rect.width.roundToInt().coerceAtLeast(0), rect.height.roundToInt().coerceAtLeast(0)))
                layout(constraints.maxWidth, constraints.maxHeight) { placed.place(rect.left.roundToInt(), rect.top.roundToInt()) }
            }
            .glass(style, shape),
    )
}

/**
 * The panel's contents at their final size, showing only inside the growing glass, fading in late
 * and rising into place. At rest they are drawn as they are.
 */
internal fun Modifier.quickContents(morph: PillMorph, pill: PillAnchor, progress: () -> Float, flight: () -> Float): Modifier = drawWithCache {
    val clip = Path()
    val paint = Paint()
    onDrawWithContent {
        val p = progress()
        val panel = morph.panelRect
        if (p == 1f || panel == null) {
            if (p >= 1f) drawContent()
            return@onDrawWithContent
        }
        // Once arrived the contents hold still; only the glass they show through still swings.
        val alpha = QuickMorph.contentAlpha(flight())
        if (alpha <= 0f) return@onDrawWithContent
        val rect = grown(morph, pill, p).translate(-panel.topLeft)
        clip.reset()
        clip.addRoundRect(RoundRect(rect, CornerRadius(grownRadius(pill, p))))
        clipPath(clip) {
            val rise = QuickMorph.contentRise(flight()) * 8.dp.toPx()
            drawIntoCanvas { canvas ->
                // Faded as one, so nothing in it shows through anything else.
                if (alpha < 1f) canvas.saveLayer(rect, paint.also { it.alpha = alpha }) else canvas.save()
                canvas.translate(0f, rise)
                this@onDrawWithContent.drawContent()
                canvas.restore()
            }
        }
    }
}

/**
 * What travels and what fades while the pill grows: the Wi-Fi icon and date fade where they are; the
 * time and battery go to their places in the header, pill-styled text swapping to header-styled half way.
 * With nothing to travel to ([flies] false) they fade where they are too. Not read by a screen reader.
 */
@Composable
internal fun QuickFlyers(morph: PillMorph, pill: PillAnchor, progress: () -> Float, flies: () -> Boolean, root: () -> Offset) {
    val moving by remember { derivedStateOf { progress() < 1f } }
    if (!moving) return
    val style = LocalWiis.current
    val pillText = statusPillText(style)
    val density = LocalDensity.current
    val timeGrowth = with(density) { panelTimeStyle(style).fontSize.toPx() / pillText.fontSize.toPx() }
    val percentGrowth = with(density) { panelBatteryStyle(style).fontSize.toPx() / pillText.fontSize.toPx() }
    val time = pill.clock.substringAfterLast("  ")
    val percentText = pill.percent?.let { "$it%" }.orEmpty()
    // The two styles of a travelling text are drawn to one width, so that the swap between them does not jump.
    val timeWidths = rememberTextWidths(time, pillText, panelTimeStyle(style))
    val percentWidths = rememberTextWidths(percentText, pillText, panelBatteryStyle(style))
    val spots = morph.header
    val q = { progress().coerceIn(0f, 1f) }
    val gone = { QuickMorph.wifiAlpha(q()) }
    /** From [from] in the pill toward [to] in the header, across by [x] and down by [y]; staying put when there is nowhere to go. */
    fun travel(from: Offset?, to: Offset?, x: (Float) -> Float, y: (Float) -> Float): () -> Offset? = travel@{
        val a = from ?: return@travel null
        val b = to?.takeIf { flies() } ?: return@travel a - root()
        val p = q()
        Offset(a.x + (b.x - a.x) * x(p), a.y + (b.y - a.y) * y(p)) - root()
    }
    fun pillAlpha() = if (flies()) QuickMorph.pillStyleAlpha(q()) else gone()
    fun headerAlpha() = if (flies()) QuickMorph.headerStyleAlpha(q()) else 0f
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        Flyer(at = { pill.wifiAt?.minus(root()) }, alpha = gone) { WifiIcon(PillWifiSize, style.glassText, connected = pill.online) }
        pill.date()?.let { (date, _) ->
            Flyer(at = { pill.date()?.second?.minus(root()) }, alpha = { QuickMorph.dateAlpha(q()) }, byBaseline = true) { Text(date, style = pillText, maxLines = 1, softWrap = false) }
        }
        val icon = travel(pill.batteryAt, spots.icon, QuickMorph::batteryAcross, QuickMorph::batteryDown)
        val small = with(density) { PillBatterySize.toPx() / PanelBatterySize.toPx() }
        Flyer(
            at = icon,
            alpha = { if (flies()) 1f else gone() },
            scale = { if (flies()) small + (1f - small) * q() else small },
        ) { BatteryIcon(PanelBatterySize, style.glassText, pill.percent) }
        /** A text in both styles, [grow] times the pill's height, both as wide as each other. */
        @Composable
        fun both(text: String, at: () -> Offset?, grow: () -> Float, growth: Float, widths: Pair<Float, Float>, header: TextStyle) {
            fun wide() = if (flies()) QuickMorph.textWidth(widths.first, widths.second, growth, grow(), q()) else widths.first
            Flyer(at, { pillAlpha() }, byBaseline = true, scale = grow, scaleX = { wide() / widths.first }) { Text(text, style = pillText, maxLines = 1, softWrap = false) }
            Flyer(at, { headerAlpha() }, byBaseline = true, scale = { grow() / growth }, scaleX = { wide() / widths.second }) { Text(text, style = header, maxLines = 1, softWrap = false) }
        }
        if (pill.percent != null) {
            val at = travel(pill.percentSpot(), spots.percent, QuickMorph::batteryAcross, QuickMorph::batteryDown)
            both(percentText, at, { if (flies()) 1f + (percentGrowth - 1f) * q() else 1f }, percentGrowth, percentWidths, panelBatteryStyle(style))
        }
        val at = travel(pill.timeSpot(), spots.time, QuickMorph::timeAcross, QuickMorph::travel)
        both(time, at, { if (flies()) 1f + (timeGrowth - 1f) * q() else 1f }, timeGrowth, timeWidths, panelTimeStyle(style))
    }
}

/** The widths [text] is drawn at in the [pill]'s style and the [header]'s, each by its style alone, as the Text that draws it takes it. */
@Composable
internal fun rememberTextWidths(text: String, pill: TextStyle, header: TextStyle): Pair<Float, Float> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, pill, header, density) {
        fun width(style: TextStyle) = measurer.measure(text, style, maxLines = 1, softWrap = false).size.width.toFloat().coerceAtLeast(1f)
        width(pill) to width(header)
    }
}

/**
 * One piece placed at [at] in this layer, by its top left (or its left and baseline), scaled about
 * that point. Everything is read while placing, so nothing recomposes as it moves.
 */
@Composable
private fun Flyer(
    at: () -> Offset?,
    alpha: () -> Float,
    byBaseline: Boolean = false,
    scale: () -> Float = { 1f },
    scaleX: () -> Float = scale,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier.layout { measurable, constraints ->
            val placed = measurable.measure(Constraints())
            val anchorY = if (byBaseline) placed[FirstBaseline].coerceAtLeast(0) else 0
            layout(constraints.maxWidth, constraints.maxHeight) {
                val to = at()
                placed.placeWithLayer(IntOffset.Zero) {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    transformOrigin = TransformOrigin(0f, if (placed.height == 0) 0f else anchorY.toFloat() / placed.height)
                    translationX = to?.x ?: 0f
                    translationY = (to?.y ?: 0f) - anchorY
                    this.scaleX = scaleX()
                    scaleY = scale()
                    this.alpha = if (to == null) 0f else alpha()
                }
            }
        },
        propagateMinConstraints = false,
    ) { content() }
}
