package app.wiis.launcher.settings.keyboard

import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import app.wiis.launcher.settings.secret
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.LocalUiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.controls.ControlIcon
import app.wiis.launcher.settings.controls.rememberSettingsHost
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keys are 60 dp tall, shrinking evenly on a short screen but never under 40; 4 dp apart, radius 12. */
private val KeyHeight = 60.dp
private val KeyHeightMin = 40.dp
private val KeyGap = 4.dp
/** Below [ShortScreen] the gaps tighten (rows 6, keys 2 apart), so the keys stay 44 dp. */
private val ShortScreen = 380.dp
private val KeyGapShort = 2.dp
private val GapShort = 6.dp
private val KeyShape = RoundedCornerShape(12.dp)
/** Below this key height the field gives up 8 dp. */
private val KeyHeightForShortField = 44.dp
private val FieldHeight = 56.dp
private val FieldHeightShort = 48.dp
private val TopRowHeight = 40.dp
private val PillHeight = 38.dp
private val TouchTarget = 44.dp
private val Gap = 10.dp
private val SidePadding = 12.dp
private val TopPadding = 14.dp
private val BottomPadding = 12.dp
private val RowInset = 24.dp
private val WideKey = 74.dp
private val NarrowKey = 48.dp
private val ActionKeyWidth = 122.dp
/** Words on the keyboard stop growing past this font scale. */
private const val WORD_MAX_SCALE = 1.3f

/** [size] sp that stops growing past [WORD_MAX_SCALE]. */
@Composable
private fun capped(size: Float): TextUnit {
    val scale = LocalDensity.current.fontScale
    return (size * if (scale > WORD_MAX_SCALE) WORD_MAX_SCALE / scale else 1f).sp
}

/** A letter's size: it grows with the font but never past its key. */
@Composable
private fun inKey(size: Float, key: Dp, share: Float): TextUnit = minOf(size, key.value * share / LocalDensity.current.fontScale).sp

/** Holding ⌫: the first repeat after this long, then one character every [DELETE_REPEAT_MS]. */
private const val DELETE_AFTER_MS = 400L
private const val DELETE_REPEAT_MS = 60L

/**
 * A keyboard on the bottom screen while a text field is open on top (the bottom window can't
 * take Android's keyboard). Keys change SharedState.text; the action key sets [TextEntry.done],
 * Cancel clears the entry.
 */
@Composable
fun BottomKeyboard(entry: TextEntry) {
    val host = rememberSettingsHost()
    KeyboardPanel(entry, onEdit = host::editText, onCancel = { host.setText(null) })
}

/** [BottomKeyboard] with its effects passed in: [onEdit] changes the entry, [onCancel] closes it. */
@Composable
fun KeyboardPanel(
    entry: TextEntry,
    onEdit: ((TextEntry) -> TextEntry) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    initial: KeyboardState = KeyboardState(),
) {
    val style = LocalWiis.current
    val feedback = LocalUiFeedback.current
    var state by remember { mutableStateOf(initial) }
    val edit by rememberUpdatedState(onEdit)
    fun tap() = feedback.emit(UiEvent.Move)
    val type: (Char) -> Unit = { key ->
        tap()
        var after = state
        edit { e -> val (text, next) = state.type(e.text, key); after = next; e.copy(text = text) }
        state = after
    }
    val delete: () -> Unit = { tap(); edit { e -> e.copy(text = KeyboardState.backspace(e.text)) } }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val short = maxHeight < ShortScreen
        val gap = if (short) GapShort else Gap
        val keyGap = if (short) KeyGapShort else KeyGap
        val fixed = TopPadding + BottomPadding + TopRowHeight + gap * 3 + keyGap * 4
        val fieldHeight = if ((maxHeight - fixed - FieldHeight) / 5 < KeyHeightForShortField) FieldHeightShort else FieldHeight
        Column(
            Modifier.fillMaxSize().padding(start = SidePadding, end = SidePadding, top = TopPadding, bottom = BottomPadding),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            TopRow(entry, onCancel = { feedback.emit(UiEvent.Back); onCancel() }) { tap(); edit { e -> e.copy(masked = !e.masked) } }
            Field(entry, fieldHeight)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                val key = ((maxHeight - gap - keyGap * 4) / 5).coerceIn(KeyHeightMin, KeyHeight)
                Keys(state, entry.action, key, keyGap, type, delete, onShift = { tap(); state = state.tapShift(System.currentTimeMillis()) }, onPage = { tap(); state = state.togglePage() }) {
                    tap()
                    edit { it.copy(done = true) }
                }
            }
        }
    }
}

/**
 * Cancel, the field's label centred, and Show or Hide for a password or a key (else a gap as wide as Cancel, so the label stays
 * centred). Cancel and Show are drawn 38 dp tall with a 44 dp touch area.
 */
@Composable
private fun TopRow(entry: TextEntry, onCancel: () -> Unit, onShow: () -> Unit) {
    val style = LocalWiis.current
    val label = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = capped(14f), lineHeight = 1.25.em, color = style.text, textAlign = TextAlign.Center)
    Layout(
        content = {
            Pill("Cancel", capped(14f), PaddingValues(horizontal = 16.dp), onClick = onCancel)
            Box {
                if (entry.secret) Pill(if (entry.masked) "Show" else "Hide", capped(13f), PaddingValues(horizontal = 14.dp), lit = !entry.masked, onClick = onShow)
            }
            Text(entry.label, style = label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        modifier = Modifier.fillMaxWidth(),
    ) { (cancel, show, name), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val left = cancel.measure(loose)
        val right = show.measure(loose)
        // The same room at both ends, so the label sits in the middle of the screen.
        val side = maxOf(left.width, right.width)
        val gap = Gap.roundToPx()
        val middle = (constraints.maxWidth - 2 * (side + gap)).coerceAtLeast(0)
        val text = name.measure(loose.copy(minWidth = middle, maxWidth = middle))
        val height = maxOf(TopRowHeight.roundToPx(), text.height)
        layout(constraints.maxWidth, height) {
            left.place(0, (height - left.height) / 2)
            right.place(constraints.maxWidth - right.width, (height - right.height) / 2)
            text.place(side + gap, (height - text.height) / 2)
        }
    }
}

/** A glass pill button, 38 dp drawn inside a 44 dp touch area (which reaches 2 dp past the 40 dp row). */
@Composable
private fun Pill(text: String, size: TextUnit, padding: PaddingValues, lit: Boolean = false, onClick: () -> Unit) {
    val style = LocalWiis.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(Modifier.requiredHeight(TouchTarget).clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .height(PillHeight)
                .glassBox(style, CircleShape)
                // Pressed, it takes the focused tile's fill, as the keys do.
                .then(if (pressed) Modifier.background(style.tileFocused, CircleShape) else if (lit) Modifier.background(style.glassText.copy(alpha = 0.12f), CircleShape) else Modifier)
                .padding(padding),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = keyText(style).copy(fontSize = size, fontWeight = FontWeight.SemiBold), maxLines = 1) }
    }
}

/** The text being typed: dots when masked, then a blinking caret; the end shows when it's long. */
@Composable
private fun Field(entry: TextEntry, height: Dp) {
    val style = LocalWiis.current
    val blink = rememberInfiniteTransition(label = "caret").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(keyframes { durationMillis = 1_000; 1f at 0; 1f at 499; 0f at 500; 0f at 999 }, RepeatMode.Restart),
        label = "caretAlpha",
    )
    val shown = if (entry.masked) KeyboardState.masked(entry.text) else entry.text
    // A long text keeps its end (and the caret) in view.
    val scroll = rememberScrollState()
    LaunchedEffect(shown, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .glassBox(style, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f, fill = false).horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
            Text(
                shown,
                style = TextStyle(
                    fontFamily = style.fonts.body,
                    fontWeight = FontWeight.Medium,
                    fontSize = inKey(20f, height, 0.6f),
                    letterSpacing = 0.03.em,
                    color = style.glassText,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
        Box(Modifier.padding(start = 2.dp).width(2.dp).height(24.dp).alpha(blink.value).background(style.accent, RoundedCornerShape(1.dp)))
        if (entry.text.isEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text("Type here", style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = capped(15f), color = style.glassTextMuted), maxLines = 1)
        }
    }
}

/** The five rows: numbers, three of letters (or symbols) and the bottom row. */
@Composable
private fun Keys(
    state: KeyboardState,
    action: String,
    height: Dp,
    keyGap: Dp,
    type: (Char) -> Unit,
    delete: () -> Unit,
    onShift: () -> Unit,
    onPage: () -> Unit,
    onAction: () -> Unit,
) {
    val letters = state.page == KeyPage.Letters
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(keyGap)) {
        KeyRow(height, keyGap) { KeyboardState.NUMBERS.forEach { CharKey(it, state, height, Modifier.weight(1f), type) } }
        if (letters) {
            KeyRow(height, keyGap) { KeyboardState.LETTERS[0].forEach { CharKey(it, state, height, Modifier.weight(1f), type) } }
            KeyRow(height, keyGap, Modifier.padding(horizontal = RowInset)) { KeyboardState.LETTERS[1].forEach { CharKey(it, state, height, Modifier.weight(1f), type) } }
            KeyRow(height, keyGap) {
                ShiftKey(state.shift, Modifier.width(WideKey), onShift)
                KeyboardState.LETTERS[2].forEach { CharKey(it, state, height, Modifier.weight(1f), type) }
                DeleteKey(Modifier.width(WideKey), delete)
            }
            KeyRow(height, keyGap) {
                SpecialKey("?123", height, Modifier.width(WideKey), onPage)
                SpaceKey(height, Modifier.weight(1f), type)
                ActionKey(action, height, Modifier.width(ActionKeyWidth), onAction)
            }
        } else {
            KeyRow(height, keyGap) { KeyboardState.SYMBOLS[0].forEach { CharKey(it, state, height, Modifier.weight(1f), type) } }
            KeyRow(height, keyGap) { KeyboardState.SYMBOLS[1].forEach { CharKey(it, state, height, Modifier.weight(1f), type) } }
            KeyRow(height, keyGap) {
                KeyboardState.SYMBOLS[2].forEach { CharKey(it, state, height, Modifier.weight(1f), type) }
                DeleteKey(Modifier.width(NarrowKey), delete)
            }
            KeyRow(height, keyGap) {
                SpecialKey("ABC", height, Modifier.width(WideKey), onPage)
                CharKey(KeyboardState.SYMBOLS_BESIDE_SPACE[0], state, height, Modifier.width(NarrowKey), type)
                SpaceKey(height, Modifier.weight(1f), type)
                KeyboardState.SYMBOLS_BESIDE_SPACE.drop(1).forEach { CharKey(it, state, height, Modifier.width(NarrowKey), type) }
                ActionKey(action, height, Modifier.width(ActionKeyWidth), onAction)
            }
        }
    }
}

@Composable
private fun KeyRow(height: Dp, keyGap: Dp, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(keyGap), content = content)

private fun keyText(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 1.2.em, color = style.glassText)

/** The soft grey of Shift, Delete and ?123: the text colour at 9%, no border. */
private fun softFill(style: WiisStyle) = style.glassText.copy(alpha = 0.09f)

/** A key; pressed, it takes the focused tile's fill. [fill] null: glass. */
@Composable
private fun Key(
    modifier: Modifier,
    onTap: () -> Unit,
    fill: Color? = null,
    content: @Composable () -> Unit,
) {
    val style = LocalWiis.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier
            .fillMaxHeight()
            .then(
                when {
                    pressed -> Modifier.background(style.tileFocused, KeyShape).border(1.dp, style.glassBorder, KeyShape)
                    fill != null -> Modifier.background(fill, KeyShape)
                    else -> Modifier.glassBox(style, KeyShape)
                },
            )
            .clip(KeyShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun CharKey(key: Char, state: KeyboardState, height: Dp, modifier: Modifier, type: (Char) -> Unit) {
    val style = LocalWiis.current
    Key(modifier, { type(key) }) { Text(state.label(key).toString(), style = keyText(style).copy(fontSize = inKey(21f, height, 0.6f)), maxLines = 1) }
}

@Composable
private fun SpaceKey(height: Dp, modifier: Modifier, type: (Char) -> Unit) {
    val style = LocalWiis.current
    Key(modifier, { type(' ') }) { Text("space", style = keyText(style).copy(fontSize = minOf(capped(14f).value, inKey(14f, height, 0.6f).value).sp, color = style.glassTextMuted), maxLines = 1) }
}

/** ?123 / ABC: soft grey, so they read apart from the letters. */
@Composable
private fun SpecialKey(label: String, height: Dp, modifier: Modifier, onTap: () -> Unit) {
    val style = LocalWiis.current
    val size = minOf(capped(15f).value, inKey(15f * WORD_MAX_SCALE, height, 0.5f).value).sp
    Key(modifier, onTap, fill = softFill(style)) { Text(label, style = keyText(style).copy(fontSize = size, fontWeight = FontWeight.SemiBold), maxLines = 1) }
}

/** Join, Save and test, Done: dark, on up to two lines. */
@Composable
private fun ActionKey(label: String, height: Dp, modifier: Modifier, onTap: () -> Unit) {
    val style = LocalWiis.current
    val size = minOf(capped(16f).value, inKey(16f * WORD_MAX_SCALE, height, 0.4f).value).sp
    Key(modifier, onTap, fill = style.tabActiveFill) {
        Text(
            label,
            style = keyText(style).copy(fontSize = size, fontWeight = FontWeight.SemiBold, color = style.tabActiveText, textAlign = TextAlign.Center),
            maxLines = 2,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** ⇧: filled once it's on; locked, with a bar under the arrow. */
@Composable
private fun ShiftKey(shift: Shift, modifier: Modifier, onTap: () -> Unit) {
    val style = LocalWiis.current
    val on = shift != Shift.Off
    val fg = if (on) style.tabActiveText else style.glassText
    val spoken = Modifier.semantics {
        contentDescription = "Shift"
        stateDescription = when (shift) { Shift.Off -> "Off"; Shift.Once -> "On"; Shift.Locked -> "Caps lock" }
        role = Role.Button
    }
    Key(modifier.then(spoken), onTap, fill = if (on) style.tabActiveFill else softFill(style)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ControlIcon("shift", 24.dp, fg, strokeUnits = 2f)
            if (shift == Shift.Locked) Box(Modifier.padding(top = 2.dp).width(14.dp).height(2.dp).background(fg, RoundedCornerShape(1.dp)))
        }
    }
}

/** ⌫: deletes on touch, and keeps deleting while held. */
@Composable
private fun DeleteKey(modifier: Modifier, delete: () -> Unit) {
    val style = LocalWiis.current
    val del by rememberUpdatedState(delete)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxHeight()
            .background(if (pressed) style.tileFocused else softFill(style), KeyShape)
            .clip(KeyShape)
            // TalkBack: its name, and a double tap that deletes one character.
            .semantics {
                contentDescription = "Delete"
                role = Role.Button
                onClick { del(); true }
            }
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        pressed = true
                        del()
                        val repeat = launch {
                            delay(DELETE_AFTER_MS)
                            while (true) { del(); delay(DELETE_REPEAT_MS) }
                        }
                        waitForUpOrCancellation()?.consume()
                        repeat.cancel()
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) { ControlIcon("backspace", 24.dp, style.glassText, strokeUnits = 2f) }
}
