package app.wiis.launcher.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import app.wiis.designsystem.ColorTokens
import app.wiis.designsystem.toColorOr
import app.wiis.launcher.settings.rows.ChoicePreview
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.WiisTile
import app.wiis.launcher.home.MenuRow
import app.wiis.launcher.home.PopupLayer
import app.wiis.launcher.home.PopupTitle
import app.wiis.launcher.settings.controls.SettingSwitch
import app.wiis.launcher.settings.rows.ChoiceOption
import app.wiis.launcher.settings.rows.muted
import app.wiis.launcher.settings.rows.rememberChoice
import app.wiis.launcher.settings.rows.rememberConfirm
import app.wiis.launcher.settings.rows.strong
import app.wiis.launcher.ui.ActionTile

/**
 * The popup over the top screen's Settings for [popup]; [onDismiss] is B (and Cancel).
 * [balloon] is how far it has inflated from the status pill (1 open); [closing] popups take no focus. [entry] is the
 * text being typed (kept for a Text popup that is deflating, after the field was cleared). [hintTop] is where the hint bar
 * starts (px from the top of the screen): a popup never reaches down onto it.
 */
@Composable
fun SettingsPopupView(
    popup: SettingsPopup,
    onDismiss: () -> Unit,
    balloon: Balloon? = null,
    closing: Boolean = false,
    entry: TextEntry? = null,
    hintTop: () -> Int = { Int.MAX_VALUE },
) {
    Box(Modifier.fillMaxSize().then(if (closing) Modifier.focusProperties { canFocus = false } else Modifier)) {
        when (popup) {
            is SettingsPopup.Choice -> ChoicePopup(popup.id, onDismiss, balloon, hintTop)
            is SettingsPopup.Confirm -> ConfirmPopup(popup.id, onDismiss, balloon)
            is SettingsPopup.Text -> TextPopup(onDismiss, balloon, entry)
        }
    }
}

@Composable
private fun RequestFocusAfterFrame(requester: FocusRequester) {
    LaunchedEffect(requester) { withFrameNanos { }; runCatching { requester.requestFocus() } }
}

/**
 * Pick one: up to four options as big cards side by side (a picture or a large icon at the top, the title right under it
 * and a grey caption of up to four lines; every card as tall as the tallest, the current one marked with a check, the
 * unfocused ones with a fainter fill), more as a list with a check mark. The cards share the popup's width evenly; the popup
 * is at most the screen less 64 dp wide, and never reaches down onto the hint bar (the row of cards scrolls instead).
 */
@Composable
private fun ChoicePopup(id: String, onDismiss: () -> Unit, balloon: Balloon?, hintTop: () -> Int) {
    val style = LocalWiis.current
    val choice = rememberChoice(id) ?: return
    val requesters = remember(choice.options.size) { List(choice.options.size) { FocusRequester() } }
    val start = choice.options.indexOfFirst { it.id == choice.current }.coerceAtLeast(0)
    RequestFocusAfterFrame(requesters[start])
    val pick: (String) -> Unit = { choice.pick(it); onDismiss() }
    if (choice.options.size <= 4) {
        // At the default font size a card is about 176 dp wide and its caption is limited to 4 lines. With a larger font the cards widen (as far as the
        // screen allows, never more than the screen less SCREEN_RESERVE) and the limit lifts, so no text is ever cut off. The cards share the width evenly.
        val density = LocalDensity.current
        val enlarged = density.fontScale > 1f
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val n = choice.options.size
            val cardWidth = if (enlarged) 176.dp * density.fontScale else 176.dp
            // 36 dp of popup padding and 8 dp of row padding: each card is cardWidth less 4 dp, as it always was.
            val wanted = (cardWidth - 4.dp) * n + 12.dp * (n - 1) + 44.dp
            val popupWidth = minOf(wanted, maxWidth - SCREEN_RESERVE)
            // Centred, so the popup's bottom is at (height + popup height) / 2; it stops 8 dp short of the hint bar.
            val clearPx = 2 * (hintTop() - with(density) { 8.dp.roundToPx() }) - constraints.maxHeight
            val maxHeight = if (hintTop() >= constraints.maxHeight) Dp.Unspecified else with(density) { clearPx.toDp() }.coerceAtLeast(MIN_POPUP_HEIGHT)
            PopupLayer(onDismiss, popupWidth, balloon = balloon) {
                val scroll = rememberScrollState()
                val scope = rememberCoroutineScope()
                // The row of cards scrolls when the popup is capped (the controller's Up and Down move it: the cards are side by side, so focus cannot).
                Column(
                    Modifier.then(if (maxHeight == Dp.Unspecified) Modifier else Modifier.heightIn(max = maxHeight - 36.dp)).onPreviewKeyEvent { e ->
                        val down = e.key == Key.DirectionDown
                        if (e.type == KeyEventType.KeyDown && (down || e.key == Key.DirectionUp) && (if (down) scroll.canScrollForward else scroll.canScrollBackward)) {
                            scope.launch { scroll.animateScrollBy(if (down) 120f else -120f) }; true
                        } else false
                    },
                ) {
                    PopupTitle(choice.title, "")
                    // Every card is as tall as the tallest card's content (so they stay even, and grow with the font size): each reports
                    // how tall its own content is and all take the largest.
                    var tallest by remember(density.density, density.fontScale, choice.options) { mutableIntStateOf(0) }
                    Box(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                        Row(Modifier.fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            choice.options.forEachIndexed { i, o ->
                                ChoiceCard(o, o.id == choice.current, enlarged, tallest, { tallest = maxOf(tallest, it) }, Modifier.weight(1f).focusRequester(requesters[i])) { pick(o.id) }
                            }
                        }
                    }
                }
            }
        }
    } else {
        PopupLayer(onDismiss, 380.dp, balloon = balloon) {
            Column {
                PopupTitle(choice.title, "")
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    choice.options.forEachIndexed { i, o ->
                        MenuRow(
                            o.title, null, Modifier.focusRequester(requesters[i]),
                            selected = o.id == choice.current,
                            detail = if (o.id == choice.current) "✓" else o.line.ifEmpty { null },
                        ) { pick(o.id) }
                    }
                }
            }
        }
    }
}

/** One option card of a choice popup. [tallest] is the tallest content so far (px); [report] gives this card's own. */
@Composable
private fun ChoiceCard(
    o: ChoiceOption, current: Boolean, enlarged: Boolean, tallest: Int, report: (Int) -> Unit, modifier: Modifier, onClick: () -> Unit,
) {
    val style = LocalWiis.current
    WiisTile(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        // The card dims by its fill only (the icon, title and caption stay at full strength): a focused card's fill is stronger.
        fill = style.glassText.copy(alpha = 0.045f),
        fillFocused = style.glassText.copy(alpha = 0.12f),
        elevated = false,
        ringRadius = 20.dp,
        modifier = modifier.heightIn(min = with(LocalDensity.current) { tallest.toDp() }),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().onSizeChanged { report(it.height) }.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // A picture of what the option does (Appearance, Motion), else its icon, centred and large.
                // A fixed height, so the icon and the title sit at the same height on every card.
                Box(Modifier.fillMaxWidth().height(CHOICE_ART_HEIGHT), contentAlignment = Alignment.Center) {
                    if (o.preview != null) ChoicePreviewArt(o.preview, Modifier.size(PREVIEW_WIDTH, PREVIEW_HEIGHT))
                    else TileIcon(o.icon ?: "settings", 40.dp, style.glassText)
                }
                Text(o.title, style = strong(15), textAlign = TextAlign.Center)
                if (o.line.isNotEmpty()) Text(o.line, style = muted(12), maxLines = if (enlarged) Int.MAX_VALUE else 4, textAlign = TextAlign.Center)
            }
            if (current) {
                // A drawn check at a fixed size in dp: it never outgrows its circle, whatever the font size.
                Box(
                    Modifier.padding(12.dp).align(Alignment.TopEnd).size(CHECK_CIRCLE).background(style.glassText, CircleShape)
                        .semantics { contentDescription = "Current" },
                    contentAlignment = Alignment.Center,
                ) { TileIcon("check", CHECK_MARK, style.glassFill.copy(alpha = 1f), strokeUnits = CHECK_STROKE_UNITS) }
            }
        }
    }
}

/** The popup is at least this far from each side of the screen (width), Proposed in DESIGN.md. */
private val SCREEN_RESERVE = 64.dp
/** A popup never shrinks below this to clear the hint bar (its card row scrolls instead). */
private val MIN_POPUP_HEIGHT = 140.dp
private val CHECK_CIRCLE = 22.dp
private val CHECK_MARK = 14.dp
private const val CHECK_STROKE_UNITS = 2.6f

/** "Are you sure?": the title, one line, Cancel (focused first) and the action. */
@Composable
private fun ConfirmPopup(id: String, onDismiss: () -> Unit, balloon: Balloon?) {
    val confirm = rememberConfirm(id) ?: return
    val cancel = remember { FocusRequester() }
    RequestFocusAfterFrame(cancel)
    PopupLayer(onDismiss, 440.dp, balloon = balloon) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PopupTitle(confirm.title, "")
            if (confirm.line.isNotEmpty()) Text(confirm.line, style = muted(14), modifier = Modifier.padding(horizontal = 6.dp))
            Row(Modifier.padding(top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Cancel", onClick = onDismiss, centered = true, modifier = Modifier.weight(1f).height(48.dp).focusRequester(cancel))
                ActionTile(
                    if (confirm.handsOff) "${confirm.action} ↗" else confirm.action,
                    onClick = { onDismiss(); confirm.run() },
                    emphasized = true,
                    centered = true,
                    modifier = Modifier.weight(1.4f).height(48.dp),
                )
            }
        }
    }
}

/**
 * Typing: the label, the field (masked, with a Show switch), the action, and where to type. The
 * text lives in SharedState.text, so the bottom screen's keyboard types into the same field.
 */
@Composable
private fun TextPopup(onDismiss: () -> Unit, balloon: Balloon?, kept: TextEntry?) {
    val style = LocalWiis.current
    val host = LocalSettingsHost.current
    val shared = host.graph.shared
    val entry by shared.text.collectAsStateWithLifecycle()
    val e = entry ?: kept ?: return
    val field = remember { FocusRequester() }
    RequestFocusAfterFrame(field)
    PopupLayer(onDismiss, 460.dp, balloon = balloon) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PopupTitle(e.label, "")
            OutlinedTextField(
                value = e.text,
                onValueChange = { t -> shared.editText { it.copy(text = t.take(200)) } },
                singleLine = true,
                textStyle = style.body.copy(color = style.glassText),
                visualTransformation = if (e.masked) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (e.masked) KeyboardType.Password else KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { shared.editText { it.copy(done = true) } }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = style.glassText, unfocusedTextColor = style.glassText,
                    focusedBorderColor = style.glassText, unfocusedBorderColor = style.glassTextMuted, cursorColor = style.glassText,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(field),
            )
            if (e.id.contains("password") || e.id.endsWith(".key")) {
                SettingSwitch("Show", !e.masked, onChange = { show -> shared.editText { it.copy(masked = !show) } })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Cancel", onClick = onDismiss, centered = true, modifier = Modifier.weight(1f).height(48.dp))
                ActionTile(e.action, onClick = { shared.editText { it.copy(done = true) } }, emphasized = true, centered = true, modifier = Modifier.weight(1.4f).height(48.dp))
            }
            Text(
                "Type on the bottom screen or with Android's keyboard",
                style = muted(12),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().height(18.dp),
            )
        }
    }
}

private val PREVIEW_WIDTH = 76.dp
private val PREVIEW_HEIGHT = 50.dp
private val CHOICE_ART_HEIGHT = PREVIEW_HEIGHT

/**
 * What an option looks like, small: the app in light, in dark, or split in half (the theme or
 * Android decides); and what Motion does, drawn as still frames: Off is the end state only, Calm the
 * same panel at three strengths of fade, Normal a pill growing into a panel out of the top right corner.
 */
@Composable
private fun ChoicePreviewArt(preview: ChoicePreview, modifier: Modifier) {
    val style = LocalWiis.current
    val spec by LocalSettingsHost.current.graph.themes.spec.collectAsStateWithLifecycle()
    val light = spec.resolve(false).colors
    val dark = spec.resolve(true).colors
    val ink = style.glassText
    Canvas(modifier) {
        val radius = CornerRadius(8.dp.toPx())
        val w = size.width
        val h = size.height
        fun swatch(c: ColorTokens, from: Float, to: Float) = clipRect(from, 0f, to, h) {
            drawRect(c.background.toColorOr(Color.White))
            val text = c.text.toColorOr(Color.Black)
            val tile = c.tile.toColorOr(Color.LightGray)
            // A tiny Home: the wordmark, the status pill and two tiles.
            drawRoundRect(text, Offset(7.dp.toPx(), 7.dp.toPx()), Size(18.dp.toPx(), 4.dp.toPx()), CornerRadius(2.dp.toPx()))
            drawRoundRect(c.surface.toColorOr(Color.White), Offset(w - 27.dp.toPx(), 5.dp.toPx()), Size(20.dp.toPx(), 8.dp.toPx()), CornerRadius(4.dp.toPx()))
            drawRoundRect(tile, Offset(7.dp.toPx(), 20.dp.toPx()), Size(27.dp.toPx(), 23.dp.toPx()), CornerRadius(4.dp.toPx()))
            drawRoundRect(tile, Offset(40.dp.toPx(), 20.dp.toPx()), Size(29.dp.toPx(), 23.dp.toPx()), CornerRadius(4.dp.toPx()))
        }
        when (preview) {
            ChoicePreview.Light, ChoicePreview.Dark, ChoicePreview.LightAndDark -> {
                clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, radius)) }) {
                    when (preview) {
                        ChoicePreview.Light -> swatch(light, 0f, w)
                        ChoicePreview.Dark -> swatch(dark, 0f, w)
                        else -> { swatch(light, 0f, w / 2f); swatch(dark, w / 2f, w) }
                    }
                }
                drawRoundRect(ink.copy(alpha = 0.25f), size = size, cornerRadius = radius, style = Stroke(1.dp.toPx()))
            }
            // Off: nothing moves, only the end state.
            ChoicePreview.MotionOff -> drawRoundRect(ink, Offset(8.dp.toPx(), 6.dp.toPx()), Size(w - 16.dp.toPx(), h - 12.dp.toPx()), radius, style = Stroke(2.dp.toPx()))
            // Calm: the same panel fading in, three steps.
            ChoicePreview.MotionCalm -> {
                val pw = (w - 2 * 4.dp.toPx() - 2 * 6.dp.toPx()) / 3f
                for (i in 0 until 3) {
                    drawRoundRect(ink.copy(alpha = 0.18f + 0.41f * i), Offset(4.dp.toPx() + i * (pw + 6.dp.toPx()), 6.dp.toPx()), Size(pw, h - 12.dp.toPx()), CornerRadius(5.dp.toPx()))
                }
            }
            // Normal: a pill at the top right growing into a panel (the corner stays put).
            ChoicePreview.MotionNormal -> {
                val right = w - 4.dp.toPx()
                val top = 4.dp.toPx()
                listOf(0.3f to 0.18f, 0.62f to 0.4f, 1f to 1f).forEachIndexed { i, (grow, alpha) ->
                    val rw = 18.dp.toPx() + (w - 8.dp.toPx() - 18.dp.toPx()) * grow
                    val rh = 8.dp.toPx() + (h - 8.dp.toPx() - 8.dp.toPx()) * grow
                    val r = CornerRadius((rh / 2f).coerceAtMost(if (i == 2) 8.dp.toPx() else rh / 2f))
                    drawRoundRect(ink.copy(alpha = alpha), Offset(right - rw, top), Size(rw, rh), r, style = Stroke(if (i == 2) 2.dp.toPx() else 1.5.dp.toPx()))
                }
            }
        }
    }
}
