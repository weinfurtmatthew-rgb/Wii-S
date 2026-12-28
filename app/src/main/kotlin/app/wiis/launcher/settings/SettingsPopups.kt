package app.wiis.launcher.settings

import app.wiis.launcher.home.popupFieldRing
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.alpha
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import app.wiis.launcher.ui.WholeCardsColumn
import app.wiis.launcher.settings.rows.scrollFade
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.glassEdge
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.WiisTile
import app.wiis.launcher.home.MenuRow
import app.wiis.launcher.home.LocalPopupClosing
import app.wiis.launcher.home.PopupLayer
import app.wiis.launcher.home.PopupTitle
import app.wiis.launcher.home.PopupFieldShape
import app.wiis.launcher.home.popupFieldColors
import app.wiis.launcher.settings.controls.SettingSwitch
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SettingFact
import app.wiis.launcher.settings.rows.rememberInfo
import app.wiis.launcher.settings.rows.Choice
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
        CompositionLocalProvider(LocalPopupClosing provides closing) {
            when (popup) {
                is SettingsPopup.Choice -> ChoicePopup(popup.id, onDismiss, balloon, hintTop)
                is SettingsPopup.Confirm -> ConfirmPopup(popup.id, onDismiss, balloon)
                is SettingsPopup.Text -> TextPopup(onDismiss, balloon, entry)
                is SettingsPopup.Info -> InfoPopup(popup.id, onDismiss, balloon)
            }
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
 * unfocused ones with a fainter fill), more, or cards too narrow for their longest word, as a list with a check mark. The cards share the popup's width evenly; the popup
 * is at most the screen less 64 dp wide, and never reaches down onto the hint bar (the row of cards scrolls instead).
 */
@Composable
private fun ChoicePopup(id: String, onDismiss: () -> Unit, balloon: Balloon?, hintTop: () -> Int) {
    val style = LocalWiis.current
    val choice = rememberChoice(id) ?: return
    val requesters = remember(choice.options.size) { List(choice.options.size) { FocusRequester() } }
    val start = choice.options.indexOfFirst { it.id == choice.current }.coerceAtLeast(0)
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
            // A word wider than its card would break in the middle: such a popup is shown as the list instead. 44 dp of padding around
            // the cards, 12 dp between them and 12 dp inside each side of a card.
            val fits = wordsFit(choice.options, (popupWidth - 44.dp - 12.dp * (n - 1)) / n - 24.dp)
            val (popupCap, lifted) = hintBarCap(hintTop(), constraints.maxHeight)
            // Cards that would open scrolled to their end with their titles out of sight are shown as the list instead. That is only known
            // once the cards are laid out, so it is decided before any of them asks for focus (which is what scrolls the row).
            var tooTall by remember(id, density.fontScale, maxWidth, maxHeight) { mutableStateOf(false) }
            // Until that is decided the cards are laid out but not drawn: they must not flash up and turn into a list.
            var measured by remember(id, density.fontScale, maxWidth, maxHeight) { mutableStateOf(false) }
            val scroll = rememberScrollState()
            if (!fits || tooTall) {
                RequestFocusAfterFrame(requesters[start])
                ChoiceList(choice, requesters, pick, onDismiss, balloon, lifted, popupCap)
            } else PopupLayer(onDismiss, popupWidth, choice.title, modifier = lifted.alpha(if (measured) 1f else 0f), balloon = balloon) {
                // Measured again whenever what reset the decision changes (the window's size can, while the popup is open).
                LaunchedEffect(requesters, density.fontScale, maxWidth, maxHeight) {
                    withFrameNanos { }
                    withFrameNanos { }
                    // The glass's line comes out of the scrolling room (see popupAround); it doesn't make cards a list.
                    if (scroll.maxValue > with(density) { (MAX_CARD_OVERFLOW + style.glassEdge * 2).roundToPx() }) tooTall = true
                    else {
                        measured = true
                        runCatching { requesters[start].requestFocus() }
                    }
                }
                val scope = rememberCoroutineScope()
                val step = with(density) { SCROLL_STEP.toPx() }
                val level = rememberMotionLevel()
                // Set once Up or Down has scrolled the row: from then on a newly focused card leaves the row where it is.
                val moved = remember { BooleanArray(1) }
                // The row of cards scrolls when the popup is capped (the controller's Up and Down move it: the cards are side by side, so focus cannot).
                Column(
                    Modifier.then(if (popupCap == Dp.Unspecified) Modifier else Modifier.heightIn(max = (popupCap - popupAround(style)).coerceAtLeast(0.dp))).onPreviewKeyEvent { e ->
                        val down = e.key == Key.DirectionDown
                        if (e.type == KeyEventType.KeyDown && (down || e.key == Key.DirectionUp) && (if (down) scroll.canScrollForward else scroll.canScrollBackward)) {
                            moved[0] = true
                            scope.launch { scroll.pressScrollBy(if (down) step else -step, level) }; true
                        } else false
                    },
                ) {
                    PopupTitle(choice.title, "")
                    // Every card is as tall as the tallest card's content (so they stay even, and grow with the font size): each reports
                    // how tall its own content is and all take the largest.
                    var tallest by remember(density.density, density.fontScale, choice.options) { mutableIntStateOf(0) }
                    // The scrolling area is itself clipped, so the content keeps room above and below for a focused card's ring, growth, lift and bob; a soft fade
                    // shows on each edge that has more beyond it.
                    Box(Modifier.weight(1f, fill = false).bleed(CARD_ROW_ROOM - 4.dp).scrollFade(scroll).verticalScroll(scroll).instantWhenOff(scroll)) {
                        Row(Modifier.fillMaxWidth().keepRoomInView(CARD_ROW_ROOM, scroll, moved).padding(CARD_ROW_ROOM), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            choice.options.forEachIndexed { i, o ->
                                ChoiceCard(o, o.id == choice.current, enlarged, tallest, { tallest = maxOf(tallest, it) }, Modifier.weight(1f).focusRequester(requesters[i])) { pick(o.id) }
                            }
                        }
                    }
                }
            }
        }
    } else BoxWithConstraints(Modifier.fillMaxSize()) {
        val (popupCap, lifted) = hintBarCap(hintTop(), constraints.maxHeight)
        RequestFocusAfterFrame(requesters[start])
        ChoiceList(choice, requesters, pick, onDismiss, balloon, lifted, popupCap)
    }
}

/**
 * How tall a centred popup may be so that it stops 8 dp short of the hint bar, and what lifts it when that is less
 * than the least a popup is. [hint] (where the bar starts) and [layerHeight] are px in the Settings screen's own space.
 */
@Composable
private fun hintBarCap(hint: Int, layerHeight: Int): Pair<Dp, Modifier> {
    if (hint >= layerHeight) return Dp.Unspecified to Modifier
    val density = LocalDensity.current
    val limit = hint - with(density) { 8.dp.roundToPx() }
    val floor = with(density) { MIN_POPUP_HEIGHT.roundToPx() }
    val clear = 2 * limit - layerHeight
    if (clear >= floor) return with(density) { clear.toDp() } to Modifier
    // The floor applies only when there is room above the bar: the popup is then lifted off the centre so it still ends clear of the bar.
    // With less room than that, the bar wins and the popup is as tall as the room.
    val h = minOf(floor, limit).coerceAtLeast(0)
    val liftPx = ((layerHeight + h) / 2 - limit).coerceAtLeast(0)
    return with(density) { h.toDp() } to if (liftPx > 0) Modifier.offset { IntOffset(0, -liftPx) } else Modifier
}

/** True when every word of every card's title and caption is no wider than [width] at the current font scale, so none breaks in the middle. */
@Composable
private fun wordsFit(options: List<ChoiceOption>, width: Dp): Boolean {
    val title = strong(15)
    val caption = muted(12)
    val measurer = rememberTextMeasurer()
    val px = with(LocalDensity.current) { width.toPx() }
    fun fit(text: String, style: TextStyle) = text.split(WORD_BREAK).all { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width <= px }
    return options.all { fit(it.title, title) && fit(it.line, caption) }
}

/**
 * Pick one from a list with a check mark: more than four options, or cards too narrow for their words. A row's caption is shown only
 * when it fits whole beside the title. [maxHeight] is how tall the popup may be (the hint bar's limit); the rows scroll within it.
 */
@Composable
private fun ChoiceList(
    choice: Choice, requesters: List<FocusRequester>, pick: (String) -> Unit, onDismiss: () -> Unit, balloon: Balloon?,
    modifier: Modifier = Modifier, maxHeight: Dp = Dp.Unspecified,
) {
    val style = LocalWiis.current
    val title = strong(15, FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    PopupLayer(onDismiss, LIST_WIDTH, choice.title, modifier = modifier, balloon = balloon) {
        Column(if (maxHeight == Dp.Unspecified) Modifier else Modifier.heightIn(max = (maxHeight - popupAround(style)).coerceAtLeast(0.dp))) {
            PopupTitle(choice.title, "")
            BoxWithConstraints(Modifier.weight(1f, fill = false).heightIn(max = 300.dp)) {
                // The row less its 14 dp of padding on each side and the 10 dp before the caption; measured in the styles the row draws.
                val room = with(LocalDensity.current) { (maxWidth - 38.dp).toPx() }
                fun captionFits(o: ChoiceOption) = measurer.measure(o.title, title, softWrap = false, maxLines = 1).size.width +
                    measurer.measure(o.line, style.label.copy(color = style.glassTextMuted), softWrap = false, maxLines = 1).size.width <= room
                // Whole rows only, never one cut by the popup's foot; arrows mark what is hidden.
                // At the popup's least height it keeps that height, and the band it may leave.
                WholeCardsColumn(spacing = 4.dp, padding = 0.dp, arrows = style.glassTextMuted, trim = maxHeight == Dp.Unspecified || maxHeight > MIN_POPUP_HEIGHT) {
                    choice.options.forEachIndexed { i, o ->
                        MenuRow(
                            o.title, null, Modifier.focusRequester(requesters[i]),
                            selected = o.id == choice.current,
                            detail = if (o.id == choice.current) "✓" else o.line.takeIf { it.isNotEmpty() && captionFits(o) },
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
                // On a narrow card the picture or icon shrinks (about its centre; nothing else moves) so the check mark sits clear of it.
                var band by remember { mutableIntStateOf(0) }
                val density = LocalDensity.current
                Box(Modifier.fillMaxWidth().height(CHOICE_ART_HEIGHT).onSizeChanged { band = it.width }, contentAlignment = Alignment.Center) {
                    val cardWidth = with(density) { band.toDp() } + 24.dp
                    fun fit(size: Dp): Float = if (band == 0) 1f else choicePictureFit(cardWidth, size)
                    if (o.preview != null) {
                        val k = fit(PREVIEW_WIDTH)
                        ChoicePreviewArt(o.preview, Modifier.size(PREVIEW_WIDTH, PREVIEW_HEIGHT).graphicsLayer { scaleX = k; scaleY = k })
                    } else {
                        val k = fit(ICON_SIZE)
                        Box(Modifier.graphicsLayer { scaleX = k; scaleY = k }) { TileIcon(o.icon ?: "settings", ICON_SIZE, style.glassText) }
                    }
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

/**
 * How much a card's picture or icon of [size] shrinks on a card [cardWidth] wide, so the 22 dp check mark (12 dp in, 34 dp across) sits clear of it:
 * 1 on a card wide enough, else the width less the clearance over its size (never under 0.4).
 */
internal fun choicePictureFit(cardWidth: Dp, size: Dp): Float = ((cardWidth - CHECK_CLEARANCE) / size).coerceIn(0.4f, 1f)

/**
 * A card brought into view by focus brings [room] below it with it (the ring's room). A card taller than the row ([viewport] px, with [room] on
 * both sides) is asked for as the row-high strip ending there: the row then goes to its very end, where Down does nothing. Asking for the whole
 * card would leave the row near the card's top whenever that is the shorter way to scroll. Once the user has [moved] the row, the strip asked
 * for is the one already showing, so focus moving along the cards does not scroll it.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.keepRoomInView(room: Dp, scroll: ScrollState, moved: BooleanArray): Modifier = composed {
    val px = with(LocalDensity.current) { room.toPx() }
    bringIntoViewResponder(remember(px, scroll, moved) {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect {
                val height = scroll.viewportSize
                if (moved[0]) return Rect(localRect.left, scroll.value.toFloat(), localRect.right, (scroll.value + height).toFloat())
                val bottom = localRect.bottom + px
                val top = if (height > 0 && localRect.height + 2 * px > height) bottom - height else localRect.top
                return Rect(localRect.left, top, localRect.right, bottom)
            }
            override suspend fun bringChildIntoView(localRect: () -> Rect?) {}
        }
    })
}

/**
 * Makes the area [by] larger on every side while taking the layout room it had: what is inside it (and what clips there) reaches [by] beyond the
 * bounds this modifier reports, so the scrolling card row has room for a focused card's ring without the cards moving.
 */
internal fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val b = by.roundToPx()
    val p = measurable.measure(constraints.offset(horizontal = 2 * b, vertical = 2 * b))
    layout((p.width - 2 * b).coerceAtLeast(0), (p.height - 2 * b).coerceAtLeast(0)) { p.place(-b, -b) }
}

/** Where a line may break inside a title or caption: at a space, and after a hyphen. */
private val WORD_BREAK = Regex("\\s+|(?<=-)")
/** The list layout's width. */
private val LIST_WIDTH = 380.dp
/** The popup is at least this far from each side of the screen (width), Proposed in DESIGN.md. */
private val SCREEN_RESERVE = 64.dp
/** What a popup is taller than its content: 18 dp of padding and its glass's line, on each side. */
private fun popupAround(style: WiisStyle): Dp = (18.dp + style.glassEdge) * 2
/** A popup never shrinks below this to clear the hint bar (its card row scrolls instead). */
private val MIN_POPUP_HEIGHT = 140.dp
/** Room on every side of the cards inside the scrolling area: the focus ring, the card's growth, lift and bob (Proposed). Only 4 dp of it takes any layout room (see [bleed]). */
private val CARD_ROW_ROOM = 20.dp
/** One press of Up or Down moves the card row this far (was 120 px). */
private val SCROLL_STEP = 60.dp

/** A card row that overflows by more than this would hide its titles when opened at its end: the list instead. */
private val MAX_CARD_OVERFLOW = 60.dp
/** A card's picture or icon keeps this clear of the card's side for the check mark: the check's 22 dp, its 12 dp inset, and 34 dp on the other side (Proposed). */
private val CHECK_CLEARANCE = 68.dp
private val ICON_SIZE = 40.dp
private val CHECK_CIRCLE = 22.dp
private val CHECK_MARK = 14.dp
private const val CHECK_STROKE_UNITS = 2.6f

/** "Are you sure?": the title, one line, Cancel (focused first) and the action. */
@Composable
private fun ConfirmPopup(id: String, onDismiss: () -> Unit, balloon: Balloon?) {
    val confirm = rememberConfirm(id) ?: return
    val cancel = remember { FocusRequester() }
    RequestFocusAfterFrame(cancel)
    PopupLayer(onDismiss, 440.dp, confirm.title, balloon = balloon) {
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

/** Facts and, under them, their buttons; the first one takes focus. */
@Composable
private fun InfoPopup(id: String, onDismiss: () -> Unit, balloon: Balloon?) {
    val info = rememberInfo(id) ?: return
    val first = remember { FocusRequester() }
    RequestFocusAfterFrame(first)
    PopupLayer(onDismiss, 440.dp, info.title, balloon = balloon) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PopupTitle(info.title, "")
            Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)) {
                info.facts.forEach { (label, value) -> SettingFact(label, value) }
            }
            info.buttons.forEachIndexed { i, b ->
                key(b.label) {
                    SettingButton(b.label, onClick = b.run, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier, primary = i == 0, handsOff = b.handsOff)
                }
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
    PopupLayer(onDismiss, 460.dp, e.label, balloon = balloon) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PopupTitle(e.label, "")
            OutlinedTextField(
                value = e.text,
                onValueChange = { t -> shared.editText { it.copy(text = t.takeWhole(TEXT_ENTRY_MAX)) } },
                singleLine = true,
                textStyle = style.body.copy(color = style.glassText),
                visualTransformation = if (e.masked) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (e.masked) KeyboardType.Password else KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { shared.editText { it.copy(done = true) } }),
                shape = PopupFieldShape,
                colors = popupFieldColors(style),
                modifier = Modifier.fillMaxWidth().popupFieldRing().focusRequester(field),
            )
            if (e.secret) {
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
