package app.wiis.launcher.breaker

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.screenshots.NoActions
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsPopup
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.SettingsScreenSide
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 0.9.1: the pill morph and the four fixed focus faults, hammered. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR18PillMorphTest {
    @get:Rule val compose = createComposeRule()
    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun reset() { RuntimeEnvironment.setFontScale(1f); graph.shared.closeSettings() }

    private val motion = mutableStateOf(MotionLevel.Normal)

    private fun game(n: Int) = Game("sample:nds/$n", "sample", "$n", "Game $n", "$n.rom", "nds", 1)

    private fun home(level: MotionLevel = MotionLevel.Normal, rtl: Boolean = false) {
        motion.value = level
        graph.setAppearance("light")
        graph.shared.closeSettings()
        val state = HomeUiState(section = Section.Games, library = LibraryStatus.Ready, hero = game(0), pinned = listOf(game(1), game(2), game(3)))
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(
                        LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides motion.value,
                        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        val r by graph.shared.settings.collectAsState()
                        HeroHomeScreen(state.copy(settings = r), DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                            SettingsScreen(route, onClose = close, onPickRomFolder = {})
                        }
                    }
                }
            }
        }
        adv(2_000)
        // Nothing asks for focus in this bare Home: a first press puts the controller on it, as on the device.
        if (desc() == "NONE") { compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }; adv(400) }
    }

    private fun adv(ms: Int) {
        var left = ms
        while (left > 0) { val s = minOf(left, 16); compose.mainClock.advanceTimeBy(s.toLong()); compose.waitForIdle(); left -= s }
    }

    private fun words(n: SemanticsNode): String = listOfNotNull(
        n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
        n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
    ).joinToString(" ").ifEmpty { n.children.joinToString(" ") { words(it) } }.replace('\n', ' ').trim().take(50)

    private fun desc(): String {
        val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return "NONE"
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        if (f.boundsInRoot.width > screen.width * 0.9f && f.boundsInRoot.height > screen.height * 0.9f) return "WHOLE-SCREEN"
        return words(f)
    }

    private fun key(k: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(k) } else at[0].performKeyInput { pressKey(k) }
        compose.waitForIdle()
    }

    private fun tap(at: Offset) { compose.onRoot().performTouchInput { click(at) }; compose.waitForIdle() }
    private fun pillCentre() = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().first().boundsInRoot.center
    private fun panelShows() = compose.onAllNodesWithText("Menu sounds", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    // ---- Settings stretching out of the quick panel -------------------------------------------------

    /** The panel fading over the stretching Settings is meant to be inert: a tap where a row was changes nothing. */
    @Test fun theFadingPanelTakesNoTaps() {
        home()
        tap(pillCentre()); adv(900)
        val row = compose.onNodeWithText("Menu sounds").fetchSemanticsNode().boundsInRoot
        val before = graph.sounds.muted.value to graph.sounds.forceOn.value
        compose.onNodeWithText("All settings").performClick(); compose.waitForIdle()
        adv(32)
        tap(row.center); adv(900)
        assertEquals("a tap on the fading panel switched Menu sounds", before, graph.sounds.muted.value to graph.sounds.forceOn.value)
    }

    // ---- F1: reopened while closing -------------------------------------------------------------

    private fun reopen(level: MotionLevel, gaps: List<Int>, deep: SettingsRoute? = null) {
        home(level)
        val bad = mutableListOf<String>()
        for (gap in gaps) {
            if (deep == null) key(Key.ButtonStart) else graph.shared.openSettings(deep)
            adv(1_500)
            graph.shared.closeSettings(); adv(gap)
            if (deep == null) key(Key.ButtonStart) else graph.shared.openSettings(deep)
            adv(1_500)
            val f = desc()
            if (f == "NONE" || f == "WHOLE-SCREEN" || f.startsWith("Game") || f.startsWith("Quick")) bad += "gap $gap: $f"
            graph.shared.closeSettings(); adv(1_500)
        }
        assertTrue("no card or row has focus after reopening: $bad", bad.isEmpty())
    }

    private val gaps = listOf(0, 16, 48, 100, 128, 144, 200, 300, 450, 550, 620)
    @Test fun reopenedMidCloseNormal() = reopen(MotionLevel.Normal, gaps)
    @Test fun reopenedMidCloseCalm() = reopen(MotionLevel.Calm, gaps)
    @Test fun reopenedMidCloseOnACard() = reopen(MotionLevel.Normal, gaps, SettingsRoute("thor", "wifi"))
    @Test fun reopenedMidCloseOnAPage() = reopen(MotionLevel.Normal, gaps, SettingsRoute("thor", "wifi", page = "networks"))

    // ---- F2: closed by the bottom screen with a popup up ----------------------------------------

    private fun closedWithPopup(level: MotionLevel, route: SettingsRoute, closeAfter: Int = 1_000) {
        home(level)
        key(Key.DirectionDown); adv(400); key(Key.DirectionRight); adv(400)
        val origin = desc()
        key(Key.ButtonStart); adv(1_500)
        graph.shared.openSettings(route.copy(popup = null)); adv(1_000)
        graph.shared.moveSettings { route.copy(by = SettingsScreenSide.Bottom) }; adv(closeAfter)
        graph.shared.closeSettings(); adv(1_500)
        assertEquals("Home focus after closing with ${route.popup} ($level, popup up $closeAfter ms)", origin, desc())
    }

    private val choice = SettingsRoute("thor", "screen", popup = SettingsPopup.Choice("screen.timeout", null))
    private val confirm = SettingsRoute("thor", "storage", popup = SettingsPopup.Confirm("storage.clearArt"))

    @Test fun f2ChoiceNormal() = closedWithPopup(MotionLevel.Normal, choice)
    @Test fun f2ChoiceCalm() = closedWithPopup(MotionLevel.Calm, choice)
    @Test fun f2ChoiceOff() = closedWithPopup(MotionLevel.Off, choice)
    @Test fun f2ConfirmNormal() = closedWithPopup(MotionLevel.Normal, confirm)
    @Test fun f2ChoiceJustOpened() = closedWithPopup(MotionLevel.Normal, choice, closeAfter = 32)
    @Test fun f2ConfirmJustOpened() = closedWithPopup(MotionLevel.Normal, confirm, closeAfter = 0)

    // ---- F4: Right (and A) while the pane fades --------------------------------------------------

    private fun pane(level: MotionLevel, waits: List<Int>, press: Key, before: List<Key>) {
        home(level)
        val bad = mutableListOf<String>()
        for (w in waits) {
            graph.shared.openSettings(SettingsRoute("thor", "screen")); adv(1_500)
            val row = desc()
            before.forEach { key(it); adv(48) }
            adv((w - 48).coerceAtLeast(0))
            val on = desc()
            key(press); adv(700)
            val after = desc()
            if (after == on || after == "NONE" || after == "WHOLE-SCREEN" || after.startsWith("Game")) bad += "wait $w: on '$on' $press left '$after' (started $row)"
            graph.shared.closeSettings(); adv(1_500)
        }
        assertTrue("the press did not enter the pane: $bad", bad.isEmpty())
    }

    private val waits = listOf(48, 64, 96, 128, 160, 200)
    @Test fun f4RightNormal() = pane(MotionLevel.Normal, waits, Key.DirectionRight, listOf(Key.DirectionDown))
    @Test fun f4RightTwoDown() = pane(MotionLevel.Normal, waits, Key.DirectionRight, listOf(Key.DirectionDown, Key.DirectionDown))
    @Test fun f4RightDownUp() = pane(MotionLevel.Normal, waits, Key.DirectionRight, listOf(Key.DirectionDown, Key.DirectionUp))
    @Test fun f4ConfirmKeyNormal() = pane(MotionLevel.Normal, waits, Key.DirectionCenter, listOf(Key.DirectionDown))
    @Test fun f4ButtonANormal() = pane(MotionLevel.Normal, waits, Key.ButtonA, listOf(Key.DirectionDown))
    @Test fun f4ConfirmKeyCalm() = pane(MotionLevel.Calm, listOf(48, 64, 80), Key.DirectionCenter, listOf(Key.DirectionDown))
    @Test fun f4RightCalm() = pane(MotionLevel.Calm, waits, Key.DirectionRight, listOf(Key.DirectionDown, Key.DirectionDown))

    // ---- F3: a scrolled pane ----------------------------------------------------------------------

    private fun scrolledThenBack(between: () -> Unit) {
        home(MotionLevel.Normal)
        graph.shared.openSettings(SettingsRoute("thor", "controllers")); adv(1_500)
        key(Key.DirectionRight); adv(500)
        val first = desc()
        repeat(6) { key(Key.DirectionDown); adv(300) }
        key(Key.DirectionLeft); adv(500)
        between()
        key(Key.DirectionRight); adv(600)
        assertEquals("Right after a scrolled pane", first, desc())
    }

    @Test fun f3Plain() = scrolledThenBack {}
    @Test fun f3DownAndUp() = scrolledThenBack { key(Key.DirectionDown); adv(32); key(Key.DirectionUp); adv(32) }

    // ---- Motion changed mid-way, the bottom screen under the panel ---------------------------------

    private fun motionSwitched(to: MotionLevel, start: () -> Unit, after: Int) {
        home(MotionLevel.Normal)
        start(); adv(after)
        motion.value = to; adv(2_500)
        val f = desc()
        val panel = panelShows()
        if (panel) { key(Key.ButtonB); adv(1_500) }
        if (graph.shared.settings.value != null) { graph.shared.closeSettings(); adv(1_500) }
        val home = desc()
        assertTrue("after switching to $to: focus '$f' panel=$panel, then on Home '$home'", f != "NONE" && f != "WHOLE-SCREEN" && ("Game" in home || "Home" in home) && !panelShows())
    }

    private fun openPanel() { tap(pillCentre()) }
    private fun allSettings() { openPanel(); adv(900); compose.onNodeWithText("All settings").performClick(); compose.waitForIdle() }

    @Test fun offWhilePanelGrows() = motionSwitched(MotionLevel.Off, ::openPanel, 64)
    @Test fun calmWhilePanelGrows() = motionSwitched(MotionLevel.Calm, ::openPanel, 64)
    @Test fun offDuringHandover() = motionSwitched(MotionLevel.Off, ::allSettings, 32)
    @Test fun calmDuringHandover() = motionSwitched(MotionLevel.Calm, ::allSettings, 32)

    @Test fun panelKeepsTheControllerWhenTheBottomReopensSettingsUnderIt() {
        home()
        graph.shared.openSettings(SettingsRoute()); adv(1_500)
        tap(pillCentre()); adv(900)
        assertTrue("harness: no panel", panelShows())
        val bad = mutableListOf<String>()
        for (gap in listOf(0, 48, 200, 700)) {
            graph.shared.closeSettings(); adv(gap)
            graph.shared.openSettings(SettingsRoute()); adv(1_500)
            val f = desc()
            if (!panelShows() || listOf("Brightness", "Volume", "Wi-Fi", "Menu sounds").none { it in f }) bad += "gap $gap: panel=${panelShows()} focus '$f'"
        }
        assertTrue("$bad", bad.isEmpty())
    }

    // ---- F3's scroll-to-top must not disturb the way back from a popup ------------------------------

    @Test fun popupOpenedLowInAPaneReturnsToItsControl() {
        home()
        val bad = mutableListOf<String>()
        var tried = 0
        for (card in listOf("thor", "wiis", "help")) for (row in app.wiis.launcher.settings.SettingsTree.card(card)!!.rows) {
            graph.shared.openSettings(SettingsRoute(card, row.id)); adv(1_200)
            key(Key.DirectionRight); adv(500)
            val seen = HashSet<String>()
            for (step in 0..10) {
                val on = desc()
                if (!seen.add(on)) break
                val before = graph.shared.settings.value
                if (before == null || before.page != null) break
                if ("Clear" in on || "Theme" in on || "Timeout" in on || "after" in on || "Method" in on || "Animation" in on || "Motion" in on || "Reset" in on) {
                    key(Key.DirectionCenter); adv(900)
                    if (graph.shared.settings.value?.popup != null) {
                        tried++
                        key(Key.ButtonB); adv(900)
                        if (desc() != on) bad += "$card/${row.id}: '$on' came back as '${desc()}'"
                    }
                }
                key(Key.DirectionDown); adv(400)
            }
            graph.shared.closeSettings(); adv(1_200)
        }
        assertTrue("$tried tried: $bad", bad.isEmpty() && tried >= 3)
    }

    // ---- Hammering --------------------------------------------------------------------------------

    private fun hammer(seed: Int, level: MotionLevel, steps: Int = 40) {
        home(level)
        val random = java.util.Random(seed.toLong())
        val pill = pillCentre()
        val log = StringBuilder()
        repeat(12) { round ->
            repeat(1 + random.nextInt(steps / 8)) {
                val w = listOf(0, 16, 32, 48, 96, 128, 160, 240, 400)[random.nextInt(9)]
                when (val a = random.nextInt(9)) {
                    0, 1 -> { log.append("start "); key(Key.ButtonStart) }
                    2 -> { log.append("B "); key(Key.ButtonB) }
                    3, 4 -> { log.append("pill "); tap(pill) }
                    5 -> { log.append("bottomOpen "); graph.shared.openSettings(SettingsRoute()) }
                    6 -> { log.append("bottomClose "); graph.shared.closeSettings() }
                    7 -> { log.append("hold "); compose.onRoot().performKeyInput { keyDown(Key.ButtonStart) }; adv(700); compose.onRoot().performKeyInput { keyUp(Key.ButtonStart) } }
                    else -> { log.append("down "); key(Key.DirectionDown) }
                }
                log.append("+$w ")
                adv(w)
            }
            adv(2_500)
            val settings = graph.shared.settings.value
            val f = desc()
            val panel = panelShows()
            val targets = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().size
            log.append("\n[$round] settings=${settings != null} panel=$panel focus='$f' pills=$targets\n")
            val inPanel = panel && listOf("Brightness", "Volume", "Wi-Fi", "Bluetooth", "Light or dark", "Menu sounds", "All settings").any { it in f }
            assertTrue("seed $seed, lost the controller:\n$log", f != "NONE" && f != "WHOLE-SCREEN")
            if (panel) assertTrue("seed $seed, the panel shows without the controller:\n$log", inPanel)
            if (!panel && settings == null) assertTrue("seed $seed, Home without its focus:\n$log", "Game" in f || "Jump" in f || "Games" in f || "Apps" in f || "Home" in f || "Add a tile" in f)
        }
    }

    @Test fun hammer1() = hammer(1, MotionLevel.Normal)
    @Test fun hammer2() = hammer(2, MotionLevel.Normal)
    @Test fun hammer3() = hammer(3, MotionLevel.Normal)
    @Test fun hammer4() = hammer(4, MotionLevel.Normal)
    @Test fun hammer5() = hammer(5, MotionLevel.Calm)
    @Test fun hammer6() = hammer(6, MotionLevel.Off)
    @Test fun hammer7() = hammer(7, MotionLevel.Normal)
    @Test fun hammer8() = hammer(8, MotionLevel.Normal)
    @Test @Config(sdk = [33], qualifiers = "w640dp-h360dp-land-xhdpi") fun hammerSmallScreen() = hammer(9, MotionLevel.Normal)
}
