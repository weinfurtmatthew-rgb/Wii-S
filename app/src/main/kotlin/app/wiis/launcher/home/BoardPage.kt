package app.wiis.launcher.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import app.wiis.launcher.ui.rememberLazyWholeRows
import app.wiis.launcher.ui.wholeRowArrows
import app.wiis.launcher.ui.wholeRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import app.wiis.launcher.settings.instantItem
import app.wiis.launcher.settings.rememberInstantViewport
import app.wiis.launcher.settings.instantViewport
import app.wiis.emulator.ACHIEVEMENTS_FAILED
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Layout
import app.wiis.launcher.ui.CoverName
import app.wiis.launcher.ui.coverNameSize
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.unit.em
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.LocalUiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.SectionIcon
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaRecent
import app.wiis.launcher.ui.regionalDate
import app.wiis.launcher.formatPlaytime
import app.wiis.launcher.ui.AppIcon
import app.wiis.launcher.ui.ConsoleMark
import app.wiis.launcher.ui.consoleTab
import app.wiis.launcher.ui.Cover
import app.wiis.launcher.ui.CoverMosaic
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.launcher.launch.LocalLaunchHidden
import app.wiis.launcher.launch.launchFace
import app.wiis.launcher.ui.LaunchVeil
import app.wiis.launcher.ui.SystemRing
import app.wiis.system.AppEntry
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle as DayStyle
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Where a new tile goes: before a tile, or into an empty cell; neither: the first place it fits. */
internal data class AddTarget(val before: Int? = null, val at: Pair<Int, Int>? = null)

/** Something on the page that takes focus: a tile, or an empty cell while arranging. */
private data class BoardItem(val key: String, val col: Int, val row: Int, val w: Int, val h: Int)

/**
 * The neighbour of [from] in [dir] on the page, null at its edge (where Up goes back to Home and
 * Down to the dock). Sideways: the next element that shares a row. Up and down: the next one that
 * shares a column, the most overlap first; failing that, the nearest one in the next row.
 */
private fun boardNeighbour(items: List<BoardItem>, from: BoardItem, dir: FocusDirection): BoardItem? {
    fun rows(b: BoardItem) = min(from.row + from.h, b.row + b.h) - max(from.row, b.row)
    fun cols(b: BoardItem) = min(from.col + from.w, b.col + b.w) - max(from.col, b.col)
    val others = items.filter { it !== from }
    return when (dir) {
        FocusDirection.Right -> others.filter { it.col >= from.col + from.w && rows(it) > 0 }
            .minWithOrNull(compareBy<BoardItem> { it.col }.thenByDescending { rows(it) }.thenBy { it.row })
        FocusDirection.Left -> others.filter { it.col + it.w <= from.col && rows(it) > 0 }
            .minWithOrNull(compareByDescending<BoardItem> { it.col + it.w }.thenByDescending { rows(it) }.thenBy { it.row })
        FocusDirection.Down -> others.filter { it.row >= from.row + from.h }.let { below ->
            below.filter { cols(it) > 0 }.minWithOrNull(compareBy<BoardItem> { it.row }.thenByDescending { cols(it) }.thenBy { it.col })
                ?: below.minWithOrNull(compareBy<BoardItem> { it.row }.thenBy { abs(it.col - from.col) })
        }
        FocusDirection.Up -> others.filter { it.row + it.h <= from.row }.let { above ->
            above.filter { cols(it) > 0 }.minWithOrNull(compareByDescending<BoardItem> { it.row + it.h }.thenByDescending { cols(it) }.thenBy { it.col })
                ?: above.minWithOrNull(compareByDescending<BoardItem> { it.row + it.h }.thenBy { abs(it.col - from.col) })
        }
        else -> null
    }
}

/** What a tile shows: its game, app or collection, a name, or why it can't show it. */
private data class Resolved(val game: Game? = null, val app: AppEntry? = null, val collection: CollectionEntry? = null, val title: String = "", val missing: String? = null)

private fun resolve(t: BoardTile, state: HomeUiState): Resolved = when (t.kind) {
    Board.APP -> state.apps.firstOrNull { it.key == t.ref }?.let { Resolved(app = it, title = it.label) } ?: Resolved(missing = "App not installed")
    Board.GAME -> state.board.games[t.ref]?.let { Resolved(game = it, title = it.title) } ?: Resolved(missing = "Game not found")
    Board.RANDOM -> state.board.random?.let { Resolved(game = it, title = it.title) } ?: Resolved(missing = "No games yet")
    Board.LAST_PLAYED -> state.hero?.let { Resolved(game = it, title = it.title) } ?: Resolved(missing = "Nothing played yet")
    Board.COLLECTION -> state.collections.firstOrNull { it.id == t.ref }?.let { Resolved(collection = it, title = it.name) } ?: Resolved(missing = "Collection not found")
    Board.HTML -> Resolved(title = WidgetPaths.name(t.ref))
    Board.ANDROID -> Resolved(title = state.board.widgetLabels[t.ref] ?: "Android widget")
    Board.SHORTCUT -> if (t.ref.startsWith("emu:")) {
        state.apps.firstOrNull { it.component.packageName == t.ref.removePrefix("emu:") }?.let { Resolved(app = it, title = it.label) } ?: Resolved(missing = "Emulator not installed")
    } else {
        Resolved(title = shortcutName(t.ref))
    }
    else -> Resolved(title = tileKindName(t))
}

internal fun shortcutName(ref: String) = when (ref) {
    "wifi" -> "Wi-Fi"
    "bluetooth" -> "Bluetooth"
    "display" -> "Display"
    "sound" -> "Sound"
    "settings" -> "Android settings"
    else -> ref
}

/**
 * The page below Home: tiles in sizes 1×1, 2×1 and 2×2 on a grid that fills the page. A opens a
 * tile; hold A to arrange (A picks a tile up or puts it down, the D-pad moves it, Y changes its
 * size, "+" in an empty cell adds one, B is done); Select has the same in a menu. B goes back up
 * to Home.
 */
@Composable
internal fun BoardPage(
    state: HomeUiState,
    actions: HeroActions,
    onFocused: (Focused) -> Unit,
    onAdd: (AddTarget) -> Unit,
    onSettings: (String) -> Unit,
    onOpenHtml: (String) -> Unit,
) {
    val style = LocalWiis.current
    val spec = style.spec
    val feedback = LocalUiFeedback.current
    val nav = LocalVerticalNav.current
    val board = state.board
    val edit = board.edit
    val cols = board.cols
    val rows = board.rows
    val placed = remember(board.tiles, cols, rows) { Board.layout(board.tiles, cols, rows) }
    val free = remember(board.tiles, cols, rows, edit?.sticky) { if (edit?.sticky == true) Board.freeCells(board.tiles, cols, rows) else emptyList() }
    val items = remember(placed, free) {
        placed.map { BoardItem(HomeViewModel.boardKey(it.tile.id), it.col, it.row, it.w, it.h) } + free.map { (c, r) -> BoardItem(HomeViewModel.cellKey(c, r), c, r, 1, 1) }
    }
    val within = { key: String ->
        { dir: FocusDirection -> items.firstOrNull { it.key == key }?.let { boardNeighbour(items, it, dir) }?.let { nav?.requester(it.key) } }
    }
    // The key-up after the press that put a tile down or ended arranging does nothing more.
    var swallow by remember { mutableStateOf<Key?>(null) }
    val carrying = edit?.carrying
    val moveMs = if (spec.motion.reduceMotion) 0 else (spec.motion.pageSlideMs * 0.6f).roundToInt().coerceIn(0, 1_200)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyUp && e.key == swallow) { swallow = null; return@onPreviewKeyEvent true }
                val first = e.nativeKeyEvent.repeatCount == 0
                if (carrying != null) {
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent e.key in CARRY_KEYS
                    fun step(dx: Int, dy: Int) = feedback.emit(if (actions.boardStep(dx, dy)) UiEvent.Move else UiEvent.Bump)
                    when (e.key) {
                        Key.DirectionLeft -> step(-1, 0)
                        Key.DirectionRight -> step(1, 0)
                        Key.DirectionUp -> step(0, -1)
                        Key.DirectionDown -> step(0, 1)
                        Key.ButtonA, Key.ButtonB -> if (first) { feedback.emit(if (e.key == Key.ButtonA) UiEvent.Select else UiEvent.Back); actions.boardDrop(); swallow = e.key }
                        Key.ButtonY -> if (first) feedback.emit(if (actions.boardResize(carrying)) UiEvent.Select else UiEvent.Bump)
                        else -> return@onPreviewKeyEvent false
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown || e.key != Key.ButtonB || !first) return@onPreviewKeyEvent false
                when {
                    edit?.sticky == true -> { feedback.emit(UiEvent.Back); actions.boardEndEdit() }
                    // B below Home: back up to Home, where focus was.
                    nav?.goTo(0) == true -> feedback.emit(UiEvent.Back)
                    else -> return@onPreviewKeyEvent false
                }
                swallow = Key.ButtonB
                true
            },
    ) {
        val gap = spec.spacing.tileGap.toFloat()
        val cellW = (maxWidth.value - (cols - 1) * gap) / cols
        val cellH = (maxHeight.value - (rows - 1) * gap) / rows
        val geometry = Geometry(cellW, cellH, gap)
        if (placed.isEmpty() && edit?.sticky != true) {
            EmptyBoard(geometry, rows, state, actions, onFocused, onAdd)
            return@BoxWithConstraints
        }
        free.forEach { (c, r) ->
            key(HomeViewModel.cellKey(c, r)) { PlusCell(c, r, geometry, state, actions, onFocused, onAdd, within(HomeViewModel.cellKey(c, r))) }
        }
        // The carried tile last, so it is drawn over the others.
        placed.sortedBy { it.tile.id == carrying }.forEach { p ->
            key(p.tile.id) { BoardTileView(p, geometry, moveMs, state, actions, onFocused, onSettings, onOpenHtml, within(HomeViewModel.boardKey(p.tile.id))) }
        }
    }
}

private val CARRY_KEYS = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.ButtonA, Key.ButtonB, Key.ButtonY)

/** Cell sizes in dp, for placing tiles. */
private class Geometry(val cellW: Float, val cellH: Float, val gap: Float) {
    fun x(col: Int) = (col * (cellW + gap)).dp
    fun y(row: Int) = (row * (cellH + gap)).dp
    fun w(cells: Int) = (cells * cellW + (cells - 1) * gap).dp
    fun h(cells: Int) = (cells * cellH + (cells - 1) * gap).dp
}

/** Smooth, no bounce, like the dock's glide; instant with reduce motion. */
private fun glide(ms: Int): AnimationSpec<Dp> {
    if (ms <= 0) return snap()
    val w = 5.8f / (ms / 1000f)
    return spring(dampingRatio = 1f, stiffness = w * w)
}

/** A tile's place on the page; when it moves or changes size it glides there. */
@Composable
private fun Modifier.boardPlace(x: Dp, y: Dp, w: Dp, h: Dp, ms: Int): Modifier {
    val ax = animateDpAsState(x, glide(ms), label = "tileX")
    val ay = animateDpAsState(y, glide(ms), label = "tileY")
    val aw by animateDpAsState(w, glide(ms), label = "tileW")
    val ah by animateDpAsState(h, glide(ms), label = "tileH")
    // Read while placing, so a glide moves the tile without recomposing it every frame.
    return offset { IntOffset(ax.value.roundToPx(), ay.value.roundToPx()) }.size(aw, ah)
}

@Composable
private fun BoardTileView(
    p: PlacedTile,
    g: Geometry,
    moveMs: Int,
    state: HomeUiState,
    actions: HeroActions,
    onFocused: (Focused) -> Unit,
    onSettings: (String) -> Unit,
    onOpenHtml: (String) -> Unit,
    within: (FocusDirection) -> FocusRequester?,
) {
    val style = LocalWiis.current
    val spec = style.spec
    val feedback = LocalUiFeedback.current
    val renderers = LocalWidgetRenderers.current
    // Live widgets only while this page shows (a web page or an Android widget costs memory and battery).
    val live = LocalVerticalNav.current?.page == 1
    val t = p.tile
    val key = HomeViewModel.boardKey(t.id)
    val r = resolve(t, state)
    val edit = state.board.edit
    val carried = edit?.carrying == t.id
    val radius = spec.glass.radius
    val shape = RoundedCornerShape(radius.dp)
    val w = g.w(p.w)
    val h = g.h(p.h)
    val plays = t.kind in PLAY_KINDS
    val open = {
        if (edit?.sticky == true) actions.boardPickUp(t.id, sticky = true)
        else when (t.kind) {
            Board.GAME, Board.RANDOM, Board.LAST_PLAYED -> r.game?.let { actions.launchFrom(it, key) }
            Board.APP -> r.app?.let { actions.launchApp(it) }
            Board.SHORTCUT -> actions.openShortcut(t.ref)
            Board.COLLECTION -> r.collection?.let { actions.openCollectionFrom(it.id, key) }
            Board.ACHIEVEMENTS -> if (state.board.achievements is RecentUnlocks.NotSetUp) onSettings("ra")
            Board.HTML -> onOpenHtml(t.ref)
            Board.ANDROID -> t.ref.toIntOrNull()?.let { actions.pressAndroidWidget(it) }
        }
    }
    val hold: (() -> Unit)? = if (edit == null) ({ feedback.emit(UiEvent.Select); actions.boardPickUp(t.id, sticky = true) }) else null
    // A game or collection tile is art: no rim or lip over it.
    val art = r.missing == null && t.kind in ART_KINDS
    WiisTile(
        onClick = { open() },
        onSecondary = when {
            edit != null -> ({ if (!actions.boardResize(t.id)) feedback.emit(UiEvent.Bump) })
            t.kind == Board.RANDOM -> ({ actions.shuffleRandom() })
            plays && r.game != null -> ({ actions.openPicker(r.game) })
            else -> null
        },
        onLongClick = hold,
        clickSound = if (edit == null && plays && r.game != null) null else UiEvent.Select,
        shape = shape,
        fill = style.glassFill,
        fillFocused = style.glassFill,
        ringRadius = radius.dp,
        hidden = plays && r.game != null && LocalLaunchHidden.current == r.game.stableKey,
        art = art,
        // Arranging: every tile shows it can move, over its face and lip.
        marks = if (edit?.sticky == true && !carried) ({ Box(Modifier.fillMaxSize().dashed(style.glassText.copy(alpha = 0.45f), radius.toFloat())) }) else null,
        modifier = Modifier
            .boardPlace(g.x(p.col), g.y(p.row), w, h, moveMs)
            .navSpot(key, "board", page = 1, within = within)
            .focusTarget(key, state.heroFocus, actions)
            .onFocusChanged { if (it.isFocused) onFocused(Focused.Tile(t, r.game, r.app, r.collection, r.title)) }
            .graphicsLayer {
                // Picked up: it lifts off the page while it moves.
                if (carried) {
                    scaleX = 1.05f
                    scaleY = 1.05f
                    translationY = -6.dp.toPx()
                    shadowElevation = 18.dp.toPx()
                    this.shape = shape
                }
            },
    ) { focused ->
        Box(Modifier.fillMaxSize().clip(shape).then(if (plays && r.game != null) Modifier.launchFace(r.game, focused, radius) else Modifier)) {
            val px = with(LocalDensity.current) { maxOf(w, h).roundToPx() }
            when {
                r.missing != null -> Missing(t, r.missing)
                t.kind == Board.APP -> AppFace(r.app!!, p.w > 1)
                t.kind == Board.GAME -> GameFace(r.game!!, px, p, null, shape, ring = !focused)
                t.kind == Board.RANDOM -> GameFace(r.game!!, px, p, "Random", shape, icon = "dice", ring = !focused)
                t.kind == Board.LAST_PLAYED -> GameFace(r.game!!, px, p, "Last played", shape, played = state.heroPlayedMillis, ring = !focused)
                t.kind == Board.COLLECTION -> CollectionFace(r.collection!!, px, p)
                t.kind == Board.SHORTCUT -> ShortcutFace(t.ref, r.app, p.w > 1)
                t.kind == Board.CLOCK -> ClockFace(p)
                t.kind == Board.WEEK -> WeekFace(state.board.week, state.board.today, p)
                t.kind == Board.ACHIEVEMENTS -> AchievementsFace(state.board.achievements, p)
                t.kind == Board.HTML -> {
                    if (live) renderers.html(t.ref, false, {}, Modifier.fillMaxSize()) else WidgetName("code", r.title)
                    // The page in the tile is only to look at: a tap opens it, as A does.
                    Box(Modifier.matchParentSize().pointerInput(t.id, edit) { detectTapGestures(onTap = { open() }, onLongPress = { hold?.invoke() }) })
                }
                t.kind == Board.ANDROID -> {
                    if (live) t.ref.toIntOrNull()?.let { renderers.android(it, Modifier.fillMaxSize()) } else WidgetName("widget", r.title)
                    // While arranging, taps move tiles instead of pressing the widget.
                    if (edit != null) Box(Modifier.matchParentSize().pointerInput(t.id, edit) { detectTapGestures(onTap = { open() }) })
                }
            }
            if (t.kind in PLAY_KINDS) r.game?.let { LaunchVeil(it, withTitle = p.w > 1) }
            if (!art && spec.glass.borderWidth > 0f) Box(Modifier.matchParentSize().border(spec.glass.borderWidth.dp, style.glassBorder, shape))
        }
    }
}

private val PLAY_KINDS = setOf(Board.GAME, Board.RANDOM, Board.LAST_PLAYED)
private val ART_KINDS = PLAY_KINDS + Board.COLLECTION

/** A widget while its page isn't showing: its icon and name. */
@Composable
internal fun WidgetName(icon: String, name: String) {
    val style = LocalWiis.current
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        TileIcon(icon, 24.dp, style.glassTextMuted)
        CoverName(name, style.label.copy(color = style.glassText, fontSize = 12.sp, textAlign = TextAlign.Center), maxLines = 2, smallest = drawnFloor(), shrinkFirst = true)
    }
}

/** A dashed outline just inside the edge: tiles while arranging, and empty cells. */
private fun Modifier.dashed(color: Color, radius: Float): Modifier = drawBehind {
    val inset = 2.dp.toPx()
    drawRoundRect(
        color,
        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
        size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
        cornerRadius = CornerRadius((radius.dp.toPx() - inset).coerceAtLeast(0f)),
        style = Stroke(width = 1.6.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))),
    )
}

/** An empty cell while arranging: "+" adds a tile there. */
@Composable
private fun PlusCell(
    col: Int,
    row: Int,
    g: Geometry,
    state: HomeUiState,
    actions: HeroActions,
    onFocused: (Focused) -> Unit,
    onAdd: (AddTarget) -> Unit,
    within: (FocusDirection) -> FocusRequester?,
) {
    val style = LocalWiis.current
    val radius = style.spec.glass.radius
    val key = HomeViewModel.cellKey(col, row)
    WiisTile(
        onClick = { onAdd(AddTarget(at = col to row)) },
        shape = RoundedCornerShape(radius.dp),
        fill = style.glassFill.copy(alpha = style.glassFill.alpha * 0.35f),
        fillFocused = style.glassFill.copy(alpha = style.glassFill.alpha * 0.6f),
        ringRadius = radius.dp,
        elevated = false,
        modifier = Modifier
            .offset(g.x(col), g.y(row))
            .size(g.w(1), g.h(1))
            .navSpot(key, "board", page = 1, within = within)
            .focusTarget(key, state.heroFocus, actions)
            .onFocusChanged { if (it.isFocused) onFocused(Focused.Cell(col, row)) },
    ) {
        Box(Modifier.fillMaxSize().dashed(style.glassText.copy(alpha = 0.35f), radius.toFloat()), contentAlignment = Alignment.Center) {
            TileIcon("plus", 26.dp, style.glassTextMuted, strokeUnits = 2f)
        }
    }
}

/** The empty page's card is widened to three places when two are narrower than this, or the font is large. */
private val EMPTY_CARD_MIN_WIDTH = 240.dp
private const val EMPTY_OUTLINE_ALPHA = 0.32f

/** No tiles at all: the page as it will be, every place drawn faintly, and one card over the first two that adds a tile. */
@Composable
private fun EmptyBoard(g: Geometry, rows: Int, state: HomeUiState, actions: HeroActions, onFocused: (Focused) -> Unit, onAdd: (AddTarget) -> Unit) {
    val style = LocalWiis.current
    val spec = style.spec
    val key = HomeViewModel.KEY_EMPTY_BOARD
    val cols = state.board.cols
    val span = min(cols, if (g.w(2) < EMPTY_CARD_MIN_WIDTH) 3 else 2)
    val outline = style.glassText.copy(alpha = EMPTY_OUTLINE_ALPHA)
    // Only a drawing: no focus, no tap, nothing to announce.
    for (r in 0 until rows) for (c in (if (r == 0) span else 0) until cols) {
        Box(Modifier.offset(g.x(c), g.y(r)).size(g.w(1), g.h(1)).dashed(outline, spec.glass.radius.toFloat()))
    }
    val shape = RoundedCornerShape(spec.glass.radius.dp)
    WiisTile(
        onClick = { onAdd(AddTarget()) },
        shape = shape,
        fill = style.glassFill,
        fillFocused = style.glassFill,
        ringRadius = spec.glass.radius.dp,
        modifier = Modifier
            .size(g.w(span), g.h(1))
            .navSpot(key, "board", page = 1, within = { null })
            .focusTarget(key, state.heroFocus, actions)
            .onFocusChanged { if (it.isFocused) onFocused(Focused.Cell(-1, -1)) },
    ) {
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(style.hintBadge, CircleShape), contentAlignment = Alignment.Center) { TileIcon("plus", 24.dp, style.hintBadgeText, strokeUnits = 2.4f) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Add a tile", style = titleStyle(style, 20).copy(fontWeight = FontWeight.Bold, lineHeight = 1.2.em), maxLines = 1)
                    Text("Game, app or widget", style = style.label.copy(color = style.glassTextMuted, lineHeight = 1.3.em), maxLines = 2)
                }
            }
            if (spec.glass.borderWidth > 0f) Box(Modifier.matchParentSize().border(spec.glass.borderWidth.dp, style.glassBorder, shape))
        }
    }
}

private fun titleStyle(style: WiisStyle, size: Int) = TextStyle(
    fontFamily = style.fonts.display,
    fontWeight = FontWeight(style.spec.type.tabWeight.coerceIn(100, 900)),
    fontSize = size.sp,
    color = style.glassText,
)

// ---- Faces -------------------------------------------------------------------------------------

@Composable
private fun Missing(t: BoardTile, text: String) {
    val style = LocalWiis.current
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        SectionIcon(if (t.kind == Board.APP || t.kind == Board.SHORTCUT) "apps" else "collections", 22.dp, style.glassTextMuted)
        WholeText(text, style.label.copy(color = style.glassTextMuted, fontSize = 11.sp, textAlign = TextAlign.Center), maxLines = 3, align = Alignment.Center)
    }
}

@Composable
private fun AppFace(app: AppEntry, wide: Boolean) {
    val style = LocalWiis.current
    if (wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, 52)
            WideName(Modifier.weight(1f).fillMaxHeight(), app.label, "App")
        }
    } else {
        IconOverName(app.label, 46, 7) { AppIcon(app, 46) }
    }
}

/** A wide app or shortcut tile's words: the name as a game's (set smaller, two lines), and what it is under it where that fits whole. */
@Composable
private fun WideName(modifier: Modifier, name: String, detail: String) {
    val style = LocalWiis.current
    val title = titleStyle(style, 15)
    val floor = drawnFloor()
    BoxWithConstraints(modifier) {
        val named = coverNameSize(name, title, constraints.maxWidth, constraints.maxHeight, maxLines = 2, smallest = floor, shrinkFirst = true)
        NameFirst(
            Modifier.fillMaxSize(),
            above = {},
            name = { CoverName(name, title, maxLines = 2, align = Alignment.CenterStart, smallest = floor, shrinkFirst = true) },
            below = { SmallLine(detail, style.label.copy(color = style.glassTextMuted, fontSize = 12.sp).notOver(named)) },
            between = 0.dp,
        )
    }
}

/** A caption beside a name or a value is never set larger than it: [size] is what that one is drawn at, in sp. */
private fun TextStyle.notOver(size: Float) = if (fontSize.value > size) copy(fontSize = size.sp) else this

/** At large text a line is set smaller, down to 12 dp, before anything of it is lost (as "Launching…"). */
@Composable
internal fun drawnFloor(): Float = 12f / LocalDensity.current.fontScale

/** A small tile's icon over its name: at large text the icon gives up height and the name is set smaller, so neither is cut. */
@Composable
private fun IconOverName(name: String, size: Int, gap: Int, lines: Int = 1, icon: @Composable () -> Unit) {
    val style = LocalWiis.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
        // The name is never given so much that the icon becomes a speck.
        val most = (maxHeight - SMALLEST_TILE_ICON - gap.dp).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f, fill = false).sizeIn(maxWidth = size.dp, maxHeight = size.dp).aspectRatio(1f, matchHeightConstraintsFirst = true), contentAlignment = Alignment.Center) { icon() }
            CoverName(name, TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = style.glassText, textAlign = TextAlign.Center), Modifier.heightIn(max = most), maxLines = lines, smallest = drawnFloor(), shrinkFirst = true)
        }
    }
}

private val SMALLEST_TILE_ICON = 22.dp

/**
 * A game's cover. Small: the cover alone. Wide: the cover beside its name. Large: the cover with
 * a glass strip naming it. [label] ("Random", "Last played") sits in a chip at the top.
 */
@Composable
private fun GameFace(game: Game, px: Int, p: PlacedTile, label: String?, shape: RoundedCornerShape, icon: String? = null, played: Long = 0, ring: Boolean = true) {
    val style = LocalWiis.current
    val color = style.systemColor(game.systemId)
    val wide = p.w > p.h
    Box(Modifier.fillMaxSize()) {
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxHeight().aspectSquare()) {
                    Cover(game, px, color)
                    ConsoleMark(game.systemId)
                }
                NamedLines(
                    Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp, vertical = 10.dp),
                    game.title,
                    above = label,
                    below = if (played > 0) "Played ${formatPlaytime(played)}" else null,
                )
            }
        } else {
            Cover(game, px, color, titleSize = if (p.w == 1) 11 else null, marked = true)
            ConsoleMark(game.systemId)
            if (p.h > 1) {
                Column(
                    Modifier.align(Alignment.BottomStart).padding(10.dp).fillMaxWidth().glassBox(style, RoundedCornerShape(max(8, style.spec.glass.radius - 8).dp), raised = false).padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    // "Last played · Played 3 h" says it twice: with a playtime the label drops.
                    val meta = listOfNotNull(label.takeIf { played <= 0 || it != "Last played" }, if (played > 0) "Played ${formatPlaytime(played)}" else null).joinToString(" · ")
                    val title = titleStyle(style, 15)
                    val floor = drawnFloor()
                    BoxWithConstraints {
                        val named = coverNameSize(game.title, title, constraints.maxWidth, constraints.maxHeight, maxLines = 2, smallest = floor, shrinkFirst = true)
                        Column {
                            CoverName(game.title, title, maxLines = 2, align = Alignment.CenterStart, smallest = floor, shrinkFirst = true)
                            if (meta.isNotEmpty()) SmallLine(meta, style.label.copy(color = style.glassTextMuted, fontSize = 11.sp).notOver(named))
                        }
                    }
                }
            } else if (label != null) {
                // Beside the console tab where one is drawn, not over it.
                val start = if (style.spec.tile.consoleIcon == "tab") consoleTab(style) + 5 else 7
                Chip(label, icon, Modifier.align(Alignment.TopStart).padding(start = start.dp, top = 7.dp, end = 7.dp, bottom = 7.dp))
            }
        }
        if (ring) SystemRing(color, shape)
    }
}

/** A wide game or collection tile's words: the name, and the captions round it, neither set larger than the name. */
@Composable
private fun NamedLines(modifier: Modifier, name: String, above: String?, below: String?) {
    val style = LocalWiis.current
    val title = titleStyle(style, 15)
    val floor = drawnFloor()
    BoxWithConstraints(modifier) {
        val named = coverNameSize(name, title, constraints.maxWidth, constraints.maxHeight, maxLines = 2, smallest = floor, shrinkFirst = true)
        val caption = style.label.copy(color = style.glassTextMuted, fontSize = 11.sp).notOver(named)
        NameFirst(
            Modifier.fillMaxSize(),
            above = { if (above != null) SmallLine(above, caption) },
            name = { CoverName(name, title, maxLines = 2, align = Alignment.CenterStart, smallest = floor, shrinkFirst = true) },
            below = { if (below != null) SmallLine(below, caption) },
        )
    }
}

/** A wide tile's words (a game's, a collection's, the week's), centred: the name always, and the line above and below it only where each fits whole. */
@Composable
private fun NameFirst(modifier: Modifier, above: @Composable () -> Unit, name: @Composable () -> Unit, below: @Composable () -> Unit, between: Dp = 3.dp) {
    Layout(listOf(above, name, below), modifier) { (top, middle, bottom), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val free = loose.copy(maxHeight = Constraints.Infinity)
        val gap = between.roundToPx()
        val title = middle.map { it.measure(loose) }
        var used = title.sumOf { it.height }
        fun take(from: List<Measurable>): List<Placeable> {
            val line = from.map { it.measure(free) }
            val height = line.sumOf { it.height }
            // A line that left its words out takes no room, and no gap, but is still there to be read out.
            val more = if (height == 0) 0 else height + gap
            if (line.isEmpty() || used + more > constraints.maxHeight) return emptyList()
            used += more
            return line
        }
        val second = take(bottom)
        val first = take(top)
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = (constraints.maxHeight - used) / 2
            for (p in first) { p.place(0, y); if (p.height > 0) y += p.height + gap }
            for (p in title) { p.place(0, y); y += p.height + gap }
            for (p in second) p.place(0, y)
        }
    }
}

/**
 * A small dark chip with an icon: "Random" on a small random-game tile. Where the icon and the word
 * don't both fit, the word stays alone; where the word doesn't fit either, the icon, rather than a cut word.
 */
@Composable
private fun Chip(text: String, icon: String?, modifier: Modifier) {
    val style = LocalWiis.current
    val words = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, color = style.hintBadgeText)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth - with(LocalDensity.current) { 2 * CHIP_SIDE.roundToPx() }
        val word = remember(text, words, measurer) { measurer.measure(text, words, softWrap = false, maxLines = 1).size.width }
        val mark = with(LocalDensity.current) { (CHIP_ICON + CHIP_GAP).roundToPx() }
        val fits = word <= room
        val marked = icon != null && (!fits || word + mark <= room)
        // Without its word the chip is its icon; a screen reader still gets the word.
        val spoken = if (fits) Modifier else Modifier.semantics { contentDescription = text }
        Row(spoken.testTag("tile-chip").background(style.hintBadge, CircleShape).padding(horizontal = CHIP_SIDE, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(CHIP_GAP), verticalAlignment = Alignment.CenterVertically) {
            if (marked) TileIcon(icon!!, CHIP_ICON, style.hintBadgeText, strokeUnits = 2.4f)
            if (fits) Text(text, style = words, maxLines = 1, softWrap = false)
        }
    }
}

private val CHIP_SIDE = 7.dp
private val CHIP_ICON = 12.dp
private val CHIP_GAP = 4.dp

/** Square from the height it is given (the cover beside a wide tile's text). */
private fun Modifier.aspectSquare(): Modifier = layout { measurable, constraints ->
    val side = constraints.maxHeight
    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(side, side))
    layout(side, side) { placeable.place(0, 0) }
}

@Composable
private fun CollectionFace(entry: CollectionEntry, px: Int, p: PlacedTile) {
    val style = LocalWiis.current
    if (p.w > p.h) {
        Row(Modifier.fillMaxSize()) {
            CoverMosaic(entry.games, px, Modifier.fillMaxHeight().aspectSquare())
            NamedLines(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp, vertical = 10.dp), entry.name, above = "Collection", below = gamesCount(entry.games.size))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            CoverMosaic(entry.games, px, Modifier.weight(1f).fillMaxWidth())
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                val title = titleStyle(style, if (p.w > 1) 14 else 12)
                val floor = drawnFloor()
                val named = coverNameSize(entry.name, title, constraints.maxWidth, smallest = floor, shrinkFirst = true)
                Column {
                    CoverName(entry.name, title, maxLines = 1, align = Alignment.CenterStart, smallest = floor, shrinkFirst = true)
                    if (p.h > 1) SmallLine(gamesCount(entry.games.size), style.label.copy(color = style.glassTextMuted, fontSize = 11.sp).notOver(named))
                }
            }
        }
    }
}

@Composable
private fun ShortcutFace(ref: String, app: AppEntry?, wide: Boolean) {
    val style = LocalWiis.current
    val name = app?.label ?: shortcutName(ref)
    val detail = if (app != null) "Emulator" else "Android settings".takeIf { ref != "settings" } ?: "Everything else"
    @Composable
    fun Icon(size: Int) = if (app != null) AppIcon(app, size) else TileIcon(ref, size.dp, style.glassText)
    if (wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (app != null) 48 else 32)
            WideName(Modifier.weight(1f).fillMaxHeight(), name, detail)
        }
    } else {
        val size = if (app != null) 44 else 30
        // "Android settings" is Wii-S's own long name: two lines, so both words show.
        IconOverName(name, size, 8, lines = if (ref == "settings") 2 else 1) { Icon(size) }
    }
}

/** The time, updated on the minute; the date under it on bigger tiles. */
@Composable
internal fun ClockFace(p: PlacedTile) {
    val style = LocalWiis.current
    val header = style.spec.header
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000 - value % 60_000)
        }
    }
    val date = Date(now)
    val time = SimpleDateFormat(if (header.clock24h) "HH:mm" else "h:mm", Locale.getDefault()).format(date)
    val ampm = if (header.clock24h) "" else SimpleDateFormat("a", Locale.getDefault()).format(date)
    val big = p.h > 1
    val size = when { big -> 52; p.w > 1 -> 36; else -> 24 }
    val dated = p.w > 1
    val dateStyle = style.label.copy(color = style.glassTextMuted)
    val short = if (dated) regionalDate("EEEMMMd", now) else ""
    val timeStyle = titleStyle(style, size).copy(fontWeight = FontWeight(style.spec.type.wordmarkWeight.coerceIn(100, 900)))
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = if (big) 10.dp else 4.dp), contentAlignment = Alignment.CenterStart) {
        fun height(text: String, s: TextStyle) = measurer.measure(text, s, maxLines = 1).size.height
        // The date is never cut: on a one-row tile with large text the lines close up and the time gives up the height the date needs.
        val tight = dated && height(time, timeStyle) + height(short, dateStyle) > constraints.maxHeight
        val dateFit = if (tight) dateStyle.copy(lineHeight = 1.3.em) else dateStyle
        val timeFit = if (tight) timeStyle.copy(lineHeight = 1.3.em) else timeStyle
        val room = constraints.maxHeight - if (dated) height(short, dateFit) else 0
        val wanted = height(time, timeFit)
        val low = if (tight && wanted > room) room.coerceAtLeast(0).toFloat() / wanted else 1f
        // AM/PM is a whole word in some languages, never cut: the time gives up the width it needs, and the word too if that isn't enough.
        fun width(text: String, s: TextStyle) = measurer.measure(text, s, softWrap = false, maxLines = 1).size.width
        val beside = ampm.isNotEmpty() && dated
        val wordWidth = if (beside) width(ampm, dateFit) else 0
        val gap = if (beside) with(density) { 6.dp.roundToPx() } else 0
        val timeWidth = width(time, timeFit)
        val across = constraints.maxWidth - gap
        // Alone on a small tile the time gives up the width too, so its last digit is never cut.
        var shrink = if (beside) minOf(low, ((across - wordWidth).toFloat() / timeWidth).coerceAtLeast(0.5f)) else minOf(low, constraints.maxWidth.toFloat() / timeWidth)
        var wordShrink = if (beside) minOf(low, ((across - timeWidth * shrink) / wordWidth).coerceAtMost(1f)) else 1f
        // Shrunk in pixels and turned back: large font sizes don't scale in a straight line.
        fun TextStyle.shrunk(by: Float) = if (by < 1f) with(density) { copy(fontSize = (fontSize.toPx() * by).toSp()) } else this
        // Text doesn't narrow exactly with its size: a little more where the two still don't fit.
        while (beside && shrink > 0.3f && width(time, timeFit.shrunk(shrink)) + gap + width(ampm, dateFit.shrunk(wordShrink)) > constraints.maxWidth) {
            shrink *= 0.97f
            wordShrink *= 0.97f
        }
        while (!beside && shrink > 0.3f && width(time, timeFit.shrunk(shrink)) > constraints.maxWidth) shrink *= 0.97f
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(time, style = timeFit.shrunk(shrink), maxLines = 1, softWrap = false)
                // Beside a shrunk time, AM/PM shrinks with it so that it can't make the row taller.
                if (ampm.isNotEmpty() && dated) Text(ampm, style = dateFit.shrunk(wordShrink), maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 6.dp, bottom = (size * shrink * if (tight) 0.08f else 0.18f).dp))
            }
            if (dated) FittingText(if (big) regionalDate("EEEEMMMMd", now) else short, short, dateFit)
        }
    }
}

/** [long] if it fits on one line here, else [short]; never cut. */
@Composable
private fun FittingText(long: String, short: String, textStyle: TextStyle) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val fits = measurer.measure(long, textStyle, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth
        Text(if (fits) long else short, style = textStyle, maxLines = 1, softWrap = false)
    }
}

/** This week's play: the total, and a bar per day, Monday to Sunday, today's the darkest. */
@Composable
private fun WeekFace(days: List<Long>, today: Int, p: PlacedTile) {
    val style = LocalWiis.current
    val total = days.sum()
    val totalText = if (total <= 0) "Nothing yet" else formatPlaytime(total)
    val big = p.h > 1
    // As "Launching…": down to 12 dp at large text, so the total stays whole.
    val smallest = 12f / LocalDensity.current.fontScale
    @Composable
    fun Bars(modifier: Modifier, letters: Boolean) {
        val most = max(days.maxOrNull() ?: 0L, 30 * 60_000L)
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (big) 8.dp else 5.dp), verticalAlignment = Alignment.Bottom) {
            (0 until 7).forEach { i ->
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    val share = (days.getOrNull(i) ?: 0L).toFloat() / most
                    val color = if (i == today) style.glassText else style.glassText.copy(alpha = 0.22f)
                    Box(Modifier.weight(1f, fill = false).fillMaxWidth().fillMaxHeight(share.coerceIn(0.04f, 1f)).background(color, RoundedCornerShape(3.dp)))
                    if (letters) {
                        Text(
                            DayOfWeek.of(i + 1).getDisplayName(DayStyle.NARROW, Locale.getDefault()),
                            style = style.label.copy(color = if (i == today) style.glassText else style.glassTextMuted, fontSize = 10.sp),
                            maxLines = 1,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
    val caption = style.label.copy(color = style.glassTextMuted, fontSize = 11.sp)
    if (p.w == 1) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
            val named = coverNameSize(totalText, titleStyle(style, 14), constraints.maxWidth, wholeOnly = true, smallest = smallest)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallLine("This week", caption.notOver(named))
                CoverName(totalText, titleStyle(style, 14), maxLines = 1, wholeOnly = true, align = Alignment.CenterStart, smallest = smallest)
                Bars(Modifier.fillMaxWidth().weight(1f), letters = false)
            }
        }
    } else if (!big) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Large text: the total is set smaller until it is whole, and "This week" shows only where it fits above it.
            BoxWithConstraints(Modifier.weight(1.25f).fillMaxHeight()) {
                val named = coverNameSize(totalText, titleStyle(style, 17), constraints.maxWidth, constraints.maxHeight, wholeOnly = true, smallest = smallest)
                NameFirst(
                    Modifier.fillMaxSize(),
                    above = { SmallLine("This week", caption.notOver(named)) },
                    name = { CoverName(totalText, titleStyle(style, 17), maxLines = 1, wholeOnly = true, align = Alignment.CenterStart, smallest = smallest) },
                    below = {},
                )
            }
            Bars(Modifier.weight(1f).fillMaxHeight(), letters = false)
        }
    } else {
        BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
            val named = coverNameSize(totalText, titleStyle(style, 22), constraints.maxWidth, wholeOnly = true, smallest = smallest)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SmallLine("This week", caption.copy(fontSize = 12.sp).notOver(named))
                SmallLine(totalText, titleStyle(style, 22))
                Spacer(Modifier.height(6.dp))
                Bars(Modifier.fillMaxWidth().weight(1f), letters = true)
            }
        }
    }
}

/** The latest unlocks with their badges, or how to set RetroAchievements up. */
@Composable
private fun AchievementsFace(state: RecentUnlocks, p: PlacedTile) {
    val padded = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)
    BoxWithConstraints(padded) {
        val style = LocalWiis.current
        val big = p.h > 1
        val items = (state as? RecentUnlocks.Ready)?.items.orEmpty()
        val list = p.w > 1 && items.isNotEmpty()
        // The header and the game lines are never set larger than the smallest title beside them.
        var named = Float.MAX_VALUE
        if (list) {
            val badge = if (big) 36 else 40
            val room = (constraints.maxWidth - with(LocalDensity.current) { (badge + 10).dp.roundToPx() }).coerceAtLeast(0)
            val floor = drawnFloor()
            items.take(if (big) 3 else 1).forEach { named = minOf(named, coverNameSize(it.title, titleStyle(style, 13), room, maxLines = 2, smallest = floor, shrinkFirst = true)) }
        } else if (state is RecentUnlocks.NotSetUp) {
            val room = if (!big && p.w > 1) (constraints.maxWidth - with(LocalDensity.current) { 36.dp.roundToPx() }).coerceAtLeast(0) else constraints.maxWidth
            val lines = if (!big && p.w > 1) 1 else 2
            named = coverNameSize(if (lines == 1) "RetroAchievements" else "Sign in to RetroAchievements", titleStyle(style, 14), room, maxLines = lines, wholeOnly = true, smallest = drawnFloor())
        }
        val muted = style.label.copy(color = style.glassTextMuted, fontSize = 11.sp).notOver(named)
        val rows: @Composable () -> Unit = {
            if (big || p.w == 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TileIcon("trophy", 16.dp, style.glassTextMuted)
                    SmallLine(if (p.w == 1) "Unlocks" else "Recent achievements", muted)
                }
            }
            when (state) {
                RecentUnlocks.Loading -> SmallLine("Loading…", style.label.copy(color = style.glassTextMuted))
                RecentUnlocks.NotSetUp -> {
                    if (!big && p.w > 1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TileIcon("trophy", 26.dp, style.glassText)
                        Column {
                            SmallLine("RetroAchievements", titleStyle(style, 14))
                            WholeText("Press A to sign in", muted, maxLines = 2)
                        }
                    } else {
                        WholeText("Sign in to RetroAchievements", titleStyle(style, 14), maxLines = 2)
                        WholeText("Press A to set it up in Wii-s settings.", muted, maxLines = 2)
                    }
                }
                is RecentUnlocks.Failed -> FirstWhole(state.message, ACHIEVEMENTS_FAILED, muted, maxLines = if (big) 4 else 2)
                is RecentUnlocks.Ready -> {
                    if (items.isEmpty()) {
                        WholeText("Nothing unlocked in the last 30 days", muted, maxLines = 3)
                    } else if (p.w == 1) {
                        SmallLine("${items.size}", titleStyle(style, 24))
                    } else {
                        if (big) items.take(3).forEach { Unlock(it, 36, muted) }
                        else Unlock(items.first(), 40, muted, label = "Latest achievement")
                    }
                }
            }
        }
        if (big && list) {
            // As many unlocks as fit whole; the first always does.
            WholeRows(Modifier.fillMaxSize(), 8.dp, rows)
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (big) 8.dp else 4.dp, if (big) Alignment.Top else Alignment.CenterVertically)) { rows() }
        }
    }
}

@Composable
private fun Unlock(a: RaRecent, badge: Int, muted: TextStyle, label: String? = null) {
    val style = LocalWiis.current
    val images = LocalImageSource.current
    val px = with(LocalDensity.current) { badge.dp.roundToPx() }
    val bitmap by produceState<android.graphics.Bitmap?>(null, a.badgeUrl, images) { value = images.remote(a.badgeUrl, px) }
    Row(Modifier.testTag("unlock"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(badge.dp).clip(RoundedCornerShape(8.dp)).background(style.glassText.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
                ?: TileIcon("trophy", (badge * 0.55f).dp, style.glassTextMuted)
        }
        // The title is a name: two lines, set smaller down to 12 dp, then "…". The lines round it give way to it.
        val title: @Composable () -> Unit = { CoverName(a.title, titleStyle(style, 13), maxLines = 2, align = Alignment.CenterStart, smallest = drawnFloor(), shrinkFirst = true) }
        val game = listOf(a.gameTitle, "${a.points} pts").filter { it.isNotBlank() }.joinToString(" · ")
        // Larger text: the game line is whole, set smaller if need be, or left out.
        val large = LocalDensity.current.fontScale > 1f
        val from: @Composable () -> Unit = { if (large) SmallLine(game, muted) else Text(game, style = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (label != null) {
            // The one-row tile: the achievement's name first; the lines round it only where each fits whole.
            NameFirst(Modifier.weight(1f).fillMaxHeight(), above = { SmallLine(label, muted) }, name = title, below = from, between = 0.dp)
        } else {
            Column(Modifier.weight(1f)) { title(); from() }
        }
    }
}

/** A short line of a tile: set smaller at large text rather than cut, and left out if even that doesn't fit. */
@Composable
private fun SmallLine(text: String, style: TextStyle) = WholeText(text, style, maxLines = 1)

/** A tile's words, whole or not at all: on up to [maxLines] lines, set smaller down to 12 dp. */
@Composable
internal fun WholeText(text: String, style: TextStyle, maxLines: Int, align: Alignment = Alignment.CenterStart) =
    CoverName(text, style, maxLines = maxLines, wholeOnly = true, align = align, smallest = drawnFloor())

/** Whether [WholeText] would draw [text] in this room: whole at 12 dp or more, no word broken. */
@Composable
internal fun BoxWithConstraintsScope.fitsWhole(text: String, style: TextStyle, maxLines: Int): Boolean {
    val measurer = rememberTextMeasurer()
    val smallest = style.copy(fontSize = minOf(style.fontSize.value, drawnFloor()).sp)
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    return remember(text, smallest, maxLines, width, height, measurer) {
        val laid = measurer.measure(text, smallest, constraints = Constraints(maxWidth = width))
        // A word wider than the line would be broken inside: that is not whole either.
        val unbroken = text.split(' ').all { measurer.measure(it, smallest, softWrap = false, maxLines = 1).size.width <= width }
        unbroken && laid.lineCount <= maxLines && laid.size.height <= height
    }
}

/** [text] where it fits whole, else the shorter [other]. */
@Composable
internal fun FirstWhole(text: String, other: String, style: TextStyle, maxLines: Int) {
    BoxWithConstraints {
        WholeText(if (fitsWhole(text, style, maxLines)) text else other, style, maxLines)
    }
}

/** Rows from the top, [gap] apart: only those that fit whole. */
@Composable
private fun WholeRows(modifier: Modifier, gap: Dp, rows: @Composable () -> Unit) {
    Layout(rows, modifier) { measurables, constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val space = gap.roundToPx()
        var used = 0
        val shown = mutableListOf<Placeable>()
        for (measurable in measurables) {
            val row = measurable.measure(free)
            // A row that left itself out takes no gap either.
            if (row.height == 0) continue
            if (used + row.height > constraints.maxHeight) break
            shown += row
            used += row.height + space
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = 0
            for (row in shown) { row.placeRelative(0, y); y += row.height + space }
        }
    }
}

// ---- Adding a tile -----------------------------------------------------------------------------

private data class AddEntry(val kind: String, val ref: String, val label: String, val detail: String? = null, val icon: (@Composable () -> Unit)? = null)

private val CATEGORY_ICON = 20.dp
private val CATEGORY_ICONS = mapOf("games" to "gamepad", "widgets" to "widget", "html" to "code", "android" to "phone", "shortcuts" to "settings")

/** A row in Add that opens a settings page instead of adding a tile. */
internal const val SETTINGS_ENTRY = "settings"

/** "Add a tile here": a kind of tile, then which one. B goes back a step. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AddTilePicker(state: HomeUiState, actions: HeroActions, onPick: (kind: String, ref: String) -> Unit, onDismiss: () -> Unit) {
    val style = LocalWiis.current
    var category by remember { mutableStateOf<String?>(null) }
    // Back from a list, focus is on the kind you came from.
    var last by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { actions.refreshWidgetLists() }
    val first = remember { FocusRequester() }
    LaunchedEffect(category) { withFrameNanos { }; runCatching { first.requestFocus() } }
    val systems = remember(state.systems) { state.systems.associate { it.id to it.name } }
    fun entries(id: String): List<AddEntry> = when (id) {
        "apps" -> state.apps.sortedBy { it.label.lowercase() }.map { a -> AddEntry(Board.APP, a.key, a.label, icon = { AppIcon(a, 26) }) }
        "games" -> state.games.map { g -> AddEntry(Board.GAME, g.stableKey, g.title, systems[g.systemId] ?: g.systemId) }
        "collections" -> state.collections.map { c -> AddEntry(Board.COLLECTION, c.id, c.name, gamesCount(c.games.size) + if (c.suggested) " · suggested" else "") }
        "widgets" -> listOf(
            AddEntry(Board.CLOCK, "", "Clock", "Time and date", icon = { TileIcon("clock", 22.dp, style.glassText) }),
            AddEntry(Board.LAST_PLAYED, "", "Last played", "Jump back in", icon = { TileIcon("play", 22.dp, style.glassText) }),
            AddEntry(Board.WEEK, "", "This week", "Play time per day", icon = { TileIcon("week", 22.dp, style.glassText) }),
            AddEntry(Board.ACHIEVEMENTS, "", "Recent achievements", "RetroAchievements", icon = { TileIcon("trophy", 22.dp, style.glassText) }),
            AddEntry(Board.RANDOM, "", "Random game", "Y for another", icon = { TileIcon("dice", 22.dp, style.glassText) }),
        )
        "html" -> if (!state.widgetsFolderSet) {
            listOf(AddEntry(SETTINGS_ENTRY, "widgets", "Choose your widgets folder", "Wii-s settings", icon = { TileIcon("settings", 22.dp, style.glassText) }))
        } else {
            state.htmlWidgets.map { w -> AddEntry(Board.HTML, w.ref, w.name, w.ref.substringBeforeLast('/', "").ifEmpty { "HTML" }, icon = { TileIcon("code", 22.dp, style.glassText) }) }
        }
        "android" -> state.androidWidgets.map { w -> AddEntry(Board.ANDROID, w.provider.flattenToString(), w.label, w.app, icon = { TileIcon("widget", 22.dp, style.glassText) }) }
        "shortcuts" -> Board.SHORTCUTS.map { r -> AddEntry(Board.SHORTCUT, r, shortcutName(r), "Android settings".takeIf { r != "settings" }, icon = { TileIcon(r, 22.dp, style.glassText) }) } +
            state.apps.filter { it.component.packageName in state.emulators }.sortedBy { it.label.lowercase() }
                .map { a -> AddEntry(Board.SHORTCUT, "emu:${a.component.packageName}", a.label, "Emulator", icon = { AppIcon(a, 26) }) }
        else -> emptyList()
    }
    val categories = listOf(
        "games" to "Games", "apps" to "Apps", "collections" to "Collections", "widgets" to "Widgets",
        "html" to "Your own widgets", "android" to "Android widgets", "shortcuts" to "Shortcuts",
    )
    // Each line's drawing: a tab's own icon where there is one.
    fun categoryIcon(id: String): @Composable () -> Unit = {
        when (id) {
            "apps", "collections" -> SectionIcon(id, CATEGORY_ICON, style.glassText)
            else -> TileIcon(CATEGORY_ICONS.getValue(id), CATEGORY_ICON, style.glassText)
        }
    }
    PopupLayer(onDismiss = { if (category != null) { last = category; category = null } else onDismiss() }, width = 440.dp, title = category?.let { c -> categories.first { it.first == c }.second } ?: "Add a tile", modifier = Modifier.padding(vertical = 12.dp)) {
        Column {
            val open = category
            if (open == null) {
                PopupTitle("Add a tile", "Below Home")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    categories.forEachIndexed { i, (id, label) ->
                        // With no folder chosen there is nothing to count.
                        val n = if (id == "html" && !state.widgetsFolderSet) null else entries(id).size.toString()
                        MenuRow(label, null, if (id == last || (last == null && i == 0)) Modifier.focusRequester(first) else Modifier, detail = n, leading = categoryIcon(id)) { category = id }
                    }
                }
            } else {
                val list = entries(open)
                PopupTitle(categories.first { it.first == open }.second, "Add a tile")
                if (list.isEmpty()) {
                    val empty = when (open) {
                        "html" -> "No .html files in your widgets folder yet. Back"
                        "android" -> "No Android widgets installed. Back"
                        else -> "Nothing here yet. Back"
                    }
                    MenuRow(empty, null, Modifier.focusRequester(first)) { last = category; category = null }
                } else {
                    // Lazy: a library can hold thousands of games. Whole rows only, as tall as the screen allows; arrows mark what is hidden.
                    val rows = rememberLazyWholeRows()
                    val viewport = rememberInstantViewport()
                    val usual = LocalBringIntoViewSpec.current
                    CompositionLocalProvider(LocalBringIntoViewSpec provides rows) {
                        LazyColumn(
                            Modifier.weight(1f, fill = false).wholeRowArrows(rows, style.glassTextMuted).instantViewport(viewport),
                            state = rows.state,
                            contentPadding = PaddingValues(bottom = with(LocalDensity.current) { rows.room.toDp() }),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(list, key = { _, e -> e.kind + ":" + e.ref }) { i, e ->
                                CompositionLocalProvider(LocalBringIntoViewSpec provides usual) {
                                    MenuRow(
                                        e.label, null,
                                        Modifier.instantItem(viewport, rows.state, rows).wholeRow(rows, i).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                                        detail = e.detail, leading = e.icon,
                                    ) { onPick(e.kind, e.ref) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
