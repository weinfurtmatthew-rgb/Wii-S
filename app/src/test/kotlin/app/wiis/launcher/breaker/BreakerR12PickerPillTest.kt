package app.wiis.launcher.breaker

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.collection.IntObjectMap
import app.wiis.launcher.home.EmulatorPickerDialog
import app.wiis.launcher.home.EmulatorPicker
import app.wiis.launcher.home.EmulatorOption
import app.wiis.emulator.EmulatorChoice
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.screenshots.NoActions
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.DeviceStatus
import app.wiis.system.controls.PreviewSystemControls
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker: what a screen reader can reach behind a popup, asked of Android's own accessibility
 * node provider (which leaves out what is covered), and that it all comes back afterwards. Run with -Pscreenshots.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR12PickerPillTest {
    @get:Rule val compose = createComposeRule()

    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val launched = mutableListOf<String>()
    private var picker by mutableStateOf<EmulatorPicker?>(null)
    private val games = (1..6).map { Game("sample:gba/$it", "sample", "$it", "Game $it", "$it.rom", "gba", 1) }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 20); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
        Thread.sleep(20)
    }

    private fun words(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "") +
        (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "") + n.children.joinToString(" ") { words(it) }

    private fun focused(): String = compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString(" | ") { "'${words(it)}' at ${it.boundsInRoot}" }

    private fun press(key: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(key) } else at[0].performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun tapPill() {
        val at = compose.onAllNodesWithContentDescription("Quick settings").fetchSemanticsNodes().first().boundsInRoot.center
        compose.onRoot().performTouchInput { click(at) }; compose.waitForIdle()
    }

    private fun home(level: MotionLevel) {
        graph.setAppearance("light")
        graph.shared.closeSettings()
        val actions = object : HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)
            override fun launchGame(game: Game) { launched += game.title }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides level) {
                        val r by graph.shared.settings.collectAsState()
                        val state = HomeUiState(
                            section = Section.Games, library = LibraryStatus.Ready, hero = games[0], pinned = games.drop(1),
                            systems = listOf(SystemEntry("gba", "Game Boy Advance", 6)), heroFocus = HeroFocus(HomeViewModel.KEY_HERO, 1L),
                        ).copy(settings = r, picker = picker)
                        Box(Modifier.fillMaxSize()) {
                            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                                SettingsScreen(route, onClose = close, onPickRomFolder = {})
                            }
                            picker?.let { p -> EmulatorPickerDialog(p, {}, { picker = null }) }
                        }
                    }
                }
            }
        }
        advance(2_000)
    }

    private fun view() = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view

    /** Ids of the nodes, merged tree, whose words contain [text]. */
    private fun ids(text: String): List<Int> = compose.onAllNodes(SemanticsMatcher("all") { true }).fetchSemanticsNodes()
        .filter { n -> ((n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "") + (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "")).contains(text) }
        .map { it.id }

    /**
     * How many of [ids] Android's accessibility would hand a screen reader: Compose's own rule, which leaves out
     * what is covered or cleared. Its delegate keeps the answer of this call (it is internal, so by reflection).
     */
    private fun reachable(ids: List<Int>): Int {
        compose.waitForIdle()
        val owner = (compose.onRoot().fetchSemanticsNode().root as RootForTest).semanticsOwner
        val map = Class.forName("androidx.compose.ui.semantics.SemanticsOwnerKt")
            .getMethod("getAllUncoveredSemanticsNodesToIntObjectMap", SemanticsOwner::class.java, Int::class.javaPrimitiveType)
            .invoke(null, owner, -1) as IntObjectMap<*>
        return ids.count { map.containsKey(it) }
    }

    private fun storage() {
        graph.shared.openSettings(SettingsRoute("thor", "storage")); compose.waitForIdle(); advance(1_500)
        press(Key.DirectionRight); advance(400)
        check("Clear box art" in focused()) { "harness: ${focused()}" }
    }

    private fun homeItems(): List<Int> {
        val home = ids("Game 1") + ids("Game 2") + ids("Game 3") + ids("Game Boy Advance")
        check(home.isNotEmpty() && reachable(home) == home.size) { "harness: Home has ${home.size} items, ${reachable(home)} reachable" }
        return home
    }

    private val one = listOf(EmulatorOption(EmulatorChoice("e1"), "Core 1", true))
    private fun openPickerNow() { picker = EmulatorPicker(games[0], one); advance(1_500) }
    private fun rows() = ids("Clear box art") + ids("Manage storage") + ids("Bluetooth")
    private fun pillReach() = reachable(ids("Quick settings"))

    /** Settings up, then a picker over it, then B: what a screen reader gets at each step, and where focus lands. */
    @Test fun settingsThenPicker() {
        home(MotionLevel.Normal)
        val items = homeItems()
        storage()
        val before = rows()
        check(reachable(before) == before.size && pillReach() == 1) { "harness: ${reachable(before)}/${before.size} pill ${pillReach()}" }
        openPickerNow()
        println("BR12 under picker: rows ${reachable(rows())}, pill ${pillReach()}, home ${reachable(items)}, core ${reachable(ids("Core 1"))}, focus ${focused().take(30)}")
        check(reachable(rows()) == 0 && pillReach() == 0 && reachable(items) == 0) { "rows ${reachable(rows())}, pill ${pillReach()}, home ${reachable(items)}" }
        check(reachable(ids("Core 1")) == 1) { "the picker itself is not offered" }
        picker = null; advance(1_500)
        println("BR12 picker gone: rows ${reachable(rows())} of ${before.size}, pill ${pillReach()}, focus ${focused().take(30)}")
        check(reachable(rows()) == before.size && pillReach() == 1) { "not back: rows ${reachable(rows())} pill ${pillReach()}" }
    }

    /** The bottom screen opens Settings while a picker is up. */
    @Test fun pickerThenSettings() {
        home(MotionLevel.Normal)
        openPickerNow()
        check(pillReach() == 0) { "pill behind the picker on Home" }
        graph.shared.openSettings(SettingsRoute("thor", "storage")); compose.waitForIdle(); advance(1_500)
        println("BR12 picker then settings: rows ${reachable(rows())}, pill ${pillReach()}, focus ${focused().take(30)}")
        check(reachable(rows()) == 0 && pillReach() == 0) { "rows ${reachable(rows())}, pill ${pillReach()}" }
        picker = null; advance(1_500)
        check(reachable(rows()) > 0 && pillReach() == 1) { "not back: rows ${reachable(rows())} pill ${pillReach()}" }
    }

    /** The same, closed with B as a player does: the controller is on Settings, not on Home under it. */
    @Test fun pickerThenSettingsThenB() {
        home(MotionLevel.Normal)
        openPickerNow()
        graph.shared.openSettings(SettingsRoute("thor", "storage")); compose.waitForIdle(); advance(1_500)
        press(Key.ButtonB); advance(1_500)
        println("BR12 after B: picker=${picker != null} settings=${graph.shared.settings.value != null} focus=${focused().take(40)}")
        press(Key.ButtonA); advance(1_000)
        println("BR12 after A: launched=$launched focus=${focused().take(40)}")
        check(picker == null && graph.shared.settings.value != null) { "picker=${picker != null} settings=${graph.shared.settings.value}" }
        check(launched.isEmpty() && !focused().contains("Game ")) { "behind Settings: focus ${focused()}, launched $launched" }
    }

    /** A picker arriving while the quick panel is still deflating over Home: no pill, then back and working. */
    private fun midClose(gap: Int) {
        home(MotionLevel.Normal)
        val under = focused()
        tapPill(); advance(1_000)
        press(Key.ButtonB); advance(gap)
        openPickerNow()
        check(pillReach() == 0) { "pill offered behind the picker: ${pillReach()}" }
        check("Core 1" in focused()) { "picker focus: ${focused()}" }
        press(Key.ButtonB); advance(1_500)
        println("BR12 midclose gap=$gap: picker=${picker != null} pill ${pillReach()} focus ${focused().take(30)}")
        check(picker == null && pillReach() == 1) { "after: picker=${picker != null} pill ${pillReach()}" }
        check(focused() == under) { "focus ${focused()}, was $under" }
        tapPill(); advance(1_500)
        check("Brightness" in focused()) { "the pill after the picker: focus ${focused()}" }
    }

    @Test fun midCloseHome40() = midClose(40)
    @Test fun midCloseHome120() = midClose(120)

    /** The same picker over Home, opened from a pinned game and closed with B: the pill is back and focus is on the game. */
    @Test fun dockAndEmulatorPickersGiveThePillBack() {
        home(MotionLevel.Normal)
        repeat(3) {
            openPickerNow(); check(pillReach() == 0)
            press(Key.ButtonB); advance(if (it == 0) 0 else 40)
        }
        advance(1_500)
        check(pillReach() == 1) { "pill ${pillReach()}" }
    }
}
