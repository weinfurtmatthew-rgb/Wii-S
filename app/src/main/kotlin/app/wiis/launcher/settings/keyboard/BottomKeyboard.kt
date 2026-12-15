package app.wiis.launcher.settings.keyboard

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

/** Key sizes (docs: 46 dp tall, glass, radius 10, 4 dp apart). */
private val KeyHeight = 46.dp
private val KeyGap = 4.dp
private val KeyShape = RoundedCornerShape(10.dp)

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

    Column(modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp)) {
        // Cancel, then the field's label.
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .height(40.dp)
                    .glassBox(style, CircleShape)
                    .clip(CircleShape)
                    .clickable { feedback.emit(UiEvent.Back); onCancel() }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Cancel", style = keyText(style).copy(fontSize = 15.sp)) }
            Spacer(Modifier.width(14.dp))
            Text(
                entry.label,
                style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = style.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Field(entry)
        Spacer(Modifier.weight(1f))
        Keys(state, entry.action, type, delete, onShift = { tap(); state = state.tapShift(System.currentTimeMillis()) }, onPage = { tap(); state = state.togglePage() }) {
            tap()
            edit { it.copy(done = true) }
        }
    }
}

/** The text being typed: dots when masked, then a blinking caret; the end shows when it's long. */
@Composable
private fun Field(entry: TextEntry) {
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
            .height(52.dp)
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
                    fontSize = if (entry.masked) 22.sp else 19.sp,
                    letterSpacing = if (entry.masked) 2.sp else 0.sp,
                    color = style.glassText,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
        Box(Modifier.padding(start = 2.dp).width(2.dp).height(24.dp).alpha(blink.value).background(style.accent, RoundedCornerShape(1.dp)))
    }
}

/** The five rows: numbers, three of letters (or symbols) and the bottom row. */
@Composable
private fun Keys(
    state: KeyboardState,
    action: String,
    type: (Char) -> Unit,
    delete: () -> Unit,
    onShift: () -> Unit,
    onPage: () -> Unit,
    onAction: () -> Unit,
) {
    val letters = state.page == KeyPage.Letters
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KeyGap)) {
        KeyRow { KeyboardState.NUMBERS.forEach { CharKey(it, state, type) } }
        if (letters) {
            KeyRow { KeyboardState.LETTERS[0].forEach { CharKey(it, state, type) } }
            KeyRow {
                Spacer(Modifier.weight(0.5f))
                KeyboardState.LETTERS[1].forEach { CharKey(it, state, type) }
                Spacer(Modifier.weight(0.5f))
            }
            KeyRow {
                ShiftKey(state.shift, onShift)
                KeyboardState.LETTERS[2].forEach { CharKey(it, state, type) }
                DeleteKey(1.5f, delete)
            }
            KeyRow {
                SpecialKey("?123", 1.5f, onPage)
                SpaceKey(6f, type)
                ActionKey(action, 2.5f, onAction)
            }
        } else {
            KeyRow { KeyboardState.SYMBOLS[0].forEach { CharKey(it, state, type) } }
            KeyRow { KeyboardState.SYMBOLS[1].forEach { CharKey(it, state, type) } }
            KeyRow {
                KeyboardState.SYMBOLS[2].forEach { CharKey(it, state, type) }
                DeleteKey(1f, delete)
            }
            KeyRow {
                SpecialKey("ABC", 1.5f, onPage)
                CharKey(KeyboardState.SYMBOLS_BESIDE_SPACE[0], state, type)
                SpaceKey(3.5f, type)
                KeyboardState.SYMBOLS_BESIDE_SPACE.drop(1).forEach { CharKey(it, state, type) }
                ActionKey(action, 2f, onAction)
            }
        }
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().height(KeyHeight), horizontalArrangement = Arrangement.spacedBy(KeyGap), content = content)

private fun keyText(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 20.sp, color = style.glassText)

/** A glass key; pressed, it takes the focused tile's fill. [fill] null: glass. */
@Composable
private fun RowScope.Key(
    weight: Float,
    onTap: () -> Unit,
    fill: Color? = null,
    content: @Composable () -> Unit,
) {
    val style = LocalWiis.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier
            .weight(weight)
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
private fun RowScope.CharKey(key: Char, state: KeyboardState, type: (Char) -> Unit) {
    val style = LocalWiis.current
    Key(1f, { type(key) }) { Text(state.label(key).toString(), style = keyText(style), maxLines = 1) }
}

@Composable
private fun RowScope.SpaceKey(weight: Float, type: (Char) -> Unit) {
    val style = LocalWiis.current
    Key(weight, { type(' ') }) { Text("space", style = keyText(style).copy(fontSize = 14.sp, color = style.glassTextMuted), maxLines = 1) }
}

/** ?123 / ABC: the tile colour, so they read apart from the letters. */
@Composable
private fun RowScope.SpecialKey(label: String, weight: Float, onTap: () -> Unit) {
    val style = LocalWiis.current
    Key(weight, onTap, fill = style.tile) { Text(label, style = keyText(style).copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), maxLines = 1) }
}

@Composable
private fun RowScope.ActionKey(label: String, weight: Float, onTap: () -> Unit) {
    val style = LocalWiis.current
    Key(weight, onTap, fill = style.accent) {
        Text(label, style = keyText(style).copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = style.tabActiveText), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** ⇧: filled once it's on; locked, with a bar under the arrow. */
@Composable
private fun RowScope.ShiftKey(shift: Shift, onTap: () -> Unit) {
    val style = LocalWiis.current
    val on = shift != Shift.Off
    val fg = if (on) style.tabActiveText else style.glassText
    Key(1.5f, onTap, fill = if (on) style.tabActiveFill else style.tile) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ControlIcon("shift", 22.dp, fg, strokeUnits = 1.8f)
            if (shift == Shift.Locked) Box(Modifier.padding(top = 2.dp).width(14.dp).height(2.dp).background(fg, RoundedCornerShape(1.dp)))
        }
    }
}

/** ⌫: deletes on touch, and keeps deleting while held. */
@Composable
private fun RowScope.DeleteKey(weight: Float, delete: () -> Unit) {
    val style = LocalWiis.current
    val del by rememberUpdatedState(delete)
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier
            .weight(weight)
            .fillMaxHeight()
            .background(if (pressed) style.tileFocused else style.tile, KeyShape)
            .clip(KeyShape)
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
    ) { ControlIcon("backspace", 24.dp, style.glassText, strokeUnits = 1.6f) }
}
