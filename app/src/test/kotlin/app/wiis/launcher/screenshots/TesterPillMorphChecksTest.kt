package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HomeViewModel
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.test.SemanticsMatcher
import androidx.collection.IntObjectMap
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsBottom
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.settings.quick.QuickPage
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The 0.9.1 acceptance checks the other tests leave open: B twice, a 24-hour clock, the bottom screen's
 * own buttons, popups closed from below, and both ends of each handover. The top screen is the left
 * 833 dp; the bottom screen, when asked for, sits to its right. Images: settings-motion-8*.png.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TesterPillMorphChecksTest {
    private companion object { const val BOTH = "w1371dp-h468dp-land-xhdpi" }

    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val launched = mutableListOf<String>()
    private var asked by mutableStateOf<HeroFocus?>(null)
    private val games = (1..6).map { Game("sample:gba/$it", "sample", "$it", "Game $it", "$it.rom", "gba", 1) }

    @After fun reset() { RuntimeEnvironment.setFontScale(1f); graph.shared.closeSettings(); graph.themes.setLook { it.copy(showDate = false) } }

    private fun home(
        level: MotionLevel = MotionLevel.Normal,
        dark: Boolean = false,
        open: SettingsRoute? = null,
        scale: Float = 1f,
        date: Boolean = false,
        rtl: Boolean = false,
        bottom: Boolean = false,
        settle: Int = 2_000,
        theme: (ThemeSpec) -> ThemeSpec = { it },
    ) {
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance(if (dark) "dark" else "light")
        graph.themes.setLook { it.copy(showDate = date) }
        graph.shared.closeSettings()
        open?.let { graph.shared.openSettings(it) }
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)
            override fun launchGame(game: Game) { launched += game.title }
            override fun focusApplied() { asked = null }
        }
        compose.mainClock.autoAdvance = false
        asked = HeroFocus(HomeViewModel.KEY_HERO, 1L)
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = theme(spec.resolve(dark)), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(
                        LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides level,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        val r by graph.shared.settings.collectAsState()
                        val state = HomeUiState(
                            section = Section.Games, library = LibraryStatus.Ready, hero = games[0], pinned = games.drop(1),
                            systems = listOf(SystemEntry("gba", "Game Boy Advance", 6)),
                        ).copy(settings = r, heroFocus = asked)
                        Row {
                            Box(Modifier.width(833.dp).height(468.dp)) {
                                HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                                    SettingsScreen(route, onClose = close, onPickRomFolder = {})
                                }
                            }
                            if (bottom) Box(Modifier.width(538.dp).height(468.dp)) {
                                val route = r
                                if (route != null) SettingsBottom(route) else QuickPage()
                            }
                        }
                    }
                }
            }
        }
        advance(settle)
    }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 16); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
        Thread.sleep(20)
    }

    private fun shot(name: String): Bitmap {
        val f = File(outDir, "settings-motion-8-$name.png")
        compose.onRoot().captureRoboImage(f.path)
        return BitmapFactory.decodeFile(f.path)
    }

    private fun press(key: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(key) } else at[0].performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun tapPill() { compose.onNodeWithContentDescription("Quick settings").performClick(); compose.waitForIdle() }
    private fun start() { compose.onRoot().performKeyInput { pressKey(Key.ButtonStart) }; compose.waitForIdle() }
    private fun click(text: String) { compose.onAllNodesWithText(text)[0].performClick(); compose.waitForIdle() }

    private fun words(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "") +
        (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "") + n.children.joinToString(" ") { words(it) }

    private fun focused(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString(" | ") { "'${words(it)}' at ${it.boundsInRoot}" }
    private fun pillNodes() = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes()

    /** How many of the texts showing [text] Android's accessibility would hand a screen reader (Compose's own rule). */
    private fun read(text: String): Int {
        val ids = compose.onAllNodes(SemanticsMatcher("all") { true }, useUnmergedTree = false).fetchSemanticsNodes()
            .filter { n -> (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "").contains(text) }.map { it.id }
        val owner = (compose.onRoot().fetchSemanticsNode().root as RootForTest).semanticsOwner
        val map = Class.forName("androidx.compose.ui.semantics.SemanticsOwnerKt")
            .getMethod("getAllUncoveredSemanticsNodesToIntObjectMap", SemanticsOwner::class.java, Int::class.javaPrimitiveType)
            .invoke(null, owner, -1) as IntObjectMap<*>
        return ids.count { map.containsKey(it) }
    }

    /** Pixels that differ between two frames, inside the given rectangle. */
    private fun differ(a: Bitmap, b: Bitmap, x0: Int = 0, y0: Int = 0, x1: Int = a.width, y1: Int = a.height, skip: (Int, Int) -> Boolean = { _, _ -> false }): Int {
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) if (!skip(x, y) && a.getPixel(x, y) != b.getPixel(x, y)) n++
        return n
    }

    private fun pillArea(a: Bitmap, b: Bitmap, rtl: Boolean = false): Int {
        val x = if (rtl) 70 else 1300
        return differ(a, b, x, 46, x + 296, 84)
    }

    private fun minute() = System.currentTimeMillis() / 60_000

    /** Control: Home left alone for as long as an opening and closing take. */
    @Test fun controlHomeLeftAlone() {
        home()
        val a = shot("control-a")
        advance(2_400)
        val b = shot("control-b")
        println("CONTROL whole=${differ(a, b)}")
    }

    // ---- Quick settings (checks 4, 5, 6, 9, 11) ----

    /** B about 100 ms into the growth: inert at once, and Home's item has the controller again. */
    @Test fun bMidOpenClosesFromThereAndFocusReturns() {
        home()
        press(Key.DirectionDown); advance(500)
        val was = focused()
        tapPill(); advance(100)
        shot("4-before-b")
        press(Key.ButtonB)
        shot("4-after-b-00")
        advance(48); shot("4-after-b-48")
        check(focused() == was) { "3 frames after B: focus ${focused()}, was $was" }
        press(Key.DirectionRight); advance(200)
        check(focused() != was) { "keys do not reach Home while the panel closes: ${focused()}" }
        advance(900)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(graph.shared.settings.value == null)
    }

    /** The second B acts on what is underneath: the card page steps back to the landing page. */
    private fun bTwice(gap: Int) {
        home(open = SettingsRoute("thor", "wifi"))
        tapPill(); advance(900)
        press(Key.ButtonB); advance(gap)
        compose.onNodeWithText("All settings").assertExists() // still on its way out
        press(Key.ButtonB); advance(900)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        val route = graph.shared.settings.value
        check(route != null && route.card == null) { "the second B did not step back: $route" }
    }

    @Test fun bTwiceAt16() = bTwice(16)
    @Test fun bTwiceAt100() = bTwice(100)

    @Test fun bTwiceOnHomeClosesOnlyThePanel() {
        home()
        val was = focused()
        tapPill(); advance(900)
        press(Key.ButtonB); advance(48); press(Key.ButtonB); advance(900)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(graph.shared.settings.value == null && focused() == was) { "focus ${focused()}, was $was" }
        check(launched.isEmpty())
    }

    /** Reopened mid-close: the first frame is neither Home alone nor the full panel. */
    @Test fun reopenMidCloseHasNoFlash() {
        home()
        val bare = shot("5-home")
        tapPill(); advance(900)
        val full = shot("5-rest")
        press(Key.ButtonB); advance(100)
        val mid = shot("5-closing")
        tapPill()
        val first = shot("5-reopen-first")
        fun area(a: Bitmap, b: Bitmap) = differ(a, b, 994, 32, 1634, 904)
        check(area(first, bare) > 20_000) { "blank: ${area(first, bare)}" }
        check(area(first, full) > 20_000) { "full size at once: ${area(first, full)}" }
        check(area(first, mid) < area(first, bare)) { "jumped: ${area(first, mid)}" }
    }

    /** After closing, the whole screen is as it was. */
    private fun sameAfter(name: String, dark: Boolean) {
        home(dark = dark)
        val since = minute()
        val before = shot("6-$name-before")
        tapPill(); advance(900); press(Key.ButtonB); advance(1_500)
        val after = shot("6-$name-after")
        val n = differ(before, after, skip = { x, y -> x < 866 && y in 80..700 })
        println("SAME whole=${differ(before, after)} outside=$n")
        check(n == 0 || minute() != since) { "$n pixels differ" }
    }

    @Test fun screenIsTheSameAfterClosing() = sameAfter("light", false)
    @Test fun screenIsTheSameAfterClosingDark() = sameAfter("dark", true)

    private fun quickFrames(name: String, dark: Boolean = false, scale: Float = 1f, date: Boolean = false, rtl: Boolean = false, over: SettingsRoute? = null, clock24: Boolean = false) {
        home(dark = dark, scale = scale, date = date, rtl = rtl, open = over, theme = { it.copy(header = it.header.copy(clock24h = clock24)) })
        val since = minute()
        val before = shot("9-$name-before")
        tapPill()
        val first = shot("9-$name-00")
        for (i in 1..6) { advance(32); shot("9-$name-open-${i * 32}") }
        advance(900); shot("9-$name-rest")
        press(Key.ButtonB)
        for (i in 1..4) { advance(48); shot("9-$name-close-${i * 48}") }
        advance(900)
        val after = shot("9-$name-after")
        val x = pillArea(before, after, rtl)
        check(x == 0 || minute() != since) { "the pill differs after closing by $x" }
        check(pillArea(before, first, rtl) < 296 * 38 / 50 || minute() != since) { "the first frame is not the pill: ${pillArea(before, first, rtl)}" }
    }

    @Test fun quick24Hour() = quickFrames("24h", clock24 = true)
    @Test fun quick24HourLargestDarkWithDate() = quickFrames("24h-dark-2x-date", dark = true, scale = 2f, date = true, clock24 = true)
    @Test fun quickDarkLargeDate() = quickFrames("dark-13x-date", dark = true, scale = 1.3f, date = true)
    @Test fun quickDarkDateMirrored() = quickFrames("dark-date-rtl", dark = true, date = true, rtl = true)
    @Test fun quickOverSettingsDark() = quickFrames("settings-dark", dark = true, over = SettingsRoute())

    /** No status pill in the theme: the balloon, from the corner, and it closes again. */
    @Test fun quickWithoutAStatusPillBalloons() {
        home(theme = { it.copy(header = it.header.copy(statusPill = false)) })
        val was = focused()
        compose.onRoot().performKeyInput { keyDown(Key.ButtonStart) }; advance(900)
        compose.onRoot().performKeyInput { keyUp(Key.ButtonStart) }; advance(900)
        compose.onNodeWithText("All settings").assertExists()
        shot("11-rest")
        press(Key.ButtonB); advance(80); shot("11-closing"); advance(900)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(focused() == was) { "focus ${focused()}, was $was" }
        compose.onRoot().performKeyInput { keyDown(Key.ButtonStart) }; advance(500)
        compose.onRoot().performKeyInput { keyUp(Key.ButtonStart) }
        advance(64); shot("11-opening")
    }

    // ---- The stretch (checks 13, 14, 15, 16, 17, 19, 21, 22) ----

    @Test fun headerPillSitsOnHomesPill() {
        for (rtl in listOf(false)) {
            home()
            val homeAt = pillNodes().single().boundsInRoot
            start(); advance(2_000)
            val settingsAt = pillNodes().single().boundsInRoot
            check(homeAt == settingsAt) { "rtl=$rtl Home $homeAt, Settings $settingsAt" }
        }
    }

    /** The corner pill, and the card that lets go of its focus ring and growth as Home takes the controller back. */
    private fun pillOrFocusedCard(x: Int, y: Int) = (x > 1100 && y < 170) || (x < 650 && y in 80..900)

    /** For 120 ms after B only the corner pill and the focused card change. */
    @Test fun thePageHoldsWhileTheCornerPillLeaves() {
        home()
        start(); advance(2_000)
        val rest = shot("14-rest")
        press(Key.ButtonB)
        for (ms in listOf(32, 32, 32)) {
            advance(ms)
            val now = shot("14-hold")
            val moved = differ(rest, now, skip = ::pillOrFocusedCard)
            check(moved == 0) { "$moved pixels of the page moved during the hold" }
        }
        advance(96)
        check(differ(rest, shot("14-shrinking"), skip = ::pillOrFocusedCard) > 10_000) { "the page is not shrinking after the hold" }
    }

    /** The left edge of the white pill shape near the top right. */
    private fun shapeLeft(a: Bitmap): Int = (1100 until 1666).first { x -> (10 until 140).any { y -> a.getPixel(x, y).let { c -> (c shr 16 and 255) > 244 && (c shr 8 and 255) > 244 && (c and 255) > 244 } } }

    /** The last frames of the shrink land on the pill with no jump (0.9.1 check 14). */
    @Test fun theShrinkEndsWithNoJump() {
        home()
        start(); advance(2_000)
        press(Key.ButtonB); advance(440)
        val edges = mutableListOf<Int>()
        repeat(20) { advance(16); edges += shapeLeft(shot("14-end")) }
        println("SHRINK left edge per frame: $edges")
        val steps = edges.zipWithNext { a, b -> b - a }
        val last = steps.last { it != 0 }
        check(last <= 4) { "the shape snaps $last px at the end of the shrink; edges $edges" }
    }

    /** And the growth fills the screen with no jump: the strip of Home left at the far edge closes smoothly. */
    @Test fun theStretchEndsWithNoJump() {
        home()
        start(); advance(380)
        val frames = (0 until 30).map { advance(16); shot("14-grow-f$it") }
        val rest = frames.last()
        // How far in from the left edge a frame still differs from Settings at rest.
        val widths = frames.map { f -> (39 downTo 0).firstOrNull { x -> (400 until 600).any { y -> kotlin.math.abs((f.getPixel(x, y) and 255) - (rest.getPixel(x, y) and 255)) > 12 } }?.plus(1) ?: 0 }
        println("GROW strip per frame: $widths")
        val last = widths.last { it != 0 }
        check(last <= 4) { "a $last px strip of Home snaps away at the end of the growth; widths $widths" }
    }

    @Test fun bBeforeTheCornerPillShrinksAtOnce() {
        home()
        start(); advance(200)
        val at = shot("15-at-b")
        press(Key.ButtonB); advance(96)
        val n = differ(at, shot("15-after-b"))
        check(n > 50_000) { "the shape waited: only $n pixels changed in 96 ms" }
    }

    private fun startStart(close: Key, gap: Int) {
        home()
        start(); advance(1_500)
        press(close); advance(gap)
        start(); advance(2_000)
        check(graph.shared.settings.value != null) { "not reopened" }
        val was = focused()
        check(was.isNotEmpty() && !was.contains("Game 1")) { "focus $was" }
        press(Key.DirectionRight); advance(500)
        check(focused() != was) { "Right did not move: $was" }
        press(Key.ButtonA); advance(1_000)
        check(launched.isEmpty()) { "A launched $launched" }
        check(graph.shared.settings.value != null)
    }

    @Test fun startStart60() = startStart(Key.ButtonStart, 60)
    @Test fun startStart150() = startStart(Key.ButtonStart, 150)
    @Test fun startStart300() = startStart(Key.ButtonStart, 300)
    @Test fun startStart450() = startStart(Key.ButtonStart, 450)
    @Test fun bStart60() = startStart(Key.ButtonB, 60)
    @Test fun bStart150() = startStart(Key.ButtonB, 150)
    @Test fun bStart300() = startStart(Key.ButtonB, 300)
    @Test fun bStart450() = startStart(Key.ButtonB, 450)

    /** The panel opened while Settings shrinks (in the hold, then in the shrink). */
    private fun panelDuringShrink(gap: Int) {
        home()
        start(); advance(2_000)
        press(Key.ButtonB); advance(gap)
        tapPill()
        shot("17-panel-shrink-$gap-00")
        advance(96); shot("17-panel-shrink-$gap-mid")
        advance(900); shot("17-panel-shrink-$gap-rest")
        compose.onNodeWithText("All settings").assertExists()
        check(graph.shared.settings.value == null)
        press(Key.ButtonB); advance(900)
        compose.onNodeWithText("All settings").assertDoesNotExist()
        check(pillNodes().size == 1)
    }

    @Test fun panelDuringTheHold() = panelDuringShrink(48)
    @Test fun panelDuringTheShrink() = panelDuringShrink(300)

    @Test fun settingsOpenAtFirstCompositionIsAtRest() {
        home(open = SettingsRoute(), settle = 48)
        val since = minute()
        val early = shot("19-early")
        advance(2_000)
        val n = differ(early, shot("19-late"), 1200, 0, 1666, 140)
        check(n == 0 || minute() != since) { "the pill replayed: $n" }
        check(pillNodes().size == 1)
    }

    private fun bothEnds(name: String, scale: Float) {
        home(dark = true, scale = scale, date = true, rtl = true)
        val since = minute()
        val before = shot("21-$name-home")
        val homeAt = pillNodes().single().boundsInRoot
        start()
        val first = shot("21-$name-00")
        advance(64); shot("21-$name-early")
        advance(130); shot("21-$name-mid")
        advance(220); shot("21-$name-arriving")
        advance(1_500); shot("21-$name-settings")
        val settingsAt = pillNodes().single().boundsInRoot
        press(Key.ButtonB)
        advance(64); shot("21-$name-leaving")
        advance(300); shot("21-$name-shrinking")
        advance(1_200)
        val after = shot("21-$name-after")
        check(homeAt == settingsAt) { "Home's pill $homeAt, Settings' $settingsAt" }
        check(differ(before, first, 0, 0, 700, 140) < 2_000 || minute() != since) { "the first frame is not the pill: ${differ(before, first, 0, 0, 700, 140)}" }
        check(differ(before, after, 0, 0, 700, 140) == 0 || minute() != since)
    }

    @Test fun darkDateMirroredStretch() = bothEnds("dark-date-rtl", 1f)
    @Test fun darkDateMirroredLargeStretch() = bothEnds("dark-date-rtl-13x", 1.3f)

    /** One pill for a screen reader, mid-growth and mid-shrink; and a tap during the close opens the panel. */
    @Test fun aScreenReaderMeetsOnePillAndATapWorksWhileClosing() {
        home()
        fun percent() = read("76%")
        check(percent() <= 1) { "at rest: ${percent()}" }
        start(); advance(150)
        check(percent() <= 1) { "stretching: ${percent()} percent texts" }
        advance(280)
        check(percent() <= 1) { "arriving: ${percent()}" }
        advance(900)
        press(Key.ButtonB); advance(250)
        check(percent() <= 1) { "shrinking: ${percent()}" }
        check(pillNodes().size == 1)
        tapPill(); advance(64)
        compose.onNodeWithText("All settings").assertExists()
        advance(900)
        compose.onNodeWithText("All settings").assertExists()
        press(Key.ButtonB); advance(80)
        check(percent() <= 1) { "panel closing: ${percent()}" }
    }

    // ---- The bottom screen (check 18) ----

    private fun nothingBelowHasFocus() {
        val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        check(f.all { it.boundsInRoot.center.x < 1666f }) { "the bottom screen took focus: ${focused()}" }
    }

    /** A bottom button opens Settings: the pill stretches on top, one pill, and nothing below takes focus. */
    private fun bottomOpens(name: String, label: String, page: (SettingsRoute) -> Boolean) {
        home(bottom = true)
        shot("18-$name-home")
        click(label)
        val route = graph.shared.settings.value
        check(route != null && page(route)) { "$label gave $route" }
        advance(180); val mid = shot("18-$name-mid")
        advance(240); shot("18-$name-arriving")
        advance(1_500); val rest = shot("18-$name-rest")
        check(differ(mid, rest, 0, 0, 1666, 936) > 100_000) { "no stretch: Settings was there at once" }
        check(pillNodes().size == 1)
        nothingBelowHasFocus()
    }

    @Test @Config(qualifiers = BOTH) fun bottomAllSettings() = bottomOpens("all", "All settings") { it.card == null }
    @Test @Config(qualifiers = BOTH) fun bottomWifiTile() = bottomOpens("wifi", "Wi-Fi") { it.row == "wifi" }
    @Test @Config(qualifiers = BOTH) fun bottomBluetoothTile() = bottomOpens("bt", "Bluetooth") { it.row == "bluetooth" }

    /** A bottom button closes Settings: the corner pill leaves, the shape shrinks, Home's pill is back. */
    private fun bottomCloses(name: String, label: String, route: SettingsRoute) {
        home(bottom = true)
        val since = minute()
        val before = shot("18-$name-home")
        val was = focused()
        graph.shared.openSettings(route); compose.waitForIdle(); advance(2_000)
        val open = shot("18-$name-open")
        click(label)
        check(graph.shared.settings.value == null) { "$label did not close" }
        advance(64); val leaving = shot("18-$name-leaving")
        check(differ(open, leaving, 650, 200, 1600, 936) == 0) { "the page did not hold" }
        advance(300); val mid = shot("18-$name-mid")
        check(differ(open, mid, 0, 0, 1666, 936) > 100_000 && differ(before, mid, 0, 0, 1666, 936) > 100_000) { "no shrink" }
        advance(1_200)
        val after = shot("18-$name-after")
        check(pillArea(before, after) == 0 || minute() != since)
        check(focused() == was) { "focus ${focused()}, was $was" }
        nothingBelowHasFocus()
    }

    @Test @Config(qualifiers = BOTH) fun bottomCloseSettings() = bottomCloses("close", "Close Settings", SettingsRoute())
    @Test @Config(qualifiers = BOTH) fun bottomDone() = bottomCloses("done", "Done", SettingsRoute("thor", "wifi"))

    /** With the quick panel up, a bottom tile opens Settings under it; the panel stays and no pill shows over it. */
    @Test @Config(qualifiers = BOTH) fun bottomOpensUnderThePanel() {
        home(bottom = true)
        tapPill(); advance(900)
        shot("18-under-panel-before")
        val nodes = compose.onAllNodesWithText("Bluetooth")
        val below = nodes.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.center.x > 1666f }
        nodes[below].performClick(); compose.waitForIdle()
        check(graph.shared.settings.value?.row == "bluetooth") { "${graph.shared.settings.value}" }
        advance(440); shot("18-under-panel-mid")
        advance(1_200); shot("18-under-panel-rest")
        compose.onNodeWithText("Menu sounds", useUnmergedTree = true).assertExists() // the panel is still there
        check(pillNodes().isEmpty()) { "a pill can be tapped over the panel: ${pillNodes().size}" }
        press(Key.ButtonB); advance(900)
        shot("18-under-panel-closed")
        check(graph.shared.settings.value != null)
        check(pillNodes().size == 1)
        nothingBelowHasFocus()
    }

    // ---- Popups closed from below (check 24) ----

    private fun closedUnder(route: SettingsRoute, text: TextEntry? = null) {
        home()
        press(Key.DirectionDown); advance(500)
        val was = focused()
        start(); advance(1_500)
        graph.shared.openSettings(route); text?.let { graph.shared.setText(it) }
        compose.waitForIdle(); advance(1_500)
        check(graph.shared.settings.value?.popup != null) { "harness: no popup" }
        shot("24-${route.popup!!::class.simpleName}")
        graph.shared.closeSettings(); compose.waitForIdle(); advance(3_000)
        check(focused() == was) { "focus ${focused()}, was $was" }
    }

    @Test fun closedUnderAConfirm() = closedUnder(SettingsRoute("thor", "storage", popup = SettingsPopup.Confirm("storage.clearArt")))
    @Test fun closedUnderAPassword() = closedUnder(
        SettingsRoute("thor", "wifi", page = "networks", popup = SettingsPopup.Text("wifi.password:Home")),
        TextEntry("wifi.password:Home", "Password for Home", masked = true, action = "Join"),
    )
    @Test fun closedUnderAChoice() = closedUnder(SettingsRoute("thor", "screen", popup = SettingsPopup.Choice("screen.timeout", null)))

    /** Pixels plainly different on the panel's side of the screen (the focused Home card drifts on its own). */
    private fun moved(a: Bitmap, b: Bitmap): Int {
        var n = 0
        for (y in 0 until 936) for (x in 866 until 1666) if (kotlin.math.abs((a.getPixel(x, y) and 255) - (b.getPixel(x, y) and 255)) > 48) n++
        return n
    }

    /** The left edge of the large time's line, wherever it has got to (dark ink in the header's band). */
    private fun timeLeft(a: Bitmap): Int = (866 until 1666).first { x -> (60 until 104).any { y -> (a.getPixel(x, y) and 255) < 110 } }

    /** B after the time and battery have arrived: the close starts from the frame that was showing. */
    private fun bAfterArrival(gap: Int) {
        home()
        tapPill(); advance(gap)
        val before = shot("latch-b$gap-0")
        press(Key.ButtonB)
        val frames = mutableListOf(before, shot("latch-b$gap-1"))
        for (i in 2..6) { advance(16); frames += shot("latch-b$gap-$i") }
        val left = frames.map { timeLeft(it) }
        println("LATCH B at $gap ms, time's left edge: $left")
        val steps = left.zipWithNext { a, b -> b - a }
        check(steps.all { it in 0..45 }) { "the time jumps as the panel closes from $gap ms: $left" }
        // Where the header's text starts, give or take the empty edge of the hour's first digit (a 3 starts a pixel after a 2).
        check(left.first() in 1034..1050 && left.last() > 1100) { "not from the header: $left" }
    }

    @Test fun latchBAt288() = bAfterArrival(288)
    @Test fun latchBAt384() = bAfterArrival(384)
    @Test fun latchBAt512() = bAfterArrival(512)
    @Test fun latchBAt900() = bAfterArrival(900)

    /** Opened again part way through closing an arrived panel: it turns round from where it is, and ends as it first did. */
    private fun reopenAfterArrival(openFor: Int, closeFor: Int) {
        home()
        tapPill(); advance(900)
        val rest = shot("latch-r$openFor-$closeFor-rest")
        press(Key.ButtonB); advance(900)
        tapPill(); advance(openFor)
        press(Key.ButtonB); advance(closeFor)
        val before = shot("latch-r$openFor-$closeFor-0")
        tapPill()
        val frames = mutableListOf(before, shot("latch-r$openFor-$closeFor-1"))
        for (i in 2..6) { advance(16); frames += shot("latch-r$openFor-$closeFor-$i") }
        val left = frames.map { timeLeft(it) }
        advance(1_200)
        val end = shot("latch-r$openFor-$closeFor-end")
        val since = moved(rest, end)
        println("LATCH reopen after $openFor/$closeFor ms: time's left edge $left, end against first rest $since")
        // Closed all the way to the pill, the band holds the pill's Wi-Fi icon, not the time: only the end is judged.
        if (closeFor < 150) check(left.zipWithNext { a, b -> b - a }.all { kotlin.math.abs(it) <= 60 }) { "the time jumps as it reopens: $left" }
        check(since <= 600) { "it ends differently: $since" }
    }

    @Test fun latchReopenEarly() = reopenAfterArrival(900, 32)
    @Test fun latchReopenMid() = reopenAfterArrival(900, 112)
    @Test fun latchReopenLate() = reopenAfterArrival(900, 192)
    @Test fun latchReopenFromOvershoot() = reopenAfterArrival(336, 96)
    @Test fun latchReopenFromSwingBack() = reopenAfterArrival(512, 96)

    /** Mirrored with the date, the time keeps its order in the frames on the way too, both directions. */
    @Test fun mirroredFramesBothWays() {
        home(rtl = true, date = true)
        tapPill()
        repeat(14) { advance(16); shot("latch-rtl-open-${"%02d".format(it)}") }
        advance(700)
        press(Key.ButtonB)
        repeat(12) { advance(16); shot("latch-rtl-close-${"%02d".format(it)}") }
    }

    /** Large text with a date: the frames the battery's way across is judged from. */
    @Test fun largeDateFramesBothWays() {
        home(scale = 1.3f, date = true)
        tapPill()
        repeat(14) { advance(16); shot("latch-13x-open-${"%02d".format(it)}") }
        advance(700)
        press(Key.ButtonB)
        repeat(12) { advance(16); shot("latch-13x-close-${"%02d".format(it)}") }
    }
}
