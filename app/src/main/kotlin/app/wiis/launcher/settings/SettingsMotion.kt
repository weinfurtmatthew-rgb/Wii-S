package app.wiis.launcher.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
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
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Settings' animations in one place. The small panels (the quick panel, popups) balloon out of the
 * status pill at the top right; Home flips over to Settings like a card; pages inside Settings
 * slide. Everything takes its durations and its look from the chosen [MotionLevel]: Off is
 * instant, Calm a short fade with a small scale or slide (no 3D, no overshoot), Normal the
 * balloon, the card flip and the slide.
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
    /** Home turning over to Settings (and back): the whole top screen, Home on the front, Settings on the back. */
    fun cardMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 250; MotionLevel.Normal -> 640 }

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

    /** The card flip's camera distance, in units of screen density (the same unit the old page flip used: smaller is stronger perspective). */
    const val CARD_CAMERA_DP = 28f

    /** At edge-on the turning screen is this much smaller, so its near edge never leaves the glass. */
    const val CARD_SHRINK = 0.22f

    /** The old page leaves this fraction of the way the new one arrives; the slide also fades a little. */
    const val SLIDE_FADE = 0.6f

    fun <T> spec(ms: Int) = if (ms <= 0) snap<T>() else tween<T>(ms, easing = ease)
}

/** Where a balloon grows from: the status pill's bounds in the root, and how far it has inflated. */
class Balloon(val progress: () -> Float, val origin: Rect?)

/** The status pill's place on the screen, reported by the pill, read by whatever balloons out of it. */
class PillAnchor {
    var bounds: Rect? by mutableStateOf(null)
}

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
 * takes no focus and no keys). Never blocks: [visible] going true again turns it round at once.
 * [origin] is read while visible, so the balloon keeps the pill it opened from while it deflates.
 */
@Composable
fun BalloonHost(
    visible: Boolean,
    origin: () -> Rect?,
    level: MotionLevel = rememberMotionLevel(),
    content: @Composable (balloon: Balloon, closing: Boolean) -> Unit,
) {
    val p = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible, level) {
        val to = if (visible) 1f else 0f
        when {
            level == MotionLevel.Off -> p.snapTo(to)
            !visible -> p.animateTo(0f, tween(SettingsMotion.deflateMs(level), easing = FastOutLinearInEasing))
            level == MotionLevel.Calm -> p.animateTo(1f, tween(SettingsMotion.deflateMs(level) + 60, easing = SettingsMotion.ease))
            else -> p.animateTo(1f, spring(SettingsMotion.BALLOON_DAMPING, SettingsMotion.BALLOON_STIFFNESS))
        }
    }
    val held = remember { arrayOfNulls<Rect>(1) }
    if (visible) held[0] = origin()
    val alive by remember { derivedStateOf { p.value > 0f } }
    if (visible || alive) content(Balloon({ p.value }, held[0]), !visible)
}

/**
 * Home turning over to Settings like a card: [front] is Home, [back] is Settings. [open] flips it
 * (and false flips it back, the other way). Normal turns the whole screen about its vertical axis
 * in perspective, swapping the faces at 90 degrees, so the back is never mirrored; Calm fades
 * Settings in over Home; Off swaps them. The back stays composed while it turns away, but inert.
 */
@Composable
fun CardFlip(
    open: Boolean,
    modifier: Modifier = Modifier,
    level: MotionLevel = rememberMotionLevel(),
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
) {
    val t = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open, level) {
        val to = if (open) 1f else 0f
        val ms = SettingsMotion.cardMs(level)
        if (ms <= 0) t.snapTo(to) else t.animateTo(to, SettingsMotion.spec(ms))
    }
    val backAlive by remember { derivedStateOf { t.value > 0f } }
    Box(
        modifier.graphicsLayer {
            if (level != MotionLevel.Normal) return@graphicsLayer
            val v = t.value.coerceIn(0f, 1f)
            // 0 to 90 degrees on the front, then -90 to 0 on the back: one continuous turn, no mirrored face.
            rotationY = if (v < 0.5f) v * 180f else (v - 1f) * 180f
            val s = 1f - SettingsMotion.CARD_SHRINK * sin(PI.toFloat() * v)
            scaleX = s; scaleY = s
            cameraDistance = SettingsMotion.CARD_CAMERA_DP * density
        },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (level == MotionLevel.Calm || t.value < 0.5f) 1f else 0f }) { front() }
        if (open || backAlive) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (level == MotionLevel.Calm) t.value.coerceIn(0f, 1f) else if (t.value >= 0.5f) 1f else 0f }
                    // The face that blocks what is under it, and goes inert while it turns away.
                    .pointerInput(Unit) { detectTapGestures { } }
                    .then(if (open) Modifier else Modifier.focusProperties { canFocus = false }),
            ) { back() }
        }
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
    Box(modifier.then(if (moving) Modifier.clipLoose(16.dp, 6.dp) else Modifier)) {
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
        transitionSpec = {
            if (ms <= 0) ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
            else ContentTransform(
                androidx.compose.animation.fadeIn(tween(ms, easing = SettingsMotion.ease)),
                androidx.compose.animation.fadeOut(tween(ms, easing = SettingsMotion.ease)),
                sizeTransform = null,
            )
        },
        contentAlignment = Alignment.TopStart,
        label = "settingsFade",
    ) { k ->
        val leaving = transition.targetState == EnterExitState.PostExit
        Box(Modifier.fillMaxSize().then(if (leaving) Modifier.focusProperties { canFocus = false } else Modifier)) { content(k) }
    }
}

/** Clips to the bounds plus a margin, so a focus ring or a card that grows at the edge is not cut while a page moves. */
private fun Modifier.clipLoose(horizontal: Dp, vertical: Dp): Modifier = drawWithContent {
    val h = horizontal.toPx()
    val v = vertical.toPx()
    clipRect(-h, -v, size.width + h, size.height + v) { this@drawWithContent.drawContent() }
}
