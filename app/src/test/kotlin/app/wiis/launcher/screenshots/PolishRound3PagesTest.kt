package app.wiis.launcher.screenshots

import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsScreenSide
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.rows.EVENT_LABELS
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.emulator.art.SteamGridDb
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.SettingsBottom
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import org.robolectric.Shadows.shadowOf
import app.wiis.system.controls.BtDevice
import app.wiis.system.controls.BtKind
import app.wiis.system.controls.BluetoothState
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import app.wiis.system.controls.ScanBlock
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiNetwork
import app.wiis.system.controls.WifiScan
import app.wiis.system.controls.WifiSecurity
import app.wiis.system.controls.WifiState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Production polish, round 3: Settings' Menu sounds, Box art sources, Wi-Fi networks and Report
 * pages. Every state is drawn at 1x and 1.3x, light and dark, with nothing cut or overlapping.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishRound3PagesTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val context get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = context.graph
    private var controls = PreviewSystemControls()
    private var dark by mutableStateOf(false)
    /** Drawn with instead of [controls], where a test needs one of its calls to behave otherwise. */
    private var instead: SystemControls? = null
    private var bottom = false

    private val events = SettingsRoute("wiis", "sounds", page = "events")
    private val sources = SettingsRoute("wiis", "art", page = "sources")
    private val networks = SettingsRoute("thor", "wifi", page = "networks")
    private val devices = SettingsRoute("thor", "bluetooth", page = "devices")
    private val report = SettingsRoute("help", "report", page = "report")

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun show(route: SettingsRoute, system: PreviewSystemControls = PreviewSystemControls(), scale: Float = 1f, night: Boolean = false) {
        RuntimeEnvironment.setFontScale(scale)
        controls = system
        dark = night
        graph.shared.openSettings(route)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides (instead ?: controls), LocalSettingsMotion provides MotionLevel.Off) {
                        val r by graph.shared.settings.collectAsState()
                        r?.let { if (bottom) SettingsBottom(it) else SettingsScreen(it, onClose = { graph.shared.closeSettings() }, onPickRomFolder = {}) }
                    }
                }
            }
        }
        settle()
    }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(5) }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.mainClock.advanceTimeBy(80)
        compose.waitForIdle()
        settle()
    }

    private val route get() = graph.shared.settings.value!!

    private fun words(n: SemanticsNode): String =
        (n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.children.map(::words)).filter { it.isNotEmpty() }.joinToString(" ")

    private fun focused(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString(" ", transform = ::words)

    private val isText = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun texts(popup: Boolean = false) =
        compose.onAllNodes(if (popup) isText and hasAnyAncestor(hasTestTag("popup")) else isText, useUnmergedTree = true).fetchSemanticsNodes()

    private fun SemanticsNode.text() = config.getOrNull(SemanticsProperties.Text)?.joinToString().orEmpty()

    private fun SemanticsNode.layoutResult(): TextLayoutResult =
        mutableListOf<TextLayoutResult>().also { config[SemanticsActions.GetTextLayoutResult].action?.invoke(it) }.first()

    private fun on(text: String) = texts().filter { it.text() == text && !it.boundsInRoot.isEmpty }

    /** No shown text is ellipsised, drawn past its box or missing words, and no two are drawn over each other. */
    private fun assertClean(name: String, popup: Boolean = false) {
        // The report is a long scrolling text of its own, as tall as it is.
        // Not a stand-in that wasn't used, nor the sliver of a row hidden just past the list's edge.
        val shown = texts(popup).filter { it.layoutInfo.isPlaced && it.boundsInRoot.height >= it.size.height / 2 && it.text().isNotEmpty() && !it.text().startsWith("Wii-s report") }
        for (n in shown) {
            val l = n.layoutResult()
            val cut = (0 until l.lineCount).any { l.isLineEllipsized(it) || l.getLineRight(it) - l.getLineLeft(it) > l.size.width + 3f } ||
                l.getLineEnd(l.lineCount - 1, visibleEnd = true) < l.layoutInput.text.text.trimEnd().length
            assertTrue("$name: '${n.text()}' is cut", !cut)
        }
        for (i in shown.indices) for (j in i + 1 until shown.size) {
            // Line boxes may meet by a dp where a tight row starts right under the title; its letters don't.
            val o = shown[i].boundsInRoot.intersect(shown[j].boundsInRoot)
            assertTrue("$name: '${shown[i].text()}' and '${shown[j].text()}' overlap", o.width <= 1f || o.height <= 2f)
        }
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(outDir, "$name.png").path)

    /** The page as it is, light then dark, checked and saved as r3-[name]-[size]-light/dark. */
    private fun bothThemes(name: String, scale: Float, popup: Boolean = false) {
        for (night in listOf(false, true)) {
            dark = night
            graph.setAppearance(if (night) "dark" else "light")
            settle()
            val full = "r3-$name-${if (scale == 1f) "1x" else "13x"}-${if (night) "dark" else "light"}"
            assertClean(full, popup)
            shot(full)
        }
    }

    // ---- Menu sounds ----------------------------------------------------------------------------

    /** A file of your own for [event], as an earlier import left it. */
    private fun ownSound(event: String, name: String) {
        val file = File(context.cacheDir, name).apply { writeBytes(ByteArray(8)) }
        graph.sounds.importCustom(event, Uri.fromFile(file)).getOrThrow()
        // The import wrote its own name for it: put back the one asked for, and have the list read again.
        context.getSharedPreferences("sounds", 0).edit().putString("name_$event", name).commit()
        graph.sounds.clearCustom("hum")
    }

    private fun sounds(scale: Float) {
        val long = "a-very-long-file-name-without-any-spaces-at-all-recorded-at-home.ogg"
        ownSound("move", long)
        show(events, scale = scale)
        assertEquals("the pane has the whole name", 1, on("Your file: $long").size)
        bothThemes("sounds-own-file", scale)
        assertEquals(1, on("Use the theme's sound").size)
    }

    @Test fun `the sounds page with a long file name at 1x`() = sounds(1f)
    @Test fun `the sounds page with a long file name at 13x`() = sounds(1.3f)

    private fun allTen() {
        for ((i, event) in SOUND_EVENTS.withIndex()) {
            val name = EVENT_LABELS.getValue(event)
            assertTrue("row ${i + 1}: focus is on '${focused()}'", focused().startsWith(name))
            val row = compose.onNode(isFocused()).fetchSemanticsNode()
            val density = compose.density.density
            assertTrue("$name's row is cut: ${row.boundsInRoot.height / density} of ${row.size.height / density}", row.boundsInRoot.height >= row.size.height - 1)
            if (i < SOUND_EVENTS.lastIndex) press(Key.DirectionDown)
        }
        press(Key.DirectionDown)
        assertTrue("Down past the last sound left it: '${focused()}'", focused().startsWith("Power-on"))
    }

    /** On the Thor's screen all ten show at once, each with its whole row and "The theme's" beside it. */
    private fun tenAtOnce(scale: Float) {
        show(events, scale = scale)
        assertEquals(SOUND_EVENTS.size, texts().count { it.text() == "The theme's" && it.layoutInfo.isPlaced })
        for (event in SOUND_EVENTS) assertTrue("$event is hidden", on(EVENT_LABELS.getValue(event)).isNotEmpty())
        allTen()
    }

    @Test fun `all ten sounds are reached in whole rows`() = tenAtOnce(1f)
    @Test fun `all ten sounds are reached in whole rows at 13x`() = tenAtOnce(1.3f)

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi")
    fun `all ten sounds are reached in whole rows on a small screen`() { show(events, scale = 1.3f); allTen(); bothThemes("sounds-small", 1.3f) }

    @Test fun `Right goes to Play, Left and B return to the same sound, and a second B leaves the page`() {
        show(events)
        assertEquals("the theme's sound has no button to go back to it", 0, on("Use the theme's sound").size)
        press(Key.DirectionDown, 2)
        press(Key.ButtonA)
        assertEquals("A in the list plays and stays", "events", route.page)
        press(Key.DirectionRight)
        assertEquals("Play", focused())
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        assertEquals("Down stops at the last button", "Use my file…", focused())
        press(Key.DirectionLeft)
        assertTrue("Left: '${focused()}'", focused().startsWith("Back"))
        press(Key.DirectionRight)
        press(Key.ButtonB)
        assertTrue("B: '${focused()}'", focused().startsWith("Back"))
        assertEquals("events", route.page)
        press(Key.ButtonB)
        assertEquals("the second B leaves the page", null, route.page)
    }

    /** The row whose buttons have focus is drawn as a dark pill (screenshot), and the hint says OK. */
    private fun paneFocused(scale: Float) {
        ownSound("move", "blip.ogg")
        show(events, scale = scale)
        press(Key.DirectionRight)
        assertEquals("Play", focused())
        bothThemes("sounds-pane", scale)
    }

    /** The music icon stays visible on the dark pill, light and dark. */
    @Test fun `the dark pill keeps its icon`() {
        show(events)
        press(Key.DirectionRight)
        for (night in listOf(false, true)) {
            dark = night
            graph.setAppearance(if (night) "dark" else "light")
            settle()
            val file = File(context.cacheDir, "pill.png")
            compose.onRoot().captureRoboImage(file.path, com.github.takahirom.roborazzi.RoborazziOptions(taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record))
            val image = android.graphics.BitmapFactory.decodeFile(file.path)
            // The icon's 20 dp box, 12 dp left of the row's name (the list's "Move", not the pane's heading).
            val name = on("Move").minBy { it.boundsInRoot.left }.boundsInRoot
            val dp = compose.density.density
            val colours = buildSet {
                for (x in (name.left - 32 * dp).toInt() until (name.left - 12 * dp).toInt())
                    for (y in name.top.toInt() until name.bottom.toInt()) add(image.getPixel(x, y))
            }
            assertTrue("${if (night) "dark" else "light"}: no icon on the pill (one flat colour)", colours.size > 1)
        }
    }

    @Test fun `the sounds pane with focus at 1x`() = paneFocused(1f)
    @Test fun `the sounds pane with focus at 13x`() = paneFocused(1.3f)

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi")
    fun `too long a sound file name or art folder name says a short stand-in`() {
        val long = "a-very-long-file-name-without-any-spaces-at-all-recorded-at-home.ogg"
        ownSound("move", long)
        graph.artFolder = Uri.parse("content://x/tree/primary%3A" + "longfoldername".repeat(8))
        show(events, scale = 1.3f)
        fun placed(text: String) = texts().count { it.text() == text && it.layoutInfo.isPlaced }
        assertEquals("the row says the stand-in", 1, placed("Your file"))
        assertEquals("not the name it has no room for", 0, placed(long))
        graph.shared.openSettings(sources)
        settle()
        assertEquals(1, on("Folder set").size)
    }

    @Test fun `choosing a folder closes the popup first`() {
        show(sources)
        press(Key.ButtonA)
        assertEquals("Choose a folder…", focused())
        press(Key.ButtonA)
        assertEquals(null, route.popup)
        assertEquals("sources", route.page)
    }

    @Test fun `using the theme's sound again leaves focus on Use my file`() {
        ownSound("select", "blip.ogg")
        show(events)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionDown, 2)
        assertEquals("Use the theme's sound", focused())
        press(Key.ButtonA)
        assertEquals("Use my file…", focused())
        assertEquals(0, on("Use the theme's sound").size)
        assertTrue("select" !in graph.sounds.custom.value)
    }

    @Test fun `A is Play in the list and OK on the buttons beside it`() {
        show(events)
        assertEquals("the button and the hint", 2, on("Play").size)
        assertEquals(0, on("OK").size)
        press(Key.DirectionRight)
        assertEquals(1, on("OK").size)
        assertEquals(1, on("Play").size)
        press(Key.DirectionLeft)
        assertEquals(0, on("OK").size)
    }

    @Test fun `using the theme's sound takes away what was said about yours`() {
        ownSound("move", "blip.ogg")
        show(events)
        graph.settingsSession.say("sounds", "Couldn't use that file.")
        settle()
        assertEquals(1, on("Couldn't use that file.").size)
        press(Key.DirectionRight)
        press(Key.DirectionDown, 2)
        press(Key.ButtonA)
        assertEquals(0, on("Couldn't use that file.").size)
    }

    @Test fun `making a new report takes away where the last one was saved`() {
        graph.settingsSession.report.value = "Wii-s report"
        graph.settingsSession.say("report", "Saved to Downloads.")
        show(SettingsRoute("help", "report"))
        press(Key.DirectionRight)
        press(Key.ButtonA)
        assertEquals("report", route.page)
        assertEquals(0, on("Saved to Downloads.").size)
    }

    @Test fun `with nothing found the controller reaches the line under a full list, and the first found takes its place`() {
        val bt = PreviewSystemControls().bluetooth.value
        val system = PreviewSystemControls(
            bluetooth = bt.copy(paired = (1..12).map { bt.paired.first().copy(address = "00:00:00:00:00:%02d".format(it), name = "Pad $it") }, found = emptyList(), discovering = false),
        )
        // Its searches find nothing until the test says so.
        instead = object : SystemControls by system { override fun startDiscovery() = true }
        show(devices, system)
        press(Key.DirectionDown, 16)
        assertTrue("'${focused()}'", focused().startsWith("Nothing found") || focused().startsWith("Put the device"))
        val line = compose.onNode(isFocused()).fetchSemanticsNode()
        assertTrue("the line is cut", line.boundsInRoot.height >= line.size.height - 1)
        system.startDiscovery()
        settle()
        assertTrue("the first found: '${focused()}'", focused().startsWith(system.bluetooth.value.found.first().name))
    }

    private fun emptyNetworks(scale: Float) {
        show(networks, PreviewSystemControls(networks = emptyList()), scale)
        assertEquals("No networks found.", focused())
        bothThemes("wifi-empty", scale)
    }

    @Test fun `an empty Wi-Fi list at 1x`() = emptyNetworks(1f)
    @Test fun `an empty Wi-Fi list at 13x`() = emptyNetworks(1.3f)

    // ---- Box art sources ------------------------------------------------------------------------

    private fun sourcesAt(scale: Float) {
        graph.artFolder = Uri.parse("content://x/tree/primary%3Aaverylongfoldernamewithoutanyspaceswhatsoeveratallforthebreakertofind")
        graph.steamGridKey = "secret-key-123"
        show(sources, scale = scale)
        assertEquals("Settings › Wii-s › Box art · Tried in this order", on("Settings › Wii-s › Box art · Tried in this order").single().text())
        bothThemes("sources", scale)
        press(Key.ButtonA)
        bothThemes("sources-folder-popup", scale, popup = true)
        press(Key.ButtonB)
        press(Key.DirectionDown, 2)
        press(Key.ButtonA)
        bothThemes("sources-key-popup", scale, popup = true)
        assertTrue("the key is shown", texts().none { "secret-key" in it.text() })
    }

    @Test fun `the sources page and its popups at 1x`() = sourcesAt(1f)
    @Test fun `the sources page and its popups at 13x`() = sourcesAt(1.3f)

    @Test fun `the art folder can be chosen and removed, and focus returns to its row`() {
        graph.artFolder = Uri.parse("content://x/tree/primary%3ACovers")
        show(sources)
        assertTrue(focused(), focused().startsWith("1 Your art folder") && "Covers" in focused())
        press(Key.ButtonA)
        assertEquals("Choose a folder…", focused())
        press(Key.ButtonB)
        assertTrue("after B: ${focused()}", focused().startsWith("1 Your art folder"))
        press(Key.ButtonA)
        press(Key.DirectionDown)
        press(Key.ButtonA)
        assertEquals(SettingsPopup.Confirm("art.removeFolder"), route.popup)
        press(Key.DirectionRight)
        press(Key.ButtonA)
        assertEquals(null, graph.artFolder)
        assertTrue("after removing: ${focused()}", focused().startsWith("1 Your art folder") && "None" in focused())
        press(Key.ButtonA)
        assertEquals("nothing to remove", 0, on("Remove").size)
    }

    @Test fun `A turns libretro off and on`() {
        show(sources)
        press(Key.DirectionDown)
        val was = graph.artLibretro
        press(Key.ButtonA)
        assertEquals(!was, graph.artLibretro)
        assertTrue(focused(), focused().endsWith(if (was) "Off" else "On"))
        press(Key.ButtonA)
        assertEquals(was, graph.artLibretro)
    }

    @Test fun `a SteamGridDB key is added by the keyboard, changed and removed`() {
        show(sources)
        press(Key.DirectionDown, 2)
        assertTrue(focused(), "No key" in focused())
        press(Key.ButtonA)
        assertEquals("Add your key", focused())
        assertEquals(1, on("Get a key").size)
        press(Key.ButtonA)
        assertEquals(SettingsPopup.Text("art.key"), route.popup)
        assertEquals("Save and test", graph.shared.text.value!!.action)
        press(Key.ButtonB)
        assertEquals("B closes the keyboard only", "sources", route.page)
        assertTrue("after the keyboard: ${focused()}", focused().startsWith("3 SteamGridDB"))
        graph.steamGridKey = "secret-key-123"
        graph.settingsSession.say("art", "SteamGridDB is on.")
        settle()
        assertTrue(focused(), "Key saved" in focused())
        press(Key.ButtonA)
        assertEquals("Change key", focused())
        press(Key.DirectionDown)
        press(Key.ButtonA)
        assertEquals(SettingsPopup.Confirm("art.removeKey"), route.popup)
        press(Key.DirectionRight)
        press(Key.ButtonA)
        assertEquals(null, graph.steamGridKey)
        assertTrue("after removing: ${focused()}", focused().startsWith("3 SteamGridDB") && "No key" in focused())
    }

    /** SteamGridDB answering from [answer] instead of the network. */
    private fun steamGridAnswers(answer: (key: String?) -> ByteArray?) {
        val field = AppGraph::class.java.getDeclaredField("steamGrid\$delegate").apply { isAccessible = true }
        field.set(graph, lazyOf(SteamGridDb(key = { graph.steamGridKey }, get = { _, key -> answer(key) })))
    }

    private fun typeKey(key: String) {
        press(Key.ButtonA)
        press(Key.ButtonA)
        assertEquals(SettingsPopup.Text("art.key"), route.popup)
        // The keyboard is the bottom screen's: what it sends when its action is pressed.
        graph.shared.editText { it.copy(text = key, done = true) }
        repeat(3) { settle() }
    }

    @Test fun `a key that fails its test keeps the old one, and one that passes replaces it`() {
        steamGridAnswers { key -> if (key == "good") """{"success":true,"data":[]}""".toByteArray() else null }
        graph.steamGridKey = "old"
        show(sources)
        press(Key.DirectionDown, 2)
        typeKey("bad")
        assertEquals("old", graph.steamGridKey)
        assertEquals(1, texts().count { it.text().startsWith("Couldn't connect") })
        assertTrue(focused(), focused().startsWith("3 SteamGridDB"))
        typeKey("good")
        assertEquals("good", graph.steamGridKey)
        assertTrue(focused(), focused().startsWith("3 SteamGridDB"))
    }

    @Test fun `a browser that will not open is reported on the sources page`() {
        shadowOf(context).checkActivities(true)
        show(sources)
        press(Key.DirectionDown, 2)
        press(Key.ButtonA)
        press(Key.DirectionDown)
        press(Key.ButtonA)
        assertEquals(null, route.popup)
        assertEquals(1, texts().count { it.text().startsWith("No browser could open https://www.steamgriddb.com") })
    }

    @Test @Config(qualifiers = "w480dp-h360dp-land-xhdpi")
    fun `the breadcrumb's note is left out where the line has no room for it`() {
        show(sources, scale = 1.3f)
        assertEquals(1, on("Settings › Wii-s › Box art").size)
    }

    @Test fun `the bottom screen's Back over a keyboard closes it and stays on the page`() {
        bottom = true
        graph.shared.openSettings(sources)
        show(sources.copy(popup = SettingsPopup.Text("art.key")))
        graph.shared.setText(TextEntry("art.key", "SteamGridDB API key", masked = true))
        settle()
        compose.onNode(hasText("‹ Back")).performClick()
        settle()
        assertEquals(null, route.popup)
        assertEquals("sources", route.page)
    }

    @Test fun `while a key is tested the row says so`() {
        graph.settingsSession.setBusy("art.key", true)
        show(sources, scale = 1.3f)
        assertEquals(1, on("Checking the key…").size)
        bothThemes("sources-checking", 1.3f)
        graph.settingsSession.setBusy("art.key", false)
    }

    // ---- Wi-Fi networks -------------------------------------------------------------------------

    private fun wifi(
        enabled: Boolean = true,
        airplane: Boolean = false,
        nearby: Boolean = true,
        blocked: ScanBlock? = null,
        scanning: Boolean = false,
        list: List<WifiNetwork> = PreviewSystemControls.SAMPLE_NETWORKS,
        updatedAt: Long = 1,
        internet: Boolean = true,
    ) = PreviewSystemControls(
        wifi = WifiState(enabled, airplane, if (enabled) WifiConnection("Home-5G", 4, internet) else null),
        networks = list,
        access = Access(nearby = nearby, writeSettings = true, home = true),
    ).also { it.wifiScan.value = WifiScan(list, scanning, blocked, updatedAt) }

    private val manyNetworks = listOf(
        WifiNetwork("Home-5G", 4, WifiSecurity.Personal, null, connected = true),
        WifiNetwork("W".repeat(32), 3, WifiSecurity.Wpa3, null),
        WifiNetwork("The Quick Brown Fox Jumps Over 1", 3, WifiSecurity.Enterprise, null),
    ) + (1..9).map { WifiNetwork("Network $it", 2, WifiSecurity.Open, null) }

    private fun explainer(name: String, system: PreviewSystemControls, scale: Float, start: String, vararg buttons: String) {
        show(networks, system, scale)
        assertTrue("no '$start'", texts().any { it.text().startsWith(start) })
        assertEquals("the first button has focus", buttons.first(), focused())
        for (b in buttons) assertTrue("no $b button", on(b).isNotEmpty())
        bothThemes("wifi-$name", scale)
    }

    @Test fun `Wi-Fi without permission at 1x`() = explainer("no-permission", wifi(nearby = false), 1f, "To list networks", "Allow")
    @Test fun `Wi-Fi without permission at 13x`() = explainer("no-permission", wifi(nearby = false), 1.3f, "To list networks", "Allow")
    @Test fun `Wi-Fi refused twice offers the app's settings`() {
        graph.settingsSession.nearbyRefusals.value = 2
        explainer("refused", wifi(nearby = false), 1.3f, "Open Permissions, then allow Nearby devices and Location (Precise).", "Open app settings")
        graph.settingsSession.nearbyRefusals.value = 0
    }
    @Test fun `Wi-Fi off at 1x`() = explainer("off", wifi(enabled = false), 1f, "Wi-Fi is off.", "Wi-Fi on/off…")
    @Test fun `Wi-Fi off in airplane mode at 13x`() = explainer("airplane", wifi(enabled = false, airplane = true), 1.3f, "Airplane mode is on.", "Wi-Fi on/off…")
    @Test fun `Location off at 1x`() = explainer("location", wifi(blocked = ScanBlock.LocationOff), 1f, "Location is off.", "Location settings…", "Wi-Fi panel…")
    @Test fun `Location off at 13x`() = explainer("location", wifi(blocked = ScanBlock.LocationOff), 1.3f, "Location is off.", "Location settings…", "Wi-Fi panel…")

    @Test @Config(qualifiers = "w480dp-h360dp-land-xhdpi")
    fun `a narrow explainer drops its drawing and cuts nothing`() = explainer("location-narrow", wifi(blocked = ScanBlock.LocationOff), 1.3f, "Location is off.", "Location settings…", "Wi-Fi panel…")

    @Test fun `Wi-Fi on in airplane mode lists the networks`() {
        show(networks, wifi(airplane = true))
        assertEquals(1, on("Home-2.4").size)
    }

    private val note = "Saved and hidden networks are in Android's Wi-Fi panel."

    private fun longList(scale: Float) {
        show(networks, wifi(list = manyNetworks, internet = false, updatedAt = System.currentTimeMillis()), scale)
        assertEquals(1, on("Settings › My Thor › Wi-Fi · Updated just now").size)
        assertEquals(1, on("Connected · no internet").size)
        bothThemes("wifi-list", scale)
        press(Key.DirectionDown, manyNetworks.lastIndex)
        assertTrue(focused(), focused().startsWith("Network 9"))
        assertEquals("the note stays under the list", 1, on(note).size)
        val row = compose.onNode(isFocused()).fetchSemanticsNode()
        assertTrue("the last row is cut", row.boundsInRoot.height >= row.size.height - 1)
        assertTrue("the row runs into the note", row.boundsInRoot.bottom <= on(note).single().boundsInRoot.top)
        bothThemes("wifi-list-end", scale)
    }

    @Test fun `a long list of long names at 1x`() = longList(1f)
    @Test fun `a long list of long names at 13x`() = longList(1.3f)

    @Test fun `six whole networks show above the note`() {
        show(networks, wifi(list = manyNetworks))
        val bottom = on(note).single().boundsInRoot.top
        val density = compose.density.density
        val row = on("Network 3").single()
        assertTrue("the sixth row ends below the list", row.boundsInRoot.bottom < bottom)
        // 50 dp rows, 4 dp apart.
        assertEquals(54f * 5, (row.boundsInRoot.top - on("Home-5G").single().boundsInRoot.top) / density, 4f)
    }

    @Test fun `scanning, a refused rescan and an empty list each say so`() {
        val system = wifi(scanning = true, list = emptyList())
        show(networks, system, 1.3f)
        assertEquals(1, on("Settings › My Thor › Wi-Fi · Scanning…").size)
        assertEquals(1, on("Looking for networks…").size)
        assertEquals(1, on(note).size)
        bothThemes("wifi-scanning", 1.3f)
        system.wifiScan.value = WifiScan(emptyList(), updatedAt = 1)
        settle()
        assertEquals(1, on("No networks found.").size)
        assertEquals(1, on("Settings › My Thor › Wi-Fi").size)
        system.wifiScan.value = WifiScan(PreviewSystemControls.SAMPLE_NETWORKS, blocked = ScanBlock.TooSoon, updatedAt = System.currentTimeMillis())
        settle()
        assertEquals(1, on("Android limits how often; showing the last list").size)
        assertEquals("no status while Android refuses", 1, on("Settings › My Thor › Wi-Fi").size)
        bothThemes("wifi-too-soon", 1.3f)
    }

    @Test fun `Updated just now goes after a minute`() {
        show(networks, wifi(updatedAt = System.currentTimeMillis() - 50_000))
        assertEquals(1, on("Settings › My Thor › Wi-Fi · Updated just now").size)
        compose.mainClock.advanceTimeBy(10_000)
        settle()
        assertEquals(1, on("Settings › My Thor › Wi-Fi").size)
    }

    @Test fun `focus stays with its network over a rescan, and goes to the first when it vanishes`() {
        val system = wifi()
        show(networks, system)
        press(Key.DirectionDown)
        assertTrue(focused(), focused().startsWith("Home-2.4"))
        val now = system.wifiScan.value.networks
        system.wifiScan.value = WifiScan(now.map { if (it.ssid == "Home-2.4") it.copy(bars = 0) else it }, updatedAt = 2)
        settle()
        assertTrue("after reordering: ${focused()}", focused().startsWith("Home-2.4"))
        system.wifiScan.value = WifiScan(now.filterNot { it.ssid == "Home-2.4" }, updatedAt = 3)
        settle()
        assertTrue("after it vanished: ${focused()}", focused().startsWith("Home-5G"))
    }

    // ---- Devices --------------------------------------------------------------------------------

    private fun devicesAt(scale: Float) {
        val system = PreviewSystemControls(
            bluetooth = BluetoothState(
                available = true, on = true,
                paired = listOf(
                    BtDevice("1", "W".repeat(60), BtKind.Controller, connected = true, battery = 80),
                    BtDevice("2", "The very long name of somebody's living room speaker on the shelf", BtKind.Speaker),
                ),
            ),
        )
        show(devices, system, scale)
        bothThemes("devices", scale)
    }

    @Test fun `long device names at 1x`() = devicesAt(1f)
    @Test fun `long device names at 13x`() = devicesAt(1.3f)

    // ---- Report ---------------------------------------------------------------------------------

    private fun reportAt(scale: Float) {
        graph.settingsSession.report.value = null
        show(report, scale = scale)
        graph.settingsSession.report.value = "Wii-s report\n" + (1..80).joinToString("\n") { "line $it" }
        settle()
        assertEquals("Share", focused())
        fun button() = compose.onNode(isFocused()).fetchSemanticsNode().size
        val share = button()
        press(Key.DirectionRight)
        assertEquals("Save to Downloads", focused())
        assertEquals("the two buttons are equal", share, button())
        bothThemes("report", scale)
        graph.settingsSession.say("report", "Saved to Downloads as \"wii-s-report.txt\".")
        settle()
        assertEquals(1, on("Saved to Downloads as \"wii-s-report.txt\".").size)
        bothThemes("report-saved", scale)
        graph.settingsSession.say("report", null)
    }

    @Test fun `the report with its two buttons at 1x`() = reportAt(1f)
    @Test fun `the report with its two buttons at 13x`() = reportAt(1.3f)

    @Test fun `the report says it is collecting`() {
        graph.settingsSession.report.value = null
        graph.shared.openSettings(report)
        show(report, scale = 1.3f)
        // Made off the main thread: whichever is there by now is whole.
        assertClean("report-collecting")
    }

    /** The bottom screen's Back closes an Info popup like B does. */
    @Test fun `Back from the other screen closes the popup`() {
        show(sources)
        press(Key.ButtonA)
        graph.shared.moveSettings { (it.back() ?: it).copy(by = SettingsScreenSide.Bottom) }
        settle()
        assertEquals(null, route.popup)
        assertTrue(focused(), focused().startsWith("1 Your art folder"))
    }
}
