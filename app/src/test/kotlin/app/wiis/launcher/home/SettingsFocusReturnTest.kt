package app.wiis.launcher.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.collection.IntObjectMap
import android.content.ComponentName
import android.os.Process
import app.wiis.system.AppEntry
import app.wiis.emulator.EmulatorChoice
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.screenshots.NoActions
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsPopup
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
 * A popup of Home's that is up while the bottom screen opens Settings (or that comes over Settings): when it
 * closes, the controller is in Settings, never on Home underneath, where A would start a game.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class SettingsFocusReturnTest {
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

    private var dock by mutableStateOf<DockPicker?>(null)
    private var dockApps by mutableStateOf(emptyList<AppEntry>())

    private fun home(level: MotionLevel) {
        graph.setAppearance("light")
        graph.shared.closeSettings()
        val actions = object : HeroActions by NoActions {
            // As the view model: an applied request is gone.
            override fun focusApplied() { asked = null }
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
                            systems = listOf(SystemEntry("gba", "Game Boy Advance", 6)), 
                        ).copy(settings = r, picker = picker, dockPicker = dock, heroFocus = asked, dock = dockApps)
                        Box(Modifier.fillMaxSize()) {
                            HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { route, close ->
                                SettingsScreen(route, onClose = close, onPickRomFolder = {})
                            }
                            picker?.let { p -> EmulatorPickerDialog(p, {}, { picker = null }) }
                            // As the view model closes it: focus is asked back to the dock spot.
                            dock?.let { p -> DockPickerDialog(p, null, {}, { dock = null; asked = HeroFocus(HomeViewModel.dockKey(p.slot), 2L) }) }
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

    private var asked by mutableStateOf<HeroFocus?>(HeroFocus(HomeViewModel.KEY_HERO, 1L))

    /** Settings is what has the controller: A starts no game and focus is on nothing of Home's. */
    private fun onSettings(what: String) {
        check(graph.shared.settings.value != null) { "$what: Settings closed" }
        check(!focused().contains("Game ") && focused().isNotEmpty()) { "$what: focus ${focused()}" }
        press(Key.ButtonA); advance(1_000)
        check(launched.isEmpty()) { "$what: launched $launched" }
    }

    private fun openSettings(route: SettingsRoute) { graph.shared.openSettings(route); compose.waitForIdle(); advance(1_500) }
    private fun back() { press(Key.ButtonB); advance(1_500) }

    @Test fun emulatorPickerThenSettingsOnAPage() {
        home(MotionLevel.Normal)
        openPickerNow(); openSettings(SettingsRoute("thor", "storage")); back()
        check(picker == null)
        onSettings("page")
    }

    @Test fun emulatorPickerThenSettingsLanding() {
        home(MotionLevel.Normal)
        openPickerNow(); openSettings(SettingsRoute()); back()
        onSettings("landing")
    }

    @Test fun emulatorPickerThenSettingsCard() {
        home(MotionLevel.Normal)
        openPickerNow(); openSettings(SettingsRoute("thor", "storage").copy(page = null)); back()
        check("Manage storage" in focused() || "Storage" in focused()) { "not on the asked row: ${focused()}" }
        onSettings("card")
    }

    /** Settings first: the controller goes back to the very control it was on. */
    @Test fun settingsThenEmulatorPicker() {
        home(MotionLevel.Normal)
        storage()
        val was = focused()
        openPickerNow(); back()
        check(focused() == was) { "focus ${focused()}, was $was" }
        onSettings("settings first")
    }

    private fun openDockNow() { dock = DockPicker(0, listOf(AppEntry("Some App", ComponentName("p", "p.A"), Process.myUserHandle()))); advance(1_500) }

    @Test fun dockPickerThenSettings() {
        home(MotionLevel.Normal)
        openDockNow(); openSettings(SettingsRoute("thor", "storage")); back()
        check(dock == null)
        onSettings("dock picker")
    }

    @Test fun settingsThenDockPicker() {
        home(MotionLevel.Normal)
        storage()
        val was = focused()
        openDockNow(); back()
        check(focused() == was) { "focus ${focused()}, was $was" }
        onSettings("dock picker over Settings")
    }

    @Test fun menuThenSettings() {
        home(MotionLevel.Normal)
        press(Key.ButtonSelect); advance(1_500)
        check(ids("Wii-s settings").isNotEmpty()) { "harness: no menu" }
        openSettings(SettingsRoute("thor", "storage")); back()
        check(ids("Wii-s settings").isEmpty()) { "menu still up" }
        onSettings("menu")
    }

    @Test fun quickPanelThenSettings() {
        home(MotionLevel.Normal)
        tapPill(); advance(1_000)
        openSettings(SettingsRoute("thor", "storage")); back()
        if (graph.shared.settings.value != null) onSettings("quick panel")
    }

    /** A popup of Settings' own under the picker: it takes the controller when the picker goes. */
    @Test fun aSettingsChoiceUnderThePicker() {
        home(MotionLevel.Normal)
        openPickerNow()
        openSettings(SettingsRoute("thor", "screen").copy(page = null, popup = SettingsPopup.Choice("screen.timeout", null)))
        back()
        check(picker == null && graph.shared.settings.value?.popup is SettingsPopup.Choice) { "picker=${picker != null} route=${graph.shared.settings.value}" }
        check(!focused().contains("Game ") && focused().isNotEmpty()) { "focus ${focused()}" }
        back()
        onSettings("after the choice popup")
    }

    /** The name field (from the collection picker) is closed by Settings like the menu it came from. */
    @Test fun nameFieldThenSettings() {
        home(MotionLevel.Normal)
        press(Key.ButtonSelect); advance(1_500)
        press(Key.DirectionDown); advance(300)
        press(Key.ButtonA); advance(1_500)
        press(Key.ButtonA); advance(1_500)
        check(ids("New collection").isNotEmpty()) { "harness: no name field, ${focused()}" }
        openSettings(SettingsRoute("thor", "storage"))
        check(ids("New collection").isEmpty()) { "the name field is still up" }
        onSettings("name field")
    }

    /** The bottom screen closes Settings with the quick panel still up; B, at once or later: the same tile. */
    private fun settingsGoneUnderTheQuickPanel(gap: Int) {
        home(MotionLevel.Normal)
        press(Key.DirectionDown); advance(400); press(Key.DirectionRight); advance(400)
        val was = focused()
        tapPill(); advance(1_000)
        openSettings(SettingsRoute("thor", "storage"))
        graph.shared.closeSettings(); compose.waitForIdle(); advance(gap)
        back()
        check(focused() == was) { "focus ${focused()}, was $was" }
    }

    @Test fun settingsClosedUnderTheQuickPanelAtOnce() = settingsGoneUnderTheQuickPanel(40)
    @Test fun settingsClosedUnderTheQuickPanelSettled() = settingsGoneUnderTheQuickPanel(1_500)

    /** The dock picker closes while Settings is still shrinking: the dock spot it was opened from has the controller. */
    @Test fun settingsClosedUnderTheDockPicker() {
        dockApps = listOf(AppEntry("Camera", ComponentName("p", "p.A"), Process.myUserHandle()))
        asked = HeroFocus(HomeViewModel.dockKey(0), 7L)
        home(MotionLevel.Normal)
        val was = focused()
        check("Game " !in was && was.isNotEmpty()) { "harness: not on the dock: $was" }
        openDockNow(); openSettings(SettingsRoute("thor", "storage"))
        graph.shared.closeSettings(); compose.waitForIdle(); advance(40)
        back()
        check(dock == null && focused() == was) { "focus ${focused()}, was $was" }
    }

    /** The picker is drawn on top: it has the controller and B, whatever was up under it. */
    private fun pickerOnTop(what: String) {
        openPickerNow()
        check("Core 1" in focused()) { "$what: the picker on top has no focus: ${focused()}" }
        back()
        check(picker == null) { "$what: B did not close the picker" }
    }

    @Test fun aPickerOverASettingsChoice() {
        home(MotionLevel.Normal)
        openSettings(SettingsRoute("thor", "screen").copy(page = null, popup = SettingsPopup.Choice("screen.timeout", null)))
        pickerOnTop("choice")
        check(graph.shared.settings.value?.popup is SettingsPopup.Choice && !focused().contains("Game ") && focused().isNotEmpty()) { "focus ${focused()}" }
        back()
        check(graph.shared.settings.value?.popup == null) { "B did not close the choice popup under: ${focused()}" }
        onSettings("after the choice")
    }

    @Test fun aPickerOverTheQuickPanelOnHome() {
        home(MotionLevel.Normal)
        press(Key.DirectionDown); advance(400); press(Key.DirectionRight); advance(400)
        val was = focused()
        tapPill(); advance(1_000)
        pickerOnTop("quick panel")
        check(ids("All settings").isEmpty() && focused() == was) { "focus ${focused()}, was $was" }
    }

    @Test fun aPickerOverAHomeMenu() {
        home(MotionLevel.Normal)
        press(Key.ButtonSelect); advance(1_500)
        pickerOnTop("menu")
        check(ids("Wii-s settings").isEmpty() && focused().contains("Game 1")) { "focus ${focused()}" }
    }
}
