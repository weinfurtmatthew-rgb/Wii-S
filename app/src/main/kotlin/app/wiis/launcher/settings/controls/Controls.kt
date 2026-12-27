package app.wiis.launcher.settings.controls

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.CoroutineStart
import app.wiis.launcher.settings.keyboard.softFill
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.settings.rememberMotionLevel
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.LocalUiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.TILE_ICON_PATHS
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.WiisTile
import app.wiis.launcher.graph
import app.wiis.launcher.settings.cardAccent
import app.wiis.system.controls.SystemControls
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** True on the bottom screen: controls are drawn for fingers (bigger, dragged, no focus ring). */
val LocalTouchScreen = staticCompositionLocalOf { false }

/**
 * The device controls Settings and the quick panels read and change. Null (the default): the
 * app's own (AppGraph.systemControls). Screenshot tests and samples provide a
 * PreviewSystemControls here, so nothing needs the app's graph.
 */
val LocalSystemControls = staticCompositionLocalOf<SystemControls?> { null }

/** [LocalSystemControls], or the app's own when none is provided. */
@Composable
fun rememberSystemControls(): SystemControls {
    LocalSystemControls.current?.let { return it }
    val context = LocalContext.current
    return remember(context) { context.graph.systemControls }
}

/*
 * The controls Settings, the quick panel and the bottom screen share (docs/SETTINGS.md,
 * "Controls"). Each works with the controller on top (focus, A, Left/Right) and with touch on
 * the bottom screen (LocalTouchScreen). They sit on glass, so they draw with the glass text
 * colours; every colour is a theme token.
 */

/** How tall a control row is: 48 dp on top (docs: switches, sliders, choice rows), 52 dp for fingers. */
private val TopRow = 48.dp
private val TouchRow = 52.dp
private const val ROW_RADIUS = 14

/** Left/Right on a slider: the first step at once, then one every [REPEAT_MS] while held, after [REPEAT_AFTER_MS]. */
private const val REPEAT_AFTER_MS = 300L
private const val REPEAT_MS = 120L

/** A row with a label and an On/Off switch. A or a tap flips it. */
@Composable
fun SettingSwitch(
    label: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** A line icon before the label (TILE_ICON_PATHS or [ControlIcon]'s own). */
    icon: String? = null,
    /** The row's least height (the panels' rows are lower than a Settings page's). */
    height: Dp? = null,
    /** As [SettingChoiceRow]'s. */
    tight: Boolean = false,
) {
    val style = LocalWiis.current
    ControlRow(onClick = { onChange(!on) }, modifier = modifier, enabled = enabled, height = height, grows = true) {
        RowIcon(icon, if (tight) 8.dp else 12.dp)
        Text(label, style = if (tight) panelLabel(style) else rowLabel(style), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Text(if (on) "On" else "Off", style = if (tight) panelValue(style) else rowValue(style), maxLines = 1)
        Spacer(Modifier.width(10.dp))
        SwitchPill(on)
    }
}

/** The 44 × 26 pill: the card's colour (else the accent) with its knob at the right when on, a quiet track when off. */
@Composable
fun SwitchPill(on: Boolean, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val reduce = style.spec.motion.reduceMotion
    val t by animateFloatAsState(if (on) 1f else 0f, if (reduce) tween(0) else tween(160), label = "switch")
    val track = androidx.compose.ui.graphics.lerp(style.glassText.copy(alpha = 0.16f), cardAccent(), t)
    Box(modifier.size(44.dp, 26.dp).clip(CircleShape).background(track)) {
        Box(
            Modifier
                .offset(x = (3 + 18 * t).dp, y = 3.dp)
                .size(20.dp)
                .background(if (t > 0.5f) style.tabActiveText else style.glassFill, CircleShape)
                .then(if (t > 0.5f) Modifier else Modifier.border(1.dp, style.glassText.copy(alpha = 0.12f), CircleShape)),
        )
    }
}

/** The shortest a slider's track gets beside its name. */
private val MIN_TRACK = 80.dp
// What rows lay out and measure with: beside a track, around a value and between a fact and its value.
private val TRACK_GAP = 12.dp
private val VALUE_GAP = 10.dp
private val VALUE_MAX = 170.dp
private val HANDS_OFF_GAP = 6.dp
private val HANDS_OFF_ICON = 13.dp
private val FACT_GAP = 12.dp

/**
 * A slider 0..1 with [valueText]; Left/Right move it by [step] (held: repeats every 120 ms), or
 * drag it. On top it keeps Left and Right, so focus doesn't move off it sideways.
 */
@Composable
fun SettingSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    valueText: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    step: Float = 0.05f,
    icon: String? = null,
    /** False: no number beside the track (a big value above already shows it); [valueText] is still spoken. */
    showValue: Boolean = true,
    /** False: no name beside the track (the icon says it); [label] is then spoken. */
    showLabel: Boolean = true,
    /** A white thumb with a 2 dp ring in the fill colour, instead of a filled one. */
    ringThumb: Boolean = false,
    height: Dp? = null,
    /** The row's fill; a card of its own (the Quick page) passes a clear one and draws behind. */
    fill: Color? = null,
    radius: Int = ROW_RADIUS,
    /** The least room for the name beside the track. */
    labelMin: Dp? = null,
    labelStyle: TextStyle? = null,
    valueWidth: Dp = 44.dp,
) {
    val style = LocalWiis.current
    val touch = LocalTouchScreen.current
    val feedback = LocalUiFeedback.current
    // What the slider shows: the last value set here, until the device reports a new one.
    var shown by remember { mutableFloatStateOf(value.coerceIn(0f, 1f)) }
    LaunchedEffect(value) { shown = value.coerceIn(0f, 1f) }
    val change by rememberUpdatedState(onChange)

    fun stepBy(direction: Int, first: Boolean): Boolean {
        val next = (shown + direction * step).coerceIn(0f, 1f)
        // Snap to the step grid so 0% and 100% are always reachable.
        val snapped = if (step > 0f) (Math.round(next / step) * step).coerceIn(0f, 1f) else next
        if (abs(snapped - shown) < 1e-4f) {
            if (first) feedback.emit(UiEvent.Bump)
            return false
        }
        shown = snapped
        change(snapped)
        feedback.emit(UiEvent.Move)
        return true
    }

    val keys = if (touch) Modifier else {
        val scope = rememberCoroutineScope()
        var repeat by remember { mutableStateOf<Job?>(null) }
        DisposableEffect(Unit) { onDispose { repeat?.cancel() } }
        Modifier
            .onFocusChanged { if (!it.isFocused) { repeat?.cancel(); repeat = null } }
            .onPreviewKeyEvent { e ->
                val direction = when (e.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onPreviewKeyEvent false
                }
                when (e.type) {
                    KeyEventType.KeyDown -> if (enabled && e.nativeKeyEvent.repeatCount == 0) {
                        repeat?.cancel()
                        stepBy(direction, first = true)
                        repeat = scope.launch {
                            delay(REPEAT_AFTER_MS)
                            while (stepBy(direction, first = false)) delay(REPEAT_MS)
                        }
                    }
                    KeyEventType.KeyUp -> { repeat?.cancel(); repeat = null }
                }
                // Android's own repeats (and a disabled slider) are kept too: focus stays here.
                true
            }
    }

    val spoken = if (showValue && showLabel) Modifier else Modifier.semantics(mergeDescendants = true) {
        if (!showLabel) contentDescription = label
        stateDescription = valueText
    }
    val measurer = rememberTextMeasurer()
    val valueStyle = rowValue(style).copy(color = style.glassText, fontWeight = FontWeight.SemiBold)
    val name = labelStyle ?: rowLabel(style)
    ControlRow(
        onClick = {}, modifier = modifier.then(keys).then(spoken), enabled = enabled, clickSound = null, grows = true,
        radius = radius, fill = fill, fillFocused = fill, height = height,
        // A set height is the whole touch area: the track takes all of it.
        inset = if (height != null && touch) 0.dp else 4.dp,
    ) { focused ->
        RowIcon(icon)
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            fun width(text: String, s: TextStyle) = measurer.measure(text, s, softWrap = false, maxLines = 1).size.width
            val density = LocalDensity.current
            val least = labelMin ?: if (touch) 92.dp else 82.dp
            // The widest the number gets, so the track doesn't change length while it moves.
            val number = with(density) { maxOf(valueWidth.roundToPx(), if (showValue) width("100%", valueStyle) else 0).toDp() }
            val named = if (showLabel) with(density) { maxOf(width(label, name).toDp(), least) } + TRACK_GAP else 0.dp
            val beside = named + MIN_TRACK + (if (showValue) TRACK_GAP + number else 0.dp) <= maxWidth
            val track: @Composable RowScope.() -> Unit = {
                SliderTrack(
                    shown,
                    enabled = enabled,
                    focused = focused,
                    onDrag = if (touch && enabled) ({ v -> if (abs(v - shown) > 1e-4f) { shown = v; change(v) } }) else null,
                    modifier = Modifier.weight(1f),
                    ringThumb = ringThumb,
                    height = height,
                )
                if (showValue) {
                    Spacer(Modifier.width(TRACK_GAP))
                    Text(valueText, style = valueStyle, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(number))
                }
            }
            if (beside || !showLabel) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showLabel) {
                        Text(label, style = name, modifier = Modifier.widthIn(min = least))
                        Spacer(Modifier.width(TRACK_GAP))
                    }
                    track()
                }
            } else {
                // Large text: the name has its own lines over the track.
                Column {
                    Text(label, style = name)
                    Row(verticalAlignment = Alignment.CenterVertically, content = track)
                }
            }
        }
    }
}

/** The track: filled with the card's colour (else the accent) up to [value], a round thumb at its end; dragged or tapped on the bottom screen. */
@Composable
private fun SliderTrack(value: Float, enabled: Boolean, focused: Boolean, onDrag: ((Float) -> Unit)?, modifier: Modifier, ringThumb: Boolean = false, height: Dp? = null) {
    val style = LocalWiis.current
    val touch = onDrag != null
    val fill = if (enabled) cardAccent() else style.glassTextMuted
    val trackH = if (touch) 8.dp else 6.dp
    val thumb = if (touch) { if (ringThumb) 24.dp else 22.dp } else if (focused) 18.dp else 14.dp
    val drag by rememberUpdatedState(onDrag)
    BoxWithConstraints(
        modifier
            .height(if (touch) height ?: TouchRow else 28.dp)
            .then(
                if (!touch) Modifier else Modifier.pointerInput(Unit) {
                    // Tap anywhere on the track, or drag along it; the pager doesn't get this swipe.
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        drag?.invoke((down.position.x / w).coerceIn(0f, 1f))
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) { change.consume(); break }
                            change.consume()
                            drag?.invoke((change.position.x / w).coerceIn(0f, 1f))
                        }
                    }
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        val inset = thumb / 2
        val width = maxWidth - thumb
        Box(Modifier.padding(horizontal = inset).fillMaxWidth().height(trackH).clip(CircleShape).background(style.glassText.copy(alpha = 0.14f)))
        Box(
            Modifier
                .padding(start = inset)
                .width(width * value.coerceIn(0f, 1f))
                .height(trackH)
                .clip(CircleShape)
                .background(fill),
        )
        Box(
            Modifier
                .offset(x = width * value.coerceIn(0f, 1f))
                .size(thumb)
                .background(if (ringThumb) style.glassFill.copy(alpha = 1f) else fill, CircleShape)
                .border(if (ringThumb) 2.dp else if (touch) 3.dp else 2.dp, if (ringThumb) fill else style.glassFill, CircleShape),
        )
    }
}

/** A full-width button; [primary] is the page's main action; [handsOff] adds the "opens Android" arrow. */
@Composable
fun SettingButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    handsOff: Boolean = false,
    enabled: Boolean = true,
    /** False: as wide as its label (an inline button in a page row), the same pill otherwise. */
    fullWidth: Boolean = true,
    /** Touch screen, on the page itself: the glass fill with a line round it, so it shows on any background. */
    outlined: Boolean = false,
) {
    val style = LocalWiis.current
    val fg = if (primary) style.tabActiveText else style.glassText
    ControlRow(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        radius = 24,
        // Dark: the theme's tile colour is lost on the navy card, so a plain button is a see-through wash of the text colour.
        fill = if (primary) style.accent else if (outlined) style.glassFill else if (style.glassIsDark) softFill(style) else null,
        fillFocused = if (primary) style.accent else null,
        outline = if (outlined) BorderStroke(1.5.dp, style.glassTextMuted) else null,
        height = 48.dp,
        center = true,
        fullWidth = fullWidth,
        grows = true,
    ) {
        // Two lines rather than cut; the arrow keeps its place beside them.
        Text(
            label,
            style = rowLabel(style).copy(color = fg, fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).then(if (fullWidth) Modifier else Modifier.padding(horizontal = 8.dp)),
        )
        if (handsOff) {
            Spacer(Modifier.width(6.dp))
            ControlIcon("handsOff", 14.dp, fg.copy(alpha = 0.8f))
        }
    }
}

/** A choice showing its current [value] and a chevron; A opens the choice popup. */
@Composable
fun SettingChoiceRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    /** The row hands off to an Android (or AYN) screen: the small arrow after the label. */
    handsOff: Boolean = false,
    enabled: Boolean = true,
    height: Dp? = null,
    /** The narrow quick panel: the mock-up's smaller words, closer together, so the value stays beside its name. */
    tight: Boolean = false,
) {
    val style = LocalWiis.current
    val measurer = rememberTextMeasurer()
    val valueGap = if (tight) 4.dp else VALUE_GAP
    ControlRow(onClick = onClick, modifier = modifier, enabled = enabled, height = height, grows = true) {
        RowIcon(icon, if (tight) 8.dp else 12.dp)
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            val nameStyle = if (tight) panelLabel(style) else rowLabel(style)
            val valueStyle = if (tight) panelValue(style) else rowValue(style)
            fun width(text: String, s: TextStyle) = measurer.measure(text, s, softWrap = false, maxLines = 1).size.width
            val density = LocalDensity.current
            val extra = with(density) { (valueGap + if (handsOff) HANDS_OFF_GAP + HANDS_OFF_ICON else 0.dp).roundToPx() }
            val beside = width(label, nameStyle) + minOf(width(value, valueStyle), with(density) { VALUE_MAX.roundToPx() }) + extra <= constraints.maxWidth
            val name: @Composable (Modifier) -> Unit = { m ->
                Row(m, verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = nameStyle, modifier = Modifier.weight(1f, fill = false))
                    if (handsOff) {
                        Spacer(Modifier.width(HANDS_OFF_GAP))
                        ControlIcon("handsOff", HANDS_OFF_ICON, style.glassTextMuted)
                    }
                }
            }
            // Beside its name the value is one line; under it, with large text, two rather than cut.
            val shown: @Composable (Modifier) -> Unit = { m -> Text(value, style = valueStyle, maxLines = if (beside) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = m) }
            if (beside) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    name(Modifier.weight(1f))
                    Spacer(Modifier.width(valueGap))
                    shown(Modifier.widthIn(max = VALUE_MAX))
                }
            } else {
                // Large text: the value goes under the name, which then has the row.
                Column {
                    name(Modifier.fillMaxWidth())
                    shown(Modifier.fillMaxWidth())
                }
            }
        }
        Spacer(Modifier.width(if (tight) 2.dp else 4.dp))
        ControlIcon("chevron", 16.dp, style.glassTextMuted)
    }
}

/** Up to 4 options inline (touch): (id, label) pairs, [selected] filled. */
@Composable
fun SettingChips(options: List<Pair<String, String>>, selected: String?, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val touch = LocalTouchScreen.current
    val feedback = LocalUiFeedback.current
    val shape = RoundedCornerShape(24.dp)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (id, label) ->
            val on = id == selected
            val fg = if (on) style.tabActiveText else style.glassText
            val text: @Composable () -> Unit = {
                Text(
                    label,
                    style = rowValue(style).copy(color = fg, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, fontSize = 14.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
            if (touch) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(shape)
                        .background(if (on) style.tabActiveFill else style.tile)
                        .clickable { feedback.emit(UiEvent.Select); onPick(id) },
                    contentAlignment = Alignment.Center,
                ) { text() }
            } else {
                WiisTile(
                    onClick = { onPick(id) },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = shape,
                    fill = if (on) style.tabActiveFill else style.tile,
                    fillFocused = if (on) style.tabActiveFill else style.tileFocused,
                    elevated = false,
                    ringRadius = 24.dp,
                    grow = false,
                ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { text() } }
            }
        }
    }
}

/** A fact: the name and its value on one line, the value under the name when they don't both fit. Both wrap; neither is cut. */
@Composable
fun SettingFact(label: String, value: String, modifier: Modifier = Modifier) {
    val style = LocalWiis.current
    val labelStyle = rowValue(style)
    val valueStyle = rowValue(style).copy(color = style.glassText, fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 26.dp), contentAlignment = Alignment.CenterStart) {
        fun width(text: String, s: TextStyle) = measurer.measure(text, s, softWrap = false, maxLines = 1).size.width
        if (width(label, labelStyle) + width(value, valueStyle) + with(LocalDensity.current) { FACT_GAP.roundToPx() } <= constraints.maxWidth) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = labelStyle, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(FACT_GAP))
                Text(value, style = valueStyle)
            }
        } else {
            Column {
                Text(label, style = labelStyle, modifier = Modifier.fillMaxWidth())
                Text(value, style = valueStyle, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ---- Parts ------------------------------------------------------------------------------------

private fun panelLabel(style: WiisStyle) = rowLabel(style).copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
private fun panelValue(style: WiisStyle) = rowValue(style).copy(fontWeight = FontWeight.Medium, fontSize = 12.sp)
internal fun rowLabel(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = style.glassText)
internal fun rowValue(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Normal, fontSize = 13.sp, color = style.glassTextMuted)

@Composable
private fun RowScope.RowIcon(icon: String?, gap: Dp = 12.dp) {
    if (icon == null) return
    ControlIcon(icon, 20.dp, LocalWiis.current.glassText)
    Spacer(Modifier.width(gap))
}

/**
 * One control's row: a focusable WiisTile on top (ring, fill, Move sound; no grow so the
 * text stays still), a plain tap target on the bottom screen (no focus ring, ≥ 48 dp).
 */
@Composable
private fun ControlRow(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    radius: Int = ROW_RADIUS,
    fill: Color? = null,
    fillFocused: Color? = null,
    height: Dp? = null,
    center: Boolean = false,
    fullWidth: Boolean = true,
    clickSound: UiEvent? = UiEvent.Select,
    /** A line round the row (touch only). */
    outline: BorderStroke? = null,
    /** [height] is the least: the row is taller when its content is (a label on two lines). */
    grows: Boolean = false,
    /** A growing row's room above and below its content. */
    inset: Dp = 4.dp,
    content: @Composable RowScope.(focused: Boolean) -> Unit,
) {
    val style = LocalWiis.current
    val touch = LocalTouchScreen.current
    val feedback = LocalUiFeedback.current
    val shape = RoundedCornerShape(radius.dp)
    // A set height is taken as given (at least the 44 dp a finger needs below).
    val h = height?.let { if (touch) maxOf(it, 44.dp) else it } ?: if (touch) TouchRow else TopRow
    val arrangement = if (center) Arrangement.Center else Arrangement.Start
    val dim = if (enabled) Modifier else Modifier.alpha(0.5f)
    val tall = if (grows) Modifier.heightIn(min = h) else Modifier.height(h)
    val inside = if (grows) Modifier.padding(vertical = inset) else Modifier
    if (touch) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val base = fill ?: style.tile
        Row(
            modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .then(tall)
                .clip(shape)
                .background(if (pressed) fillFocused ?: style.tileFocused else base)
                .then(if (outline != null) Modifier.border(outline, shape) else Modifier)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                    clickSound?.let(feedback::emit)
                    onClick()
                }
                .then(dim)
                .padding(horizontal = 16.dp)
                .then(inside),
            horizontalArrangement = arrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) { content(false) }
    } else {
        // Focus moving into a control that is cut off by its scrolling pane brings it into view, with room for the fade.
        val bring = remember { BringIntoViewRequester() }
        val scope = rememberCoroutineScope()
        // Motion Off: asked at once, so the press that moves focus also puts the row in place.
        val start = if (rememberMotionLevel() == MotionLevel.Off) CoroutineStart.UNDISPATCHED else CoroutineStart.DEFAULT
        var size by remember { mutableStateOf(IntSize.Zero) }
        val me = remember { FocusRequester() }
        val holder = LocalControlFocus.current
        val margin = with(LocalDensity.current) { 32.dp.toPx() }
        WiisTile(
            onClick = { if (enabled) onClick() else feedback.emit(UiEvent.Bump) },
            modifier = modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .then(tall)
                .focusRequester(me)
                .bringIntoViewRequester(bring)
                .onSizeChanged { size = it }
                .onFocusChanged { f ->
                    if (f.isFocused) holder?.focused = me else if (holder?.focused === me) holder.focused = null
                    if (f.isFocused) scope.launch(start = start) { bring.bringIntoView(Rect(0f, -margin, size.width.toFloat(), size.height + margin)) }
                },
            shape = shape,
            fill = fill ?: style.tile,
            fillFocused = fillFocused ?: style.tileFocused,
            clickSound = if (enabled) clickSound else null,
            elevated = false,
            ringRadius = radius.dp,
            grow = false,
        ) { focused ->
            Row(
                (if (grows) (if (fullWidth) Modifier.fillMaxWidth() else Modifier).heightIn(min = h) else if (fullWidth) Modifier.fillMaxSize() else Modifier.fillMaxHeight())
                    .then(dim).padding(horizontal = 14.dp).then(inside),
                horizontalArrangement = arrangement,
                verticalAlignment = Alignment.CenterVertically,
            ) { content(focused) }
        }
    }
}

/** The control on the top screen that has focus, so a popup opened from it can give focus back. */
class ControlFocus { var focused: FocusRequester? = null }

val LocalControlFocus = staticCompositionLocalOf<ControlFocus?> { null }

/**
 * Line icons the controls use beyond TILE_ICON_PATHS (original drawings on the 24-unit grid):
 * "chevron", "handsOff" (opens Android), "airplane", "music", "moon", "close", "check", "shift", "backspace".
 */
val CONTROL_ICON_PATHS: Map<String, String> = mapOf(
    "chevron" to "M9.5 6l6 6-6 6",
    "handsOff" to "M9 5h10v10M19 5L6 18",
    "airplane" to "M12 3c1 0 1.6.9 1.6 2v4.6l6.9 4v2.1l-6.9-2.1v4.2l2.1 1.6V21L12 20l-3.7 1v-1.6l2.1-1.6v-4.2l-6.9 2.1v-2.1l6.9-4V5c0-1.1.6-2 1.6-2z",
    "music" to "M9 17.5V6l10-2.5V15M9 17.5a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0M19 15a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0",
    "moon" to "M19.5 14.6A7.8 7.8 0 0 1 9.4 4.5a7.8 7.8 0 1 0 10.1 10.1z",
    "close" to "M6.5 6.5l11 11M17.5 6.5l-11 11",
    "check" to "M5 12.5l4.5 4.5L19 7.5",
    "shift" to "M12 4.5l7 7.5h-4v6.5H9V12H5z",
    "backspace" to "M9 5.5h10a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H9l-6-6.5zM11.8 9.3l5.4 5.4M17.2 9.3l-5.4 5.4",
)

/** A line icon from [CONTROL_ICON_PATHS] or TILE_ICON_PATHS ("settings" when neither has [id]). */
@Composable
fun ControlIcon(id: String, size: Dp, color: Color, modifier: Modifier = Modifier, strokeUnits: Float = 1.9f) {
    val d = CONTROL_ICON_PATHS[id] ?: TILE_ICON_PATHS[id] ?: TILE_ICON_PATHS.getValue("settings")
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val p = Path().apply { addPath(path) }
        p.transform(Matrix().apply { scale(u, u) })
        drawPath(p, color, style = Stroke(width = strokeUnits * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
