package app.wiis.launcher.settings

import app.wiis.system.controls.SystemControls
import app.wiis.launcher.settings.rows.NOTHING_FOUND
import app.wiis.launcher.settings.rows.NO_NETWORKS
import app.wiis.launcher.settings.controls.LocalControlFocus
import app.wiis.launcher.settings.controls.ControlFocus
import androidx.compose.ui.focus.FocusDirection
import app.wiis.launcher.ui.WholeCardsColumn
import androidx.compose.ui.text.rememberTextMeasurer
import app.wiis.launcher.settings.controls.rememberSystemControls
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.Illustration
import app.wiis.designsystem.LocalUiFeedback
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.graph
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.launcher.settings.rows.ControllerTestState
import app.wiis.launcher.settings.rows.LocalItemFocus
import app.wiis.launcher.settings.rows.LocalPaneTop
import app.wiis.launcher.settings.rows.PAGE_TITLES
import app.wiis.launcher.settings.rows.PagePane
import app.wiis.launcher.settings.rows.RowDetail
import app.wiis.launcher.settings.rows.SettingsPage
import app.wiis.launcher.settings.rows.StickState
import app.wiis.launcher.ui.ArtBackground
import app.wiis.launcher.ui.BgSubject
import app.wiis.launcher.ui.DotsBackground
import app.wiis.launcher.ui.HintBar
import app.wiis.launcher.ui.StatusPill
import app.wiis.system.controls.ScanBlock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings on the top screen, full screen over Home, drawn from [route] (shared with the bottom
 * screen). B steps back one level ([SettingsRoute.back]); [onClose] when that leaves Settings.
 * Start closes it from anywhere (HeroHome passes Start on to its own toggle).
 *
 * [embedded]: inside an older layout's third section, which has its own background and header.
 */
@Composable
fun SettingsScreen(route: SettingsRoute, onClose: () -> Unit, onPickRomFolder: () -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val graph = context.graph
    val style = LocalWiis.current
    val feedback = LocalUiFeedback.current
    val controls = rememberSystemControls()
    val session = graph.settingsSession

    // Fresh values while shown; read again on coming back from Android's screens.
    DisposableEffect(controls) {
        controls.start()
        onDispose { controls.stop() }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, controls) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { controls.refresh(); graph.themes.refreshDeviceClock() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val runner = rememberSettingsRunner(controls, onPickRomFolder)
    // Commands from the bottom screen wait in SharedState until this screen takes them.
    LaunchedEffect(runner) {
        graph.shared.pendingSettingsCommands.collect { waiting ->
            if (waiting.isNotEmpty()) graph.shared.takeSettingsCommands().forEach { runner.run(it) }
        }
    }
    val host = remember(controls, runner) { SettingsHost(graph, controls, SettingsScreenSide.Top, runner::run) }
    val currentRoute by rememberUpdatedState(route)

    // Done on either screen's keyboard: the popup closes, then what was typed is used.
    val text by graph.shared.text.collectAsStateWithLifecycle()
    LaunchedEffect(text?.done) {
        val entry = text ?: return@LaunchedEffect
        if (!entry.done) return@LaunchedEffect
        graph.shared.setText(null)
        host.move { if (it.popup is SettingsPopup.Text) it.copy(popup = null) else it }
        runner.onText(entry)
    }

    // A Text popup without a field (the bottom keyboard's Cancel, a stale route) is dead weight: close it.
    LaunchedEffect(text == null, route.popup is SettingsPopup.Text) {
        if (text == null && route.popup is SettingsPopup.Text) host.move { if (it.popup is SettingsPopup.Text) it.copy(popup = null) else it }
    }

    // Each card remembers its last row (this session).
    LaunchedEffect(route.card, route.row) {
        val card = route.card ?: return@LaunchedEffect
        route.row?.let { session.lastRow[card] = it }
    }

    // The status pill: popups balloon out of it, and tapping it opens the quick panel. Over Home it is
    // shared with the reveal, which puts its corner pill on it, and the panel, which grows out of it.
    val morph = LocalPillMorph.current.takeIf { !embedded }
    val pill = morph?.settings ?: remember { PillAnchor() }
    val quick = LocalQuickLink.current
    val covered = LocalUnderHomePopup.current

    // Focus goes back to the control that opened a popup (or the quick panel) when it closes.
    val main = remember { FocusRequester() }
    var hadPopup by remember { mutableStateOf(false) }
    // The control on the right that opened it: Compose's own restore doesn't reach that deep.
    val controlFocus = remember { ControlFocus() }
    var opener by remember { mutableStateOf<FocusRequester?>(null) }
    // Plain: whether the page has focus now.
    val pageHasFocus = remember { BooleanArray(1) }
    // Back to the control [to], else to what Compose saved. [orPage]: Home is underneath, so with neither (this
    // screen opened under what has closed) the page takes the controller: it is never left on Home.
    fun refocus(to: FocusRequester?, orPage: Boolean) {
        if (to?.let { runCatching { it.requestFocus(FocusDirection.Enter) }.getOrDefault(false) } == true) return
        if (!runCatching { main.restoreFocusedChild() }.getOrDefault(false) && orPage && !pageHasFocus[0]) runCatching { main.requestFocus() }
    }
    val overlay = route.popup != null || quick?.isOpen == true
    LaunchedEffect(overlay) {
        if (overlay) { opener = controlFocus.focused; runCatching { main.saveFocusedChild() }; hadPopup = true; return@LaunchedEffect }
        if (!hadPopup) return@LaunchedEffect
        hadPopup = false
        withFrameNanos { }
        // Closing Settings takes its popup with it: focus belongs to what is underneath.
        if (graph.shared.settings.value == null) return@LaunchedEffect
        // Only Home gives this screen a quick panel: without one there is nothing underneath.
        refocus(opener, orPage = quick != null)
    }
    // The same for a popup of Home's over this screen; a popup of Settings' own that is under it takes focus first.
    val popups = remember { FocusRequester() }
    var wasCovered by remember { mutableStateOf(false) }
    var under by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(covered) {
        if (covered) { under = controlFocus.focused ?: opener; runCatching { main.saveFocusedChild() }; wasCovered = true; return@LaunchedEffect }
        if (!wasCovered) return@LaunchedEffect
        wasCovered = false
        withFrameNanos { }
        if (quick?.isOpen == true) return@LaunchedEffect
        if (currentRoute.popup != null) runCatching { popups.requestFocus() } else refocus(under, orPage = true)
    }

    // The Wi-Fi and Bluetooth pages only list something once Android allows it: the hints say what A does until then.
    val access by controls.access.collectAsStateWithLifecycle()
    val scanState by controls.wifiScan.collectAsStateWithLifecycle()
    val (networksState, devicesState) = rememberPageStates(controls)

    // One focus memory per page, so a page that is sliding away keeps its own while the next one starts.
    val focusByPage = remember { mutableMapOf<PageKey, SettingsFocus>() }
    fun focusFor(key: PageKey) = focusByPage.getOrPut(key) { SettingsFocus() }
    val reportScroll = rememberScrollState()
    val motion = rememberMotionLevel()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val test = session.test
    var bHold by remember { mutableStateOf<Job?>(null) }

    fun back() {
        val r = currentRoute
        feedback.emit(UiEvent.Back)
        when {
            // Clearing the field closes its popup: a step back on top of that would leave the page too.
            r.popup is SettingsPopup.Text -> graph.shared.setText(null)
            // Back from the buttons beside a page's list goes to the list, not off the page.
            r.popup == null && r.page != null && graph.settingsSession.inPane.value -> focusFor(PageKey(r.card, r.page)).pane.leave()
            r.popup != null || r.page != null -> host.move { it.back() ?: it }
            r.card != null && focusFor(PageKey(r.card, null)).inDetail -> focusFor(PageKey(r.card, null)).focusRow(r.row)
            else -> {
                val b = r.back()
                if (b == null) onClose() else host.move { b }
            }
        }
    }

    fun switchCard(delta: Int) {
        val cards = SettingsTree.cards
        val i = cards.indexOfFirst { it.id == currentRoute.card }.takeIf { it >= 0 } ?: return
        val next = cards[(i + delta + cards.size) % cards.size]
        feedback.emit(UiEvent.Tab)
        host.move { SettingsRoute(card = next.id, row = session.lastRow[next.id] ?: next.rows.first().id) }
    }

    fun onKey(e: KeyEvent): Boolean {
        val r = currentRoute
        // The controller test sees every button; holding B for a second leaves it.
        if (r.page == "test" && r.popup == null) {
            val name = ControllerTestState.nameOf(e.key)
            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                if (name != null) test.pressed.value = test.pressed.value + name
                if (e.key == Key.ButtonB) bHold = scope.launch { delay(1_000); test.reset(); back() }
            }
            if (e.type == KeyEventType.KeyUp) {
                if (name != null) test.pressed.value = test.pressed.value - name
                if (e.key == Key.ButtonB) bHold?.cancel()
            }
            return e.key != Key.Back || e.type == KeyEventType.KeyUp || run { back(); true }
        }
        val isBack = e.key == Key.ButtonB || e.key == Key.Back || e.key == Key.Escape
        if (isBack) {
            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) back()
            return true
        }
        if (e.type != KeyEventType.KeyDown) return false
        return when (e.key) {
            Key.ButtonL1, Key.ButtonR1 -> {
                if (r.card != null && r.page == null && r.popup == null) switchCard(if (e.key == Key.ButtonL1) -1 else 1)
                true
            }
            Key.ButtonY -> when {
                r.popup != null -> true
                r.page == "networks" -> { feedback.emit(UiEvent.Select); controls.scanWifi(); true }
                r.page == "devices" -> { feedback.emit(UiEvent.Select); controls.stopDiscovery(); controls.startDiscovery(); true }
                else -> false
            }
            Key.DirectionUp, Key.DirectionDown -> {
                if (r.page == "report" && r.popup == null) {
                    val step = with(density) { 96.dp.toPx() } * if (e.key == Key.DirectionUp) -1 else 1
                    scope.launch { reportScroll.pressScrollBy(step, motion) }
                    true
                } else false
            }
            else -> false
        }
    }

    // Sticks and triggers for the controller test.
    val view = LocalView.current
    DisposableEffect(view, route.page == "test") {
        if (route.page == "test") {
            view.setOnGenericMotionListener { _, m ->
                if (m.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK || m.action != MotionEvent.ACTION_MOVE) return@setOnGenericMotionListener false
                test.sticks.value = StickState(
                    lx = m.getAxisValue(MotionEvent.AXIS_X), ly = m.getAxisValue(MotionEvent.AXIS_Y),
                    rx = m.getAxisValue(MotionEvent.AXIS_Z), ry = m.getAxisValue(MotionEvent.AXIS_RZ),
                    lt = maxOf(m.getAxisValue(MotionEvent.AXIS_LTRIGGER), m.getAxisValue(MotionEvent.AXIS_BRAKE)),
                    rt = maxOf(m.getAxisValue(MotionEvent.AXIS_RTRIGGER), m.getAxisValue(MotionEvent.AXIS_GAS)),
                )
                true
            }
        }
        onDispose { view.setOnGenericMotionListener(null); test.reset() }
    }

    BackHandler { back() }

    // The card in play owns the colour: the focused card on the landing page, else the card Settings is in.
    val inCard = SettingsTree.card(route.card ?: route.row) ?: SettingsTree.cards.first()
    val colour = style.systemColor(inCard.colour)
    val top = remember { mutableIntStateOf(0) }
    CompositionLocalProvider(LocalSettingsHost provides host, LocalTouchScreen provides false, LocalCardColour provides colour) {
        Box(
            Modifier
                .fillMaxSize()
                // Where this screen starts in the window: the hint bar's place is told to a popup in this screen's own space.
                .onGloballyPositioned { top.intValue = it.positionInRoot().y.toInt() }
                .onPreviewKeyEvent { onKey(it) },
        ) {
            if (!embedded) {
                val glow = BgSubject.OfColour(colour)
                when (style.spec.colors.backgroundStyle) {
                    "art", "artLight" -> ArtBackground(glow, Modifier.fillMaxSize())
                    "dots" -> DotsBackground(glow, Modifier.fillMaxSize())
                    else -> Box(Modifier.fillMaxSize().wiisBackground(style))
                }
            }
            val pad = style.spec.spacing.screenPadding
            val rowTop = remember { mutableIntStateOf(Int.MAX_VALUE) }
            val pillTop = remember { mutableIntStateOf(Int.MAX_VALUE) }
            // The header's pill sits where Home's pill is (the header is 44 dp tall, 14 dp down, so its pill's centre is 36 dp down).
            val homePill = LocalHomePill.current
            val safeTop = WindowInsets.safeDrawing.getTop(density)
            val lineUp = homePill?.let { ((it.center.y - safeTop) / density.density - 36f).dp } ?: 0.dp
            Column(
                Modifier
                    .fillMaxSize()
                    // Behind a popup nothing is there for a screen reader.
                    .then(if (route.popup != null || quick?.isOpen == true || covered) Modifier.clearAndSetSemantics {} else Modifier)
                    .then(if (embedded) Modifier else Modifier.safeDrawingPadding().padding(start = pad.dp, end = pad.dp, top = (14.dp + lineUp).coerceAtLeast(0.dp), bottom = SETTINGS_FOOT)),
            ) {
                val justScanned = rememberJustScanned(scanState.updatedAt)
                val note = when {
                    route.page == "sources" -> "Tried in this order"
                    route.page != "networks" || networksState != PageState.Listing -> null
                    scanState.scanning -> "Scanning…"
                    justScanned && scanState.blocked != ScanBlock.TooSoon -> "Updated just now"
                    else -> null
                }
                SettingsHeader(route, note, showStatus = !embedded, pill = pill, pillHidden = { morph?.headerHidden == true })
                // Larger text runs further below the header's 44 dp (where Home's pill is, so that stays): the page starts lower.
                Spacer(Modifier.height(HEADER_GAP + 44.dp * (LocalDensity.current.fontScale - 1f).coerceAtLeast(0f)))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .focusRequester(main)
                        .onFocusChanged { pageHasFocus[0] = it.hasFocus }
                        .focusGroup(),
                ) {
                    val pageKey = PageKey(route.card, route.page)
                    // Which way the page slides: deeper or to the next card is forward, back is back.
                    val flip = remember { SlideDirection() }
                    val forward = flip.forward(pageKey)
                    // Each page keeps drawing the route it was opened with while it slides away.
                    val routes = remember { mutableMapOf<PageKey, SettingsRoute>() }
                    routes[pageKey] = route
                    CompositionLocalProvider(LocalControlFocus provides controlFocus) {
                        // Pages leave and arrive at the screen's edge (embedded: the area has no padding of ours to cross).
                        SlideHost(pageKey, forward, Modifier.fillMaxSize(), bleed = if (embedded) 16.dp else pad.dp) { k ->
                            val r = if (k == pageKey) route else routes[k] ?: route
                            when {
                                k.page != null -> PageView(r, focusFor(k), reportScroll)
                                k.card != null -> CardView(r, focusFor(k))
                                else -> Landing(r) { card ->
                                    feedback.emit(UiEvent.Select)
                                    host.move { SettingsRoute(card = card.id, row = session.lastRow[card.id] ?: card.rows.first().id) }
                                }
                            }
                        }
                    }
                }
                HintBar(
                    hintsFor(route, networksState, devicesState, graph.settingsSession.inPane.collectAsStateWithLifecycle().value),
                    // The room above keeps the pill 8 dp clear of what is over it; the pill stays put.
                    Modifier.heightIn(min = 26.dp + HINT_ROOM).padding(top = HINT_ROOM)
                        // Where the bar starts, or its pill when that stands higher: a choice popup stops above it.
                        .onGloballyPositioned { rowTop.intValue = it.positionInRoot().y.toInt() },
                    pill = true,
                    onPillTop = { pillTop.intValue = it.toInt() },
                )
            }
            // Popups balloon out of the status pill; one that is closing is drawn from what it was, and takes no input.
            if (!embedded) PillTouchTarget(pill, enabled = quick != null && quick.live && route.popup == null && !quick.isOpen && !covered) { quick?.open(pill.bounds) }
            val lastPopup = remember { arrayOfNulls<SettingsPopup>(1) }
            if (route.popup != null) lastPopup[0] = route.popup
            val lastText = remember { arrayOfNulls<TextEntry>(1) }
            if (text != null) lastText[0] = text
            BalloonHost(visible = route.popup != null, origin = { pill.bounds }) { balloon, closing ->
                Box(Modifier.fillMaxSize().focusRequester(popups).focusGroup()) {
                    lastPopup[0]?.let { p -> key(p) { SettingsPopupView(p, { back() }, balloon, closing, text ?: lastText[0], hintTop = { val hint = minOf(rowTop.intValue, pillTop.intValue); if (hint == Int.MAX_VALUE) Int.MAX_VALUE else hint - top.intValue }) } }
                }
            }
        }
    }
}

/** Remembers which way the last page change went, so the page that leaves and the one that arrives agree. */
private class SlideDirection {
    private var last: PageKey? = null
    private var forward = true
    fun forward(now: PageKey): Boolean {
        val before = last
        if (before != null && before != now) forward = isForward(before, now, SettingsTree.cards.map { it.id })
        last = now
        return forward
    }
}

/** The breadcrumb and title of where Settings is. */
fun breadcrumb(route: SettingsRoute): Pair<String, String> {
    val card = SettingsTree.card(route.card)
    val row = card?.rows?.firstOrNull { it.id == route.row }
    return when {
        card == null -> "" to "Settings"
        route.page != null -> "Settings › ${card.title} › ${row?.title ?: ""}" to (PAGE_TITLES[route.page] ?: route.page)
        else -> "Settings" to card.title
    }
}

/** The Wi-Fi and Bluetooth pages' states, for both screens' hints. */
@Composable
internal fun rememberPageStates(controls: SystemControls): Pair<PageState, PageState> {
    val access by controls.access.collectAsStateWithLifecycle()
    val wifiState by controls.wifi.collectAsStateWithLifecycle()
    val scanState by controls.wifiScan.collectAsStateWithLifecycle()
    val btState by controls.bluetooth.collectAsStateWithLifecycle()
    val refusals by LocalContext.current.graph.settingsSession.nearbyRefusals.collectAsStateWithLifecycle()
    val networks = when {
        !access.nearby -> if (refusals >= 2) PageState.Other else PageState.AllowNearby
        wifiState.enabled == false || scanState.blocked == ScanBlock.WifiOff || scanState.blocked == ScanBlock.LocationOff -> PageState.Other
        else -> PageState.Listing
    }
    val devices = when {
        !btState.available || !btState.on -> PageState.Other
        !access.nearby && btState.paired.isEmpty() -> if (refusals >= 2) PageState.Other else PageState.AllowNearby
        else -> PageState.Listing
    }
    return networks to devices
}

/** What A does on a page that has no list to pick from yet (no permission, Wi-Fi off…). */
internal enum class PageState { Listing, AllowNearby, Other }

internal fun hintsFor(route: SettingsRoute, networks: PageState = PageState.Listing, devices: PageState = PageState.Listing, inPane: Boolean = false): List<Pair<String, String>> = when {
    route.popup != null -> listOf("A" to "OK", "B" to if (route.popup is SettingsPopup.Choice || route.popup is SettingsPopup.Info) "Back" else "Cancel")
    route.page == "test" -> listOf("B" to "Hold to leave")
    route.page == "networks" -> when (networks) {
        // On an empty list's line A does what Y would, so only A is shown.
        PageState.Listing -> if (route.item == NO_NETWORKS) listOf("A" to "Scan", "B" to "Back") else listOf("A" to "Join", "Y" to "Scan", "B" to "Back")
        PageState.AllowNearby -> listOf("A" to "Allow", "B" to "Back")
        PageState.Other -> listOf("A" to "OK", "B" to "Back")
    }
    route.page == "devices" -> when (devices) {
        PageState.Listing -> if (route.item == NOTHING_FOUND) listOf("A" to "Search", "B" to "Back") else listOf("A" to "OK", "Y" to "Search", "B" to "Back")
        PageState.AllowNearby -> listOf("A" to "Allow", "B" to "Back")
        PageState.Other -> listOf("A" to "OK", "B" to "Back")
    }
    route.page == "events" -> listOf("A" to if (inPane) "OK" else "Play", "B" to "Back")
    route.page == "report" -> listOf("↕" to "Scroll", "A" to "OK", "B" to "Back")
    route.page != null -> listOf("A" to "OK", "B" to "Back")
    route.card != null -> listOf("A" to "OK", "B" to "Back", "L1/R1" to "Card")
    else -> listOf("A" to "Open", "B" to "Close")
}

/**
 * Measures with all the height it wants but reports no more than the parent allows, and draws from
 * the top as usual. The header row is 44 dp tall and its crumb takes a line, so the title was only
 * given what was left and its text box (which text is clipped to) ended above the tail of a "g".
 */
private fun Modifier.overflowBelow(): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(p.width, minOf(p.height, constraints.maxHeight)) { p.place(0, 0) }
}

@Composable
private fun SettingsHeader(route: SettingsRoute, note: String?, showStatus: Boolean, pill: PillAnchor, pillHidden: () -> Boolean) {
    val style = LocalWiis.current
    val (crumb, title) = breadcrumb(route)
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val crumbStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 14.sp, color = style.textMuted)
            val measurer = rememberTextMeasurer()
            val room = constraints.maxWidth
            // The note joins the breadcrumb only where the whole line fits.
            val line = remember(crumb, note, room, crumbStyle, measurer) {
                val both = if (note == null) crumb else "$crumb · $note"
                if (measurer.measure(both, crumbStyle, softWrap = false, maxLines = 1).size.width <= room) both else crumb
            }
            Column {
                Text(line, style = crumbStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    title,
                    modifier = Modifier.overflowBelow(),
                    style = style.heading.copy(
                        lineHeight = (style.spec.type.wordmarkSize * 0.9f + 4).sp,
                        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None),
                    ),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showStatus) SettingsStatus(pill, pillHidden)
    }
}

/** True for a minute after the network list was last refreshed, at [updatedAt] (0: never). */
@Composable
private fun rememberJustScanned(updatedAt: Long): Boolean {
    var fresh by remember(updatedAt) { mutableStateOf(updatedAt > 0 && System.currentTimeMillis() - updatedAt < JUST_SCANNED_MS) }
    LaunchedEffect(updatedAt) {
        if (fresh) {
            delay(updatedAt + JUST_SCANNED_MS - System.currentTimeMillis())
            fresh = false
        }
    }
    return fresh
}

private const val JUST_SCANNED_MS = 60_000L

/** Time, Wi-Fi and battery, as on Home's status pill (from the same device state as the rows). */
@Composable
private fun SettingsStatus(anchor: PillAnchor, hidden: () -> Boolean) {
    val controls = rememberSystemControls()
    val wifi by controls.wifi.collectAsStateWithLifecycle()
    val power by controls.power.collectAsStateWithLifecycle()
    StatusPill(wifi.connection != null, power.percent, anchor = anchor, hidden = hidden)
}

/** Where focus is inside a card's page, and how to put it back on a row. */
private class SettingsFocus {
    var inDetail by mutableStateOf(false)
    val pane = PagePane()
    val rows = mutableMapOf<String, FocusRequester>()
    fun row(id: String): FocusRequester = rows.getOrPut(id) { FocusRequester() }
    fun focusRow(id: String?) { id?.let { runCatching { row(it).requestFocus() } } }
}

// ---- Landing ----------------------------------------------------------------------------------

@Composable
private fun Landing(route: SettingsRoute, onOpen: (SettingsCard) -> Unit) {
    val host = LocalSettingsHost.current
    val requesters = remember { SettingsTree.cards.associate { it.id to FocusRequester() } }
    val target = route.row?.takeIf { it in requesters } ?: SettingsTree.cards.first().id
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { requesters.getValue(target).requestFocus() } }
    LaunchedEffect(route.row, route.by) {
        if (route.by == SettingsScreenSide.Bottom) runCatching { requesters[route.row]?.requestFocus() }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // The focused card grows by up to 8 dp and its ring adds 4: the gap leaves room for both.
        val gap = 24.dp
        val w = minOf(250.dp, (maxWidth - gap * 2 - 16.dp) / 3)
        val h = minOf(300.dp, maxHeight - 16.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            SettingsTree.cards.forEach { card ->
                LandingCard(
                    card, w, h,
                    Modifier
                        .size(w, h)
                        .focusRequester(requesters.getValue(card.id))
                        .onFocusChanged { if (it.isFocused && host.graph.shared.settings.value?.row != card.id) host.move { r -> r.copy(row = card.id) } },
                ) { onOpen(card) }
            }
        }
    }
}

@Composable
private fun LandingCard(card: SettingsCard, width: Dp, height: Dp, modifier: Modifier, onClick: () -> Unit) {
    val style = LocalWiis.current
    val motion = style.spec.motion
    val colour = cardColour(card)
    val radius = style.spec.glass.radius.dp
    val shape = RoundedCornerShape(radius)
    WiisTile(
        onClick = onClick,
        shape = shape,
        fill = style.glassFill,
        fillFocused = style.glassFill,
        ringRadius = radius,
        clickSound = null,
        modifier = modifier,
        // The card's colour edge, at its own width (shape.cardEdgeWidth), over the rim and lip; the focused card shows only the one ring.
        marks = { focused -> Box(Modifier.fillMaxSize().border(style.spec.shape.cardEdgeWidth.dp, if (focused) Color.Transparent else colour, shape)) },
    ) { focused ->
        // The focused card grows and lifts; its text is moved back by what that does to it, so the
        // titles stay on one line across the three cards.
        val p by animateFloatAsState(if (focused) 1f else 0f, if (motion.reduceMotion) tween(0) else tween(160), label = "titleHold")
        val grow = minOf(motion.focusScale, 1f + 2f * motion.focusGrowMax.coerceAtLeast(0) / maxOf(width.value, height.value)) - 1f
        val textCentre = height.value / 2f - 20f - LANDING_TEXT_HEIGHT / 2f
        val hold = (motion.focusLift - textCentre * grow) * p
        Column(
            Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Illustration(card.art, Modifier.fillMaxWidth().height(120.dp), colour, style.glassText)
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.graphicsLayer { translationY = hold.dp.toPx() }) {
                Text(card.title, style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = style.glassText), maxLines = 2)
                Spacer(Modifier.height(8.dp))
                RowIcons(card, colour, Modifier.height(ICON_STRIP_HEIGHT))
            }
        }
    }
}

/** What the title and the icon strip under the drawing add up to, for holding the title still while the card grows. */
private val LANDING_TEXT_HEIGHT = 24f + 8f + 48f
private val ICON_STRIP_HEIGHT = 48.dp

/**
 * The card's real row icons, 20 dp each and 8 dp apart: one line, or two even lines when there
 * are many (nothing is cut off, and no list is shortened with "…").
 */
@Composable
private fun RowIcons(card: SettingsCard, colour: Color, modifier: Modifier = Modifier) {
    val perLine = if (card.rows.size > 6) (card.rows.size + 1) / 2 else card.rows.size
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        card.rows.chunked(perLine).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { row -> TileIcon(row.icon, 20.dp, colour) }
            }
        }
    }
}

// ---- A card's page ----------------------------------------------------------------------------

/** Under the hint bar: its pill (4 dp past the bar) stands 10 dp off the screen's foot, as Home's does. */
private val SETTINGS_FOOT = 12.dp

/** Between the header and the page: the titles' tails hang a little below the header, and this keeps them clear. */
private val HEADER_GAP = 12.dp

/** Above and below the rows of a card's list: less than at the sides, so seven rows stay whole under the header's gap and the hint pill; less again at larger text. */
private val CARD_LIST_PAD = 6.dp
private val CARD_LIST_PAD_LARGE = 3.dp
/** Under this height (dp) a card's pane is too short for Right (Left when mirrored) to find its way from the Sound row by itself. */
private val SHORT_SCREEN = 400.dp

/** Over the hint bar: its pill stands 4 dp above the bar, so this leaves 8 dp between it and the page. */
private val HINT_ROOM = 12.dp

private val ROW_HEIGHT = 44.dp
// A settings row's padding, icon and the space after it: drawn and measured with these.
private val ROW_SIDE = 12.dp
private val ROW_ICON = 20.dp
private val ROW_ICON_GAP = 10.dp
private val ROW_GAP = 4.dp

@Composable
private fun CardView(route: SettingsRoute, focus: SettingsFocus) {
    val host = LocalSettingsHost.current
    val card = SettingsTree.card(route.card) ?: return
    val values = rememberSettingsValues()
    val detail = remember { FocusRequester() }
    val rowId = route.row?.takeIf { id -> card.rows.any { it.id == id } } ?: card.rows.first().id
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val shortScreen = windowHeight < SHORT_SCREEN
    // Mirrored, the pane is on the left: Left goes to it, and Right from a row goes nowhere.
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    var paneTop by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { withFrameNanos { }; focus.focusRow(rowId) }
    LaunchedEffect(route.row, route.by) {
        if (route.by == SettingsScreenSide.Bottom && route.popup == null) focus.focusRow(route.row)
    }
    DisposableEffect(Unit) { onDispose { focus.inDetail = false; focus.rows.clear() } }
    Row(Modifier.fillMaxSize()) {
        // The rows, in a glass column; only whole rows show, and the list scrolls a row at a time.
        Box(
            Modifier
                .width(324.dp)
                .fillMaxHeight()
                .glassBox(LocalWiis.current, RoundedCornerShape(24.dp))
                .padding(horizontal = 8.dp, vertical = if (LocalDensity.current.fontScale > 1f) CARD_LIST_PAD_LARGE else CARD_LIST_PAD),
        ) {
            // A name on two lines makes its row taller, so the rows are not counted: each shows whole or not at all.
            WholeCardsColumn(
                Modifier
                    .fillMaxSize()
                    .focusRestorer(focus.row(rowId))
                    .focusGroup(),
                spacing = ROW_GAP,
                padding = 0.dp,
            ) {
                card.rows.forEach { row ->
                    SettingsRowItem(
                        row,
                        value = rowValue(row.id, values),
                        showing = row.id == rowId && focus.inDetail,
                        modifier = Modifier
                            .focusRequester(focus.row(row.id))
                            // On a short screen the volume slider stands above the Sound row, and the press toward the pane would pass it
                            // by for the button below: it goes to the slider, the pane's first control (never dimmed).
                            .then(if (row.id == "sound" && shortScreen) Modifier.focusProperties { if (mirrored) left = detail else right = detail } else Modifier)
                            .onFocusChanged {
                                if (!it.isFocused) return@onFocusChanged
                                val now = host.graph.shared.settings.value
                                // Not under a popup: the pane keeps its place behind it.
                                if (now?.popup == null) paneTop++
                                if (now?.row != row.id) host.move { r -> r.copy(row = row.id) }
                            },
                    ) { runCatching { detail.requestFocus() } }
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .onFocusChanged { focus.inDetail = it.hasFocus }
                .focusGroup(),
        ) {
            CompositionLocalProvider(LocalPaneTop provides paneTop) {
                FadeHost(rowId, Modifier.fillMaxSize()) { id ->
                    // Only the shown row's page answers to [detail]: asked while the old one still fades, the press
                    // would aim at that one, which lets nothing in, and be lost.
                    Box(Modifier.fillMaxSize().then(if (id == rowId) Modifier.focusRequester(detail) else Modifier).focusGroup(), propagateMinConstraints = true) {
                        RowDetail(id, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

/** A row: icon, title, its value in grey; the light highlight with focus, a dark pill while its detail has focus. */
@Composable
internal fun SettingsRowItem(row: SettingsRow, value: String?, showing: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val style = LocalWiis.current
    val fg = if (showing) style.tabActiveText else style.glassText
    val muted = if (showing) style.tabActiveText.copy(alpha = 0.75f) else style.glassTextMuted
    WiisTile(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        fill = if (showing) style.tabActiveFill else Color.Transparent,
        fillFocused = if (showing) style.tabActiveFill else style.glassText.copy(alpha = 0.12f),
        ring = false,
        elevated = false,
        grow = false,
        clickSound = null,
        // The value is read from the row itself (title, then value), so it is announced once, shown or hidden.
        modifier = modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).semantics(mergeDescendants = true) { if (value != null) stateDescription = value },
    ) {
        // The arrow stays with the last word.
        val name = row.title + if (row.handsOff) "\u00a0↗" else ""
        val nameStyle = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = fg)
        val measurer = rememberTextMeasurer()
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT), contentAlignment = Alignment.CenterStart) {
            // A name is never cut: its longest word has the row, the icon going first and the letters getting smaller last.
            val word = name.split(' ').maxOf { measurer.measure(it, nameStyle, softWrap = false, maxLines = 1).size.width }
            val across = constraints.maxWidth - with(LocalDensity.current) { (ROW_SIDE * 2).roundToPx() }
            val icon = word <= across - with(LocalDensity.current) { (ROW_ICON + ROW_ICON_GAP).roundToPx() }
            val shrink = if (word > across) across * 0.97f / word else 1f
            val beside = across - if (icon) with(LocalDensity.current) { (ROW_ICON + ROW_ICON_GAP).roundToPx() } else 0
            // Without its icon the name has no room to share either.
            val wraps = !icon || measurer.measure(name, nameStyle, softWrap = false, maxLines = 1).size.width > beside
            // The row whose controls are open wears its card's colour as a small bar at the left edge.
            if (showing) Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp).width(4.dp).height(20.dp).clip(CircleShape).background(cardAccent()))
            Row(Modifier.fillMaxWidth().padding(horizontal = ROW_SIDE, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon) {
                    TileIcon(row.icon, ROW_ICON, fg)
                    Spacer(Modifier.width(ROW_ICON_GAP))
                }
                // The title comes first and keeps what it needs; the value is right-aligned in what is
                // left, and shows whole or not at all (never cut off with "…" mid-word).
                val density = LocalDensity.current
                Text(name, style = if (shrink < 1f) with(density) { nameStyle.copy(fontSize = (nameStyle.fontSize.toPx() * shrink).toSp()) } else nameStyle)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (value != null) {
                        // Shown whole or not at all, decided in layout so a too-long value never draws a frame.
                        Text(
                            value,
                            style = TextStyle(fontFamily = style.fonts.body, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = muted),
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Clip, textAlign = TextAlign.End,
                            modifier = Modifier
                                .layout { measurable, constraints ->
                                    val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                                    // A name on two lines has taken the row: the value went first, and stays away.
                                    if (wraps || p.width > constraints.maxWidth) layout(0, 0) {} else layout(p.width, p.height) { p.place(0, 0) }
                                }
                                .padding(start = 8.dp)
                                .clearAndSetSemantics { testTag = "rowValue" },
                        )
                    }
                }
            }
        }
    }
}

// ---- Pages ------------------------------------------------------------------------------------

@Composable
private fun PageView(route: SettingsRoute, focus: SettingsFocus, reportScroll: androidx.compose.foundation.ScrollState) {
    val host = LocalSettingsHost.current
    val page = route.page ?: return
    val items = remember { LinkedHashMap<String, FocusRequester>() }
    var count by remember { mutableIntStateOf(0) }
    var hasFocus by remember { mutableStateOf(false) }
    val container = remember { FocusRequester() }
    val itemFocus: @Composable (String) -> Modifier = { id ->
        val requester = remember(id) { FocusRequester() }
        DisposableEffect(id) {
            items[id] = requester
            count = items.size
            onDispose { if (items[id] === requester) items.remove(id) }
        }
        Modifier
            .focusRequester(requester)
            // Not under a popup: focus passing over a row as one popup replaces another must not move the highlight.
            .onFocusChanged { if (it.isFocused && host.graph.shared.settings.value?.let { r -> r.popup == null && r.item != id } == true) host.move { r -> r.copy(item = id) } }
    }
    // Focus the highlighted item (or the first) on opening, and whenever the list loses it.
    LaunchedEffect(count, hasFocus) {
        if (hasFocus || route.popup != null) return@LaunchedEffect
        withFrameNanos { }
        val target = host.graph.shared.settings.value?.item?.let { items[it] } ?: items.values.firstOrNull()
        runCatching { target?.requestFocus() ?: container.requestFocus() }
    }
    // A popup closed (or a chain of them): back to the row it was opened from, wherever focus passed meanwhile.
    var under by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(route.popup == null) {
        if (route.popup != null) { under = route.item; return@LaunchedEffect }
        val row = under ?: return@LaunchedEffect
        under = null
        // Closing Settings takes its popup with it: nothing here takes the controller back.
        if (host.graph.shared.settings.value == null) return@LaunchedEffect
        // After the screen's own return of focus to what opened the popup.
        withFrameNanos { }
        withFrameNanos { }
        // The row can be gone by now (a network out of range): then the highlight stays where it is, or goes to the first.
        val to = row.takeIf { it in items } ?: host.graph.shared.settings.value?.item?.takeIf { it in items } ?: items.keys.firstOrNull() ?: return@LaunchedEffect
        host.move { it.copy(item = to) }
        items[to]?.let { runCatching { it.requestFocus() } }
    }
    LaunchedEffect(route.item, route.by) {
        if (route.by == SettingsScreenSide.Bottom && route.popup == null) route.item?.let { id -> items[id]?.let { runCatching { it.requestFocus() } } }
    }
    CompositionLocalProvider(LocalItemFocus provides itemFocus) {
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(container)
                .onFocusChanged { hasFocus = it.hasFocus }
                .focusGroup()
                // The controller test has no rows: the page itself holds the controller.
                .then(if (page == "test") Modifier.focusable() else Modifier),
        ) {
            SettingsPage(page, Modifier.fillMaxSize(), reportScroll, focus.pane)
        }
    }
}
