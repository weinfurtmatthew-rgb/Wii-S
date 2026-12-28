package app.wiis.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp

/**
 * The focusable unit for both screens, driven entirely by theme tokens:
 * focus scale/lift/spring, idle bob, focus ring (width, gap, colour), glow, soft or hard shadow,
 * press-in, fill colours and border. Works with touch, D-pad and gamepad.
 *
 * Gamepad: A confirms, Y is the secondary action. D-pad moves focus; when there is nowhere to go
 * it plays the "bump" feedback instead of doing nothing silently. With [onLongClick], holding A
 * (motion.holdMs) does that instead, and letting go then does nothing more.
 *
 * @param clickSound feedback for a confirm; null when the caller emits its own (e.g. a game
 *   launch reports Launch or Error once the outcome is known).
 * @param ring false for elements that show focus another way (e.g. tabs).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WiisTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSecondary: (() -> Unit)? = null,
    shape: Shape? = null,
    fill: Color? = null,
    fillFocused: Color? = null,
    clickSound: UiEvent? = UiEvent.Select,
    ring: Boolean = true,
    elevated: Boolean = true,
    /** Corner radius of the focus ring's tile; when null it follows the tile's own shape. */
    ringRadius: androidx.compose.ui.unit.Dp? = null,
    /** False: no grow, lift or bob on focus (the dock shows focus with its gliding highlight). */
    grow: Boolean = true,
    /** Holding A (or a long press): e.g. picking a tile up to move it. */
    onLongClick: (() -> Unit)? = null,
    /** True while something else draws this tile (the launch sequence's 3D card): the tile stays composed and focused but draws nothing. */
    hidden: Boolean = false,
    /** The shadow's colour when not the theme's (a coloured tile tints its own). */
    shadowColor: Color? = null,
    /** True for a tile whose face is art: it gets the raised shadow only, no lip or highlight over the art. */
    art: Boolean = false,
    /** State marks (the arranging dashes, a card's colour outline): drawn over the content and its lip. */
    marks: (@Composable BoxScope.(focused: Boolean) -> Unit)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val style = LocalWiis.current
    val spec = style.spec
    val motion = spec.motion
    val feedback = LocalUiFeedback.current
    val focusManager = LocalFocusManager.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val touchPressed by interaction.collectIsPressedAsState()
    var padPressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var hold by remember { mutableStateOf<Job?>(null) }
    var held by remember { mutableStateOf(false) }
    val pressed = touchPressed || padPressed
    val tileShape = shape ?: style.tileShape

    LaunchedEffect(focused) { if (focused) feedback.emit(UiEvent.Move) }

    val reduce = motion.reduceMotion
    val focusState = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = if (reduce) tween(120) else spring(motion.damping.coerceIn(0.05f, 2f), motion.stiffness.coerceIn(10f, 20_000f)),
        label = "focus",
    )
    val focusProgress by focusState
    val shadowProgress = remember { { focusState.value } }
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (reduce) tween(60) else spring(1f, 1_500f),
        label = "press",
    )
    val bob = if (focused && motion.idleBob && !reduce) {
        val transition = rememberInfiniteTransition(label = "bob")
        transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(motion.idleBobPeriodMs.coerceAtLeast(200) / 2, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bobValue",
        ).value
    } else {
        0f
    }

    val ringWidth = spec.shape.focusRingWidth.dp
    val themeRadius = spec.shape.tileRadius.dp
    val baseFill = fill ?: style.tile
    val focusFill = fillFocused ?: style.tileFocused
    // A tile of glass is a raised card: shaded, with the lip and light inside its edge.
    val glassCard = elevated && baseFill == style.glassFill && focusFill == style.glassFill

    Box(
        modifier
            .then(if (hidden) Modifier.graphicsLayer { alpha = 0f } else Modifier)
            // Keys and focus sit outside the layer that grows, lifts and bobs the focused tile, so
            // focus search sees the tile where it is laid out. Otherwise a lifted tile's neighbours
            // count as "below" it and holding Down bounces along the row.
            .onKeyEvent { e ->
                when (e.key) {
                    Key.ButtonA -> {
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                            padPressed = true
                            held = false
                            hold?.cancel()
                            if (onLongClick != null) {
                                hold = scope.launch {
                                    delay(motion.holdMs.coerceIn(150, 3_000).toLong())
                                    held = true
                                    padPressed = false
                                    onLongClick()
                                }
                            }
                        }
                        if (e.type == KeyEventType.KeyUp) {
                            hold?.cancel()
                            padPressed = false
                            if (!held) { clickSound?.let(feedback::emit); onClick() }
                            held = false
                        }
                        true
                    }
                    Key.ButtonY -> {
                        if (onSecondary == null) return@onKeyEvent false
                        if (e.type == KeyEventType.KeyUp) { feedback.emit(UiEvent.Select); onSecondary() }
                        true
                    }
                    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val direction = when (e.key) {
                            Key.DirectionLeft -> FocusDirection.Left
                            Key.DirectionRight -> FocusDirection.Right
                            Key.DirectionUp -> FocusDirection.Up
                            else -> FocusDirection.Down
                        }
                        if (!focusManager.moveFocus(direction)) feedback.emit(UiEvent.Bump)
                        true
                    }
                    else -> false
                }
            }
            .combinedClickable(interactionSource = interaction, indication = null, onLongClick = onLongClick) {
                clickSound?.let(feedback::emit)
                onClick()
            }
            .graphicsLayer {
                // A big card grows by at most focusGrowMax dp per side; small tiles grow by focusScale.
                val longest = maxOf(size.width, size.height)
                val growCap = if (longest > 0f) 1f + 2f * motion.focusGrowMax.coerceAtLeast(0).dp.toPx() / longest else motion.focusScale
                val focusScale = minOf(motion.focusScale, growCap)
                val scale = (if (grow) 1f + (focusScale - 1f) * focusProgress else 1f) * (1f - (1f - motion.pressScale) * pressProgress)
                scaleX = scale
                scaleY = scale
                translationY = if (grow) (-motion.focusLift * focusProgress + motion.idleBobAmplitude * bob).dp.toPx() else 0f
            }
            .drawWithContent {
                drawContent()
                if (ring && ringWidth.value > 0f && focusProgress > 0.01f) {
                    // The ring follows the tile's own corners (a circle, a rounded square), unless told a radius.
                    val corner = ringRadius?.toPx() ?: when (val o = tileShape.createOutline(size, layoutDirection, this)) {
                        is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
                        is Outline.Rectangle -> 0f
                        else -> themeRadius.toPx()
                    }
                    drawFocusRing(style, corner, focusProgress)
                }
            },
        // A fixed-size tile (caller sets width/height) hands its size to the content; a free-sized
        // one (a tab, a button) wraps its content.
        propagateMinConstraints = true,
    ) {
        if (elevated && spec.shape.shadow == "hard") {
            val off = spec.shape.shadowOffset.dp
            Box(Modifier.matchParentSize().offset(off, off).background(style.shadowColor, tileShape))
        }
        val glowStrength = spec.colors.focusGlowStrength.coerceIn(0f, 1f)
        if (elevated && glowStrength > 0f && focusProgress > 0.01f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = glowStrength * focusProgress.coerceIn(0f, 1f)
                        val blur = 22.dp.toPx()
                        renderEffect = BlurEffect(blur, blur, TileMode.Decal)
                        scaleX = 1.04f
                        scaleY = 1.06f
                    }
                    .background(style.focusGlow, tileShape),
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .then(if (elevated) Modifier.raisedShadow(style, tileShape, shadowColor ?: style.shadowColor, shadowProgress) else Modifier)
                .clip(tileShape)
                .then(
                    if (glassCard) Modifier.background(style.glassShade)
                    else Modifier.background(lerp(baseFill, focusFill, focusProgress.coerceIn(0f, 1f))),
                )
                .then(
                    if (spec.shape.tileBorderWidth > 0) Modifier.border(spec.shape.tileBorderWidth.dp, style.tileBorder, tileShape) else Modifier,
                ),
        )
        Box(Modifier.clip(tileShape).then(if (glassCard && !art) Modifier.glassBevel(style, tileShape) else Modifier)) { content(focused) }
        if (marks != null) Box(Modifier.matchParentSize().clip(tileShape)) { marks(focused) }
    }
}

/**
 * The focus ring round what is drawn here, whose corner is [corner] px: the theme's gap clear of it,
 * with the line inside it on light cards. Everything that takes focus wears this one.
 */
fun DrawScope.drawFocusRing(style: WiisStyle, corner: Float, alpha: Float = 1f) {
    val shape = style.spec.shape
    val width = shape.focusRingWidth.dp.toPx()
    val gap = shape.focusRingGap.dp.toPx()
    if (width <= 0f) return
    style.focusEdge?.let { drawFocusEdge(it, alpha, Offset.Zero, size, corner, gap, width, shape.focusEdgeWidth.dp.toPx()) }
    val outset = gap + width / 2
    val r = corner + outset
    drawRoundRect(
        color = style.focusRing.copy(alpha = style.focusRing.alpha * alpha.coerceIn(0f, 1f)),
        topLeft = Offset(-outset, -outset),
        size = Size(size.width + outset * 2, size.height + outset * 2),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(width),
    )
}

/**
 * The thin line inside the focus ring, drawn before the ring round the target at [topLeft] with
 * [corner]: it lies against the ring's inner side in the [gap] ([edge] wide, never over the target)
 * and runs half a dp under the ring, so no seam shows. Nothing without a gap, a ring or a width.
 */
fun DrawScope.drawFocusEdge(color: Color, alpha: Float, topLeft: Offset, size: Size, corner: Float, gap: Float, ringWidth: Float, edge: Float) {
    if (gap <= 0f || ringWidth <= 0f || edge <= 0f) return
    val inner = (gap - edge).coerceAtLeast(0f)
    val outer = gap + minOf(0.5.dp.toPx(), ringWidth)
    val out = (inner + outer) / 2
    val r = corner + inner + 0.5.dp.toPx()
    drawRoundRect(
        color = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)),
        topLeft = Offset(topLeft.x - out, topLeft.y - out),
        size = Size(size.width + out * 2, size.height + out * 2),
        cornerRadius = CornerRadius(r, r),
        style = Stroke(outer - inner),
    )
}
