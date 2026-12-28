package app.wiis.launcher.ui

import androidx.compose.ui.layout.layout
import app.wiis.launcher.settings.rememberMotionLevel
import app.wiis.launcher.theme.MotionLevel
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.InteractionSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import app.wiis.launcher.settings.instantWhenOff
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.em
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt

/*
 * "Whole rows only" (0.5.4): a list shows only the rows, tiles or cards that fit completely.
 * Moving focus past the last one scrolls a whole one in; at rest nothing of the ones outside is drawn
 * (while a list moves, the rows sliding in and out are).
 */

/**
 * Keeps the focused item inside a window of the viewport that starts [startPx] in and is [sizePx]
 * long, scrolling as little as it can. With rows (or tiles) a whole number of which fill the
 * window, every scroll is a whole number of rows.
 */
@OptIn(ExperimentalFoundationApi::class)
class WindowSpec(private val startPx: Float, private val sizePx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val before = offset - startPx
        val after = offset + size - (startPx + sizePx)
        return when {
            before < 0f -> before
            after > 0f -> after
            else -> 0f
        }
    }
}

/**
 * True when lazy-row item [index] overlaps the row's window: [windowPx] long, from where its start
 * content padding ends. Away from a scroll, that is only the tiles that fit completely.
 */
fun LazyListState.itemShown(index: Int, windowPx: Int): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    val start = info.viewportStartOffset + info.beforeContentPadding
    return item.offset < start + windowPx - 1 && item.offset + item.size > start + 1
}

/** True when lazy-grid item [index] is in a row that overlaps the grid's window (inside its content padding). */
fun LazyGridState.rowShown(index: Int): Boolean {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
    val top = info.viewportStartOffset + info.beforeContentPadding
    val bottom = info.viewportEndOffset - info.afterContentPadding
    return item.offset.y < bottom - 1 && item.offset.y + item.size.height > top + 1
}

/**
 * A scrolling column of cards that rests showing whole cards only. A card that doesn't fit completely
 * isn't drawn then; moving focus into it scrolls until it fits, with a card's top edge [padding] below
 * the top. A finger's drag or fling draws the cards it passes and ends on the nearest card's top (see
 * [settleOnRows]). A card taller than the column can't fit: it is drawn cut, and scrolls as little as it can.
 * Where all the cards fit, the column is only as tall as they are. Where they don't, with [arrows] a
 * small arrow of that colour marks each end that has cards hidden. With [trim] an overflowing column
 * is only as tall as the whole cards that fit, so no blank band is left under them (for cards all as
 * tall as each other).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WholeCardsColumn(modifier: Modifier = Modifier, spacing: Dp = 12.dp, padding: Dp = 8.dp, arrows: Color? = null, trim: Boolean = false, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val cards = remember(scroll) { WholeCards(scroll) }
    // Nested scrollers (a text field's) keep the usual behaviour.
    val inner = LocalBringIntoViewSpec.current
    cards.glides = rememberMotionLevel() != MotionLevel.Off
    LaunchedEffect(cards) { cards.run() }
    var most by remember { mutableIntStateOf(Int.MAX_VALUE) }
    BoxWithConstraints(if (arrows == null) modifier else modifier.moreArrows(arrows, cards::marks)) {
        val room = constraints.maxHeight
        // Trimmed, the layout says how tall the viewport is: writing it here too would be a write after the read.
        if (!trim) cards.viewport = room
        CompositionLocalProvider(LocalBringIntoViewSpec provides cards) {
            Layout(
                content = { CompositionLocalProvider(LocalBringIntoViewSpec provides inner, LocalWholeCards provides cards) { content() } },
                modifier = Modifier.fillMaxWidth().onFocusChanged { cards.inside = it.hasFocus }
                    .then(if (trim) Modifier.layout { measurable, constraints ->
                        val list = measurable.measure(constraints.copy(minHeight = 0, maxHeight = minOf(constraints.maxHeight, most)))
                        layout(list.width, list.height) { list.place(0, 0) }
                    } else Modifier)
                    .verticalScroll(scroll).instantWhenOff(scroll, cards).noTouchWhere { !cards.showsAt(it.y) },
            ) { measurables, constraints ->
                val pad = padding.roundToPx()
                val gap = spacing.roundToPx()
                val width = constraints.maxWidth
                val placeables = measurables.map {
                    it.measure(Constraints(minWidth = 0, maxWidth = (width - 2 * pad).coerceAtLeast(0), minHeight = 0, maxHeight = Constraints.Infinity))
                }
                val tops = IntArray(placeables.size)
                val bottoms = IntArray(placeables.size)
                var y = pad
                placeables.forEachIndexed { i, p ->
                    tops[i] = y
                    bottoms[i] = y + p.height
                    y += p.height + gap
                }
                cards.update(tops, bottoms, pad)
                val natural = (if (placeables.isEmpty()) pad else y - gap) + pad
                if (trim) {
                    // The foot of the last card that fits whole from the top.
                    val fit = if (natural <= room) Int.MAX_VALUE else (bottoms.lastOrNull { it + pad <= room }?.plus(pad) ?: room)
                    if (fit != most) most = fit
                    cards.viewport = minOf(room, fit)
                }
                cards.overflows = natural > cards.viewport
                // Room to scroll the last card's snap to the top, so every snap can be reached.
                val height = if (natural <= cards.viewport) natural else max(natural, cards.lastSnap() + cards.viewport)
                layout(width, height) {
                    placeables.forEachIndexed { i, p -> p.placeWithLayer(pad, tops[i]) { alpha = if (cards.shows(i)) 1f else 0f } }
                }
            }
        }
    }
}

/** The small up and down arrows of a list with rows hidden, in the gap just past the rows that show: [marks] says where. */
private fun Modifier.moreArrows(color: Color, marks: () -> Pair<Int?, Int?>): Modifier = drawWithCache {
    val half = ARROW_WIDTH.toPx() / 2
    val tall = ARROW_HEIGHT.toPx()
    val away = ARROW_AWAY.toPx()
    // Built once per size, not on every draw: each points from a base line at y = 0.
    fun arrow(way: Float) = Path().apply {
        moveTo(size.width / 2 - half, 0f)
        lineTo(size.width / 2, way * tall)
        lineTo(size.width / 2 + half, 0f)
    }
    val up = arrow(-1f)
    val down = arrow(1f)
    val line = Stroke(width = ARROW_LINE.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    onDrawWithContent {
        drawContent()
        val (above, below) = marks()
        above?.let { translate(top = it - away) { drawPath(up, color, style = line) } }
        below?.let { translate(top = it + away) { drawPath(down, color, style = line) } }
    }
}

/**
 * A lazy column (for lists too long to build at once) that draws whole rows only, with arrows where
 * there is more: the column takes [state], [room] under its last row and, as its BringIntoViewSpec,
 * this; each row takes [wholeRow] and the column's own modifier [wholeRowArrows]. Focus moving past the
 * last row scrolls straight to a row's top, in one move; so does the end of a finger's drag or fling.
 */
@OptIn(ExperimentalFoundationApi::class)
@Stable
class LazyWholeRows(val state: LazyListState) : BringIntoViewSpec {
    /** The rows whole where the last move by focus started, and where it is going. */
    private var rest = emptySet<Int>()
    private var target = emptySet<Int>()
    /** The scroll under way was asked for by focus, not a finger. */
    private var byFocus = false
    private var dragging = false
    /** A finger has moved the list and it isn't on a row yet: see [settleOnRows]. */
    private val settling = mutableStateOf(false)
    /** Where the arrows stand: where the move by focus under way will rest, and under the last row at the last rest. */
    private var ahead: Pair<Int?, Int?> = null to null
    private var restBelow: Int? = null
    /** The snap after a drag glides; not with Motion Off. */
    var glides = true
    /** Room under the last row, in px, so the end too can rest with a row at its top; only where the list overflows. */
    var room by mutableIntStateOf(0)
        private set

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (!state.isScrollInProgress) rest = wholeAfter(0f)
        val distance = if (offset < -0.5f) {
            offset
        } else {
            // On to the first row's top that lets the focused row in; asked afresh each frame, so it lands there.
            val need = (offset + size - containerSize).coerceAtLeast(0f)
            state.layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= need - 0.5f }?.offset?.toFloat() ?: need
        }
        // A press while a finger drags the list, or while it flings, leaves every row drawn.
        if (distance != 0f && !dragging && (byFocus || !state.isScrollInProgress)) {
            byFocus = true
            val whole = wholeAfter(distance)
            target = whole
            ahead = marksAt(distance, whole)
        }
        return distance
    }

    /** The rows that are whole once the list has scrolled [by]. */
    private fun wholeAfter(by: Float): Set<Int> {
        val info = state.layoutInfo
        return info.visibleItemsInfo.filter { it.offset - by >= info.viewportStartOffset - 1 && it.offset - by + it.size <= info.viewportEndOffset + 1 }.mapTo(HashSet()) { it.index }
    }

    private fun whole(index: Int): Boolean = index in wholeAfter(0f)

    fun shows(index: Int): Boolean {
        // Read in every case, so a row is looked at again on each frame of a move.
        state.firstVisibleItemScrollOffset
        val moving = state.isScrollInProgress
        return when {
            // Every row stays drawn until the settle is done, so none blinks out between the lift and the glide.
            !moving && !settling.value -> whole(index)
            moving && byFocus -> index in rest || index in target
            else -> true
        }
    }

    /**
     * Where to mark hidden rows: just above the first that shows, when some are above it, and likewise
     * below. An arrow never follows a moving row: it stands where the list will rest, and under a finger
     * (whose rest isn't known) where it last rested.
     */
    fun marks(): Pair<Int?, Int?> {
        // Read in every case, so the arrows are looked at again on each frame of a move.
        state.firstVisibleItemScrollOffset
        val info = state.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull() ?: return null to null
        val moving = state.isScrollInProgress
        if (moving && byFocus) return ahead
        // At rest: on a row, or wherever a change in the rows left it. (A drag that turns into a fling stops between rows for a moment, still settling.)
        if (!moving && (!settling.value || abs(first.offset) <= 1)) return marksAt(0f, wholeAfter(0f)).also { if (it.second != null) restBelow = it.second }
        val last = info.visibleItemsInfo.last()
        val under = last.index < info.totalItemsCount - 1 || last.offset + last.size > info.viewportEndOffset + 1
        return (0.takeIf { state.canScrollBackward }) to (restBelow.takeIf { under })
    }

    /** The [marks] once the list has scrolled [by] and rests, with the rows [whole] there. */
    private fun marksAt(by: Float, whole: Set<Int>): Pair<Int?, Int?> {
        val info = state.layoutInfo
        val shown = info.visibleItemsInfo.filter { it.index in whole }
        val first = shown.firstOrNull() ?: return null to null
        val last = shown.last()
        return ((first.offset - by).roundToInt().takeIf { first.index > 0 }) to
            ((last.offset + last.size - by).roundToInt().takeIf { last.index < info.totalItemsCount - 1 })
    }

    /** Runs as long as the list does. */
    suspend fun run() = coroutineScope {
        launch {
            snapshotFlow { (state.canScrollForward || state.canScrollBackward) to state.layoutInfo }.collect { (overflows, info) ->
                if (overflows) room = max(room, (info.visibleItemsInfo.maxOfOrNull { it.size } ?: 0) + info.mainAxisItemSpacing)
            }
        }
        settleOnRows(state, state.interactionSource, settling, { glides }, onDrag = { drag ->
            dragging = drag
            if (drag) byFocus = false
        }, toRow = ::toRow)
    }

    /** How far from here to the nearest row's top: 0 with one at the top. */
    private fun toRow(): Float {
        val info = state.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull() ?: return 0f
        if (first.offset >= 0) return 0f
        val next = first.offset + first.size + info.mainAxisItemSpacing
        // Near the end the next row's top may be out of reach: then back to the cut row's, which the room under the list allows.
        val last = info.visibleItemsInfo.last()
        val left = last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
        val on = next < -first.offset && (last.index < info.totalItemsCount - 1 || left >= next - 1)
        return (if (on) next else first.offset).toFloat()
    }
}

/**
 * Runs as long as the list it serves. A finger's drag or fling that leaves the top row cut moves on to
 * the nearest row top: [toRow] says how far, 0 once there. [settling]
 * is true from the drag until then. A new drag takes over. A glide cut short by anything else (a press,
 * a move by focus) is taken up again at the next rest. With Motion Off ([glides] false) the list is
 * there at once.
 */
private suspend fun settleOnRows(
    scroll: ScrollableState,
    interactions: InteractionSource,
    settling: MutableState<Boolean>,
    glides: () -> Boolean,
    onDrag: (Boolean) -> Unit,
    onScroll: (moving: Boolean) -> Unit = {},
    onRest: () -> Unit = {},
    toRow: () -> Float,
) = coroutineScope {
    var glide: Job? = null
    val scope = this
    launch {
        interactions.interactions.collect {
            val drag = it is DragInteraction.Start
            onDrag(drag)
            if (drag) {
                settling.value = true
                glide?.cancel()
            }
        }
    }
    snapshotFlow { scroll.isScrollInProgress }.collectLatest { moving ->
        onScroll(moving)
        if (moving) return@collectLatest
        // A drag that turns into a fling is at rest for a moment: only what stays at rest counts.
        repeat(2) { withFrameNanos {} }
        onRest()
        if (!settling.value) return@collectLatest
        // In a job of its own: the glide is itself a scroll in progress, which would cancel this block.
        glide = scope.launch {
            // Looked at again after each move, for rows that changed size meanwhile; not for ever.
            for (move in 1..SETTLE_MOVES) {
                val by = toRow()
                if (by == 0f) break
                val moved = if (glides()) scroll.animateScrollBy(by) else scroll.scrollBy(by)
                if (abs(moved) < 0.5f) break
            }
            settling.value = false
        }
    }
}

private const val SETTLE_MOVES = 3

@Composable
fun rememberLazyWholeRows(): LazyWholeRows {
    val state = rememberLazyListState()
    val rows = remember(state) { LazyWholeRows(state) }
    rows.glides = rememberMotionLevel() != MotionLevel.Off
    LaunchedEffect(rows) { rows.run() }
    return rows
}

@Composable
fun Modifier.wholeRow(rows: LazyWholeRows, index: Int): Modifier =
    // What isn't drawn takes no touch either.
    noTouchWhere { !rows.shows(index) }.graphicsLayer { alpha = if (rows.shows(index)) 1f else 0f }

fun Modifier.wholeRowArrows(rows: LazyWholeRows, color: Color): Modifier = moreArrows(color, rows::marks)

private val ARROW_WIDTH = 14.dp
private val ARROW_HEIGHT = 5.dp
private val ARROW_AWAY = 4.dp
private val ARROW_LINE = 2.dp

/**
 * For a card in a [WholeCardsColumn] (a settings section): from outside the column, focus only
 * comes to a card that shows, so Up from the dock never lands in a card waiting below.
 */
@Composable
fun Modifier.wholeCard(): Modifier {
    val cards = LocalWholeCards.current ?: return this
    val top = remember { intArrayOf(-1) }
    return onPlaced { top[0] = it.positionInParent().y.roundToInt() }.focusProperties { canFocus = cards.canFocusAt(top[0]) }
}

private val LocalWholeCards = staticCompositionLocalOf<WholeCards?> { null }

/** Where the cards are, which of them show, and where focus should scroll (see [WholeCardsColumn]). */
@OptIn(ExperimentalFoundationApi::class)
@Stable
private class WholeCards(private val scroll: ScrollState) : BringIntoViewSpec {
    var viewport = 0
    /** Focus is in the column: every card may take it. */
    var inside = false
    /** The scroll before the one running now; cards whole there stay drawn while they slide away. */
    var rest = 0
    /** The cards are taller than the column, all together. */
    var overflows by mutableStateOf(false)
    private var target = 0
    /** The scroll under way was asked for by focus, not a finger. */
    var byFocus = false
    var dragging = false
    /** As [LazyWholeRows]'s: a finger has moved the column and it isn't on a card's top yet. */
    private val settling = mutableStateOf(false)
    /** The column has stayed at rest for two frames: where the arrows stand is then worth keeping. */
    private var settled by mutableStateOf(false)
    /** The settle after a drag glides; not with Motion Off. */
    var glides = true
    /** Where the arrows stood at the last rest; before any, above where a card rests at the top. */
    private var restAbove: Int? = null
    private var restBelow: Int? = null
    private var tops = IntArray(0)
    private var bottoms = IntArray(0)
    /** The room kept above the top card and below the bottom one, for their focus ring. */
    private var room = 0
    /** Counts the layouts that moved a card, so that [marks] looks again when one changes size at rest. */
    private var moves = 0
    private var moved by mutableIntStateOf(0)

    fun update(tops: IntArray, bottoms: IntArray, room: Int) {
        // Counted in a plain field: measuring must not read the state it writes.
        if (!tops.contentEquals(this.tops) || !bottoms.contentEquals(this.bottoms)) moved = ++moves
        this.tops = tops
        this.bottoms = bottoms
        this.room = room
    }

    /** Runs as long as the column does. */
    suspend fun run() = settleOnRows(scroll, scroll.interactionSource, settling, { glides }, onDrag = { drag ->
        dragging = drag
        if (drag) byFocus = false
    }, onScroll = { moving ->
        settled = false
        if (!moving) rest = scroll.value
    }, onRest = { settled = true }, toRow = ::toRow)

    /** How far from here to the nearest card's top: 0 with one at the top, or in a card too tall to fit. */
    private fun toRow(): Float {
        if (!overflows) return 0f
        val at = scroll.value
        val cut = tops.indexOfLast { it - room < at - 1 }
        if (cut < 0 || tall(cut)) return 0f
        val next = tops.getOrNull(cut + 1)?.minus(room)
        if (next != null && next <= at + 1) return 0f
        val own = tops[cut] - room
        return ((if (next != null && next <= scroll.maxValue && next - at < at - own) next else own) - at).toFloat()
    }

    /** Where to mark hidden cards: see [LazyWholeRows.marks]. */
    fun marks(): Pair<Int?, Int?> {
        // Read in every case, so the arrows follow a card that changed size.
        moved
        if (!overflows) return null to null
        val at = scroll.value
        // Read in every case, so the rest is saved as soon as it has lasted.
        val keep = settled
        // Between cards, about to settle, counts as moving.
        if (!scroll.isScrollInProgress && (!settling.value || toRow() == 0f)) {
            return marksAt(at).also { (above, below) ->
                if (keep && above != null) restAbove = above
                if (keep && below != null) restBelow = below
            }
        }
        if (byFocus) return marksAt(target.coerceIn(0, scroll.maxValue.coerceAtLeast(0)))
        val above = (restAbove ?: room).takeIf { tops.first() - room < at - 1 }
        return above to restBelow.takeIf { bottoms.last() + room > at + viewport + 1 }
    }

    /** The [marks] with the column at rest, scrolled to [at]. */
    private fun marksAt(at: Int): Pair<Int?, Int?> {
        val shown = tops.indices.filter { tall(it) || whole(it, at) }
        if (shown.isEmpty()) return null to null
        return (if (shown.first() > 0) tops[shown.first()] - at else null) to (if (shown.last() < tops.lastIndex) bottoms[shown.last()] - at else null)
    }

    private fun tall(i: Int) = bottoms[i] - tops[i] + 2 * room > viewport
    private fun whole(i: Int, at: Int) = tops[i] - room >= at - 1 && bottoms[i] + room <= at + viewport + 1

    /** The scroll that shows card [i] whole with a card's top at the top: the first card top that does. */
    private fun snapFor(i: Int): Int = (tops.firstOrNull { it - room >= bottoms[i] + room - viewport } ?: tops[i]) - room

    fun lastSnap(): Int = if (tops.isEmpty() || tall(tops.lastIndex)) 0 else snapFor(tops.lastIndex)

    fun canFocusAt(top: Int): Boolean {
        if (inside) return true
        val i = tops.indexOf(top)
        return i < 0 || shows(i)
    }

    /** Whether what is at [y] in the column's content is drawn; between cards there is nothing to hide. */
    fun showsAt(y: Float): Boolean = shows(tops.indices.firstOrNull { y >= tops[it] && y < bottoms[it] } ?: -1)

    fun shows(i: Int): Boolean {
        if (i !in tops.indices || tall(i)) return true
        val s = scroll.value
        val moving = scroll.isScrollInProgress
        if (!moving && !settling.value) return whole(i, s)
        val overlaps = tops[i] < s + viewport && bottoms[i] > s
        // As in [LazyWholeRows.shows]: under a finger, a fling or the settle after them, every card is drawn.
        return overlaps && (!(moving && byFocus) || whole(i, rest) || whole(i, target))
    }

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val distance = distanceTo(offset, size, containerSize)
        // As in [LazyWholeRows]: a press while a finger drags or flings the column is not a move by focus.
        if (distance != 0f && !dragging && (byFocus || !scroll.isScrollInProgress)) byFocus = true
        return distance
    }

    private fun distanceTo(offset: Float, size: Float, containerSize: Float): Float {
        val s = scroll.value
        // An instant scroll (Motion Off) is over before it is ever seen running: what rests is where it is now.
        if (!scroll.isScrollInProgress) rest = s
        val at = (offset + s).roundToInt()
        val i = bottoms.indices.firstOrNull { at < bottoms[it] }
        if (i == null || tall(i)) {
            // Not in a card that can fit: as little as possible, as usual.
            val before = offset
            val after = offset + size - containerSize
            val distance = when {
                before < 0f -> before
                after > 0f -> after
                else -> 0f
            }
            target = s + distance.roundToInt()
            return distance
        }
        // Decided from where the scroll last rested, so the answer holds while it moves.
        val want = when {
            whole(i, rest) -> rest
            tops[i] - room < rest -> tops[i] - room
            else -> snapFor(i)
        }.coerceIn(0, scroll.maxValue.coerceAtLeast(0))
        target = want
        return (want - s).toFloat()
    }
}

/**
 * A column that doesn't scroll and shows whole rows only: a row that doesn't fit completely, and
 * every row after it, is left out (not drawn, not touchable).
 */
@Composable
fun WholeRowsColumn(modifier: Modifier = Modifier, spacing: Dp = 12.dp, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val placed = ArrayList<Pair<Placeable, Int>>()
        var y = 0
        for (m in measurables) {
            val p = m.measure(loose)
            if (y + p.height > constraints.maxHeight) break
            placed += p to y
            y += p.height + gap
        }
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else y - gap
        layout(constraints.maxWidth, height.coerceAtLeast(0)) { placed.forEach { (p, top) -> p.place(0, top) } }
    }
}

/**
 * A touch list that shows whole rows only and always comes to rest with a row at its top. When not
 * everything fits, "[moreText] of the number below" stands under the rows ("9 more"); at the end the
 * line is blank but keeps its place. [jump]: nothing glides (Motion Off). A list with any row too
 * tall to fit above the line (a row that could never come to rest whole) scrolls like any other, so no
 * row is ever out of reach. Where a row is large (more than half the room, or [LONG_ROW]), or with
 * [stepSlow], a drag released slowly moves on to the next row in its direction (a drag of less than
 * half a row would otherwise come back); a fling carries on as usual. [whole] false: an ordinary list, for a first view in which no row would otherwise show. [row]
 * draws each of [rows].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> WholeRowsList(
    rows: List<T>,
    key: (T) -> Any,
    jump: Boolean,
    moreText: (Int) -> String,
    moreStyle: TextStyle,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    spacing: Dp = ROW_GAP,
    whole: Boolean = true,
    stepSlow: Boolean = false,
    row: @Composable (T) -> Unit,
) {
    val density = LocalDensity.current
    // The line is as tall as its words: large text needs more than 18 dp.
    val wordStyle = moreStyle.copy(lineHeight = 1.3.em)
    val words = rememberTextMeasurer().measure(moreText(1), wordStyle, maxLines = 1).size.height
    val line = maxOf(with(density) { MORE_LINE.roundToPx() }, words)
    val above = with(density) { MORE_ABOVE.roundToPx() }
    val gap = with(density) { spacing.roundToPx() }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val height = constraints.maxHeight
        val long = with(density) { LONG_ROW.roundToPx() }
        val fit = remember(state, rows, height, whole) { RowFit(height, line, above, gap, long, whole) }
        // Worked out from the laid-out rows: how much of the height holds rows, the padding that lets
        // the last rows come to rest at the top, and what is left below.
        val looks = remember(fit) { derivedStateOf { fit.look(state.layoutInfo, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, state.isScrollInProgress) } }
        val look by looks
        // For the rows: they are kept from one composition to the next, and must see the [looks] of now.
        val newest = rememberUpdatedState(looks)
        val snap = rememberSnapFlingBehavior(state, SnapPosition.Start)
        val fast = with(density) { FLING.toPx() }
        val decay = rememberSplineBasedDecay<Float>()
        // Motion Off: nothing glides, a slow release and a fling alike.
        val land = remember(state, decay) { JumpToRow(state, decay) }
        val jumpTo = remember(land, fast) { StepOrFling(StepToRow(state, animate = false), land, fast) }
        val stepTo = remember(state, snap, fast) { StepOrFling(StepToRow(state, animate = true), snap, fast) }
        val usual = ScrollableDefaults.flingBehavior()
        LazyColumn(
            // The row the list rested at when the finger arrived, for [JumpToRow].
            Modifier.fillMaxSize().pointerInput(land) {
                awaitPointerEventScope {
                    while (true) {
                        if (awaitPointerEvent(PointerEventPass.Initial).changes.all { it.changedToDown() }) land.from = state.firstVisibleItemIndex
                    }
                }
            },
            state = state,
            contentPadding = PaddingValues(bottom = with(density) { look.endPadding.toDp() }),
            verticalArrangement = Arrangement.spacedBy(spacing),
            flingBehavior = when {
                !look.overflows -> usual
                jump -> jumpTo
                stepSlow || look.tall -> stepTo
                else -> snap
            },
        ) {
            itemsIndexed(rows, key = { _, item -> key(item) }) { index, item ->
                // At rest only rows wholly inside are drawn; while it moves, rows slide in and out.
                fun shown(): Boolean {
                    val info = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                    val now = newest.value.value
                    return !now.overflows || state.isScrollInProgress || info == null || (info.offset >= -1 && info.offset + info.size <= now.window + 1)
                }
                Box(Modifier.noTouchWhere { !shown() }.graphicsLayer { alpha = if (shown()) 1f else 0f }) { row(item) }
            }
        }
        if (look.overflows) {
            Box(
                Modifier.offset { IntOffset(0, look.lineAt) }.fillMaxWidth().height(with(density) { line.toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                if (look.below > 0) Text(moreText(look.below), style = wordStyle, maxLines = 1)
            }
        }
    }
}

/**
 * A touch that starts where [hidden] says nothing is drawn is no tap, long press or drag of what is
 * there: only the finger's arrival is taken, which is what those wait for. Scrolling the list and
 * swiping the page don't mind, and controller focus is not touched.
 */
@Composable
private fun Modifier.noTouchWhere(hidden: (Offset) -> Boolean): Modifier {
    // The newest [hidden], without starting the input over (that would cancel a drag under way).
    val now by rememberUpdatedState(hidden)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.changedToDown() && now(it.position)) it.consume() }
            }
        }
    }
}

/**
 * [fits] when [probe], measured here with no limit on its height, is no taller than the room; else
 * [otherwise]. For layouts that change their shape when large text leaves them too little height.
 */
@Composable
fun IfFits(probe: @Composable () -> Unit, modifier: Modifier = Modifier, fits: @Composable () -> Unit, otherwise: @Composable () -> Unit) {
    SubcomposeLayout(modifier) { constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        // The probe is only measured: it must not be read out or found.
        val wanted = subcompose("probe") { Box(Modifier.clearAndSetSemantics {}) { probe() } }.maxOfOrNull { it.measure(free).height } ?: 0
        val ok = wanted <= constraints.maxHeight
        val placed = subcompose(ok, if (ok) fits else otherwise).map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) { placed.forEach { it.place(0, 0) } }
    }
}

/** A list's "N more" line, the room above it, and the space between rows. Probes measure with these too. */
internal val MORE_LINE = 18.dp
internal val MORE_ABOVE = 10.dp
internal val ROW_GAP = 6.dp
private val LONG_ROW = 120.dp
/** A release faster than this, per second, is a fling. */
private val FLING = 400.dp

/**
 * What [WholeRowsList] shows now. [window] is the height that holds rows; [lineAt] where "N more"
 * starts, under the last whole row; [below] the rows under that one.
 */
private data class RowLook(val overflows: Boolean, val window: Int, val lineAt: Int, val below: Int, val endPadding: Int, val tall: Boolean = false)

private class RowFit(private val height: Int, line: Int, private val above: Int, private val gap: Int, private val long: Int, private val wholeRows: Boolean) {
    private val window = height - line - above
    private var overflows = false
    private var lineAt = 0
    private var below = 0
    private var endPadding = 0
    /** Some row doesn't fit above the line: an ordinary list from then on. */
    private var none = false
    /** Some row is large: see [WholeRowsList]. */
    private var tall = false

    fun look(info: LazyListLayoutInfo, first: Int, offset: Int, scrolling: Boolean): RowLook {
        val whole = RowLook(false, height, 0, 0, 0)
        val items = info.visibleItemsInfo
        val total = info.totalItemsCount
        if (!wholeRows || items.isEmpty() || total == 0) return whole
        val top = first == 0 && offset == 0
        val lastItem = items.last()
        if (!overflows) overflows = !(top && lastItem.index == total - 1 && lastItem.offset + lastItem.size <= height + 1)
        // Any row, not only the first: a taller one further down is found when it comes into the list.
        if (overflows && items.any { it.size > window + 1 }) none = true
        if (items.any { it.size > minOf(window / 2, long) }) tall = true
        if (!overflows || none) return whole
        val last = items.lastOrNull { it.offset >= -1 && it.offset + it.size <= window + 1 }
        if (last != null) {
            below = total - 1 - last.index
            // The line stays put while the list moves and settles under the rows at rest.
            if (!scrolling || lineAt == 0) lineAt = last.offset + last.size + above
        }
        // Once the end is in sight: room after the last row, so that the first of the rows that fit can reach the top.
        if (lastItem.index == total - 1) {
            var sum = lastItem.size
            var i = items.size - 2
            while (i >= 0 && sum + gap + items[i].size <= window + 1) {
                sum += gap + items[i].size
                i--
            }
            endPadding = (height - sum).coerceAtLeast(0)
        }
        return RowLook(true, window, lineAt, below, endPadding, tall)
    }
}

/** A fling carries on and settles on a row ([fling]); a slower release goes to the next row ([step]). */
private class StepOrFling(private val step: FlingBehavior, private val fling: FlingBehavior, private val fast: Float) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float =
        with(if (abs(initialVelocity) > fast) fling else step) { performFling(initialVelocity) }
}

/**
 * A fling with Motion Off: at once to the whole row nearest to where it would have carried the list,
 * stopping at either end. A short one never lands back on the row the drag started from ([from]): it
 * goes on one row. A fling back the other way may, which undoes the drag.
 */
private class JumpToRow(private val state: LazyListState, private val decay: DecayAnimationSpec<Float>) : FlingBehavior {
    var from = 0

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val down = initialVelocity > 0f
        // Whether the drag went the way the fling goes.
        val onward = if (down) state.firstVisibleItemIndex >= from else state.firstVisibleItemIndex < from || (state.firstVisibleItemIndex == from && state.firstVisibleItemScrollOffset == 0)
        move(decay.calculateTargetValue(0f, initialVelocity))
        nearest()
        if (onward && state.firstVisibleItemIndex == from) {
            if (down) {
                state.layoutInfo.visibleItemsInfo.getOrNull(1)?.let { move(it.offset.toFloat()) }
            } else if (from > 0) {
                // A pixel back brings the row above into the list, and its top is where to go.
                scrollBy(-1f)
                state.layoutInfo.visibleItemsInfo.firstOrNull()?.let { scrollBy(it.offset.toFloat()) }
            }
        }
        return 0f
    }

    /** To the row top closest to here. */
    private suspend fun ScrollScope.nearest() {
        val items = state.layoutInfo.visibleItemsInfo
        val first = items.firstOrNull() ?: return
        val next = items.getOrNull(1)
        move((if (next != null && -first.offset > next.offset) next.offset else first.offset).toFloat())
    }

    /** Scrolls [by]. Short of it going down, the room that lets the last rows rest at the top comes with the next layouts. */
    private suspend fun ScrollScope.move(by: Float) {
        var left = by - scrollBy(by)
        repeat(2) {
            if (left < 1f) return
            withFrameNanos {}
            left -= scrollBy(left)
        }
    }
}

/** A drag or fling ends with the next row in its direction (the nearest, if it just stopped) at the top; at once with Motion Off. */
private class StepToRow(private val state: LazyListState, private val animate: Boolean) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val items = state.layoutInfo.visibleItemsInfo
        val first = items.firstOrNull() ?: return 0f
        val next = items.getOrNull(1)
        val to = when {
            initialVelocity > 1f && next != null -> next.offset
            initialVelocity < -1f -> first.offset
            next != null && -first.offset > first.size / 2 -> next.offset
            else -> first.offset
        }
        if (animate) {
            var moved = 0f
            animate(0f, to.toFloat()) { value, _ -> moved += scrollBy(value - moved) }
        } else {
            scrollBy(to.toFloat())
        }
        return 0f
    }
}
