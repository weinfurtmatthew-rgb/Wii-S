package app.wiis.launcher.home

import androidx.compose.ui.unit.offset
import androidx.compose.foundation.layout.ColumnScope
import app.wiis.launcher.ui.LazyWholeRows
import app.wiis.launcher.ui.rememberLazyWholeRows
import app.wiis.launcher.ui.wholeRow
import app.wiis.launcher.ui.wholeRowArrows
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectTapGestures
import app.wiis.launcher.settings.instantItem
import app.wiis.launcher.settings.instantViewport
import app.wiis.launcher.settings.rememberInstantViewport
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisTile
import app.wiis.emulator.EmulatorChoice
import app.wiis.launcher.ui.ActionTile
import app.wiis.launcher.ui.AppIcon
import app.wiis.system.AppEntry

/**
 * A picker over the dimmed screen, drawn as the other popups are (raised glass). B, Back, Cancel and a tap outside it
 * close it; focus stays inside. [start] takes focus once [ready] has brought it on screen; Cancel does if it cannot.
 */
@Composable
private fun PickerPopup(
    title: String,
    width: Dp,
    onDismiss: () -> Unit,
    start: FocusRequester,
    ready: suspend () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalWiis.current
    val cancel = remember { FocusRequester() }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        ready()
        for (target in listOf(start, start, start, cancel)) {
            if (held) break
            runCatching { target.requestFocus() }
            withFrameNanos { }
        }
    }
    // Nothing behind it takes a touch.
    Box(Modifier.fillMaxSize().pointerInput(onDismiss) { detectTapGestures { onDismiss() } }) {
        PopupLayer(onDismiss, width, title, Modifier.padding(vertical = 12.dp).pointerInput(Unit) { detectTapGestures { } }) {
            Column(Modifier.onFocusChanged { held = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    title,
                    style = style.heading.copy(fontSize = style.tileTitle.fontSize * 1.2f, color = style.glassText),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                content()
                // No growth: a grown button's ring would cover the row above it.
                ActionTile("Cancel", onClick = onDismiss, modifier = Modifier.align(Alignment.End).focusRequester(cancel), grow = false)
            }
        }
    }
}

/**
 * Room inside a list for a focused item's ring, growth and lift, on every side of each row; rows overlap
 * in it, so that two stand [ROW_GAP] apart.
 */
private val RING_ROOM = 14.dp
private val ROW_GAP = 10.dp

/**
 * Wider by [by] on each side than the room it takes: the ring's room lies over the popup's own padding, so a row's
 * edge is where the popup's content starts.
 */
private fun Modifier.bleedSides(by: Dp): Modifier = layout { measurable, constraints ->
    val b = by.roundToPx()
    val placed = measurable.measure(constraints.offset(horizontal = 2 * b))
    layout((placed.width - 2 * b).coerceAtLeast(0), placed.height) { placed.place(-b, 0) }
}

/**
 * A picker's list: whole rows only, with the choice list's arrows where there is more, and only as tall as the
 * rows that show. Every row must be as tall as the next.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickerRows(rows: LazyWholeRows, count: Int, modifier: Modifier = Modifier, row: @Composable (Int) -> Unit) {
    val style = LocalWiis.current
    val viewport = rememberInstantViewport()
    val usual = LocalBringIntoViewSpec.current
    // What has focus is inside its row's room: the whole row is brought into view, not the item alone.
    val room = with(LocalDensity.current) { RING_ROOM.toPx() }
    val wholeRows = remember(rows, room) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                rows.calculateScrollDistance(offset - room, size + 2 * room, containerSize)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides wholeRows) {
        LazyColumn(
            modifier.trimToWholeRows(rows.state).wholeRowArrows(rows, style.glassTextMuted).instantViewport(viewport),
            state = rows.state,
            contentPadding = PaddingValues(bottom = with(LocalDensity.current) { rows.room.toDp() }),
            verticalArrangement = Arrangement.spacedBy(ROW_GAP - RING_ROOM * 2),
        ) {
            items(count) { i ->
                CompositionLocalProvider(LocalBringIntoViewSpec provides usual) {
                    // Rows overlap in their room, so what takes (or swallows) a touch is inside it: room takes none.
                    Box(Modifier.instantItem(viewport, rows.state, wholeRows).padding(RING_ROOM).wholeRow(rows, i)) { row(i) }
                }
            }
        }
    }
}

/** No blank band for the row that doesn't fit: the list is only as tall as the whole rows that fit. */
@Composable
private fun Modifier.trimToWholeRows(state: LazyListState): Modifier {
    // A row's height and the space between two: watched through this, which changes only when they do (the
    // list writes its layout on every measure, and watching that would measure for ever).
    val rows by remember(state) {
        derivedStateOf(structuralEqualityPolicy()) { (state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0) to state.layoutInfo.mainAxisItemSpacing }
    }
    return layout { measurable, constraints ->
        val (row, spacing) = rows
        // The list itself is that tall, so nothing of it lies under what follows.
        val most = if (row in 1..constraints.maxHeight) wholeRowsIn(constraints.maxHeight, row, spacing) * (row + spacing) - spacing else constraints.maxHeight
        val list = measurable.measure(constraints.copy(minHeight = min(constraints.minHeight, most), maxHeight = most))
        layout(list.width, list.height) { list.place(0, 0) }
    }
}

/** How many rows [row] px tall, [spacing] apart (below 0: overlapping), fit whole in [height]. */
private fun wholeRowsIn(height: Int, row: Int, spacing: Int): Int = max(1, (height + spacing) / (row + spacing))

/** Scrolls so that row [start] is among the whole rows that show. */
private suspend fun LazyWholeRows.bringUp(start: Int) {
    // Laid out, and then given the room under its last row that lets any row rest at the top.
    withFrameNanos { }
    withFrameNanos { }
    val info = state.layoutInfo
    val size = info.visibleItemsInfo.firstOrNull()?.size ?: return
    val whole = wholeRowsIn(info.viewportSize.height - info.afterContentPadding, size, info.mainAxisItemSpacing)
    if (start < whole) return
    state.scrollToItem(max(0, min(start, info.totalItemsCount - whole)))
    withFrameNanos { }
}

/** Y on a game: which emulator to play it with. */
@Composable
fun EmulatorPickerDialog(picker: EmulatorPicker, onPick: (EmulatorChoice) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val rows = rememberLazyWholeRows()
    PickerPopup("Play ${picker.game.title} with…", 420.dp, onDismiss, first, ready = { rows.bringUp(0) }) {
        PickerRows(rows, picker.options.size, Modifier.weight(1f, fill = false).bleedSides(RING_ROOM)) { i ->
            val opt = picker.options[i]
            ActionTile(
                label = if (opt.installed) opt.name else "${opt.name} (not installed)",
                onClick = { onPick(opt.choice) },
                modifier = Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                grow = false,
            )
        }
    }
}

/** The narrowest an app's tile in the dock picker is, the space between two, and the tallest its list is. */
private val APP_CELL = 112.dp
private val APP_GAP = 10.dp
private val APP_LIST_MOST = 288.dp

/** Y on a dock app: pick the app for that spot. Focus starts on the app already there. */
@Composable
fun DockPickerDialog(picker: DockPicker, current: AppEntry?, onPick: (AppEntry) -> Unit, onDismiss: () -> Unit) {
    val style = LocalWiis.current
    val start = remember { FocusRequester() }
    val startAt = remember { picker.options.indexOfFirst { it.key == current?.key }.coerceAtLeast(0) }
    val rows = rememberLazyWholeRows()
    var columns by remember { mutableIntStateOf(0) }
    val ready: suspend () -> Unit = {
        withFrameNanos { }
        rows.bringUp(startAt / columns.coerceAtLeast(1))
    }
    PickerPopup("App for this spot", 520.dp, onDismiss, start, ready) {
        BoxWithConstraints(Modifier.weight(1f, fill = false).heightIn(max = APP_LIST_MOST).bleedSides(RING_ROOM)) {
            val across = max(1, ((maxWidth - RING_ROOM * 2 + APP_GAP) / (APP_CELL + APP_GAP)).toInt())
            SideEffect { columns = across }
            PickerRows(rows, (picker.options.size + across - 1) / across) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(APP_GAP)) {
                    for (i in row * across until (row + 1) * across) {
                        val app = picker.options.getOrNull(i)
                        if (app == null) {
                            Spacer(Modifier.weight(1f))
                            continue
                        }
                        WiisTile(
                            onClick = { onPick(app) },
                            fill = if (style.glassIsDark) style.plainFill else style.tile,
                            fillFocused = if (style.glassIsDark) style.plainFillFocused else style.tileFocused,
                            elevated = false,
                            grow = false,
                            modifier = Modifier.weight(1f).then(if (i == startAt) Modifier.focusRequester(start) else Modifier),
                        ) {
                            Column(Modifier.padding(10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                AppIcon(app, 44)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    app.label,
                                    style = style.label.copy(color = if (style.glassIsDark) style.glassText else style.text),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
