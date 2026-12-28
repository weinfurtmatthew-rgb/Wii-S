package app.wiis.launcher.settings.rows

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.TileIcon
import app.wiis.designsystem.glassBox
import app.wiis.launcher.CrashLog
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.cardAccent
import app.wiis.launcher.settings.controls.SettingButton
import app.wiis.launcher.settings.controls.SwitchPill
import app.wiis.launcher.settings.folderName
import app.wiis.launcher.settings.instantWhenOff
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.ScanBlock
import app.wiis.system.controls.WifiNetwork
import app.wiis.system.controls.WifiSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Titles of the level-3 pages, for the breadcrumb. */
val PAGE_TITLES = mapOf(
    "networks" to "Wi-Fi networks",
    "devices" to "Devices",
    "test" to "Test buttons and sticks",
    "events" to "Menu sounds",
    "sources" to "Box art sources",
    "report" to "Report",
)

/** The menu sounds' names, in SOUND_EVENTS order. */
val EVENT_LABELS = mapOf(
    "move" to "Move",
    "select" to "Select",
    "back" to "Back",
    "tab" to "Switch tab",
    "launch" to "Start a game",
    "error" to "Error",
    "bump" to "Edge bump",
    "whoosh" to "Fly",
    "seat" to "Click",
    "hum" to "Power-on",
)

/** A level-3 page. [reportScroll] is the report's scroll, which the controller's Up and Down move. */
@Composable
fun SettingsPage(page: String, modifier: Modifier = Modifier, reportScroll: ScrollState = rememberScrollState(), pane: PagePane = remember { PagePane() }) {
    when (page) {
        "report" -> ReportPage(reportScroll, modifier)
        "test" -> ControllerTestPage(modifier)
        "networks" -> NetworksPage(modifier)
        "devices" -> DevicesPage(modifier)
        "events" -> EventsPage(pane, modifier)
        "sources" -> SourcesPage(modifier)
    }
}

/** Connected first, then by signal, then by name. */
fun orderNetworks(networks: List<WifiNetwork>): List<WifiNetwork> =
    networks.sortedWith(compareByDescending<WifiNetwork> { it.connected }.thenByDescending { it.bars }.thenBy { it.ssid.lowercase() })

fun securityLabel(s: WifiSecurity): String = when (s) {
    WifiSecurity.Open -> "Open"
    WifiSecurity.Personal -> "Secured"
    WifiSecurity.Wpa3 -> "Secured (WPA3)"
    WifiSecurity.Enterprise -> "Work login"
    WifiSecurity.Other -> "Set up in Android"
}

/** A network's second line: its state or its security, and its band. */
private fun networkFacts(n: WifiNetwork, internet: Boolean): String = listOfNotNull(
    when {
        !n.connected -> securityLabel(n.security)
        internet -> "Connected"
        else -> "Connected · no internet"
    },
    n.band?.label,
).joinToString(" · ")

private const val NO_PERMISSION =
    "To list networks and scan, Android needs two things from Wii-s: “Nearby devices” and your precise location. Android asks in two dialogs. Wii-s uses them only to show this list."

@Composable
private fun NetworksPage(modifier: Modifier) {
    val host = LocalSettingsHost.current
    val style = LocalWiis.current
    val scan by host.controls.wifiScan.collectAsStateWithLifecycle()
    val wifi by host.controls.wifi.collectAsStateWithLifecycle()
    val access by host.controls.access.collectAsStateWithLifecycle()
    val refusals by host.session.nearbyRefusals.collectAsStateWithLifecycle()
    LaunchedEffect(access.nearby) { if (access.nearby) host.controls.scanWifi() }
    val blocked = if (!access.nearby) ScanBlock.NeedsPermission else scan.blocked
    val off = wifi.enabled == false || blocked == ScanBlock.WifiOff
    when {
        // Refused twice, Android asks no more: say what to switch on in the app's settings.
        blocked == ScanBlock.NeedsPermission -> DrawnExplainer("wifi", if (refusals >= 2) REFUSED else NO_PERMISSION, modifier.fillMaxSize()) {
            if (refusals >= 2) SmallButton("appSettings", "Open app settings", primary = true, handsOff = true, fullWidth = true) { host.android(AndroidScreen.AppDetails) }
            else SmallButton("allow", "Allow", primary = true, handsOff = true, fullWidth = true) { host.command(SettingsCommand.AskNearby) }
        }
        off -> DrawnExplainer("wifi", if (wifi.airplane) "Airplane mode is on." else "Wi-Fi is off.", modifier.fillMaxSize()) {
            SmallButton("wifiPanel", "Wi-Fi on/off…", primary = true, handsOff = true, fullWidth = true) { host.android(AndroidScreen.WifiPanel) }
        }
        blocked == ScanBlock.LocationOff -> DrawnExplainer(
            "wifi",
            "Location is off. Android lists Wi-Fi networks only while Location is on. Turn it on in Android, or pick a network in Android's Wi-Fi panel.",
            modifier.fillMaxSize(),
        ) {
            SmallButton("location", "Location settings…", primary = true, handsOff = true, fullWidth = true) { host.command(SettingsCommand.OpenLocation) }
            SmallButton("wifiPanel", "Wi-Fi panel…", handsOff = true, fullWidth = true) { host.android(AndroidScreen.WifiPanel) }
        }
        else -> Column(modifier.fillMaxSize()) {
            // The breadcrumb says "Scanning…": only a refused rescan needs its own line.
            if (blocked == ScanBlock.TooSoon) Text("Android limits how often; showing the last list", style = muted(12), modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 6.dp))
            JoiningLine()
            val networks = remember(scan.networks) { orderNetworks(scan.networks) }
            // A rescan that drops the highlighted network highlights the first one instead.
            // One that only moved in the list is brought back into view.
            val highlighted = remember { BringIntoViewRequester() }
            val route by host.graph.shared.settings.collectAsStateWithLifecycle()
            LaunchedEffect(networks) {
                val item = host.graph.shared.settings.value?.item
                if (item != null && networks.isNotEmpty() && networks.none { it.ssid == item }) host.move { it.copy(item = networks.first().ssid) }
                // After the rows have their new places.
                withFrameNanos { }
                withFrameNanos { }
                highlighted.bringIntoView()
            }
            RowList(Modifier.weight(1f)) {
                if (networks.isEmpty()) EmptyLine(NO_NETWORKS, if (scan.scanning) "Looking for networks…" else "No networks found.") { host.controls.scanWifi() }
                networks.forEach { n ->
                    // Keyed, so focus stays with its network when a rescan reorders them.
                    key(n.ssid) {
                        PageItem(
                            n.ssid, n.ssid,
                            onClick = { pickNetwork(host, n) },
                            modifier = if (n.ssid == route?.item) Modifier.bringIntoViewRequester(highlighted) else Modifier,
                            subtitle = networkFacts(n, wifi.connection?.internet != false),
                            subtitleColor = if (n.connected) style.textOnRow(cardAccent()) else null,
                            leading = { SignalBars(n.bars, style.glassText, size = 22.dp) },
                            trailing = {
                                if (n.security != WifiSecurity.Open) { Spacer(Modifier.width(10.dp)); TileIcon("lock", 18.dp, style.glassTextMuted) }
                                if (n.connected) ConnectedTick()
                            },
                        )
                    }
                }
            }
            Text("Saved and hidden networks are in Android's Wi-Fi panel.", style = muted(12), modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp))
        }
    }
}

/** The highlight's name for the line of an empty list. */
internal const val NO_NETWORKS = "no-networks"
internal const val NOTHING_FOUND = "nothing-found"
private const val REFUSED = "Open Permissions, then allow Nearby devices and Location (Precise)."

/** The tick at the end of a connected network or device, in the card's colour. */
@Composable
private fun ConnectedTick() {
    Spacer(Modifier.width(10.dp))
    TileIcon("check", 20.dp, cardAccent(), strokeUnits = 2.2f)
}

/** A on a network: its facts when connected, Android's sheet when open, the password otherwise. */
fun pickNetwork(host: app.wiis.launcher.settings.SettingsHost, n: WifiNetwork) = when {
    n.connected -> host.popup(SettingsPopup.Confirm("wifi.network:${n.ssid}"))
    n.security == WifiSecurity.Open -> host.command(SettingsCommand.JoinWifi(n.ssid, null))
    n.security == WifiSecurity.Personal || n.security == WifiSecurity.Wpa3 ->
        host.askText("wifi.password:${n.ssid}", "Password for ${n.ssid}", masked = true, action = "Join")
    else -> host.android(AndroidScreen.Wifi)
}

@Composable
private fun DevicesPage(modifier: Modifier) {
    val host = LocalSettingsHost.current
    val bt by host.controls.bluetooth.collectAsStateWithLifecycle()
    val access by host.controls.access.collectAsStateWithLifecycle()
    val refusals by host.session.nearbyRefusals.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val connectAllowed = access.nearby || bt.paired.isNotEmpty() || hasPermission(context, "android.permission.BLUETOOTH_CONNECT")
    val canSearch = bt.on && (access.nearby || hasPermission(context, "android.permission.BLUETOOTH_SCAN"))
    DisposableEffect(canSearch) {
        if (canSearch) host.controls.startDiscovery()
        onDispose { if (canSearch) host.controls.stopDiscovery() }
    }
    when {
        !bt.available -> ExplainerCard("No Bluetooth", "This device has no Bluetooth.")
        !bt.on -> ExplainerCard("Bluetooth is off", "Android asks before Bluetooth turns on.") {
            SmallButton("turnOn", "Turn on", primary = true) { host.command(SettingsCommand.TurnOnBluetooth) }
        }
        !connectAllowed -> ExplainerCard(
            "Allow Wii-s to see devices",
            "Android shows Bluetooth devices only to apps allowed \"Nearby devices\".",
        ) {
            if (refusals >= 2) SmallButton("appSettings", "Open app settings", primary = true) { host.android(AndroidScreen.AppDetails) }
            else SmallButton("allow", "Allow", primary = true) { host.command(SettingsCommand.AskNearby) }
        }
        else -> RowList(modifier.fillMaxSize()) {
            // The first one found takes focus from the line that stood in its place: asked while that line is still there.
            val onLine = remember(bt.found.isEmpty()) { bt.found.isNotEmpty() && host.graph.shared.settings.value?.item == NOTHING_FOUND }
            val firstFound = remember { FocusRequester() }
            LaunchedEffect(onLine) {
                if (!onLine) return@LaunchedEffect
                // After the list's own return of focus.
                withFrameNanos { }
                withFrameNanos { }
                runCatching { firstFound.requestFocus() }
            }
            PageHeading("Paired")
            if (bt.paired.isEmpty()) Text("Nothing paired yet.", style = muted(13), modifier = Modifier.padding(4.dp))
            bt.paired.forEach { d ->
                val state = listOfNotNull(kindLabel(d.kind), if (d.connected) "Connected" else null, d.battery?.let { "$it%" }).joinToString(" · ")
                key(d.address) {
                    PageItem(
                        "paired:${d.address}", d.name,
                        onClick = { host.popup(SettingsPopup.Confirm("bluetooth.device:${d.address}")) },
                        subtitle = state,
                        subtitleColor = if (d.connected) LocalWiis.current.textOnRow(cardAccent()) else null,
                        leading = { RowIcon(kindIcon(d.kind)) },
                        trailing = if (d.connected) ({ ConnectedTick() }) else null,
                    )
                }
            }
            PageHeading("Found nearby", if (bt.discovering) "Searching…" else null)
            if (bt.found.isEmpty()) EmptyLine(NOTHING_FOUND, if (bt.discovering) "Put the device in pairing mode." else "Nothing found. Y searches again.") {
                if (canSearch) { host.controls.stopDiscovery(); host.controls.startDiscovery() }
            }
            bt.found.forEach { d ->
                key(d.address) {
                    PageItem(
                        "found:${d.address}", d.name,
                        onClick = { if (!host.controls.pair(d.address)) host.say("bluetooth", "Couldn't pair with ${d.name}.") },
                        subtitle = if (d.pairing) "Pairing… confirm in Android's message" else kindLabel(d.kind),
                        leading = { RowIcon(kindIcon(d.kind)) },
                        modifier = if (d.address == bt.found.first().address) Modifier.focusRequester(firstFound) else Modifier,
                    )
                }
            }
        }
    }
}

/** A sound row's padding and the gap before its word; and its icon with the gap after it. */
private val SOUND_ROW_SIDES = 48.dp
private val SOUND_ROW_ICON = 32.dp

/** The ten sounds, and beside them the highlighted one's buttons. */
@Composable
private fun EventsPage(pane: PagePane, modifier: Modifier) {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val style = LocalWiis.current
    val custom by graph.sounds.custom.collectAsStateWithLifecycle()
    val messages by host.session.messages.collectAsStateWithLifecycle()
    val route by graph.shared.settings.collectAsStateWithLifecycle()
    val rows = remember { SOUND_EVENTS.associateWith { FocusRequester() } }
    val play = remember { FocusRequester() }
    val useFile = remember { FocusRequester() }
    val event = route?.item?.takeIf { it in rows } ?: SOUND_EVENTS.first()
    val name = EVENT_LABELS[event] ?: event
    SideEffect { pane.leave = { rows.getValue(event).requestFocus() } }
    val inPane by host.session.inPane.collectAsStateWithLifecycle()
    DisposableEffect(pane) { onDispose { host.session.setInPane(false) } }
    // What was said about one sound is over once another is highlighted, or the page is left.
    DisposableEffect(event) { onDispose { host.session.forget("sounds") } }
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f)) {
            // Decided once for the whole list, in this pass: every row has room for its word, and all say the same one.
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val titleStyle = strong(15)
            val wordStyle = muted(13)
            val titles = SOUND_EVENTS.map { measurer.measure(EVENT_LABELS[it] ?: it, titleStyle, maxLines = 1).size }
            fun needed(themeWord: String, icons: Boolean): Dp = with(density) {
                SOUND_EVENTS.indices.maxOf { i ->
                    titles[i].width + measurer.measure(if (SOUND_EVENTS[i] in custom) "Your file" else themeWord, wordStyle, maxLines = 1).size.width
                }.toDp() + (if (icons) SOUND_ROW_SIDES + SOUND_ROW_ICON else SOUND_ROW_SIDES) + 1.dp
            }
            val usual = minOf(320.dp, maxWidth * 0.42f)
            val widest = maxOf(usual, minOf(320.dp, maxWidth * 0.55f))
            val (themeWord, icons) = listOf("The theme's" to true, "The theme's" to false, "Theme" to true)
                .firstOrNull { (word, icons) -> needed(word, icons) <= widest } ?: ("Theme" to false)
            val listWidth = maxOf(usual, minOf(widest, needed(themeWord, icons)))
            // Rows as tall as lets all ten show at once; where that is under the least, arrows mark the rest.
            val rowHeight = ((maxHeight - ROW_SPACE * (SOUND_EVENTS.size - 1)) / SOUND_EVENTS.size).value.toInt().dp.coerceIn(LEAST_ROW, 52.dp)
            // Room for the arrow under the title, only where the rows (as tall as their words) don't all fit.
            val scrolls = with(density) {
                val words = titles.maxOf { it.height } + if (rowHeight < ITEM_HEIGHT) 0 else 4.dp.roundToPx()
                maxOf(rowHeight.roundToPx(), words) * SOUND_EVENTS.size + ROW_SPACE.roundToPx() * (SOUND_EVENTS.size - 1) > constraints.maxHeight
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RowList(Modifier.width(listWidth).fillMaxHeight().padding(top = if (scrolls) 6.dp else 0.dp), arrows = LocalWiis.current.textMuted) {
                    SOUND_EVENTS.forEachIndexed { i, e ->
                        PageItem(
                            e, EVENT_LABELS[e] ?: e,
                            onClick = { graph.sounds.play(e, force = true) },
                            modifier = Modifier.focusRequester(rows.getValue(e)).focusProperties {
                                right = play
                                // Past either end, focus stays: it is Right that goes to the buttons.
                                if (i == 0) up = FocusRequester.Cancel
                                if (i == SOUND_EVENTS.lastIndex) down = FocusRequester.Cancel
                            },
                            value = custom[e] ?: themeWord,
                            standIn = if (e in custom) "Your file" else null,
                            height = rowHeight,
                            showing = e == event && inPane,
                            // As the title: light on the dark "showing" pill.
                            leading = if (!icons) null else ({ if (e == event && inPane) RowIcon("music", LocalWiis.current.tabActiveText) else RowIcon("music") }),
                        )
                    }
                }
                DetailPane(
                    null, null,
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onFocusChanged { host.session.setInPane(it.hasFocus) }
                        .onPreviewKeyEvent { e ->
                            val side = e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                            if (e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown) pane.leave()
                            side
                        }
                        .focusProperties {
                            onExit = { if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) cancelFocusChange() }
                        }
                        .focusGroup(),
                    lead = {
                        Text(name, style = strong(20).copy(fontFamily = style.fonts.display))
                        Text(
                            custom[event]?.let { "Your file: $it" } ?: "The theme's sound. Choose your own file (OGG, MP3 or WAV) to use instead.",
                            style = muted(13),
                        )
                        // Beside the list rather than over it, so the list keeps its room.
                        messages["sounds"]?.let { Text(it, style = strong(13)) }
                    },
                ) {
                    SettingButton("Play", onClick = { graph.sounds.play(event, force = true) }, modifier = Modifier.focusRequester(play), primary = true)
                    SettingButton("Use my file…", onClick = { host.command(SettingsCommand.PickFile("sound:$event")) }, modifier = Modifier.focusRequester(useFile))
                    if (event in custom) {
                        SettingButton("Use the theme's sound", onClick = {
                            // Focus leaves this button before it goes.
                            useFile.requestFocus()
                            graph.sounds.clearCustom(event)
                            // What was said about your file is over.
                            host.say("sounds", null)
                        })
                    }
                }
            }
        }
    }
}

/** The three places box art comes from, in the order they're tried; each row's popup holds its buttons. */
@Composable
private fun SourcesPage(modifier: Modifier) {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val style = LocalWiis.current
    val messages by host.session.messages.collectAsStateWithLifecycle()
    // Read again after every action (each one says something).
    val said by host.session.said.collectAsStateWithLifecycle()
    val folder = remember(said) { graph.artFolder }
    val libretro = remember(said) { graph.artLibretro }
    val key = remember(said) { graph.steamGridKey }
    val busy by host.session.busy.collectAsStateWithLifecycle()
    val chevron: @Composable RowScope.() -> Unit = { TileIcon("chevron", 16.dp, style.glassTextMuted, strokeUnits = 2f) }
    Column(modifier.fillMaxSize()) {
        messages["art"]?.let { Text(it, style = strong(13), modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 6.dp)) }
        RowList(Modifier.weight(1f)) {
            PageItem(
                "folder", "1 Your art folder",
                onClick = { host.popup(SettingsPopup.Info("art.folder")) },
                value = folderName(folder) ?: "None",
                standIn = if (folder == null) null else "Folder set",
                leading = { RowIcon("folder") },
                trailing = chevron,
            )
            PageItem(
                "libretro", "2 libretro thumbnails",
                onClick = { graph.artLibretro = !libretro; host.say("art", "libretro thumbnails ${if (!libretro) "on" else "off"}.") },
                value = if (libretro) "On" else "Off",
                leading = { RowIcon("image") },
                trailing = { Spacer(Modifier.width(10.dp)); SwitchPill(libretro) },
            )
            PageItem(
                "steamgriddb", "3 SteamGridDB",
                onClick = { host.popup(SettingsPopup.Info("art.sgdb")) },
                value = when { "art.key" in busy -> "Checking the key…"; key != null -> "Key saved"; else -> "No key" },
                leading = { RowIcon("image") },
                trailing = chevron,
            )
        }
    }
}

/** The report, and under it Share and Save to Downloads. */
@Composable
private fun ReportPage(scroll: ScrollState, modifier: Modifier) {
    val host = LocalSettingsHost.current
    val style = LocalWiis.current
    val context = LocalContext.current
    val report by host.session.report.collectAsStateWithLifecycle()
    val messages by host.session.messages.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (host.session.report.value == null) {
            host.session.report.value = withContext(Dispatchers.Default) { runCatching { buildReport(context, host.graph) }.getOrElse { "Couldn't make the report: ${it.message}" } }
        }
    }
    val busy by host.session.busy.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth().glassBox(style, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))) {
            Text(
                report ?: "Collecting…",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 1.55.em,
                color = style.glassText,
                modifier = Modifier.fillMaxSize().bottomFade(scroll).verticalScroll(scroll).instantWhenOff(scroll).padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp),
            )
        }
        messages["report"]?.let { Text(it, style = muted(12), modifier = Modifier.padding(horizontal = 4.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallButton("share", "Share", primary = true, handsOff = true, modifier = Modifier.weight(1f), fullWidth = true) { report?.let { host.command(SettingsCommand.Share(it)) } }
            SmallButton("save", "Save to Downloads", modifier = Modifier.weight(1f), fullWidth = true) {
                val text = report ?: return@SmallButton
                // Presses while it is being written are ignored.
                if ("report.save" in busy) return@SmallButton
                host.session.setBusy("report.save", true)
                // On the app's scope: what came of it is said even if the page is left meanwhile.
                val app = context.applicationContext
                host.graph.scope.launch(Dispatchers.IO) {
                    host.say("report", runCatching { "Saved to Downloads as \"${CrashLog.saveToDownloads(app, text)}\"." }.getOrElse { "Couldn't save: ${it.message}" })
                    host.session.setBusy("report.save", false)
                }
            }
        }
    }
}

fun hasPermission(context: android.content.Context, permission: String): Boolean =
    androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** "Connecting to Home-5G…" after Android's sheet, until Android reports that network connected. */
@Composable
fun JoiningLine() {
    val host = LocalSettingsHost.current
    val joining by host.session.joining.collectAsStateWithLifecycle()
    val wifi by host.controls.wifi.collectAsStateWithLifecycle()
    val ssid = joining ?: return
    LaunchedEffect(wifi.connection?.ssid) { if (wifi.connection?.ssid == ssid) host.session.joining.value = null }
    if (wifi.connection?.ssid != ssid) Text("Connecting to $ssid… Android joins once you save it in its sheet.", style = strong(13), modifier = Modifier.padding(4.dp))
}
