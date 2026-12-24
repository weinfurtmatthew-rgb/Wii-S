package app.wiis.launcher.settings.rows

import app.wiis.launcher.settings.instantWhenOff
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.glassBox
import app.wiis.launcher.CrashLog
import app.wiis.launcher.settings.LocalSettingsHost
import app.wiis.launcher.settings.SettingsCommand
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.controls.LocalTouchScreen
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.ScanBlock
import app.wiis.system.controls.WifiNetwork
import app.wiis.system.controls.WifiSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Titles of the level-3 pages, for the breadcrumb. */
val PAGE_TITLES = mapOf(
    "networks" to "Networks",
    "devices" to "Devices",
    "test" to "Test buttons and sticks",
    "events" to "Choose sounds",
    "sources" to "Sources",
    "report" to "Report",
)

/** The menu sounds' names, in SOUND_EVENTS order. */
val EVENT_LABELS = mapOf(
    "move" to "Move",
    "select" to "Select",
    "back" to "Back",
    "tab" to "Switch tab",
    "launch" to "Start game",
    "error" to "Error",
    "bump" to "End of row",
    "whoosh" to "Fly",
    "seat" to "Click",
    "hum" to "Power-on",
)

/**
 * A level-3 page, the same on both screens. [reportScroll] is the report's scroll, which the top
 * screen moves with Up and Down.
 */
@Composable
fun SettingsPage(page: String, modifier: Modifier = Modifier, reportScroll: ScrollState = rememberScrollState()) {
    val scroll = rememberScrollState()
    if (page == "report") { ReportPage(reportScroll, modifier); return }
    if (page == "test") { ControllerTestPage(modifier); return }
    Column(
        modifier.fillMaxSize().bottomFade(scroll).verticalScroll(scroll).instantWhenOff(scroll).padding(top = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (LocalTouchScreen.current) 6.dp else 8.dp),
    ) {
        when (page) {
            "networks" -> NetworksPage()
            "devices" -> DevicesPage()
            "events" -> EventsPage()
            "sources" -> SourcesPage()
        }
    }
}

/** Connected first, then by signal, then by name. */
fun orderNetworks(networks: List<WifiNetwork>): List<WifiNetwork> =
    networks.sortedWith(compareByDescending<WifiNetwork> { it.connected }.thenByDescending { it.bars }.thenBy { it.ssid.lowercase() })

fun securityLabel(s: WifiSecurity): String = when (s) {
    WifiSecurity.Open -> "Open"
    WifiSecurity.Personal, WifiSecurity.Wpa3 -> "Secured"
    WifiSecurity.Enterprise -> "Work or school · set up in Android"
    WifiSecurity.Other -> "Set up in Android"
}

@Composable
private fun NetworksPage() {
    val host = LocalSettingsHost.current
    val style = LocalWiis.current
    val scan by host.controls.wifiScan.collectAsStateWithLifecycle()
    val wifi by host.controls.wifi.collectAsStateWithLifecycle()
    val access by host.controls.access.collectAsStateWithLifecycle()
    val refusals by host.session.nearbyRefusals.collectAsStateWithLifecycle()
    // Both screens compose this page; only the top one scans (Android allows 4 scans per 2 minutes).
    val top = !LocalTouchScreen.current
    LaunchedEffect(access.nearby, top) { if (access.nearby && top) host.controls.scanWifi() }
    val blocked = if (!access.nearby) ScanBlock.NeedsPermission else scan.blocked
    when {
        wifi.enabled == false || blocked == ScanBlock.WifiOff -> ExplainerCard("Wi-Fi is off", "Android turns Wi-Fi on and off. Its panel opens over Wii-S.") {
            SmallButton("wifiPanel", "Wi-Fi on/off…", primary = true) { host.android(AndroidScreen.WifiPanel) }
        }
        blocked == ScanBlock.NeedsPermission -> ExplainerCard(
            "Allow Wii-S to see networks",
            "Android shows Wi-Fi networks only to apps allowed \"Nearby devices\" and \"Location\". Allow asks twice: allow Nearby devices, then Location (choose Precise). Wii-S only lists the networks; nothing leaves the Thor.",
        ) {
            if (refusals >= 2) SmallButton("appSettings", "Open app settings", primary = true) { host.android(AndroidScreen.AppDetails) }
            else SmallButton("allow", "Allow", primary = true) { host.command(SettingsCommand.AskNearby) }
        }
        blocked == ScanBlock.LocationOff -> ExplainerCard("Location is off", "Android lists Wi-Fi networks only while Location is on. Turn it on in Android, or pick a network in Android's Wi-Fi panel.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("location", "Location settings…", primary = true) { host.command(SettingsCommand.OpenLocation) }
                SmallButton("wifiPanel", "Wi-Fi panel…") { host.android(AndroidScreen.WifiPanel) }
            }
        }
        else -> {
            // The page's title already says "Networks": only what is happening shows.
            (if (scan.scanning) "Looking…" else if (blocked == ScanBlock.TooSoon) "Android limits how often; showing the last list" else null)?.let { Text(it, style = muted(12), modifier = Modifier.padding(start = 4.dp, top = 6.dp)) }
            JoiningLine()
            val networks = orderNetworks(scan.networks)
            if (networks.isEmpty()) Text(if (scan.scanning) "Looking for networks…" else "No networks found.", style = muted(13), modifier = Modifier.padding(4.dp))
            networks.forEach { n ->
                val facts = listOfNotNull(if (n.connected) "Connected" else null, securityLabel(n.security), n.band?.label).joinToString(" · ")
                PageItem(
                    n.ssid, n.ssid, facts,
                    onClick = { pickNetwork(host, n) },
                    leading = { SignalBars(n.bars, style.glassText) },
                    // Every row reserves the lock's place, so open networks end where the others do.
                    badge = { if (n.security != WifiSecurity.Open) RowIcon("lock") else Spacer(Modifier.size(20.dp)) },
                )
            }
            Text("Saved and hidden networks are in Android's Wi-Fi panel.", style = muted(12), modifier = Modifier.padding(4.dp))
        }
    }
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
private fun DevicesPage() {
    val host = LocalSettingsHost.current
    val bt by host.controls.bluetooth.collectAsStateWithLifecycle()
    val access by host.controls.access.collectAsStateWithLifecycle()
    val refusals by host.session.nearbyRefusals.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val connectAllowed = access.nearby || bt.paired.isNotEmpty() || hasPermission(context, "android.permission.BLUETOOTH_CONNECT")
    val canSearch = bt.on && (access.nearby || hasPermission(context, "android.permission.BLUETOOTH_SCAN"))
    // Only the top screen searches: only the top screen draws this page now.
    val searches = canSearch && !LocalTouchScreen.current
    DisposableEffect(searches) {
        if (searches) host.controls.startDiscovery()
        onDispose { if (searches) host.controls.stopDiscovery() }
    }
    when {
        !bt.available -> ExplainerCard("No Bluetooth", "This device has no Bluetooth.")
        !bt.on -> ExplainerCard("Bluetooth is off", "Android asks before Bluetooth turns on.") {
            SmallButton("turnOn", "Turn on", primary = true) { host.command(SettingsCommand.TurnOnBluetooth) }
        }
        !connectAllowed -> ExplainerCard(
            "Allow Wii-S to see devices",
            "Android shows Bluetooth devices only to apps allowed \"Nearby devices\".",
        ) {
            if (refusals >= 2) SmallButton("appSettings", "Open app settings", primary = true) { host.android(AndroidScreen.AppDetails) }
            else SmallButton("allow", "Allow", primary = true) { host.command(SettingsCommand.AskNearby) }
        }
        else -> {
            PageHeading("Paired")
            if (bt.paired.isEmpty()) Text("Nothing paired yet.", style = muted(13), modifier = Modifier.padding(4.dp))
            bt.paired.forEach { d ->
                val state = listOfNotNull(kindLabel(d.kind), if (d.connected) "Connected" else null, d.battery?.let { "$it%" }).joinToString(" · ")
                PageItem("paired:${d.address}", d.name, state, onClick = { host.popup(SettingsPopup.Confirm("bluetooth.device:${d.address}")) }, leading = { RowIcon(kindIcon(d.kind)) })
            }
            PageHeading("Found nearby", if (bt.discovering) "Searching…" else null)
            if (bt.found.isEmpty()) Text(if (bt.discovering) "Put the device in pairing mode." else "Nothing found. Y searches again.", style = muted(13), modifier = Modifier.padding(4.dp))
            bt.found.forEach { d ->
                PageItem(
                    "found:${d.address}", d.name,
                    if (d.pairing) "Pairing… confirm in Android's message" else kindLabel(d.kind),
                    onClick = { if (!host.controls.pair(d.address)) host.say("bluetooth", "Couldn't pair with ${d.name}.") },
                    leading = { RowIcon(kindIcon(d.kind)) },
                )
            }
        }
    }
}

@Composable
private fun EventsPage() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val custom by graph.sounds.custom.collectAsStateWithLifecycle()
    val messages by host.session.messages.collectAsStateWithLifecycle()
    messages["sounds"]?.let { Text(it, style = strong(13), modifier = Modifier.padding(4.dp)) }
    SOUND_EVENTS.forEach { event ->
        PageItem(
            event, EVENT_LABELS[event] ?: event,
            custom[event]?.let { "Your file: $it" } ?: "The theme's sound",
            onClick = { graph.sounds.play(event, force = true) },
            leading = { RowIcon("music") },
            trailingWidth = 330.dp,
            trailing = {
                SmallButton("$event:file", "Use my file…") { host.command(SettingsCommand.PickFile("sound:$event")) }
                if (custom.containsKey(event)) SmallButton("$event:theme", "Use the theme's sound") { graph.sounds.clearCustom(event) }
            },
        )
    }
    Text("A plays a sound. Your files (OGG, WAV or MP3, under 5 MB) stay on this Thor.", style = muted(12), modifier = Modifier.padding(4.dp))
}

@Composable
private fun SourcesPage() {
    val host = LocalSettingsHost.current
    val graph = host.graph
    val messages by host.session.messages.collectAsStateWithLifecycle()
    // Read again after every action (each one leaves a message).
    val folder = remember(messages) { graph.artFolder }
    val libretro = remember(messages) { graph.artLibretro }
    val key = remember(messages) { graph.steamGridKey }
    val busy by host.session.busy.collectAsStateWithLifecycle()
    messages["art"]?.let { Text(it, style = strong(13), modifier = Modifier.padding(4.dp)) }
    PageHeading("Tried in this order")
    PageItem(
        "folder", "1. Your art folder", folderNameOf(folder)?.let { "$it · images named like your games" } ?: "None · images named like your games (e.g. ES-DE's downloaded_media)",
        onClick = { host.command(SettingsCommand.PickFolder("art")) },
        leading = { RowIcon("folder") },
        trailingWidth = 240.dp,
        trailing = { if (folder != null) SmallButton("folder:remove", "Remove") { host.popup(SettingsPopup.Confirm("art.removeFolder")) } },
    )
    PageItem(
        "libretro", "2. libretro thumbnails", "Free, no account. Not Switch or Steam",
        onClick = { graph.artLibretro = !libretro; host.say("art", "libretro thumbnails ${if (!libretro) "on" else "off"}.") },
        leading = { RowIcon("image") },
        trailingWidth = 240.dp,
        trailing = { StateText(if (libretro) "On" else "Off") },
    )
    PageItem(
        "steamgriddb", "3. SteamGridDB",
        when { "art.key" in busy -> "Checking the key…"; key != null -> "On · your key is saved"; else -> "Needs your free key · every platform" },
        onClick = { host.askText("art.key", "SteamGridDB API key", masked = true, action = "Save and test") },
        leading = { RowIcon("image") },
        trailingWidth = 240.dp,
        trailing = {
            SmallButton("steamgriddb:get", "Get a key") { host.command(SettingsCommand.OpenUrl("https://www.steamgriddb.com/profile/preferences/api")) }
            if (key != null) SmallButton("steamgriddb:remove", "Remove key") { host.popup(SettingsPopup.Confirm("art.removeKey")) }
        },
    )
    Text("SteamGridDB fills what the others miss. Your key stays on this Thor and only goes to steamgriddb.com.", style = muted(12), modifier = Modifier.padding(4.dp))
}

private fun folderNameOf(uri: android.net.Uri?) = app.wiis.launcher.settings.folderName(uri)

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
    Column(modifier.fillMaxSize().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SmallButton("share", "Share", primary = true) { report?.let { host.command(SettingsCommand.Share(it)) } }
            SmallButton("save", "Save to Downloads") {
                val text = report ?: return@SmallButton
                host.say("report", runCatching { "Saved to Downloads as \"${CrashLog.saveToDownloads(context, text)}\"." }.getOrElse { "Couldn't save: ${it.message}" })
            }
            Box(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(messages["report"] ?: if (LocalTouchScreen.current) "" else "Up and Down scroll the report.", style = muted(12), maxLines = 2)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().glassBox(style, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp))) {
            Text(
                report ?: "Collecting…",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = style.glassText,
                modifier = Modifier.fillMaxSize().bottomFade(scroll).verticalScroll(scroll).instantWhenOff(scroll).padding(14.dp),
            )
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
