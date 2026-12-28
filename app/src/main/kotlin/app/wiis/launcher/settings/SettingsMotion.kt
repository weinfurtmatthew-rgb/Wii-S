package app.wiis.launcher.settings

import androidx.compose.animation.core.Easing
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import app.wiis.designsystem.LocalWiis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import app.wiis.launcher.theme.MotionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * Settings' animations in one place. The small panels (the quick panel, popups) balloon out of the
 * status pill at the top right; Settings grows out of the same pill over Home; pages inside
 * Settings slide. Everything takes its durations and its look from the chosen [MotionLevel]: Off is
 * instant, Calm a short fade with a small scale or slide (no overshoot), Normal the balloon, the
 * reveal and the slide.
 *
 * Tests provide [LocalSettingsMotion] (Off for the usual screenshots), so nothing moves under them.
 */
val LocalSettingsMotion = compositionLocalOf<MotionLevel?> { null }

/** The strength now: a test's override, else the device's choice (Android's "remove animations" counts as Off). */
@Composable
fun rememberMotionLevel(): MotionLevel {
    LocalSettingsMotion.current?.let { return it }
    // Without the app around (a preview or a bare test) there is nothing to follow: Normal.
    val themes = (LocalContext.current.applicationContext as? app.wiis.launcher.WiisApplication)?.graph?.themes
    val level by (themes?.motion ?: remember { kotlinx.coroutines.flow.MutableStateFlow(MotionLevel.Normal) }).collectAsState()
    return level
}

/** Every value Settings' motion uses. All of them are proposals (docs/DESIGN.md › Settings motion). */
object SettingsMotion {
    /** Settings growing out of the status pill (and back): Normal runs on `smooth()`. */
    fun revealMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 220; MotionLevel.Normal -> 380 }

    /** A page sliding in (and the old one out) inside Settings. */
    fun slideMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 220; MotionLevel.Normal -> 360 }

    /** A balloon deflating back into the pill (Calm also uses it, to fade in). */
    fun deflateMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 160; MotionLevel.Normal -> 220 }

    /** The detail pane changing between rows (a cross-fade, never a slide). */
    fun fadeMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 120; MotionLevel.Normal -> 160 }

    /** The soft ease every settings animation uses (the one Android's own transitions use). */
    val ease = FastOutSlowInEasing

    // The balloon inflates on a spring: 0.6 damping overshoots by about 9.5% and settles in about 0.55 s.
    const val BALLOON_DAMPING = 0.6f
    const val BALLOON_STIFFNESS = 200f

    /** Calm: a balloon only scales from this much (of its size) while it fades. */
    const val CALM_FROM_SCALE = 0.85f

    /** Calm slides a page this far, in dp, while it fades. */
    const val CALM_SLIDE_DP = 24f

    /** The old page leaves this fraction of the way the new one arrives; the slide also fades a little. */
    const val SLIDE_FADE = 0.6f

    fun <T> spec(ms: Int) = if (ms <= 0) snap<T>() else tween<T>(ms, easing = ease)
}

/** Smooth, no bounce: a critically damped spring that settles in about [ms]. */
fun smooth(ms: Int): AnimationSpec<Float> {
    val w = 5.8f / (ms.coerceAtLeast(1) / 1000f)
    return spring(dampingRatio = 1f, stiffness = w * w)
}

/** Where a balloon grows from: the status pill's bounds in the root, and how far it has inflated. */
class Balloon(val progress: () -> Float, val origin: Rect?)

/** The status pill's place on the screen, reported by the pill, read by whatever balloons out of it. */
class PillAnchor {
    var bounds: Rect? by mutableStateOf(null)
}

/**
 * Where Home's status pill is, provided to Settings so its header pill lands on exactly the same
 * place (the reveal grows out of one and ends on the other).
 */
val LocalHomePill = compositionLocalOf<Rect?> { null }

/**
 * True while a popup of Home's (a picker, or a menu that was up when the bottom screen opened Settings) lies over
 * Settings: nothing under it is offered to a screen reader, and when it goes Settings takes the controller back.
 */
val LocalUnderHomePopup = compositionLocalOf { false }

/** Opens the quick panel from the status pill; [isOpen] is whether it shows now. Provided by Home. */
class QuickLink(val open: (Rect?) -> Unit, val isOpen: Boolean)

val LocalQuickLink = compositionLocalOf<QuickLink?> { null }

/** Reports where this node sits to [anchor] (the status pill's own bounds). */
fun Modifier.reportPill(anchor: PillAnchor?): Modifier =
    if (anchor == null) this else onGloballyPositioned { anchor.bounds = it.boundsInRoot() }

/**
 * An invisible button over the status pill: tapping it opens the quick panel. It is at least 44 dp
 * tall whatever the pill is, sits on top without changing the layout, and never takes controller
 * focus (the controller opens the panel by holding Start).
 */
@Composable
fun PillTouchTarget(anchor: PillAnchor, enabled: Boolean, onClick: () -> Unit) {
    val b = anchor.bounds ?: return
    if (!enabled) return
    val density = LocalDensity.current
    val minH = with(density) { 44.dp.toPx() }
    val h = maxOf(b.height, minH)
    Box(
        Modifier
            .offset { IntOffset(b.left.roundToInt(), (b.center.y - h / 2f).roundToInt()) }
            .size(with(density) { b.width.toDp() }, with(density) { h.toDp() })
            .focusProperties { canFocus = false }
            .semantics { contentDescription = "Quick settings"; role = Role.Button }
            .clickable(onClickLabel = "Quick settings", role = Role.Button, onClick = onClick),
    )
}

/**
 * A panel inflating out of the status pill: [Balloon.progress] 1 is open and 0 is a speck at the
 * pill. Normal scales from the pill and overshoots a little (the spring); Calm fades with a small
 * scale; Off shows it as it is.
 */
@Composable
fun Modifier.balloonLayer(progress: () -> Float, origin: Rect?, level: MotionLevel): Modifier {
    if (level == MotionLevel.Off) return this
    var own by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    return this
        .onGloballyPositioned { c -> own = Rect(c.positionInRoot(), androidx.compose.ui.geometry.Size(c.size.width.toFloat(), c.size.height.toFloat())) }
        .graphicsLayer {
            // As in [slideLayer]: a fading popup keeps its shadow.
            compositingStrategy = CompositingStrategy.ModulateAlpha
            val me = own
            val p = progress()
            if (me == null || me.width <= 0f || me.height <= 0f) { alpha = 0f; return@graphicsLayer }
            // The pill's centre, else the top right corner of the screen.
            val at = origin?.center ?: Offset(window.width - 56f * density.density, 34f * density.density)
            transformOrigin = TransformOrigin((at.x - me.left) / me.width, (at.y - me.top) / me.height)
            if (level == MotionLevel.Calm) {
                val q = p.coerceIn(0f, 1f)
                val s = SettingsMotion.CALM_FROM_SCALE + (1f - SettingsMotion.CALM_FROM_SCALE) * q
                scaleX = s; scaleY = s
                alpha = q
            } else {
                val s = p.coerceAtLeast(0f)
                scaleX = s; scaleY = s
                alpha = (p * 4f).coerceIn(0f, 1f)
            }
        }
}

/**
 * Shows [content] while [visible] and while it deflates away. [content] gets the [Balloon] (how far
 * it has inflated, and the pill it grows from) and whether it is on its way out (inert then: it
 * takes no focus and no keys). Never blocks: [visible] going true again turns it round at once,
 * with [content] composed afresh so it takes focus again (it let go while closing).
 * [origin] is read while visible, so the balloon keeps the pill it opened from while it deflates.
 * [snap] closes it at once instead of deflating (when something else grows out of the same pill).
 */
@Composable
fun BalloonHost(
    visible: Boolean,
    origin: () -> Rect?,
    level: MotionLevel = rememberMotionLevel(),
    snap: Boolean = false,
    content: @Composable (balloon: Balloon, closing: Boolean) -> Unit,
) {
    val p = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible, level, snap) {
        val to = if (visible) 1f else 0f
        when {
            level == MotionLevel.Off || (snap && !visible) -> p.snapTo(to)
            !visible -> p.animateTo(0f, tween(SettingsMotion.deflateMs(level), easing = FastOutLinearInEasing))
            level == MotionLevel.Calm -> p.animateTo(1f, tween(SettingsMotion.deflateMs(level) + 60, easing = SettingsMotion.ease))
            else -> p.animateTo(1f, spring(SettingsMotion.BALLOON_DAMPING, SettingsMotion.BALLOON_STIFFNESS))
        }
    }
    val held = remember { arrayOfNulls<Rect>(1) }
    if (visible) held[0] = origin()
    val alive by remember { derivedStateOf { p.value > 0f } }
    // Each opening is its own composition: what asks for focus once asks again when turned round.
    val opening = remember { IntArray(1) }
    val closed = remember { BooleanArray(1) }
    if (!visible) closed[0] = true else if (closed[0]) { closed[0] = false; opening[0]++ }
    if (visible || (alive && !snap)) key(opening[0]) { content(Balloon({ p.value }, held[0]), !visible) }
}

/**
 * Settings growing out of the status pill over Home: [front] is Home, [back] is Settings. [open]
 * grows it (false shrinks it back into the pill). Settings is laid out at full size and only
 * revealed: a rounded rectangle grows from the pill's bounds (and radius) to the whole screen, so
 * nothing is scaled. Home stays under it, dimmed up to 25% (the quick panel's dim). Normal runs it
 * on [smooth] (a critically damped spring, no overshoot, settling in [SettingsMotion.revealMs]);
 * Calm fades Settings in over Home; Off swaps them (and takes effect at once, even mid-motion; Calm and
 * Normal changes wait until the reveal is settled). It always turns round at once from where it
 * is: [open] changing mid-motion retargets the one animation, nothing restarts or queues.
 * The page that is leaving (Home while opening, Settings while closing) takes no focus and no taps.
 */
@Composable
fun RevealHost(
    open: Boolean,
    origin: () -> Rect?,
    modifier: Modifier = Modifier,
    level: MotionLevel = rememberMotionLevel(),
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
) {
    val t = remember { Animatable(if (open) 1f else 0f) }
    // The level that draws one motion is latched. Off always applies at once (even mid-motion: the
    // reveal snaps to where it is heading). Calm and Normal apply only once the reveal is settled at
    // 0 or 1, never mid-motion (that would jump a frame), and a reversal does not change that.
    var drawn by remember { mutableStateOf(level) }
    val openNow by rememberUpdatedState(open)
    LaunchedEffect(level) {
        if (level == MotionLevel.Off) {
            drawn = level
            t.snapTo(if (openNow) 1f else 0f)
        } else {
            snapshotFlow { t.value <= 0f || t.value >= 1f }.first { it }
            drawn = level
        }
    }
    LaunchedEffect(open) {
        if (level == MotionLevel.Off || t.value <= 0f || t.value >= 1f) drawn = level
        val to = if (open) 1f else 0f
        val lv = drawn
        val ms = SettingsMotion.revealMs(lv)
        when {
            ms <= 0 -> t.snapTo(to)
            lv == MotionLevel.Calm -> t.animateTo(to, SettingsMotion.spec(ms))
            else -> t.animateTo(to, smooth(ms))
        }
    }
    // The pill it grows from is the one it opened from, kept while it shrinks back.
    val held = remember { arrayOfNulls<Rect>(1) }
    if (open || held[0] == null) origin()?.let { held[0] = it }
    var host by remember { mutableStateOf(Offset.Zero) }
    val backAlive by remember { derivedStateOf { t.value > 0f } }
    // Calm fades both pages, one out then the other in: the theme's own background sits under them, so the window never shows between.
    val under = LocalWiis.current.background
    Box(
        modifier
            .fillMaxSize()
            .then(if (drawn == MotionLevel.Calm && (open || backAlive)) Modifier.background(under) else Modifier)
            .onGloballyPositioned { host = it.positionInRoot() },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                // Home is the leaving page while Settings opens: no focus.
                .then(if (open) Modifier.focusProperties { canFocus = false } else Modifier)
                // Calm: Home fades out first and Settings fades in after, so the two never show as text on text.
                .then(if (drawn == MotionLevel.Calm) Modifier.graphicsLayer { alpha = 1f - (t.value / CALM_SPLIT).coerceIn(0f, 1f); compositingStrategy = CompositingStrategy.ModulateAlpha } else Modifier),
        ) { front() }
        if (open || backAlive) {
            // What is under the reveal: dimmed, and it takes no taps (the reveal is only part of the screen at first).
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind { if (t.value < 1f) drawRect(Color.Black.copy(alpha = 0.25f * t.value.coerceIn(0f, 1f))) }
                    .pointerInput(Unit) { detectTapGestures { } },
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Faded without a layer of its own size, which would cut the cards' shadows.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        val v = t.value.coerceIn(0f, 1f)
                        when (drawn) {
                            // Stays drawn until the close value reaches 0, which stops the one-frame flash when Off lands mid-close.
                            MotionLevel.Off -> alpha = if (open || t.value > 0f) 1f else 0f
                            MotionLevel.Calm -> alpha = ((v - CALM_SPLIT) / (1f - CALM_SPLIT)).coerceIn(0f, 1f)
                            MotionLevel.Normal -> {
                                clip = true
                                shape = RevealShape(held[0]?.translate(-host) ?: fallbackPill(density, size.width), v)
                            }
                        }
                    }
                    // Settings going away (or not shown yet) takes no focus.
                    .then(if (open) Modifier else Modifier.focusProperties { canFocus = false }),
            ) {
                back()
                // While it shrinks, a layer over it that takes every tap, so nothing in it reacts.
                if (!open) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
            }
        }
    }
}

/** Calm: the share of the fade Home takes to go; Settings comes in over the rest. */
private const val CALM_SPLIT = 0.45f

/** Where the pill is when it has not reported yet: the top right corner, where Home puts it. */
private fun fallbackPill(density: Float, width: Float): Rect =
    Rect(width - 104f * density, 14f * density, width - 8f * density, 50f * density)

/** The rounded rectangle that grows from [pill] (at 0) to the whole screen (at 1); its corner eases from the pill's to none. */
private class RevealShape(private val pill: Rect, private val t: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val rect = Rect(
            pill.left * (1f - t), pill.top * (1f - t),
            pill.right + (size.width - pill.right) * t, pill.bottom + (size.height - pill.bottom) * t,
        )
        val r = minOf(pill.width, pill.height) / 2f * (1f - t)
        return Outline.Rounded(RoundRect(rect, CornerRadius(r)))
    }
}

/** Where a page sits among the ones Settings slides between: forward is deeper or to the next card. */
data class PageKey(val card: String?, val page: String?) {
    val depth: Int get() = if (card == null) 0 else if (page == null) 1 else 2
}

/** True when going from [from] to [to] is forward: deeper, or to the next card (the cards wrap). */
fun isForward(from: PageKey, to: PageKey, cards: List<String>): Boolean = when {
    to.depth != from.depth -> to.depth > from.depth
    from.card != to.card -> {
        val a = cards.indexOf(from.card)
        val b = cards.indexOf(to.card)
        a < 0 || b < 0 || (b - a + cards.size) % cards.size == 1
    }
    else -> true
}

/**
 * A page sliding. [p] runs from 1 (waiting at the right), through 0 (at rest), to -1 (gone to the
 * left); a page going back uses the mirror. Normal slides a full width with a little fade; Calm a
 * short slide with a fade; Off does nothing.
 */
fun Modifier.slideLayer(p: () -> Float, level: MotionLevel): Modifier =
    if (level == MotionLevel.Off) this else graphicsLayer {
        // Faded without a layer of its own size, which would cut the cards' shadows.
        compositingStrategy = CompositingStrategy.ModulateAlpha
        val v = p().coerceIn(-1f, 1f)
        val u = kotlin.math.abs(v)
        if (level == MotionLevel.Calm) {
            translationX = v * SettingsMotion.CALM_SLIDE_DP * density
            alpha = 1f - u
        } else {
            translationX = v * size.width
            alpha = 1f - SettingsMotion.SLIDE_FADE * u
        }
    }

/**
 * Changes of [key] slide the page: the old one goes off sideways while the new one comes in,
 * forward from the right and back from the left ([forward] says which; it is read when the change
 * happens). The leaving page is inert (no focus) and nothing waits for it.
 */
@Composable
fun <K> SlideHost(
    key: K,
    forward: Boolean,
    modifier: Modifier = Modifier,
    level: MotionLevel = rememberMotionLevel(),
    content: @Composable (K) -> Unit,
) {
    val dir = rememberUpdatedState(if (forward) 1f else -1f)
    val ms = SettingsMotion.slideMs(level)
    // Only while it moves is the page area clipped (a page leaves through the edge of its area).
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        if (ms > 0) { moving = true; delay(ms + 60L); moving = false }
    }
    Box(modifier.then(if (moving) Modifier.clipLoose(16.dp, 16.dp) else Modifier)) {
        AnimatedContent(
            targetState = key,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null) },
            contentAlignment = Alignment.TopStart,
            label = "settingsSlide",
        ) { k ->
            val phase = transition.animateFloat(transitionSpec = { SettingsMotion.spec(ms) }, label = "slide") { s ->
                when (s) { EnterExitState.PreEnter -> 1f; EnterExitState.Visible -> 0f; EnterExitState.PostExit -> -1f }
            }
            val leaving = transition.targetState == EnterExitState.PostExit
            Box(
                Modifier
                    .fillMaxSize()
                    .slideLayer({ phase.value * dir.value }, level)
                    .then(if (leaving) Modifier.focusProperties { canFocus = false } else Modifier),
            ) { content(k) }
        }
    }
}

/** The detail pane changing rows: a quick cross-fade, the old one inert while it goes. */
@Composable
fun <K> FadeHost(key: K, modifier: Modifier = Modifier, level: MotionLevel = rememberMotionLevel(), content: @Composable (K) -> Unit) {
    val ms = SettingsMotion.fadeMs(level)
    AnimatedContent(
        targetState = key,
        modifier = modifier,
        transitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null) },
        contentAlignment = Alignment.TopStart,
        label = "settingsFade",
    ) { k ->
        val leaving = transition.targetState == EnterExitState.PostExit
        FadingPage(ms, SettingsMotion.ease, if (leaving) Modifier.focusProperties { canFocus = false } else Modifier) { content(k) }
    }
}

/**
 * A page of an AnimatedContent that fades over [ms] by its own drawing, filling the area. AnimatedContent's fadeIn and
 * fadeOut draw into a layer of the page's size, which cuts the raised shadows at its edge. [out] false: the old page
 * goes at once.
 */
@Composable
fun AnimatedVisibilityScope.FadingPage(ms: Int, easing: Easing, modifier: Modifier = Modifier, out: Boolean = true, content: @Composable () -> Unit) {
    val shown = transition.animateFloat(
        transitionSpec = { if (ms > 0 && (out || targetState == EnterExitState.Visible)) tween(ms, easing = easing) else snap() },
        label = "pageFade",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    val faded = Modifier.fillMaxSize().graphicsLayer { alpha = shown.value; compositingStrategy = CompositingStrategy.ModulateAlpha }
    Box(faded.then(modifier), propagateMinConstraints = true) { content() }
}

/** Clips to the bounds plus a margin, so a focus ring or a card that grows at the edge is not cut while a page moves. */
private fun Modifier.clipLoose(horizontal: Dp, vertical: Dp): Modifier = drawWithContent {
    val h = horizontal.toPx()
    val v = vertical.toPx()
    clipRect(-h, -v, size.width + h, size.height + v) { this@drawWithContent.drawContent() }
}
