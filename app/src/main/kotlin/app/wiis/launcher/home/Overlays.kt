package app.wiis.launcher.home

import app.wiis.designsystem.drawFocusRing
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import app.wiis.launcher.ui.atLeastAsWideAsTall
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import app.wiis.launcher.settings.balloonLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.SectionIcon
import app.wiis.launcher.ui.CoverName
import app.wiis.launcher.ui.WholeCardsColumn
import androidx.compose.ui.text.rememberTextMeasurer
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.launcher.ui.ActionTile

/** True for a popup that is on its way out (Settings' balloons): it no longer holds on to focus. */
internal val LocalPopupClosing = compositionLocalOf { false }

/**
 * A popup over the dimmed top screen: the Select menu, the settings, small pickers. Focus stays
 * inside it until it closes (B, or [onDismiss] from the caller); the first item takes focus.
 */
@Composable
fun PopupLayer(onDismiss: () -> Unit, width: Dp, title: String, modifier: Modifier = Modifier, balloon: app.wiis.launcher.settings.Balloon? = null, padding: Dp = 18.dp, content: @Composable () -> Unit) {
    val style = LocalWiis.current
    val closing = LocalPopupClosing.current
    // A picker drawn over this popup (one of Settings' own) takes the controller from it.
    val under = app.wiis.launcher.settings.LocalUnderHomePopup.current
    BackHandler(onBack = onDismiss)
    val level = if (balloon != null) app.wiis.launcher.settings.rememberMotionLevel() else app.wiis.launcher.theme.MotionLevel.Off
    val dim = if (style.glassIsDark) 0.55f else 0.4f
    Box(
        Modifier
            .fillMaxSize()
            // The dim fades in and out with the balloon (Settings' popups).
            .drawBehind { drawRect(Color.Black.copy(alpha = dim * (balloon?.progress?.invoke() ?: 1f).coerceIn(0f, 1f))) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier
                .then(if (balloon != null) Modifier.balloonLayer(balloon.progress, balloon.origin, level) else Modifier)
                .testTag("popup")
                // A screen reader says what has opened, and goes through it as one group.
                .semantics {
                    paneTitle = title
                    isTraversalGroup = true
                }
                .width(width)
                // B closes it here, before Android turns B into Back (and in tests, which have no Back).
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Back || e.key == Key.Escape)) { onDismiss(); true } else false
                }
                // Focus doesn't leave the popup: moving past its edge stays on the last item. One that is
                // deflating lets go, so focus can return at once to where it was, and nothing comes back into it;
                // so does one with a picker over it.
                .focusProperties {
                    onExit = { if (!closing && !under) cancelFocusChange() }
                    onEnter = { if (closing) cancelFocusChange() }
                }
                .focusGroup()
                .glassBox(style, RoundedCornerShape(style.spec.shape.dialogRadius.coerceAtMost(28).dp))
                .padding(padding),
        ) { content() }
    }
}

/**
 * One line of the Select menu: what it does, its icon (a TileIcon id, or "apps" for the tab's four
 * squares), the button that does it directly, whether a line goes above it, a value at the right
 * ([detail]), and what to say where [label] can't be shown whole ([short]). With [confirm] the first
 * press only shows that text and the second runs; moving away takes it back.
 */
data class MenuEntry(
    val label: String,
    val icon: String,
    val button: String? = null,
    val lineAbove: Boolean = false,
    val detail: String? = null,
    val short: String? = null,
    val confirm: String? = null,
    val run: () -> Unit,
)

/** A menu line's icon, and the room a tall menu leaves above and below it. */
private val MENU_ICON = 20.dp
private val MENU_MARGIN = 12.dp

/**
 * Select on anything: what you can do with it (pin, add to a collection, pick an emulator…), then
 * "Wii-S settings" at the bottom, as in iiSU's quick settings.
 */
@Composable
fun QuickMenu(title: String, subtitle: String, entries: List<MenuEntry>, onDismiss: () -> Unit) {
    val style = LocalWiis.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    // The row asking to be pressed again, by its own label (the menu can change while it is open).
    var armed by remember { mutableStateOf<String?>(null) }
    // A menu too tall for the screen at its usual measures is drawn tighter, so it fits where it can. The usual
    // menu is measured first, in the same pass, so no frame shows the wrong one.
    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        // Only measured: it must not be read out, found or focused.
        val usual = subcompose("usual") {
            Column(Modifier.clearAndSetSemantics {}.width(MENU_WIDTH).padding(MENU_PADDING), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PopupTitle(title, subtitle)
                entries.forEach { MenuLine(it, tight = false, asking = false, Modifier) {} }
            }
        }.maxOf { it.measure(free).height }
        val tight = usual > constraints.maxHeight - (MENU_MARGIN * 2).roundToPx()
        val gap = if (tight) 2.dp else 4.dp
        val menu = subcompose("menu") {
            PopupLayer(onDismiss, MENU_WIDTH, title, Modifier.padding(vertical = if (tight) 6.dp else MENU_MARGIN), padding = if (tight) 12.dp else MENU_PADDING) {
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    PopupTitle(title, subtitle, below = if (tight) 6.dp else 10.dp)
                    // Where even that is too tall, it keeps its title and scrolls its lines, whole ones only, with arrows.
                    WholeCardsColumn(Modifier.weight(1f, fill = false), spacing = gap, padding = 0.dp, arrows = LocalWiis.current.glassTextMuted) {
                        entries.forEachIndexed { i, entry ->
                            val asking = entry.confirm != null && armed == entry.label
                            MenuLine(
                                entry, tight, asking,
                                (if (i == 0) Modifier.focusRequester(first) else Modifier)
                                    .onFocusChanged { if (!it.hasFocus && armed == entry.label) armed = null }
                                    // The question replaces the label under the focus, so a screen reader is told.
                                    .semantics { if (asking) liveRegion = LiveRegionMode.Polite },
                            ) { if (entry.confirm == null || asking) entry.run() else armed = entry.label }
                        }
                    }
                }
            }
        }.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) { menu.forEach { it.place(0, 0) } }
    }
}

private val MENU_WIDTH = 380.dp
private val MENU_PADDING = 18.dp

/** A menu's line, under its divider where it has one. */
@Composable
private fun MenuLine(entry: MenuEntry, tight: Boolean, asking: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val style = LocalWiis.current
    Column(verticalArrangement = Arrangement.spacedBy(if (tight) 2.dp else 4.dp)) {
        if (entry.lineAbove) Box(Modifier.padding(vertical = if (tight) 3.dp else 6.dp).fillMaxWidth().height(1.dp).background(style.glassText.copy(alpha = 0.12f)))
        MenuRow(
            if (asking) entry.confirm!! else entry.label,
            entry.button,
            modifier,
            detail = entry.detail,
            short = entry.short,
            height = if (tight) 36.dp else 44.dp,
            leading = {
                if (entry.icon == "apps") SectionIcon("apps", MENU_ICON, style.glassText)
                else TileIcon(entry.icon, MENU_ICON, style.glassText)
            },
            onClick = onClick,
        )
    }
}

/** A popup's text field, shaped as the keyboard screen's: rounded, filled, and no line round it but the focus ring's. */
private val POPUP_FIELD_CORNER = 14.dp
val PopupFieldShape = RoundedCornerShape(POPUP_FIELD_CORNER)

@Composable
fun popupFieldColors(style: WiisStyle) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = style.glassText, unfocusedTextColor = style.glassText, cursorColor = style.glassText,
    focusedContainerColor = style.plainFill, unfocusedContainerColor = style.plainFill,
    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
)

/** Round a popup's text field while it has focus: the same ring everything else wears. */
@Composable
fun Modifier.popupFieldRing(): Modifier {
    val style = LocalWiis.current
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.hasFocus }.drawWithContent {
        drawContent()
        if (focused) drawFocusRing(style, POPUP_FIELD_CORNER.toPx())
    }
}

@Composable
fun PopupTitle(title: String, subtitle: String, below: Dp = 10.dp) {
    val style = LocalWiis.current
    val ty = style.spec.type
    Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = below)) {
        Text(
            title,
            style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight(ty.tabWeight.coerceIn(100, 900)), fontSize = (ty.tileTitleSize + 2).sp, color = style.glassText),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) Text(subtitle, style = style.label.copy(color = style.glassTextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A row in a popup list: the light highlight when focused, like the dock; the button's hint on the
 * right, or a muted [detail]; an icon before the label when [leading] is given. A long label takes
 * two lines and is set smaller before anything of it is lost; where [short] is given, it stands for
 * a label that can't be shown whole.
 */
@Composable
fun MenuRow(
    label: String,
    button: String?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    detail: String? = null,
    leading: (@Composable () -> Unit)? = null,
    /** After the label (a badge), before the detail and the button hint. */
    trailing: (@Composable () -> Unit)? = null,
    short: String? = null,
    height: Dp = 44.dp,
    onClick: () -> Unit,
) {
    val style = LocalWiis.current
    val shape = RoundedCornerShape(14.dp)
    WiisTile(
        onClick = onClick,
        shape = shape,
        fill = if (selected) style.glassText.copy(alpha = 0.08f) else Color.Transparent,
        fillFocused = style.glassText.copy(alpha = 0.14f),
        ring = false,
        elevated = false,
        grow = false,
        modifier = modifier.fillMaxWidth().heightIn(min = height),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = height).padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) { leading(); Box(Modifier.width(10.dp)) }
            val nameStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, fontSize = 15.sp, color = style.glassText)
            val name: @Composable (Modifier) -> Unit = { m ->
                Box(m) {
                    if (short != null) FirstWhole(label, short, nameStyle, maxLines = 2)
                    else CoverName(label, nameStyle, maxLines = 2, align = Alignment.CenterStart, smallest = drawnFloor(), shrinkFirst = true)
                }
            }
            val more: @Composable () -> Unit = { if (detail != null) Text(detail, style = style.label.copy(color = style.glassTextMuted), maxLines = 1) }
            if (trailing != null) {
                name(Modifier.weight(1f, fill = false))
                Box(Modifier.width(8.dp)); trailing(); Box(Modifier.weight(1f))
                if (detail != null) Box(Modifier.padding(start = 10.dp)) { more() }
            } else {
                val measurer = rememberTextMeasurer()
                val wide = remember(label, nameStyle, measurer) { measurer.measure(label, nameStyle, softWrap = false, maxLines = 1).size.width }
                LabelAndDetail(wide, { name(Modifier) }, more, Modifier.weight(1f))
            }
            if (button != null) { Box(Modifier.width(10.dp)); HintBadgeOnly(button) }
        }
    }
}

/** Add to collection: your collections and the series Wii-S offers, then a new one. */
@Composable
fun CollectionPicker(gameTitle: String, collections: List<CollectionEntry>, onPick: (CollectionEntry) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit, gameUri: String? = null) {
    val style = LocalWiis.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    PopupLayer(onDismiss, 400.dp, "Add to collection", Modifier.padding(vertical = MENU_MARGIN)) {
        Column {
            PopupTitle("Add to collection", gameTitle)
            // Whole rows only, as tall as the screen allows; arrows mark what is hidden.
            WholeCardsColumn(Modifier.weight(1f, fill = false), spacing = 4.dp, padding = 0.dp, arrows = style.glassTextMuted) {
                MenuRow("New collection", null, Modifier.focusRequester(first), leading = { TileIcon("plus", 16.dp, style.glassText) }, onClick = onNew)
                collections.forEach { c ->
                    // A check for the collections that already hold the game; suggested ones wear the Collections page's badge.
                    val has = gameUri != null && c.games.any { it.uri == gameUri }
                    MenuRow(
                        c.name, null,
                        leading = { if (has) TileIcon("check", 16.dp, style.glassText, strokeUnits = 2.4f) else Box(Modifier.size(16.dp)) },
                        trailing = if (c.suggested) ({ SuggestedBadge() }) else null,
                    ) { onPick(c) }
                }
            }
        }
    }
}

/** Name a collection: the Android keyboard opens on the field; Save or the keyboard's Done keeps it. */
@Composable
fun NameEntry(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalWiis.current
    var name by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { field.requestFocus() } }
    PopupLayer(onDismiss, 420.dp, title) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PopupTitle(title, "")
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                singleLine = true,
                textStyle = style.body.copy(color = style.glassText),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(name) }),
                shape = PopupFieldShape,
                colors = popupFieldColors(style),
                modifier = Modifier.fillMaxWidth().popupFieldRing().focusRequester(field),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile("Save", onClick = { onSave(name) }, emphasized = true)
                ActionTile("Cancel", onClick = onDismiss)
            }
        }
    }
}

/**
 * The label at the start and the detail at the end; where both don't fit whole, the label alone.
 * [wide] is the label's width on one line, in px.
 */
@Composable
private fun LabelAndDetail(wide: Int, label: @Composable () -> Unit, detail: @Composable () -> Unit, modifier: Modifier) {
    Layout(listOf(label, detail), modifier) { (first, second), constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity)
        val gap = 10.dp.roundToPx()
        var more = second.map { it.measure(free) }
        if (wide + gap + more.sumOf { it.width } > constraints.maxWidth) more = emptyList()
        val name = first.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val height = (name + more).maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            name.forEach { it.placeRelative(0, (height - it.height) / 2) }
            more.forEach { it.placeRelative(constraints.maxWidth - it.width, (height - it.height) / 2) }
        }
    }
}

/** The badge of a button hint without its label, for the end of a menu row. */
@Composable
private fun HintBadgeOnly(button: String) {
    val style = LocalWiis.current
    Box(
        Modifier
            // At least 22 dp, growing with the text as the other hint badges do.
            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .atLeastAsWideAsTall()
            .background(style.hintColor(button), CircleShape)
            .padding(horizontal = if (button.length == 1) 3.dp else 7.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(button, style = style.label.copy(color = style.hintBadgeText), maxLines = 1)
    }
}
