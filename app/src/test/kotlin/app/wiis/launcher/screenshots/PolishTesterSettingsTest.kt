package app.wiis.launcher.screenshots

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.launcher.AppGraph
import app.wiis.emulator.art.ArtStatus
import app.wiis.launcher.CompanionStatus
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.Access
import app.wiis.system.controls.BatteryHealth
import app.wiis.system.controls.DeviceInfo
import app.wiis.system.controls.PowerState
import app.wiis.system.controls.PreviewSystemControls
import app.wiis.system.controls.SystemControls
import app.wiis.system.controls.WifiConnection
import app.wiis.system.controls.WifiState
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

/** A widgets folder: [names] are .html files at its top. */
class TesterWidgetsProvider : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val c = MatrixCursor(arrayOf("document_id", "_display_name", "mime_type"))
        if (DocumentsContract.getDocumentId(uri) == "primary:Widgets") names.forEach { c.addRow(arrayOf<Any>("primary:Widgets/$it", it, "text/html")) }
        return c
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    companion object { var names: List<String> = emptyList() }
}

/** Tester, production polish round 1: the Settings checks (17 to 22, 24, 25). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class PolishTesterSettingsTest {
    @get:Rule val compose = createComposeRule()

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(10) }

    private fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage(File(outDir, "tester-$name.png").path)
    }

    private fun open(card: String, row: String, controls: SystemControls = PreviewSystemControls(), dark: Boolean = false, scale: Float = 1f) {
        graph.setAppearance(if (dark) "dark" else "light")
        graph.shared.openSettings(SettingsRoute(card, row))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) {
                    WiisTheme(spec = spec.resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                        CompositionLocalProvider(LocalSystemControls provides controls, LocalSettingsMotion provides MotionLevel.Off) {
                            val r by graph.shared.settings.collectAsState()
                            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun goTo(card: String, row: String) {
        graph.shared.moveSettings { SettingsRoute(card, row) }
        settle()
    }

    private fun count(text: String, substring: Boolean = false) = compose.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun has(text: String) = assertTrue("'$text' is missing", count(text) > 0)
    private fun gone(vararg texts: String) = texts.forEach { assertEquals("'$it' should not show", 0, count(it)) }

    // ---- 17: each row's own drawing --------------------------------------------------------

    @Test fun `17 the four rows draw their own drawing`() {
        val field = Class.forName("app.wiis.launcher.settings.rows.DetailsKt").getDeclaredField("DETAIL_TEXT").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val text = field.get(null) as Map<String, Pair<String?, String>>
        assertEquals("hints", text.getValue("clock").second)
        assertEquals("sounds", text.getValue("sounds").second)
        assertEquals("home", text.getValue("homeapp").second)
        assertEquals("android", text.getValue("android").second)
        for (a in listOf("hints", "sounds", "home", "android", "battery", "battery_idle")) assertTrue(a, a in app.wiis.designsystem.ILLUSTRATIONS)
    }

    // ---- 18: the bolt swaps while the pane is open -------------------------------------------

    @Test fun `18 plugging in and out with the pane open`() {
        val controls = PreviewSystemControls()
        open("thor", "battery", controls)
        assertEquals(0, count("Charging from", substring = true))
        shot("battery-1-idle")
        controls.power.value = controls.power.value.copy(charging = true)
        shot("battery-2-plugged")
        controls.power.value = controls.power.value.copy(charging = false)
        shot("battery-3-unplugged")
        assertEquals(0, count("Charging from", substring = true))
    }

    // ---- 19: every state ----------------------------------------------------------------------

    @Suppress("UNCHECKED_CAST")
    private fun artStatus(s: ArtStatus) {
        val f = graph.art.javaClass.getDeclaredField("_status").apply { isAccessible = true }
        (f.get(graph.art) as MutableStateFlow<ArtStatus>).value = s
        settle()
    }

    @Test fun `19 box art, zero one many running and off`() {
        open("wiis", "art")
        artStatus(ArtStatus(total = 0))
        has("No games yet"); shot("art-zero")
        artStatus(ArtStatus(total = 1, found = 1, checked = 1))
        has("1 of 1"); has("game has art"); shot("art-one")
        artStatus(ArtStatus(total = 22, found = 20))
        has("20 of 22"); has("games have art")
        artStatus(ArtStatus(running = true, checked = 7, total = 22, found = 3))
        has("Fetching…"); has("7 of 22"); shot("art-running")
        artStatus(ArtStatus(running = true, checked = 8, total = 22, found = 3))
        has("8 of 22")
        artStatus(ArtStatus(total = 22, found = 20, lastError = "libretro: timeout"))
        has("Last problem: libretro: timeout")
        graph.artEnabled = false
        artStatus(ArtStatus(total = 22, found = 20))
        has("Off: covers already fetched are hidden too."); has("20 of 22"); shot("art-off")
        gone("Fetch missing art now")
        graph.artEnabled = true
    }

    private fun widgetsFolder(vararg names: String) {
        TesterWidgetsProvider.names = names.toList()
        Robolectric.buildContentProvider(TesterWidgetsProvider::class.java).create("tester.widgets")
        graph.widgetsFolder = DocumentsContract.buildTreeDocumentUri("tester.widgets", "primary:Widgets")
    }

    private fun widgetsState(name: String, names: Array<String>?, scale: Float = 1f, check: () -> Unit) {
        if (names != null) widgetsFolder(*names)
        open("wiis", "widgets", scale = scale)
        repeat(3) { settle() }
        shot("widgets-$name")
        gone("In it", "HTML widgets")
        check()
    }

    @Test fun `19 widgets, no folder`() = widgetsState("none", null) { has("No folder yet") }
    @Test fun `19 widgets, empty folder`() = widgetsState("empty", arrayOf()) { has("No widgets yet"); has("Folder"); gone("Widgets names") }
    @Test fun `19 widgets, one`() = widgetsState("one", arrayOf("clock.html")) { has("1 widget"); has("of your own"); has("clock") }
    private val manyNames = Array(9) { "A rather long widget name number ${it + 1}.html" }
    @Test fun `19 widgets, many long names`() = widgetsState("many", manyNames) { has("9 widgets"); has("of your own") }
    @Test fun `19 widgets, many long names at 2x`() = widgetsState("many-2x", manyNames, scale = 2f) { has("9 widgets") }

    private fun game(i: Int, sys: String = "snes") = Game("content://x/$i", "x", "primary:ROMs/$sys/$i", "Game $i", "Game $i.sfc", sys, 1)
    private val root = "content://x/tree/primary%3AROMs"

    private fun library(games: List<Game>, unreadable: List<String> = emptyList()) {
        graph.prefs.edit(commit = true) { putString(HomeViewModel.KEY_ROOT, root) }
        graph.libraryStore.save(LibrarySnapshot(root, 1L, games, unreadable = unreadable))
    }

    private fun gamesPane(check: () -> Unit, name: String) {
        open("wiis", "games")
        repeat(3) { settle() }
        shot("games-$name")
        gone("Found")
        check()
    }

    @Test fun `19 games, no folder`() = gamesPane({ has("No folder yet") }, "nofolder")
    @Test fun `19 games, not scanned`() {
        graph.prefs.edit(commit = true) { putString(HomeViewModel.KEY_ROOT, root) }
        gamesPane({ has("Not scanned yet"); has("Folder") }, "notscanned")
    }
    @Test fun `19 games, one game on one console`() {
        library(listOf(game(1)))
        gamesPane({ has("1 game"); has("on 1 console") }, "one")
    }
    @Test fun `19 games, unreadable folders`() {
        library((1..22).map { game(it, if (it % 2 == 0) "snes" else "gba") }, unreadable = listOf("ps2", "gc"))
        gamesPane({ has("22 games"); has("on 2 consoles"); assertTrue(count("Couldn't read", substring = true) > 0) }, "unreadable")
    }
    @Test fun `19 games, scanning`() {
        library(listOf(game(1), game(2)))
        open("wiis", "games")
        repeat(3) { settle() }
        compose.onNodeWithText("Look for new games").performClick()
        shot("games-scanning")
        has("Looking…")
        assertEquals("said once", 1, count("Looking", substring = true))
        gone("2 games")
    }

    @Test fun `19 bottom screen, off showing and not showing`() {
        graph.shared.companionAttached(null)
        open("wiis", "bottom")
        has("Not showing"); shot("bottom-notshowing")
        graph.shared.companionAttached(CompanionStatus(1, "window", 0L))
        settle()
        has("Showing"); shot("bottom-showing")
        has("Drawn by"); gone("Now", "Method")
        graph.setBottomShown(false)
        settle()
        has("Off"); shot("bottom-off")
        graph.setBottomShown(true)
    }

    private fun about(name: String, d: DeviceInfo, check: () -> Unit) {
        open("help", "about", PreviewSystemControls(device = d))
        shot("about-$name")
        gone("Device", "Theme")
        assertEquals(0, count("(API", substring = true))
        check()
    }

    @Test fun `19 about, blank maker and blank patch date`() = about("blank", DeviceInfo(android = "13", sdk = 33)) {
        has("on this Thor"); has("Wii-S 0.8.6"); gone("Security patch", "Chip", "Memory"); has("Android")
    }
    @Test fun `19 about, a patch date that is not a date`() = about("badpatch", DeviceInfo(manufacturer = "AYN", model = "Thor", android = "13", securityPatch = "unknown")) {
        has("on AYN Thor"); has("Security patch"); has("unknown")
    }
    @Test fun `19 about, a good patch date`() = about("good", DeviceInfo(manufacturer = "AYN", model = "Thor", android = "13", securityPatch = "2025-09-05", chip = "Snapdragon 8 Gen 2", memoryBytes = 16L shl 30)) {
        has("September 5, 2025")
    }

    @Test fun `21 the About fact names keep every word at 2x`() {
        open("help", "about", scale = 2f)
        val node = compose.onAllNodesWithText("Security patch", useUnmergedTree = true).fetchSemanticsNodes().single()
        val out = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
        val l = out.first()
        val shown = "Security patch".substring(0, l.getLineEnd(l.lineCount - 1, visibleEnd = true))
        assertEquals("Security patch", shown)
    }

    // ---- 20: nothing removed comes back ----------------------------------------------------

    @Test fun `20 and 24 no removed fact or old word on any changed pane`() {
        open("wiis", "theme")
        for ((card, row) in listOf("wiis" to "theme", "wiis" to "clock", "wiis" to "sounds", "wiis" to "art", "wiis" to "widgets", "wiis" to "games", "wiis" to "bottom", "wiis" to "homeapp", "help" to "about", "help" to "android", "thor" to "screen", "thor" to "sound", "thor" to "battery")) {
            goTo(card, row)
            gone("Active theme", "Fonts", "In it", "Found", "Now", "Device", "Method", "Window", "App")
            for (old in listOf("Draft 4", "(API", "HTML widget", "Design Workbench")) assertEquals("$old on $row", 0, count(old, substring = true))
        }
    }

    // ---- 21: long names ---------------------------------------------------------------------

    /** The lead's texts (name and caption) are whole, and the caption is clear of the name. */
    private fun leadWhole(tag: String, value: String, caption: String) {
        val nodes = listOf(value, caption).map { compose.onAllNodesWithText(it, useUnmergedTree = true).fetchSemanticsNodes().first { n -> n.positionInRoot.x > 700f } }
        nodes.forEach { n ->
            val out = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(out)
            assertTrue("cut in $tag: ${n.config[SemanticsProperties.Text]}", !isCut(out.first()) && n.boundsInRoot.height >= n.size.height - 1)
        }
        val (v, c) = nodes.map { it.boundsInRoot }
        assertTrue("$tag overlaps: $v $c", c.top >= v.bottom || c.left >= v.right)
    }

    /** Ellipsised, or drawn past its own box. */
    private fun isCut(l: TextLayoutResult) = (0 until l.lineCount).any { l.isLineEllipsized(it) || l.getLineRight(it) > l.size.width + 3f } ||
        l.getLineEnd(l.lineCount - 1, visibleEnd = true) < l.layoutInput.text.text.trimEnd().length

    private val name60 = "The Extraordinarily Long Theme Name That Never Seems To End!"
    private val ssid60 = "The-Longest-Network-Name-In-The-Whole-Street-And-Then-Some!!"

    private fun importTheme(name: String, extra: String = "") {
        val f = File(ApplicationProvider.getApplicationContext<WiisApplication>().cacheDir, "t.json")
        f.writeText("""{"schema":4,"name":"$name"$extra}""")
        graph.themes.import(Uri.fromFile(f)).getOrThrow()
    }

    private fun longNames(scale: Float, tag: String) {
        assertEquals(60, name60.length)
        assertEquals(60, ssid60.length)
        importTheme(name60)
        val controls = PreviewSystemControls(wifi = WifiState(enabled = true, connection = WifiConnection(ssid60, bars = 4, internet = true, linkMbps = 866, ip = "192.168.1.23")))
        open("wiis", "theme", controls, scale = scale)
        has(name60); has("imported"); shot("longtheme-$tag")
        leadWhole("theme $tag", name60, "imported")
        goTo("thor", "wifi")
        shot("longwifi-$tag")
        leadWhole("wifi $tag", ssid60, "Excellent")
    }

    @Test fun `21 sixty character names at 1x`() = longNames(1f, "1x")
    @Test fun `21 sixty character names at 13x`() = longNames(1.3f, "13x")
    @Test fun `21 sixty character names at 2x`() = longNames(2f, "2x")

    // ---- 25: an old theme file ---------------------------------------------------------------

    @Test fun `25 an imported Draft 4 theme with statColors reads Wii-S`() {
        importTheme("Draft 4", ""","companion":{"statColors":["#2F86F6","#1FA968","#8A5CF6","#F28C28"]}""")
        open("wiis", "theme")
        has("Wii-S"); has("imported")
        assertEquals(0, count("Draft 4", substring = true))
        shot("theme-draft4-imported")
        goTo("wiis", "clock")
        assertEquals(0, count("Draft 4", substring = true))
    }

    // ---- 22: sliders ---------------------------------------------------------------------------

    /** How many times [text] shows in the right-hand pane. */
    private fun inPane(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().count { it.positionInRoot.x > 700f }

    private fun spoken() = compose.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
        .fetchSemanticsNodes().map { it.config[SemanticsProperties.StateDescription] }

    @Test fun `22 pane sliders have no number and the big value follows`() {
        val controls = PreviewSystemControls()
        open("thor", "screen", controls)
        // The big value and the list's short value on the left: no third one beside the slider.
        assertEquals(1, inPane("62%"))
        assertTrue("spoken ${spoken()}", "62%" in spoken())
        controls.setBrightness(0.67f)
        settle()
        assertEquals(1, inPane("67%"))
        assertTrue("67%" in spoken())
        goTo("thor", "sound")
        assertEquals(1, inPane("60%"))
        assertTrue("60%" in spoken())
        shot("sound-slider")
    }

    @Test fun `23 right and left step five percent from the focused slider`() {
        val controls = PreviewSystemControls()
        open("thor", "screen", controls)
        compose.press(Key.DirectionRight)
        println("FOCUS right from the Screen row: " + compose.focusedText())
        if ("Auto-brightness" in compose.focusedText()) compose.press(Key.DirectionUp)
        assertTrue("on the slider: ${compose.focusedText()}", "Brightness" in compose.focusedText())
        compose.press(Key.DirectionRight)
        assertEquals(0.65f, controls.screen.value.brightness, 0.001f)
        assertEquals(1, inPane("65%"))
        compose.press(Key.DirectionLeft)
        assertEquals(0.60f, controls.screen.value.brightness, 0.001f)
        compose.press(Key.DirectionDown)
        assertTrue("below: ${compose.focusedText()}", "Auto-brightness" in compose.focusedText())
        compose.press(Key.DirectionUp)
        assertTrue("Brightness" in compose.focusedText())
        compose.press(Key.ButtonB)
        assertTrue("back in the list: ${compose.focusedText()}", "Screen" in compose.focusedText())
    }
}
