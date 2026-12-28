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
class BreakerR11A11yTest {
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

    @Test fun homeStaysOutOfReachUnderSettings() {
        home(MotionLevel.Normal)
        val items = homeItems()
        storage()
        println("BR11 settings, no popup: ${reachable(items)} of ${items.size} Home items reachable")
        check(reachable(items) == 0) { "${reachable(items)} Home items reachable under Settings" }
    }

    @Test fun homeStaysOutOfReachUnderASettingsPopup() {
        home(MotionLevel.Normal)
        val items = homeItems()
        storage()
        press(Key.ButtonA); advance(1_500)
        check("Cancel" in focused()) { "harness: ${focused()}" }
        println("BR11 settings popup: ${reachable(items)} of ${items.size} Home items reachable")
        check(reachable(items) == 0) { "behind the confirm popup a screen reader reaches ${reachable(items)} items of Home, which Settings covers" }
    }

    @Test fun homeStaysOutOfReachUnderTheQuickPanelOverSettings() {
        home(MotionLevel.Normal)
        val items = homeItems()
        storage()
        tapPill(); advance(1_500)
        check("Brightness" in focused()) { "harness: ${focused()}" }
        println("BR11 quick over settings: ${reachable(items)} of ${items.size} Home items reachable")
        check(reachable(items) == 0) { "behind the quick panel over Settings a screen reader reaches ${reachable(items)} items of Home" }
    }

    @Test fun theSettingsRowsComeBackAfterStackedAndReopenedPopups() {
        home(MotionLevel.Normal)
        storage()
        val rows = ids("Clear box art") + ids("Manage storage") + ids("Bluetooth")
        check(rows.size >= 3 && reachable(rows) == rows.size) { "harness: ${rows.size} rows, ${reachable(rows)} reachable" }
        press(Key.ButtonA); advance(1_000)
        check(reachable(rows) == 0) { "${reachable(rows)} rows reachable behind the popup" }
        press(Key.ButtonB); advance(80); press(Key.ButtonA); advance(1_000); press(Key.ButtonB); advance(1_000)
        tapPill(); advance(1_000); press(Key.ButtonB); advance(80); tapPill(); advance(1_000); press(Key.ButtonB); advance(1_500)
        val now = ids("Clear box art") + ids("Manage storage") + ids("Bluetooth")
        println("BR11 rows after: ${reachable(now)} of ${now.size}")
        check(now.size == rows.size && reachable(now) == now.size) { "after closing, ${reachable(now)} of ${now.size} rows reachable" }
    }

    @Test fun homeComesBackAfterTheQuickPanelAndThePicker() {
        home(MotionLevel.Normal)
        val items = homeItems()
        tapPill(); advance(1_000); press(Key.ButtonB); advance(80); tapPill(); advance(1_000)
        check(reachable(items) == 0) { "${reachable(items)} reachable behind the panel" }
        press(Key.ButtonB); advance(1_500)
        check(reachable(homeItems()) == items.size)
        picker = EmulatorPicker(games[0], listOf(EmulatorOption(EmulatorChoice("e1"), "Core 1", true))); advance(1_500)
        check(reachable(items) == 0) { "${reachable(items)} reachable behind the picker" }
        press(Key.ButtonB); advance(1_500)
        println("BR11 home after: ${reachable(items)} of ${items.size}")
        check(reachable(homeItems()) == items.size)
    }

    @Test fun behindAPickerTheStatusPillIsNotOffered() {
        home(MotionLevel.Normal)
        val pill = ids("Quick settings")
        check(reachable(pill) == 1) { "harness: ${pill.size} pill nodes" }
        picker = EmulatorPicker(games[0], listOf(EmulatorOption(EmulatorChoice("e1"), "Core 1", true))); advance(1_500)
        if (reachable(ids("Quick settings")) == 0) return
        // What a double tap with TalkBack does.
        view().accessibilityNodeProvider.performAction(pill.single(), AccessibilityNodeInfo.ACTION_CLICK, null)
        compose.waitForIdle(); advance(1_500)
        val panel = compose.onAllNodesWithText("All settings").fetchSemanticsNodes().size
        println("BR11 picker: pill reachable, clicked, panel nodes=$panel focus=${focused().take(40)}")
        press(Key.ButtonB); advance(1_500)
        println("BR11 picker: after one B picker=${picker != null} panel nodes=${compose.onAllNodesWithText("All settings").fetchSemanticsNodes().size}")
        check(false) { "behind the emulator picker a screen reader reaches Quick settings; activating it opens the panel under the picker ($panel)" }
    }
}
