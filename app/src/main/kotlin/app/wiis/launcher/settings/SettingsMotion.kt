package app.wiis.launcher.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import app.wiis.launcher.theme.MotionLevel
import kotlinx.coroutines.delay

/**
 * Settings' animations in one place. Panels (the quick panel, popups) fold out; pages flip.
 * Everything takes its durations and its look from the chosen [MotionLevel]: Off is instant, Calm a
 * short fade with a small slide (no 3D), Normal the fold and the slide-and-flip.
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
    /** The page flip (the old page slides off while the new one turns in). */
    fun flipMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 250; MotionLevel.Normal -> 480 }

    /** A panel or popup folding out or away. */
    fun foldMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 250; MotionLevel.Normal -> 400 }

    /** The detail pane changing between rows (a cross-fade, never a flip). */
    fun fadeMs(level: MotionLevel): Int = when (level) { MotionLevel.Off -> 0; MotionLevel.Calm -> 120; MotionLevel.Normal -> 160 }

    /** The soft ease every settings animation uses (the one Android's own transitions use). */
    val ease = FastOutSlowInEasing

    /** Camera distance in units of screen density: a mild perspective on a page 800 dp wide. */
    const val CAMERA = 36f

    // The flip: the new page slides in this far (of its width) and turns this far; the old slides out further.
    const val FLIP_IN_SLIDE = 0.30f
    const val FLIP_IN_DEGREES = 62f
    const val FLIP_OUT_SLIDE = 0.55f
    const val FLIP_OUT_DEGREES = 22f

    // The calm version: a fade with this much slide, in dp.
    const val CALM_SLIDE_DP = 24f

    // The fold: a popup unfolds from its top edge (this many degrees, from this much height); the panel from its right edge.
    const val POPUP_DEGREES = 38f
    const val POPUP_MIN_SCALE = 0.62f
    const val PANEL_DEGREES = 68f
    const val PANEL_MIN_SCALE = 0.55f

    fun <T> spec(ms: Int) = if (ms <= 0) snap<T>() else tween<T>(ms, easing = ease)
}

/** Which way an edge folds: popups from the top, the quick panel from its right edge. */
enum class FoldKind { Popup, Panel }

/**
 * A panel unfolding: [progress] 1 is open and 0 is folded away. Normal hinges it on its anchor edge
 * with a little perspective; Calm fades with a small slide; Off shows it as it is.
 */
fun Modifier.foldLayer(progress: () -> Float, kind: FoldKind, level: MotionLevel): Modifier =
    if (level == MotionLevel.Off) this else when (level) {
        MotionLevel.Calm -> graphicsLayer {
            val q = 1f - progress().coerceIn(0f, 1f)
            alpha = 1f - q
            if (kind == FoldKind.Panel) translationX = q * SettingsMotion.CALM_SLIDE_DP * density
            else { scaleX = 1f - 0.04f * q; scaleY = 1f - 0.04f * q }
        }
        else -> when (kind) {
            FoldKind.Popup -> this
                // Outer: the card tips down from its top edge, in perspective.
                .graphicsLayer {
                    val p = progress().coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    rotationX = -(1f - p) * SettingsMotion.POPUP_DEGREES
                    cameraDistance = SettingsMotion.CAMERA * density
                    alpha = (p * 1.6f).coerceAtMost(1f)
                }
                // Inner: it also grows from its middle.
                .graphicsLayer {
                    val p = progress().coerceIn(0f, 1f)
                    scaleY = SettingsMotion.POPUP_MIN_SCALE + (1f - SettingsMotion.POPUP_MIN_SCALE) * p
                }
            FoldKind.Panel -> this.graphicsLayer {
                val p = progress().coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(1f, 0.5f)
                rotationY = (1f - p) * SettingsMotion.PANEL_DEGREES
                scaleX = SettingsMotion.PANEL_MIN_SCALE + (1f - SettingsMotion.PANEL_MIN_SCALE) * p
                cameraDistance = SettingsMotion.CAMERA * density
                alpha = (p * 1.6f).coerceAtMost(1f)
            }
        }
    }

/**
 * A page mid-flip. [p] runs from 1 (waiting at the right), through 0 (at rest), to -1 (gone to the
 * left); a page going back uses the mirror. [entering] pages turn in from an edge, the page leaving
 * slides further and fades. Calm only slides a little and fades; Off does nothing.
 */
fun Modifier.flipLayer(p: () -> Float, entering: Boolean, level: MotionLevel): Modifier =
    if (level == MotionLevel.Off) this else graphicsLayer {
        val v = p().coerceIn(-1f, 1f)
        val u = kotlin.math.abs(v)
        val side = if (v >= 0f) 1f else -1f
        // The old page is gone by halfway; the new one starts to show at 35%, so the two overlap only briefly.
        alpha = (if (entering) 1f - u * 1.55f else 1f - u * 2f).coerceIn(0f, 1f)
        if (level == MotionLevel.Calm) {
            translationX = side * u * SettingsMotion.CALM_SLIDE_DP * density
        } else if (entering) {
            // Arriving: slides in a little while it turns in about its near edge.
            translationX = side * u * SettingsMotion.FLIP_IN_SLIDE * size.width
            transformOrigin = TransformOrigin(if (side > 0) 0f else 1f, 0.5f)
            rotationY = side * u * SettingsMotion.FLIP_IN_DEGREES
            cameraDistance = SettingsMotion.CAMERA * density
        } else {
            // Leaving: slides well off to the side, turning a little about the edge it leaves by.
            translationX = side * u * SettingsMotion.FLIP_OUT_SLIDE * size.width
            transformOrigin = TransformOrigin(if (side > 0) 0f else 1f, 0.5f)
            rotationY = side * u * SettingsMotion.FLIP_OUT_DEGREES
            cameraDistance = SettingsMotion.CAMERA * density
        }
    }

/**
 * Shows [content] while [visible] and while it folds away. [content] gets the open amount
 * (1 open, 0 folded) and whether it is on its way out (inert then: it takes no focus and no keys).
 * Never blocks: [visible] going true again turns it round at once.
 */
@Composable
fun FoldHost(
    visible: Boolean,
    level: MotionLevel = rememberMotionLevel(),
    content: @Composable (progress: () -> Float, closing: Boolean) -> Unit,
) {
    val p = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible, level) {
        val to = if (visible) 1f else 0f
        val ms = SettingsMotion.foldMs(level)
        if (ms <= 0) p.snapTo(to) else p.animateTo(to, SettingsMotion.spec(ms))
    }
    val alive by remember { derivedStateOf { p.value > 0f } }
    if (visible || alive) content({ p.value }, !visible)
}

/** Where a page sits among the ones Settings flips between: forward is deeper or to the next card. */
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
 * Changes of [key] flip the page: the old one slides off sideways while the new one turns in,
 * forward from the right and back from the left ([forward] says which; it is read when the change
 * happens). The leaving page is inert (no focus) and nothing waits for it.
 */
@Composable
fun <K> FlipHost(
    key: K,
    forward: Boolean,
    modifier: Modifier = Modifier,
    level: MotionLevel = rememberMotionLevel(),
    content: @Composable (K) -> Unit,
) {
    val dir = rememberUpdatedState(if (forward) 1f else -1f)
    val ms = SettingsMotion.flipMs(level)
    // Only while it moves is the page area clipped (the near edge of a turning page grows).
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
            label = "settingsFlip",
        ) { k ->
            val phase = transition.animateFloat(transitionSpec = { SettingsMotion.spec(ms) }, label = "flip") { s ->
                when (s) { EnterExitState.PreEnter -> 1f; EnterExitState.Visible -> 0f; EnterExitState.PostExit -> -1f }
            }
            val leaving = transition.targetState == EnterExitState.PostExit
            Box(
                Modifier
                    .fillMaxSize()
                    .flipLayer({ phase.value * dir.value }, entering = !leaving, level = level)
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
