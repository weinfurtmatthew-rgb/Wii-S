package app.wiis.launcher.companion

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import app.wiis.launcher.ui.CoverMosaic
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import app.wiis.launcher.ui.IfFits
import app.wiis.launcher.ui.MORE_ABOVE
import app.wiis.launcher.ui.MORE_LINE
import app.wiis.launcher.ui.ROW_GAP
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.wiis.designsystem.ConsoleGlyph
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.WiisStyle
import app.wiis.designsystem.glassBox
import app.wiis.designsystem.glassEdge
import app.wiis.designsystem.lineBox
import app.wiis.designsystem.mix
import app.wiis.emulator.Game
import app.wiis.emulator.ra.RaResult
import app.wiis.launcher.Session
import app.wiis.launcher.stats.GameStats
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.ui.WholeRowsColumn
import app.wiis.launcher.ui.WholeRowsList
import app.wiis.launcher.stats.SystemStats
import app.wiis.launcher.stats.Week
import app.wiis.launcher.ui.rememberClockForms
import app.wiis.launcher.ui.LocalImageSource
import app.wiis.launcher.ui.regionalDate
import app.wiis.launcher.ui.rememberArt
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import app.wiis.designsystem.toColorOr
import app.wiis.emulator.ra.RaAchievement
import app.wiis.emulator.ra.RaCompletionEntry
import app.wiis.launcher.stats.History
import app.wiis.launcher.stats.Played
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** What the bottom screen is about: a game (perhaps being played) or a system. */
sealed interface CompanionSubject {
    data class OfGame(val game: Game, val session: Session?) : CompanionSubject
    data class OfSystem(val id: String, val name: String, val count: Int) : CompanionSubject
    data class OfCollection(val id: String, val name: String, val games: List<Game>) : CompanionSubject
}

enum class CompanionPage(val label: String, val icon: PageIcon) {
    Details("Details", PageIcon.Details),
    Stats("Stats", PageIcon.Stats),
    Achievements("Achievements", PageIcon.Trophy),
    /** Brightness, volume, Wi-Fi, Bluetooth and battery, for touch, at any time. */
    Quick("Quick", PageIcon.Quick),
}

/**
 * The bottom screen's pages: details, stats, RetroAchievements. Swiped by touch (the window never
 * takes controller focus) or chosen with the tabs or dots, as the theme's `companion.pageStyle` says.
 */
@Composable
fun CompanionPager(
    pages: List<CompanionPage>,
    pagerState: PagerState,
    showClock: Boolean,
    page: @Composable (CompanionPage) -> Unit,
) {
    val style = LocalWiis.current
    val tabs = style.spec.companion.pageStyle != "dots" && pages.size > 1
    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (tabs || showClock) {
            BoxWithConstraints {
                // The clock gives way to the tabs: the longest form that leaves every tab a finger's width.
                val clock = style.clock.copy(color = style.text)
                val room = constraints.maxWidth - with(LocalDensity.current) { if (tabs) (TOUCH * pages.size + TAB_GAP * (pages.size - 1) + CLOCK_GAP).roundToPx() else 0 }
                val measurer = rememberTextMeasurer()
                val forms = if (showClock) rememberClockForms() else emptyList()
                val time = forms.firstOrNull { measurer.measure(it, clock, softWrap = false, maxLines = 1).size.width <= room } ?: forms.lastOrNull()
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CLOCK_GAP)) {
                    if (tabs) PageTabs(pages, pagerState, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                    if (time != null) Text(time, style = clock, maxLines = 1)
                }
            }
        }
        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f).fillMaxWidth(), pageSpacing = 24.dp, beyondViewportPageCount = 1) { i ->
            Box(Modifier.fillMaxSize()) { page(pages[i]) }
        }
        if (!tabs && pages.size > 1) PageDots(pages, pagerState)
    }
}

/**
 * Equal tabs with icons across the top, as in the mocks; the current one filled. When not every label
 * fits whole (measured, whatever the font size), only the open tab keeps its label and the others show
 * their icon; if even that label doesn't fit, the open tab shows its icon too.
 */
@Composable
private fun PageTabs(pages: List<CompanionPage>, state: PagerState, modifier: Modifier) {
    val style = LocalWiis.current
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(12.dp)
    val text = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val room = maxWidth - TAB_GAP * (pages.size - 1)
        // Icon, the space after it and the tab's padding, beside the measured label.
        val needs = pages.map { with(LocalDensity.current) { measurer.measure(it.label, text, softWrap = false, maxLines = 1).size.width.toDp() } + TAB_AROUND_LABEL + style.glassEdge * 2 }
        val all = needs.all { it <= room / pages.size }
        val others = pages.size - 1
        val open = state.currentPage.coerceIn(0, others)
        // Room for the open tab when the others are icons: as in the four-tab row, and more if its label needs it,
        // but never so much that another tab is left under a finger's width.
        val usual = room / (1f + 0.45f * others)
        val most = room - TOUCH * others
        val openWidth = if (needs[open] <= most) maxOf(needs[open], minOf(usual, most)) else null
        Row(horizontalArrangement = Arrangement.spacedBy(TAB_GAP)) {
            pages.forEachIndexed { i, p ->
                val on = open == i
                val fg = if (on) style.tabActiveText else style.glassTextMuted
                val label = all || (on && openWidth != null)
                val width = when {
                    all || openWidth == null || others == 0 -> Modifier.weight(1f)
                    on -> Modifier.width(openWidth)
                    else -> Modifier.weight(1f)
                }
                Row(
                    width.height(44.dp).clip(shape)
                        // The whole 44 dp takes the tap: the glass look keeps its own line's width clear inside it.
                        .clickable { scope.launch { state.animateScrollToPage(i) } }
                        .then(if (on) Modifier.background(style.tabActiveFill) else Modifier.glassBox(style, shape))
                        .semantics { if (!label) contentDescription = p.label }
                        .padding(horizontal = TAB_PAD),
                    horizontalArrangement = Arrangement.spacedBy(TAB_ICON_GAP, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageIconView(p.icon, TAB_ICON, fg)
                    if (label) Text(p.label, style = text.copy(color = fg), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private val TOUCH = 44.dp
private val SIDE_WIDTH = 150.dp
private val TAB_GAP = 6.dp
private val CLOCK_GAP = 16.dp
private val TAB_ICON = 17.dp
private val TAB_ICON_GAP = 6.dp
private val TAB_PAD = 4.dp
/** A tab beside its label: the icon, the space after it, the padding at each side, and a dp for rounding; a glass tab's line is on top. */
private val TAB_AROUND_LABEL = TAB_ICON + TAB_ICON_GAP + TAB_PAD * 2 + 1.dp

@Composable
private fun PageDots(pages: List<CompanionPage>, state: PagerState) {
    val style = LocalWiis.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        pages.indices.forEach { i ->
            val on = state.currentPage == i
            // 44 dp to tap, the dot itself keeps its size.
            Box(
                Modifier.size(width = 44.dp, height = 44.dp).clickable { scope.launch { state.animateScrollToPage(i) } },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = if (on) 18.dp else 8.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(style.text.copy(alpha = if (on) 0.85f else 0.25f)),
                )
            }
        }
    }
}

// ---- Details for a system ----------------------------------------------------------------------

@Composable
fun SystemDetailsPage(id: String, name: String, games: Int, played: Int, emulator: String?, allColor: Color = LocalWiis.current.accent) {
    val style = LocalWiis.current
    val color = if (id == "all") allColor else style.systemColor(id)
    val glyph = if (style.glassIsDark) listOf(mix(color, Color.White, 0.45f), mix(color, Color.White, 0.08f)) else listOf(mix(color, Color.White, 0.15f), mix(color, Color.Black, 0.2f))
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(200.dp)
                .glassBox(style, RoundedCornerShape(style.spec.shape.cardRadius.dp))
                // The colour wash stays inside the card's rounded corners.
                .clip(RoundedCornerShape(style.spec.shape.cardRadius.dp))
                .drawBehind { drawRect(Brush.linearGradient(listOf(color.copy(alpha = 0.18f), color.copy(alpha = 0.05f)))) },
            contentAlignment = Alignment.Center,
        ) {
            ConsoleGlyph(id, 120.dp, color, strokeUnits = 1.9f, brush = Brush.linearGradient(glyph))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            Text(name, style = style.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Fact("Games", "$games", style)
            Fact("Played", "$played", style)
            if (emulator != null) Fact("Emulator", emulator, style)
        }
    }
}

/** A collection on the bottom screen: four of its covers, its name, how many games and how many played. */
@Composable
fun CollectionDetailsPage(name: String, games: List<Game>, played: Int) {
    val style = LocalWiis.current
    val shape = RoundedCornerShape(style.spec.shape.cardRadius.dp)
    val px = with(LocalDensity.current) { 200.dp.roundToPx() }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        CoverMosaic(games, px, Modifier.fillMaxHeight().width(200.dp).clip(shape).glassBox(style, shape))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            Text(name, style = style.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Fact("Games", "${games.size}", style)
            Fact("Played", "$played", style)
            Fact("Consoles", "${games.map { it.systemId }.distinct().size}", style)
        }
    }
}

@Composable
fun Fact(label: String, value: String, style: WiisStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The column grows with large text, so "Emulator" is not broken.
        Text(label, style = style.label, modifier = Modifier.width(110.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.25f)))
        Text(value, style = style.body)
    }
}

// ---- Stats -------------------------------------------------------------------------------------

/** One of the three plain facts beside the total. */
private data class StatFact(val name: String, val value: String)

/** The console's colour (the accent for all of them), already readable on the glass: the trend, chart and recent bars. */
@Composable
fun GameStatsPage(stats: GameStats, color: Color) {
    if (stats.totalMillis <= 0) {
        EmptyPage("Not played yet", "Time played, sessions and charts appear after the first session.")
        return
    }
    val h = stats.history
    val none = stats.sessions == 0
    StatsLayout(
        total = stats.totalMillis,
        history = h,
        color = color,
        facts = listOf(
            StatFact("Sessions", if (none) "–" else "${stats.sessions}"),
            StatFact("Time per session", if (none) "–" else hours(stats.averageMillis)),
            StatFact("Time per week", if (none) "–" else hours(h.perWeekMillis)),
        ),
        week = stats.week,
        side = { RecentSessions(stats.recent, color, it) },
        // The card goes when it would be only its title: not one session fits, or the line saying why there are none.
        // What is measured has one session of the longest length, and no real words that could be found twice.
        sideProbe = { RecentSessions(stats.recent.take(1).map { s -> s.copy(end = s.start + LONG_SESSION) }, color, it, title = "M") },
    )
}

@Composable
fun SystemStatsPage(stats: SystemStats, name: String, color: Color) {
    if (stats.totalMillis <= 0) {
        EmptyPage("Nothing played on $name yet", "Time played and your most played games appear here.")
        return
    }
    val h = stats.history
    val none = stats.sessions == 0
    StatsLayout(
        total = stats.totalMillis,
        history = h,
        color = color,
        facts = listOf(
            StatFact("Games played", "${stats.gamesPlayed}"),
            StatFact("Sessions per week", if (none) "–" else String.format(Locale.getDefault(), "%.1f", h.sessionsPerWeek)),
            StatFact("Time per week", if (none) "–" else hours(h.perWeekMillis)),
        ),
        week = stats.week,
        // With the largest text not one game's row fits beside the chart: the chart has the width instead of an empty card.
        side = if (LocalDensity.current.fontScale > LARGE_TEXT) null else ({ TopGames(stats.top, it) }),
    )
}

@Composable
private fun StatsLayout(total: Long, history: History, color: Color, facts: List<StatFact>, week: Week, side: (@Composable (Modifier) -> Unit)?, sideProbe: (@Composable (Modifier) -> Unit)? = null) {
    // Past 1.3x the total and the facts don't fit side by side: each gets the page's width, and the list below a little more of it.
    val large = LocalDensity.current.fontScale > LARGE_TEXT
    val style = LocalWiis.current
    var range by rememberSaveable { mutableStateOf(style.spec.companion.chartRange) }
    var menu by remember { mutableStateOf(false) }
    // Where the chart's range button is, within this page: the menu opens under it, over the page.
    var origin by remember { mutableStateOf(Offset.Zero) }
    var button by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (large) {
            StatLead(total, history, color, Modifier.fillMaxWidth(), pad = 8.dp)
            StatFacts(facts, Modifier.fillMaxWidth(), pad = 8.dp)
        } else {
            // Both cards as tall as the taller one, at least 88 dp.
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatLead(total, history, color, Modifier.weight(1.55f).fillMaxHeight().heightIn(min = 88.dp))
                StatFacts(facts, Modifier.weight(1f).fillMaxHeight().heightIn(min = 88.dp))
            }
        }
        val chartShare = if (large) 1f else 1.55f
        val sideShare = if (large) 1.2f else 1f
        val below: @Composable (Boolean) -> Unit = { withSide ->
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // With large text the chart keeps its height by dropping its title: the range says what it shows.
                PlayChart(
                    week, history, color, range,
                    Modifier.weight(chartShare).fillMaxHeight(),
                    title = !large,
                    onRange = { menu = !menu },
                    onButtonPlaced = { button = it },
                )
                if (withSide) side?.invoke(Modifier.weight(sideShare).fillMaxHeight())
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val sideWidth = (maxWidth - 10.dp) * (sideShare / (chartShare + sideShare))
            if (side != null && sideProbe != null) {
                IfFits(probe = { sideProbe(Modifier.width(sideWidth)) }, modifier = Modifier.fillMaxSize(), fits = { below(true) }, otherwise = { below(false) })
            } else {
                below(true)
            }
        }
    }
        if (menu) RangeMenu(range, button.translate(-origin), onPick = { range = it; menu = false }, onClose = { menu = false })
    }
}

private const val LONG_SESSION = (9 * 60 + 59) * 60_000L

/** Past this font scale Stats stacks its cards, and the big total stops growing. */
private const val LARGE_TEXT = 1.3f

/** The one big total, and its trend line beside it (never under the words). */
@Composable
private fun StatLead(total: Long, history: History, color: Color, modifier: Modifier, pad: Dp = 12.dp) {
    val style = LocalWiis.current
    // As a long big value in Settings: the total stops growing with the font past 1.3x.
    val fontScale = LocalDensity.current.fontScale
    val size = 36f * (if (fontScale > LARGE_TEXT) LARGE_TEXT / fontScale else 1f)
    Row(modifier.glassBox(style, cardShape(style)).padding(horizontal = 14.dp, vertical = pad), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text(hours(total), style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = size.sp, color = style.glassText), maxLines = 1, softWrap = false, modifier = Modifier.lineBox((size * 1.1f).sp))
            Text("Played in total", style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = style.glassTextMuted))
        }
        if (style.spec.companion.sparklines) {
            Sparkline(cumulative(history.weeks, total - history.weeks.sum()), color, Modifier.weight(1f).height(44.dp).align(Alignment.Bottom))
        }
    }
}

/** Three plain lines: the name (which wraps if it must) and its value, never cut. */
@Composable
private fun StatFacts(facts: List<StatFact>, modifier: Modifier, pad: Dp = 10.dp) {
    val style = LocalWiis.current
    val nameStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = style.glassTextMuted)
    val valueStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = style.glassText)
    // Name and value share a baseline by padding the name down, not by aligning them: the card's height is
    // asked for before it is laid out, and that answer leaves baseline alignment out, cutting the last line.
    val measurer = rememberTextMeasurer()
    val drop = with(LocalDensity.current) { (measurer.measure("0", valueStyle).firstBaseline - measurer.measure("0", nameStyle).firstBaseline).coerceAtLeast(0f).roundToInt().toDp() }
    Column(modifier.glassBox(style, cardShape(style)).padding(horizontal = 14.dp, vertical = pad), verticalArrangement = EvenlyApart) {
        facts.forEach { f ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(f.name, style = nameStyle, modifier = Modifier.weight(1f).padding(top = drop))
                Text(f.value, style = valueStyle, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** As SpaceEvenly, but never less than 4 dp between two lines: the space at the ends gives way first. */
private val EvenlyApart = object : Arrangement.Vertical {
    override val spacing = 4.dp
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val free = totalSize - sizes.sum()
        val gap = maxOf(spacing.roundToPx(), free / (sizes.size + 1))
        var y = ((free - gap * (sizes.size - 1)) / 2).coerceAtLeast(0)
        sizes.forEachIndexed { i, size ->
            outPositions[i] = y
            y += size + gap
        }
    }
}

/** A smooth line through [values] with a fading fill, as under the mocks' numbers. */
@Composable
private fun Sparkline(values: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(1e-6f)
        val w = size.width
        val h = size.height
        val pts = values.mapIndexed { i, v -> Offset(i * w / (values.size - 1), h * 0.9f - (v / max) * h * 0.73f) }
        val line = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 0 until pts.size - 1) {
                val p0 = pts[maxOf(0, i - 1)]
                val p1 = pts[i]
                val p2 = pts[i + 1]
                val p3 = pts[minOf(pts.size - 1, i + 2)]
                fun y(v: Float) = v.coerceIn(1f, h - 1f)
                cubicTo(p1.x + (p2.x - p0.x) / 6, y(p1.y + (p2.y - p0.y) / 6), p2.x - (p3.x - p1.x) / 6, y(p2.y - (p3.y - p1.y) / 6), p2.x, p2.y)
            }
        }
        val fill = Path().apply { addPath(line); lineTo(w, h); lineTo(0f, h); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

private val RANGES = listOf("week" to "This week", "12w" to "Last 12 weeks", "year" to "Last 12 months")

/** Play time as bars: this week by day, the last 12 weeks, or the last 12 months, picked from a menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayChart(week: Week, history: History, color: Color, range: String, modifier: Modifier, title: Boolean, onRange: () -> Unit, onButtonPlaced: (Rect) -> Unit) {
    val style = LocalWiis.current
    val today = remember { LocalDate.now() }
    val locale = Locale.getDefault()
    val (values, labels, current) = remember(range, week, history) {
        when (range) {
            "week" -> Triple(week.days, DayOfWeek.values().map { it.getDisplayName(java.time.format.TextStyle.NARROW, locale) }, week.todayIndex)
            "year" -> Triple(history.months, (11 downTo 0).map { today.minusMonths(it.toLong()).month.getDisplayName(java.time.format.TextStyle.NARROW, locale) }, history.months.size - 1)
            else -> {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val starts = (11 downTo 0).map { monday.minusWeeks(it.toLong()) }
                Triple(history.weeks, starts.mapIndexed { i, d -> if (i == 11) "Now" else if (i == 0 || d.month != starts[i - 1].month) d.month.getDisplayName(java.time.format.TextStyle.SHORT, locale) else "" }, 11)
            }
        }
    }
    val shape = cardShape(style)
    Box(modifier.glassBox(style, shape)) {
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = if (title) 12.dp else 8.dp, bottom = if (title) 10.dp else 6.dp), verticalArrangement = Arrangement.spacedBy(if (title) 10.dp else 6.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (title) CardTitle("Play time", Modifier.align(Alignment.CenterVertically))
                Row(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).glassBox(style, RoundedCornerShape(10.dp)).clickable(onClick = onRange).onGloballyPositioned { onButtonPlaced(it.boundsInRoot()) }.padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(RANGES.first { it.first == range || (it.first == "12w" && range !in listOf("week", "year")) }.second, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = style.glassTextMuted), maxLines = 1, softWrap = false)
                    PageIconView(PageIcon.Chevron, 14.dp, style.glassTextMuted)
                }
            }
            Bars(values.map { it / 60_000f }, labels, current, color, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** The chart's ranges, each whole and 44 dp: under [anchor] (the button), moved up if the page ends first. */
@Composable
private fun RangeMenu(range: String, anchor: Rect, onPick: (String) -> Unit, onClose: () -> Unit) {
    val style = LocalWiis.current
    // Tapping anywhere else on the page closes the menu.
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onClose))
    Layout(
        content = {
            Column(
                Modifier.width(IntrinsicSize.Max).widthIn(min = 150.dp)
                    .clip(RoundedCornerShape(12.dp)).background(style.glassFill.copy(alpha = 1f)).glassBox(style, RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState()).padding(4.dp),
            ) {
                RANGES.forEach { (key, label) ->
                    val on = key == range
                    Text(
                        label,
                        style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = if (on) style.tabActiveText else style.glassText),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(if (on) style.tabActiveFill else Color.Transparent)
                            .clickable { onPick(key) }.padding(horizontal = 10.dp).wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val menu = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val gap = 4.dp.roundToPx()
        layout(constraints.maxWidth, constraints.maxHeight) {
            menu.place(
                (anchor.right.roundToInt() - menu.width).coerceIn(0, (constraints.maxWidth - menu.width).coerceAtLeast(0)),
                (anchor.bottom.roundToInt() + gap).coerceAtMost(constraints.maxHeight - menu.height).coerceAtLeast(0),
            )
        }
    }
}

/** Bars in minutes with three dashed guides; the current period in full colour, the rest at half. */
@Composable
private fun Bars(minutes: List<Float>, labels: List<String>, current: Int, color: Color, modifier: Modifier) {
    val style = LocalWiis.current
    val measurer = rememberTextMeasurer()
    val axis = TextStyle(fontFamily = style.fonts.body, fontSize = 10.5.sp, color = style.glassTextMuted)
    val now = axis.copy(color = style.glassText, fontWeight = FontWeight.SemiBold)
    val top = niceTop(minutes.maxOrNull() ?: 0f)
    val fontScale = LocalDensity.current.fontScale
    Canvas(modifier) {
        // With large text the chart is short: the guides keep their lines but lose their numbers, which would run into each other.
        val large = fontScale > LARGE_TEXT
        val guides = listOf(0f, 0.5f, 1f).map { it to if (large) null else measurer.measure(axisLabel(top * it), axis) }
        val left = if (large) 0f else 30.dp.toPx()
        val labelH = maxOf(if (large) 0f else 16.dp.toPx(), measurer.measure("Now", now).size.height.toFloat())
        val plotTop = (if (large) 4 else 8).dp.toPx()
        val plotH = (size.height - labelH - plotTop).coerceAtLeast(0f)
        val base = plotTop + plotH
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
        for ((f, t) in guides) {
            val y = base - plotH * f
            drawLine(style.glassText.copy(alpha = if (f == 0f) 0.22f else 0.12f), Offset(left, y), Offset(size.width, y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
            if (t != null) drawText(t, topLeft = Offset(left - 6.dp.toPx() - t.size.width, y - t.size.height / 2f))
        }
        val n = minutes.size
        val gap = (if (n > 7) 6 else 12).dp.toPx()
        val slot = (size.width - left - gap * (n - 1)) / n
        val barW = minOf(slot, 28.dp.toPx())
        val light = mix(color, Color.White, 0.32f)
        // Labels that would touch another are skipped; the current period's always shows.
        val placed = ArrayList<ClosedFloatingPointRange<Float>>()
        fun slotX(i: Int) = left + i * (slot + gap) + (slot - barW) / 2 + barW / 2
        // Under its bar, but never past the plot's edges: the guide numbers are left of it.
        fun labelX(i: Int, w: Int) = chartLabelX(slotX(i), w, left, size.width)
        fun spanOf(i: Int): ClosedFloatingPointRange<Float>? {
            val label = labels.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: return null
            val w = measurer.measure(label, if (i == current) now else axis).size.width
            val x = labelX(i, w)
            return (x - 3.dp.toPx())..(x + w + 3.dp.toPx())
        }
        val shown = HashSet<Int>()
        (listOf(current) + minutes.indices.filter { it != current }).forEach { i ->
            val span = spanOf(i) ?: return@forEach
            if (placed.none { it.start < span.endInclusive && span.start < it.endInclusive }) { placed += span; shown += i }
        }
        minutes.forEachIndexed { i, m ->
            val x = left + i * (slot + gap) + (slot - barW) / 2
            val h = if (m <= 0f) 0f else maxOf(3.dp.toPx(), plotH * (m / top))
            if (h > 0f) {
                val alpha = if (i == current) 1f else 0.5f
                val r = minOf(5.dp.toPx(), barW / 2, h / 2)
                val bar = Path().apply {
                    addRoundRect(RoundRect(Rect(x, base - h, x + barW, base), topLeft = CornerRadius(r), topRight = CornerRadius(r), bottomLeft = CornerRadius(minOf(2.dp.toPx(), r)), bottomRight = CornerRadius(minOf(2.dp.toPx(), r))))
                }
                drawPath(bar, Brush.verticalGradient(listOf(light, color), startY = base - h, endY = base), alpha = alpha)
            }
            labels.getOrNull(i)?.takeIf { it.isNotEmpty() && i in shown }?.let { label ->
                val t = measurer.measure(label, if (i == current) now else axis)
                drawText(t, topLeft = Offset(labelX(i, t.size.width), size.height - t.size.height))
            }
        }
    }
}

/** The chart's top in minutes: twice a round step, so the middle guide is round too. */
private fun niceTop(max: Float): Float {
    for (c in listOf(10, 15, 30, 60, 120, 180, 240, 300, 600, 900, 1200, 1800, 3000, 6000, 12000)) if (2 * c >= max) return 2f * c
    return (kotlin.math.ceil(max / 6000f) * 6000f)
}

private fun axisLabel(minutes: Float): String {
    val m = minutes.toInt()
    return when {
        m < 60 -> "${m}m"
        m % 60 == 0 -> "${m / 60}h"
        else -> String.format(Locale.getDefault(), "%.1fh", m / 60f)
    }
}

/** Up to six, whole rows only: with large text the older ones are left out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSessions(recent: List<Played>, color: Color, modifier: Modifier, title: String = "Recent sessions") {
    val style = LocalWiis.current
    WholeRowsColumn(modifier.glassBox(style, cardShape(style)).padding(horizontal = 14.dp, vertical = 12.dp), spacing = 11.dp) {
        CardTitle(title)
        if (recent.isEmpty()) Text("Sessions are counted from Wii-S 0.4.0 on.", style = style.label.copy(color = style.glassTextMuted))
        val max = recent.maxOfOrNull { it.millis }?.coerceAtLeast(1) ?: 1
        recent.forEach { s ->
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // Day, time and length on one line; with large text they take more lines. None is cut: AM and PM stay.
                EndsRow {
                    FlowRow(Modifier.padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(dayLabel(s.start), style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = style.glassText), maxLines = 1, modifier = Modifier.alignByBaseline())
                        Text(timeLabel(s.start, style), style = TextStyle(fontFamily = style.fonts.body, fontSize = 11.sp, color = style.glassTextMuted), modifier = Modifier.alignByBaseline())
                    }
                    Text(hours(s.millis), style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = style.glassText), maxLines = 1, softWrap = false)
                }
                ProgressBar(s.millis.toFloat() / max, color, 4.dp)
            }
        }
    }
}

/** Two things at the two ends of a line; where they don't fit one, the second goes under, still at the end. */
@Composable
private fun EndsRow(content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val (first, second) = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val one = first.width + second.width <= constraints.maxWidth
        val under = if (one) 0 else first.height
        layout(constraints.maxWidth, maxOf(first.height, under + second.height)) {
            first.placeRelative(0, 0)
            second.placeRelative(constraints.maxWidth - second.width, under)
        }
    }
}

@Composable
private fun TopGames(top: List<Pair<Game, Long>>, modifier: Modifier) {
    val style = LocalWiis.current
    val max = top.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    WholeRowsColumn(modifier.glassBox(style, cardShape(style)).padding(horizontal = 14.dp, vertical = 12.dp), spacing = 14.dp) {
        CardTitle("Top games")
        top.forEach { (game, ms) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniArt(game, 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(game.title, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = style.glassText), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { ProgressBar(ms.toFloat() / max, style.spec.readableOnGlass(style.systemColor(game.systemId))) }
                        Text(hours(ms), style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = style.glassText), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = cardTitle(LocalWiis.current), modifier = modifier)
}

private fun cumulative(weeks: List<Long>, start: Long): List<Float> {
    var acc = start.coerceAtLeast(0)
    return weeks.map { acc += it; acc.toFloat() }
}

/** Big numbers, as in the mocks: hours with one decimal, minutes under an hour. */
fun hours(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) String.format(Locale.getDefault(), "%.1f h", minutes / 60f) else "$minutes min"
}

private fun dayLabel(ms: Long): String {
    val day = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when {
        day == today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        day.isAfter(today.minusDays(7)) -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
        else -> shortDate(ms)
    }
}

private fun timeLabel(ms: Long, style: WiisStyle): String =
    SimpleDateFormat(if (style.spec.header.clock24h) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(ms))

// ---- RetroAchievements ------------------------------------------------------------------------

/** Rarity on RetroAchievements: gold if fewer than 1 in 10 players have it, silver under 1 in 3. */
enum class Tier { Gold, Silver, Bronze }

fun tierOf(percent: Float?): Tier? = when {
    percent == null -> null
    percent < 10f -> Tier.Gold
    percent < 33f -> Tier.Silver
    else -> Tier.Bronze
}

@Composable
private fun trophyColor(tier: Tier?): Color {
    val c = LocalWiis.current.spec.companion
    return when (tier) {
        Tier.Gold -> c.trophyGold.toColorOr(Color(0xFFE9AE25))
        Tier.Silver -> c.trophySilver.toColorOr(Color(0xFFA3AEBE))
        Tier.Bronze -> c.trophyBronze.toColorOr(Color(0xFFC9773D))
        null -> LocalWiis.current.glassTextMuted
    }
}

/** A line in the play-time box beside the achievements. */
data class PlayFact(val icon: PageIcon, val label: String, val value: String)

/** [result] null means loading. [game] or [systemId] give the header its art; [facts] the play-time box. */
@Composable
fun AchievementsPage(
    result: RaResult?,
    color: Color,
    onSetUp: () -> Unit,
    onRetry: () -> Unit,
    game: Game? = null,
    systemId: String? = null,
    facts: List<PlayFact> = emptyList(),
) {
    when (result) {
        null -> EmptyPage("Loading achievements…", "")
        RaResult.NotSetUp -> EmptyPage("Connect RetroAchievements", "Add your RetroAchievements username and Web API key on the top screen.", "Set up", onSetUp, note = "Opens on the top screen")
        RaResult.Unsupported -> EmptyPage("No RetroAchievements here", "RetroAchievements has no sets for this system.")
        is RaResult.NoMatch -> EmptyPage(
            "No achievement set found",
            "RetroAchievements doesn't list this ROM. A No-Intro or Redump copy usually matches." + (result.hash?.let { "\nFingerprint: $it" } ?: ""),
        )
        is RaResult.Failed -> EmptyPage("Couldn't load achievements", result.message, "Try again", onRetry)
        is RaResult.OfGame -> GameAchievements(result, color, game, facts)
        is RaResult.OfSystem -> SystemAchievements(result, color, systemId, facts)
    }
}

@Composable
private fun GameAchievements(result: RaResult.OfGame, color: Color, game: Game?, facts: List<PlayFact>) {
    val style = LocalWiis.current
    val c = style.spec.companion
    val p = result.progress
    if (p.achievements.isEmpty()) {
        EmptyPage("No achievements yet", "${p.title} is on RetroAchievements but has no achievements.")
        return
    }
    val players = p.numDistinctPlayers
    val list = remember(p) {
        p.achievements.sortedWith(
            compareByDescending<RaAchievement> { it.earned }
                .thenByDescending { if (it.earned) it.earnedAt ?: "" else "" }
                .thenByDescending { if (it.earned) 0f else it.rarityPercent(players) ?: 0f }
                .thenBy { it.displayOrder },
        )
    }
    var filter by remember(p.id) { mutableStateOf("all") }
    val shown = list.filter { a -> when (filter) { "locked" -> !a.earned; "unlocked" -> a.earned; else -> true } }
    val earned = p.earned
    val fraction = earned.toFloat() / p.achievements.size
    // The tallest a row gets: two lines of description.
    // Only measured, never shown, so it carries no real title.
    val probe = list.first().copy(title = "M", description = "Deliver every parcel in town before the post office closes for the night")
    // [less]: what large text puts away so that a whole achievement shows, the line about the counts first, then the source chip.
    val head: @Composable (Int) -> Unit = { less -> HeaderCard(
        chip = less < 2,
        art = { if (game != null) MiniArt(game, HEADER_ART, 96.dp, 10.dp) else RemoteImage(p.iconUrl, HEADER_ART, RoundedCornerShape(10.dp)) },
        title = game?.title ?: p.title,
    ) {
        if (players > 0) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tier.entries.forEach { t ->
                    val all = p.achievements.filter { tierOf(it.rarityPercent(players)) == t }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TrophyIcon(16.dp, trophyColor(t))
                        Text("${all.count { it.earned }}/${all.size}", style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = style.glassText), maxLines = 1)
                    }
                }
            }
            // What the three counts are.
            if (less < 1) Text("Unlocked of total, by rarity", style = TextStyle(fontFamily = style.fonts.body, fontSize = 10.5.sp, color = style.glassTextMuted))
        }
        if (!c.achievementsRing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { ProgressBar(fraction, color) }
                Text("${(fraction * 100).roundToInt()}%", style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = style.glassText))
            }
        }
    } }
    val chips: @Composable () -> Unit = {
        FilterChips(listOf(Triple("all", "All", PageIcon.Star), Triple("locked", "Locked", PageIcon.Lock), Triple("unlocked", "Unlocked", PageIcon.Check)), filter) { filter = it }
    }
    TwoColumns(
        side = sideCards(facts, fraction, "$earned of ${p.achievements.size}", "unlocked", color),
        shortest = { Opening({ head(2) }, chips) { AchievementRow(probe, players) } },
        main = { tail ->
            AchievementColumn(head, chips, shown, { it.id }, p.id to filter, probe, tail) { a -> AchievementRow(a, players) }
        },
    )
}

@Composable
private fun AchievementRow(a: RaAchievement, players: Int) {
    val style = LocalWiis.current
    val rarity = a.rarityPercent(players)
    val small = TextStyle(fontFamily = style.fonts.body, fontSize = 11.sp, color = style.glassTextMuted)
    Row(
        Modifier.fillMaxWidth().glassBox(style, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.alpha(if (a.earned) 1f else 0.55f)) { RemoteImage(if (a.earned) a.badgeUrl else a.lockedBadgeUrl, 40.dp, RoundedCornerShape(9.dp)) }
        Column(Modifier.weight(1f).alpha(if (a.earned) 1f else 0.62f)) {
            Text(a.title, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = style.glassText), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(a.description, style = TextStyle(fontFamily = style.fonts.body, fontSize = 11.5.sp, lineHeight = 15.sp, color = style.glassTextMuted), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (a.earned) TrophyIcon(14.dp, trophyColor(tierOf(rarity))) else PageIconView(PageIcon.Lock, 13.dp, style.glassTextMuted)
                Text(if (a.earned) "Unlocked" else "Locked", style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, color = if (a.earned) style.glassText else style.glassTextMuted), maxLines = 1)
            }
            val detail = if (a.earned) a.earnedAt?.let { raDateTime(it, style) } else rarity?.let { if (it < 1f) "Under 1% of players" else "${it.roundToInt()}% of players" }
            if (detail != null) Text(detail, style = small, maxLines = 1)
        }
    }
}

@Composable
private fun SystemAchievements(result: RaResult.OfSystem, color: Color, systemId: String?, facts: List<PlayFact>) {
    val style = LocalWiis.current
    if (result.games.isEmpty()) {
        EmptyPage("Nothing unlocked on ${result.consoleName} yet", "Games you've earned achievements in appear here.")
        return
    }
    val games = remember(result) { result.games.sortedByDescending { it.mostRecentAwardedDate ?: "" } }
    var filter by remember(result.consoleName) { mutableStateOf("all") }
    val shown = games.filter { g -> when (filter) { "progress" -> g.award() == null; "finished" -> g.award() != null; else -> true } }
    val got = games.sumOf { it.unlocked }
    val max = games.sumOf { it.maxPossible }
    val head: @Composable (Int) -> Unit = { less -> HeaderCard(
        chip = less < 2,
        art = {
            Box(
                Modifier.size(76.dp, 96.dp).clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(mix(color, Color.White, 0.2f), mix(color, Color.Black, 0.3f)))),
                contentAlignment = Alignment.Center,
            ) { ConsoleGlyph(systemId ?: "all", 50.dp, Color.White) }
        },
        title = result.consoleName,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AwardCount(PageIcon.Star, trophyColor(Tier.Gold), "${games.count { it.award() == Award.Mastered || it.award() == Award.Completed }} mastered")
            AwardCount(PageIcon.Flag, trophyColor(Tier.Silver), "${games.count { it.award() == Award.Beaten }} beaten")
        }
    } }
    val chips: @Composable () -> Unit = {
        FilterChips(listOf(Triple("all", "All", PageIcon.Star), Triple("progress", "In progress", PageIcon.Trend), Triple("finished", "Finished", PageIcon.Check)), filter) { filter = it }
    }
    val probe = games.first().copy(title = "M")
    TwoColumns(
        side = sideCards(facts, if (max > 0) got.toFloat() / max else 0f, "$got of $max", "in ${games.size} games", color),
        shortest = { Opening({ head(2) }, chips) { SystemAchievementRow(probe, color) } },
        main = { tail ->
            AchievementColumn(head, chips, shown, { it.gameId }, result.consoleName to filter, probe, tail) { g -> SystemAchievementRow(g, color) }
        },
    )
}

@Composable
private fun SystemAchievementRow(g: RaCompletionEntry, color: Color) {
    val style = LocalWiis.current
    Row(
        Modifier.fillMaxWidth().glassBox(style, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RemoteImage(g.iconUrl, 40.dp, RoundedCornerShape(9.dp))
        val f = if (g.maxPossible > 0) g.unlocked.toFloat() / g.maxPossible else 0f
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(g.title, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = style.glassText), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ProgressBar(f, color, 5.dp)
            Text("${g.unlocked} of ${g.maxPossible} · ${(f * 100).roundToInt()}%", style = TextStyle(fontFamily = style.fonts.body, fontSize = 11.sp, color = style.glassTextMuted), maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when (g.award()) {
                Award.Mastered -> AwardCount(PageIcon.Star, trophyColor(Tier.Gold), "Mastered", small = true)
                Award.Completed -> AwardCount(PageIcon.Star, trophyColor(Tier.Gold), "Completed", small = true)
                Award.Beaten -> AwardCount(PageIcon.Flag, trophyColor(Tier.Silver), "Beaten", small = true)
                null -> Unit
            }
            g.mostRecentAwardedDate?.let { raDate(it) }?.let { Text(it, style = TextStyle(fontFamily = style.fonts.body, fontSize = 11.sp, color = style.glassTextMuted), maxLines = 1) }
        }
    }
}

/**
 * The column beside the side cards: [head] (the header card), [chips] and the list, in whole rows
 * with "N more" under them. When not even one row and its "N more" fit under the chips (large text),
 * the whole column is one list instead: header, chips and rows scroll together. The same list takes
 * [tail], the side cards that found no room beside it, after the rows. [subject] (the game or console
 * and the filter) starts the list from the top again. In that one list the header gives up what it
 * can so that a whole row shows when the page opens.
 */
@Composable
private fun <T> AchievementColumn(head: @Composable (less: Int) -> Unit, chips: @Composable () -> Unit, rows: List<T>, key: (T) -> Any, subject: Any, probe: T, tail: List<@Composable () -> Unit>, row: @Composable (T) -> Unit) {
    val style = LocalWiis.current
    val jump = app.wiis.launcher.settings.rememberMotionLevel() == MotionLevel.Off
    val more = moreRowsStyle(style)
    val nothing: @Composable () -> Unit = { Text("Nothing here", style = style.label) }
    // [whole] false: not even the first row fits under the shortest header, so it is drawn cut.
    val list: @Composable (less: Int, whole: Boolean) -> Unit = { less, whole ->
        val items = listOf<ColumnItem<T>>(ColumnItem.Head, ColumnItem.Chips) +
            (if (rows.isEmpty()) listOf(ColumnItem.Empty) else rows.map { ColumnItem.Entry(it) }) +
            tail.indices.map { ColumnItem.Tail(it) }
        androidx.compose.runtime.key(subject) {
            WholeRowsList(
                items,
                { item -> if (item is ColumnItem.Entry) key(item.value) else item.toString() },
                jump,
                whole = whole,
                // The one list is the large-text form: its rows and header are tall, so a slow drag steps.
                stepSlow = true,
                // Only rows are counted: the header and the chips are above them all, the side cards after.
                moreText = { val left = (it - tail.size).coerceIn(0, rows.size); if (left > 0) "$left more" else "" },
                moreStyle = more,
                modifier = Modifier.fillMaxSize(),
            ) { item ->
                when (item) {
                    ColumnItem.Head -> Box(Modifier.padding(bottom = HEAD_BELOW)) { head(less) }
                    ColumnItem.Chips -> Box(Modifier.padding(bottom = HEAD_BELOW)) { chips() }
                    ColumnItem.Empty -> nothing()
                    is ColumnItem.Entry -> row(item.value)
                    is ColumnItem.Tail -> tail[item.index]()
                }
            }
        }
    }
    val opening: @Composable (Int) -> Unit = { less ->
        // The probe row whatever the filter shows: choosing one must not change the header under the finger.
        Opening({ head(less) }, chips) { row(probe) }
    }
    val together: @Composable () -> Unit = {
        IfFits(
            probe = { opening(0) },
            modifier = Modifier.fillMaxSize(),
            fits = { list(0, true) },
            otherwise = {
                IfFits(
                    probe = { opening(1) },
                    modifier = Modifier.fillMaxSize(),
                    fits = { list(1, true) },
                    otherwise = { IfFits(probe = { opening(2) }, modifier = Modifier.fillMaxSize(), fits = { list(2, true) }, otherwise = { list(2, false) }) },
                )
            },
        )
    }
    if (tail.isNotEmpty()) {
        together()
        return
    }
    IfFits(
        probe = {
            // The tallest a row can be, with the line under it.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                head(0)
                chips()
                Column {
                    row(probe)
                    Text("0 more", style = more, modifier = Modifier.padding(top = MORE_ABOVE).heightIn(min = MORE_LINE))
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
        fits = {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                head(0)
                chips()
                if (rows.isEmpty()) {
                    nothing()
                } else {
                    androidx.compose.runtime.key(subject) {
                        WholeRowsList(rows, key, jump, moreText = { "$it more" }, moreStyle = more, modifier = Modifier.weight(1f), row = row)
                    }
                }
            }
        },
        otherwise = together,
    )
}

/** Under the header and under the chips, in the one list and in what measures it. */
private val HEAD_BELOW = 4.dp

/** The "N more" line under Achievements: drawn and measured with this. */
private fun moreRowsStyle(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 1.3.em, color = style.textMuted)

/** What the Achievements list opens on: header, chips, the first [row] and the line under it. Only measured. */
@Composable
private fun Opening(head: @Composable () -> Unit, chips: @Composable () -> Unit, row: @Composable () -> Unit) {
    val style = LocalWiis.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
        Box(Modifier.padding(bottom = HEAD_BELOW)) { head() }
        Box(Modifier.padding(bottom = HEAD_BELOW)) { chips() }
        row()
        Text("0 more", style = moreRowsStyle(style), modifier = Modifier.padding(top = MORE_ABOVE - ROW_GAP).heightIn(min = MORE_LINE))
    }
}

/** What the one-list form of [AchievementColumn] holds. */
private sealed interface ColumnItem<out T> {
    data object Head : ColumnItem<Nothing>
    data object Chips : ColumnItem<Nothing>
    data object Empty : ColumnItem<Nothing>
    data class Entry<T>(val value: T) : ColumnItem<T>
    data class Tail(val index: Int) : ColumnItem<Nothing>
}

private enum class Award { Mastered, Completed, Beaten }

private fun RaCompletionEntry.award(): Award? = when {
    highestAwardKind == "mastered" -> Award.Mastered
    highestAwardKind == "completed" -> Award.Completed
    highestAwardKind?.startsWith("beaten") == true -> Award.Beaten
    else -> null
}

@Composable
private fun AwardCount(icon: PageIcon, color: Color, text: String, small: Boolean = false) {
    val style = LocalWiis.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PageIconView(icon, if (small) 13.dp else 15.dp, color)
        Text(text, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = if (small) 11.5.sp else 12.5.sp, color = style.glassText), maxLines = 1)
    }
}

/** Play time and the progress ring: [stack] is the two as a column, [cards] each on its own. */
private class SideCards(
    val stack: @Composable (close: Boolean, fill: Boolean) -> Unit,
    val cards: List<@Composable () -> Unit>,
)

@Composable
private fun sideCards(facts: List<PlayFact>, fraction: Float, big: String, small: String, color: Color): SideCards? {
    val c = LocalWiis.current.spec.companion
    val showFacts = c.achievementsPlaytime && facts.isNotEmpty()
    if (!showFacts && !c.achievementsRing) return null
    return SideCards(
        stack = { close, fill ->
            Column(if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showFacts) FactsCard(facts, close)
                if (c.achievementsRing) RingCard(fraction, big, small, color, if (fill) Modifier.weight(1f) else Modifier, close)
            }
        },
        cards = listOfNotNull(
            if (showFacts) ({ FactsCard(facts, close = true) }) else null,
            if (c.achievementsRing) ({ RingCard(fraction, big, small, color, Modifier, close = true) }) else null,
        ),
    )
}

/**
 * The list on the left; play time and the progress ring in a 150 dp column on the right. When the two
 * don't both fit there (large text) they close up, and if that is still too tall [main] gets the whole
 * width and takes them as its last cards, so there is one list and nothing is left out. The same when
 * the list's [shortest] opening doesn't fit beside them.
 */
@Composable
private fun TwoColumns(side: SideCards?, shortest: @Composable () -> Unit, main: @Composable (tail: List<@Composable () -> Unit>) -> Unit) {
    if (side == null) {
        main(emptyList())
        return
    }
    val beside: @Composable (Boolean) -> Unit = { close ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val column = maxWidth - SIDE_WIDTH - 10.dp
            IfFits(
                probe = { Box(Modifier.width(column)) { shortest() } },
                modifier = Modifier.fillMaxSize(),
                fits = {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { main(emptyList()) }
                        Box(Modifier.width(SIDE_WIDTH).fillMaxHeight()) { side.stack(close, true) }
                    }
                },
                otherwise = { main(side.cards) },
            )
        }
    }
    IfFits(
        probe = { Box(Modifier.width(SIDE_WIDTH)) { side.stack(false, false) } },
        modifier = Modifier.fillMaxSize(),
        fits = { beside(false) },
        otherwise = {
            IfFits(
                probe = { Box(Modifier.width(SIDE_WIDTH)) { side.stack(true, false) } },
                modifier = Modifier.fillMaxSize(),
                fits = { beside(true) },
                otherwise = { main(side.cards) },
            )
        },
    )
}

@Composable
private fun HeaderCard(art: @Composable () -> Unit, title: String, chip: Boolean = true, line: @Composable ColumnScope.() -> Unit) {
    val style = LocalWiis.current
    val measurer = rememberTextMeasurer()
    val chipText = chipStyle(style)
    BoxWithConstraints {
    // The source chip's word is one piece: where it doesn't fit beside the art it takes the card's width under it.
    val beside = with(LocalDensity.current) { measurer.measure("RetroAchievements", chipText, softWrap = false, maxLines = 1).size.width.toDp() } + CHIP_PAD * 2 <= maxWidth - HEADER_ART - HEADER_GAP - (HEADER_PAD + style.glassEdge) * 2
    Column(Modifier.fillMaxWidth().glassBox(style, cardShape(style)).padding(HEADER_PAD), verticalArrangement = Arrangement.spacedBy(5.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HEADER_GAP)) {
        art()
        Column(Modifier.weight(1f).heightIn(min = 96.dp), verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            Text(title, style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 19.5.sp, color = style.glassText), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (chip && beside) SourceChip()
            line()
        }
    }
    if (chip && !beside) SourceChip()
    }
    }
}

private val HEADER_ART = 76.dp
private val HEADER_PAD = 10.dp
private val HEADER_GAP = 12.dp
private val CHIP_PAD = 9.dp
private val CHIP_CUP_PAD = 6.dp
private val CHIP_CUP = 13.dp
private val CHIP_CUP_GAP = 5.dp

private fun chipStyle(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = style.glassTextMuted)

/** "RetroAchievements" with a cup: the whole word or nothing, without the cup before it goes without letters. */
@Composable
private fun SourceChip() {
    val style = LocalWiis.current
    val text = chipStyle(style)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val word = with(LocalDensity.current) { measurer.measure("RetroAchievements", text, softWrap = false, maxLines = 1).size.width.toDp() }
        // The padding, the cup and the space after it, and a dp for rounding.
        val cup = word + CHIP_CUP_PAD + CHIP_CUP + CHIP_CUP_GAP + CHIP_PAD + 1.dp <= maxWidth
        if (!cup && word + CHIP_PAD * 2 > maxWidth) return@BoxWithConstraints
        Row(
            Modifier.clip(CircleShape).background(style.glassText.copy(alpha = 0.07f)).border(1.dp, style.glassText.copy(alpha = 0.1f), CircleShape).padding(start = if (cup) CHIP_CUP_PAD else CHIP_PAD, end = CHIP_PAD, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CHIP_CUP_GAP),
        ) {
            if (cup) TrophyIcon(CHIP_CUP, trophyColor(Tier.Gold))
            Text("RetroAchievements", style = text, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun FilterChips(options: List<Triple<String, String, PageIcon>>, current: String, onPick: (String) -> Unit) {
    val style = LocalWiis.current
    val shape = RoundedCornerShape(10.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label, icon) ->
            val on = key == current
            val fg = if (on) style.tabActiveText else style.glassTextMuted
            Row(
                Modifier.height(44.dp).clip(shape).then(if (on) Modifier.background(style.tabActiveFill) else Modifier.glassBox(style, shape))
                    .clickable { onPick(key) }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PageIconView(icon, 14.dp, fg)
                Text(label, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = fg), maxLines = 1, softWrap = false)
            }
        }
    }
}

private val FACT_PAD = 12.dp
private val FACT_ICON = 20.dp
private val FACT_ICON_GAP = 10.dp

/**
 * Play time beside the achievements. A label wraps before anything else; if a word still doesn't fit
 * beside the icons they all go; a word that doesn't fit even then gets smaller letters. A label and its
 * value are one thing: where that would take letters under the label's size at 1x, both are left out.
 */
@Composable
internal fun FactsCard(facts: List<PlayFact>, close: Boolean = false) {
    val style = LocalWiis.current
    val labelStyle = TextStyle(fontFamily = style.fonts.body, fontSize = 11.sp, color = style.glassTextMuted)
    val valueStyle = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = style.glassText)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        fun widest(text: String, s: TextStyle) = with(density) { text.split(" ").maxOf { measurer.measure(it, s, softWrap = false, maxLines = 1).size.width }.toDp() }
        val inside = maxWidth - (FACT_PAD + style.glassEdge) * 2
        val icons = facts.all { maxOf(widest(it.label, labelStyle), widest(it.value, valueStyle)) <= inside - FACT_ICON - FACT_ICON_GAP }
        val room = if (icons) inside - FACT_ICON - FACT_ICON_GAP else inside
        // [s] with letters small enough for the longest word of [text]; null under the label's size at 1x.
        val least = with(density) { labelStyle.fontSize.value.dp.toPx() }
        fun fitted(text: String, s: TextStyle): TextStyle? {
            var px = with(density) { s.fontSize.toPx() }
            var out = s
            while (widest(text, out) > room) {
                px *= 0.97f
                if (px < least) return null
                out = s.copy(fontSize = with(density) { px.toSp() })
            }
            return out
        }
        Column(Modifier.fillMaxWidth().glassBox(style, cardShape(style)).padding(horizontal = FACT_PAD, vertical = if (close) 8.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (close) 6.dp else 11.dp)) {
            facts.forEach { f ->
                val label = fitted(f.label, labelStyle) ?: return@forEach
                val value = fitted(f.value, valueStyle) ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FACT_ICON_GAP)) {
                    if (icons) PageIconView(f.icon, FACT_ICON, style.glassTextMuted, strokeUnits = 2.1f)
                    Column {
                        // One line has the approved line height (a text style alone can't make a line shorter than
                        // its font's own); a second line sits close under the first. The width only chooses that
                        // closeness: lineBox goes by the lines really laid out.
                        @Composable
                        fun line(text: String, s: TextStyle, height: TextUnit) {
                            val wraps = with(density) { measurer.measure(text, s, softWrap = false, maxLines = 1).size.width.toDp() } > room
                            Text(text, style = if (wraps) s.copy(lineHeight = 1.3.em) else s, modifier = Modifier.lineBox(height))
                        }
                        // Smaller letters take a line that much shorter.
                        line(f.label, label, 14.3.sp * (label.fontSize.value / labelStyle.fontSize.value))
                        line(f.value, value, 18.sp * (value.fontSize.value / valueStyle.fontSize.value))
                    }
                }
            }
        }
    }
}

@Composable
private fun RingCard(fraction: Float, big: String, small: String, color: Color, modifier: Modifier, close: Boolean = false) {
    val style = LocalWiis.current
    Column(
        modifier.fillMaxWidth().glassBox(style, cardShape(style)).padding(if (close) 8.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (close) 4.dp else 8.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(100.dp), contentAlignment = Alignment.Center) {
            val track = style.glassText.copy(alpha = 0.1f)
            val light = mix(color, Color.White, 0.35f)
            Canvas(Modifier.matchParentSize()) {
                val inset = 10.dp.toPx()
                val arc = Size(size.width - 2 * inset, size.height - 2 * inset)
                val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(width = 9.dp.toPx()))
                if (fraction > 0f) drawArc(Brush.linearGradient(listOf(light, color)), -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                TrophyIcon(16.dp, trophyColor(Tier.Gold))
                // Inside the ring, so as a big value it stops growing with the font past 1.3x.
                val fontScale = LocalDensity.current.fontScale
                val size = 20f * (if (fontScale > LARGE_TEXT) LARGE_TEXT / fontScale else 1f)
                Text("${(fraction * 100).roundToInt()}%", style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.Bold, fontSize = size.sp, color = style.glassText), modifier = Modifier.lineBox((size * 1.1f).sp))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val tight = if (close) TextStyle(lineHeight = 1.3.em) else TextStyle.Default
            Text(big, style = tight.merge(TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = style.glassText)), textAlign = TextAlign.Center)
            Text(small, style = tight.merge(TextStyle(fontFamily = style.fonts.body, fontSize = 11.sp, color = style.glassTextMuted)), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, color: Color, height: Dp = 6.dp) {
    val style = LocalWiis.current
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(style.glassText.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(mix(color, Color.White, 0.25f), color))))
    }
}

/** RetroAchievements dates are UTC ("2026-10-25 20:17:00", sometimes ISO); shown in local time. */
private fun raInstant(text: String): Instant? = runCatching {
    if (text.contains('T')) java.time.OffsetDateTime.parse(text).toInstant()
    else java.time.LocalDateTime.parse(text.trim().replace(' ', 'T')).toInstant(java.time.ZoneOffset.UTC)
}.getOrNull()

private fun raDate(text: String): String? = raInstant(text)?.let { shortDate(it.toEpochMilli()) }

private fun raDateTime(text: String, style: WiisStyle): String? = raInstant(text)?.let { "${shortDate(it.toEpochMilli())} · ${timeLabel(it.toEpochMilli(), style)}" }

// ---- Shared pieces ------------------------------------------------------------------------------

@Composable
fun EmptyPage(title: String, text: String, action: String? = null, onAction: () -> Unit = {}, note: String? = null) {
    val style = LocalWiis.current
    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        Text(title, style = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = style.text), textAlign = TextAlign.Center)
        if (text.isNotEmpty()) Text(text, style = style.label, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.heightIn(min = 44.dp).clip(CircleShape).background(style.tabActiveFill).clickable(onClick = onAction).padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(action, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = style.tabActiveText))
            }
            if (note != null) Text(note, style = style.label, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    val style = LocalWiis.current
    Column(Modifier.fillMaxWidth().glassBox(style, cardShape(style)).padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
}

@Composable
private fun MiniArt(game: Game, width: Dp, height: Dp = width, radius: Dp = 8.dp) {
    val px = with(LocalDensity.current) { maxOf(width, height).roundToPx() }
    val art = rememberArt(game, px * 2)
    Box(Modifier.size(width, height).clip(RoundedCornerShape(radius)).background(LocalWiis.current.systemColor(game.systemId))) {
        if (art != null) Image(art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    }
}

/** A badge or game icon from RetroAchievements, with a quiet placeholder while it loads. */
@Composable
private fun RemoteImage(url: String?, size: Dp, shape: RoundedCornerShape) {
    val style = LocalWiis.current
    val images = LocalImageSource.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap by produceState<android.graphics.Bitmap?>(null, url, images) { value = url?.let { images.remote(it, px) } }
    Box(Modifier.size(size).clip(shape).background(style.glassText.copy(alpha = 0.1f))) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
    }
}

private fun cardShape(style: WiisStyle) = RoundedCornerShape(maxOf(10, style.spec.glass.radius - 4).dp)
private fun cardTitle(style: WiisStyle) = TextStyle(fontFamily = style.fonts.display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = style.glassText)
private fun rowTitle(style: WiisStyle) = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = style.glassText)

/** "3 h 12 min", "21 min", "0 min". */
fun duration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

private fun shortDate(ms: Long): String = regionalDate("MMMd", ms)

/** Where a chart's x label starts: centred on its bar, but never left of the plot or past the right edge. */
internal fun chartLabelX(centre: Float, width: Int, left: Float, right: Float): Float =
    (centre - width / 2f).coerceAtMost(right - width).coerceAtLeast(left)
