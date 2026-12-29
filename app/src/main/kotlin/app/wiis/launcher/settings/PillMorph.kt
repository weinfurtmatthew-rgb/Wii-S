package app.wiis.launcher.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.util.lerp
import kotlin.math.min

/**
 * The status pill turning into the quick panel and stretching into Settings (Motion Normal). Every
 * number is a pure function here, so it can be tested; [PillMorph] holds what both animations share.
 * The values are proposals (docs/DESIGN.md › 0.9.1: the pill morph).
 */

/** How far [x] is through [a]..[b], 0 to 1. */
fun seg(x: Float, a: Float, b: Float): Float = ((x - a) / (b - a)).coerceIn(0f, 1f)

/** Quick settings: the values of the growth [p] (the balloon's progress, which overshoots 1). */
object QuickMorph {
    /** The corner: the pill's half height to the panel's. */
    fun radius(pillHeight: Float, panelRadius: Float, p: Float): Float = lerp(pillHeight / 2f, panelRadius, p.coerceIn(0f, 1f))

    /** The panel's contents (not the time and battery): how strong, and how far below their place (1 is 8 dp). */
    fun contentAlpha(p: Float): Float = seg(p, 0.55f, 0.98f)
    fun contentRise(p: Float): Float = 1f - seg(p, 0.55f, 1f)

    /** The Wi-Fi icon fades where it is; the date in the pill goes before the time crosses it. */
    fun wifiAlpha(p: Float): Float = 1f - seg(p, 0f, 0.25f)
    fun dateAlpha(p: Float): Float = 1f - seg(p, 0f, 0.15f)

    /** The travelling pieces never pass their places: no overshoot. */
    fun travel(p: Float): Float = p.coerceIn(0f, 1f)

    /** The time goes across later than it goes down, so it never crosses the battery. */
    fun timeAcross(p: Float): Float = seg(travel(p), 0.15f, 1f)

    /** The battery and percentage are across before the panel's date shows ([contentAlpha]), so they never cross it. */
    fun batteryAcross(p: Float): Float = seg(travel(p), 0.1f, 0.55f)

    /** The battery goes down out of the time's way at once. */
    fun batteryDown(p: Float): Float = min(travel(p) / 0.2f, 1f)

    /** A travelling text swaps from the pill's style to the header's half way: two weights faded over each other look doubled. */
    fun pillStyleAlpha(p: Float): Float = if (travel(p) < 0.5f) 1f else 0f
    fun headerStyleAlpha(p: Float): Float = 1f - pillStyleAlpha(p)

    /**
     * The one width both styles of a travelling text are drawn to: their natural widths ([headerWidth]
     * brought down from [growth] times the pill's size) blended over [p], at [grow] times the pill's size.
     */
    fun textWidth(pillWidth: Float, headerWidth: Float, growth: Float, grow: Float, p: Float): Float =
        grow * lerp(pillWidth, headerWidth / growth, travel(p))
}

/** Settings stretching out of the pill: the values of the reveal [t] (0 to 1). */
object Stretch {
    /** When the corner pill starts to arrive. */
    const val CORNER_AT = 0.93f

    /** The stretching shape: the start to the whole [screen]. */
    fun rect(from: Rect, screen: Size, t: Float): Rect = lerp(from, Rect(0f, 0f, screen.width, screen.height), t)

    /** [start] (half the shape's shorter side, or the panel's corner) easing to none, as 1 - t cubed. */
    fun radius(start: Float, t: Float): Float = start * (1f - t * t * t)

    fun pageAlpha(t: Float): Float = seg(t, 0.3f, 0.85f)

    /** The rim and the shadow go as the shape fills the screen. */
    fun rimAlpha(t: Float): Float = 1f - seg(t, 0.85f, 1f)

    /** The pill's own contents inside the shape. */
    fun contentsAlpha(t: Float): Float = 1f - seg(t, 0f, 0.25f)

    /**
     * Where those contents' top left is: at the shape's end edge, centred and moving up to its top. Going
     * back from the panel ([panelShare] of it left) they keep to the top, where the pill is, rather than the
     * middle of a panel-sized shape; they also show only as far as that share has gone.
     */
    fun contentsAt(shape: Rect, pill: Size, t: Float, rtl: Boolean, panelShare: Float = 0f): Offset =
        Offset(
            if (rtl) shape.left else shape.right - pill.width,
            shape.top + (shape.height - pill.height) / 2f * (1f - t) * (1f - panelShare),
        )
}

/**
 * What Home, Settings and the quick panel share: the two status pills' measured places, the reveal
 * and the corner pill that settles over Settings, and the panel the pill is growing into.
 */
@Stable
class PillMorph(open: Boolean = false) {
    /** Home's status pill and Settings' header pill. */
    val home = PillAnchor()
    val settings = PillAnchor()

    /** The reveal, 0 (Home) to 1 (Settings); it ends exactly, with no visible last step. */
    val t = Animatable(if (open) 1f else 0f, visibilityThreshold = 0.001f)
    val cornerScale = Animatable(1f)
    val cornerAlpha = Animatable(if (open) 1f else 0f)

    /** The corner pill has arrived and Settings' own header pill is showing. */
    var settled by mutableStateOf(open)

    /** Settings is open (or opening), as the reveal last drew it. */
    var open by mutableStateOf(open)

    /** The reveal is drawn as Motion Normal draws it. */
    var normal by mutableStateOf(false)

    /** The pill the quick panel is growing out of (or going back into): that pill is not drawn. */
    var underPanel by mutableStateOf<PillAnchor?>(null)

    /** Bumped to finish the reveal and the corner pill at once. */
    var jumps by mutableIntStateOf(0)
        private set

    fun jump() { jumps++ }

    /** At rest where [open] says, at once: the reveal (unless [t] is false) and the corner pill. */
    suspend fun finish(open: Boolean, t: Boolean = true) {
        if (t) { this.t.snapTo(if (open) 1f else 0f); if (!open) forgetPanel() }
        cornerScale.snapTo(1f)
        cornerAlpha.snapTo(if (open) 1f else 0f)
        settled = open
    }

    /** The reveal and the corner pill are both where they are going: not between the two, not holding, not arriving. */
    val atRest: Boolean get() = !t.isRunning && (t.value <= 0f && !cornerAlpha.isRunning || t.value >= 1f && settled)

    /** Home's pill is not drawn: it is the shape that stretches, or the panel. */
    val homeHidden: Boolean get() = underPanel === home || (normal && (open || t.value > 0f))

    /** Settings' header pill is not drawn until the corner pill has arrived, nor while the panel holds it. */
    val headerHidden: Boolean get() = underPanel === settings || (normal && (!settled || !open))

    // ---- The stretch out of the quick panel ----------------------------------------------------

    /** The panel's rectangle when Settings stretches out of it ("All settings", Wi-Fi, Bluetooth). */
    var fromPanel by mutableStateOf<Rect?>(null)
        private set
    private var share = 0f
    private var closeFrom = 0f

    /** The next opening grows from [panel]'s rectangle. */
    fun openFrom(panel: Rect) { fromPanel = panel; share = 1f; closeFrom = 0f }

    /** A close starts at [at]: the shape goes back into the pill, not the panel, with no jump on the way. */
    fun closing(at: Float) { share = panelShare(at); closeFrom = at.coerceAtLeast(0.001f) }

    /** Opening again mid-close: the shape keeps the mix it has. */
    fun reopening(at: Float) { share = panelShare(at); closeFrom = 0f; if (share <= 0f) fromPanel = null }

    fun forgetPanel() { fromPanel = null; share = 0f; closeFrom = 0f }

    /** How much of the shape at [at] still comes from the panel rather than the pill, 0 to 1. */
    fun panelShare(at: Float): Float = when {
        fromPanel == null -> 0f
        closeFrom > 0f -> share * (at / closeFrom).coerceIn(0f, 1f)
        else -> share
    }

    /** The shape and its corner at [at], from the [pill] (and the panel where the reveal came from it). */
    fun shape(pill: Rect, screen: Size, at: Float, panelRadius: Float): Pair<Rect, Float> {
        var rect = Stretch.rect(pill, screen, at)
        var radius = Stretch.radius(min(rect.width, rect.height) / 2f, at)
        val w = panelShare(at)
        val panel = fromPanel
        if (w > 0f && panel != null) {
            rect = lerp(rect, Stretch.rect(panel, screen, at), w)
            radius = lerp(radius, Stretch.radius(panelRadius, at), w)
        }
        return rect to radius.coerceIn(0f, (min(rect.width, rect.height) / 2f).coerceAtLeast(0f))
    }

    /** The dim on Home at [at]: from the panel it is already there. */
    fun dim(at: Float): Float = 0.25f * lerp(at.coerceIn(0f, 1f), 1f, panelShare(at))

    // ---- The quick panel's measured places (kept across its openings) --------------------------

    var panelRect by mutableStateOf<Rect?>(null)
    val header = PanelSpots()
}

/** Where the quick panel's time and battery are, in the root: a text by its left and baseline, the icon by its top left. */
class PanelSpots {
    var time by mutableStateOf<Offset?>(null)
    var icon by mutableStateOf<Offset?>(null)
    var percent by mutableStateOf<Offset?>(null)

    /** The date is beside the battery (not under it): only then do the time and battery travel. */
    var beside by mutableStateOf(true)
}

val LocalPillMorph = compositionLocalOf<PillMorph?> { null }
