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

/** More orders than the builder's: the other motion levels, a popup twice, and where Home ends up once Settings has gone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookFocusOrdersTest {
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

    private fun home(level: MotionLevel) {
        graph.setAppearance("light")
        graph.shared.closeSettings()
        val actions = object : HeroActions by NoActions {
            // As the view model does: a focus request is used once.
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
                            systems = listOf(SystemEntry("gba", "Game Boy Advance", 6)), dock = listOf(AppEntry("Docked", ComponentName("d", "d.A"), Process.myUserHandle())),
                        ).copy(settings = r, picker = picker, dockPicker = dock, heroFocus = asked)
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

    private fun openDockNow() { dock = DockPicker(0, listOf(AppEntry("Some App", ComponentName("p", "p.A"), Process.myUserHandle()))); advance(1_500) }

    private fun both(level: MotionLevel) {
        home(level)
        openPickerNow(); openSettings(SettingsRoute("thor", "storage")); back()
        onSettings("$level: picker then Settings")
    }

    @Test fun pickerThenSettingsWithMotionOff() = both(MotionLevel.Off)
    @Test fun pickerThenSettingsWithCalmMotion() = both(MotionLevel.Calm)

    @Test fun aPickerTwiceOverSettings() {
        home(MotionLevel.Normal)
        storage()
        val was = focused()
        openPickerNow(); back(); openDockNow(); back(); openPickerNow(); back()
        check(focused() == was) { "focus ${focused()}, was $was" }
        onSettings("three pickers")
    }

    /** The bottom screen asks for an emulator while the quick panel is up over Settings. */
    @Test fun theQuickPanelOverSettingsThenAPicker() {
        home(MotionLevel.Normal)
        storage()
        tapPill(); advance(1_500)
        println("FOCUS qp: panel '${focused().take(50)}'")
        openPickerNow()
        println("FOCUS qp: picker asked, focus '${focused().take(50)}'")
        for (i in 1..3) {
            back()
            println("FOCUS qp: after B $i picker=${picker != null} settings=${graph.shared.settings.value != null} focus '${focused().take(60)}' panel=${ids("All settings").size}")
            if (picker == null) break
        }
        for (k in listOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionRight, Key.ButtonA)) {
            press(k); advance(800)
            println("FOCUS qp: after $k picker=${picker != null} launched=$launched focus '${focused().take(60)}' route ${graph.shared.settings.value}")
        }
        check(picker == null) { "three Bs did not close the picker: ${focused()}" }
        check(!focused().contains("Game ") && focused().isNotEmpty()) { "focus after the picker closed: '${focused()}'" }
        onSettings("quick panel, then picker")
    }

    /** Home's own focus once Settings has gone: the one thing it was on before. */
    private fun homeAgain(what: String, was: String) {
        var left = 4
        while (graph.shared.settings.value != null && left-- > 0) back()
        advance(1_500)
        check(graph.shared.settings.value == null) { "$what: Settings stays" }
        println("FOCUS $what: was $was now ${focused()}")
        check(focused() == was) { "$what: Home focus ${focused()}, was $was" }
    }

    @Test fun homeGetsItsFocusBackAfterAPickerThenSettings() {
        home(MotionLevel.Normal)
        press(Key.DirectionDown); advance(800)
        val was = focused()
        openPickerNow(); openSettings(SettingsRoute("thor", "storage")); back()
        homeAgain("picker then Settings", was)
    }

    @Test fun homeGetsItsFocusBackAfterSettingsFromTheBottomScreen() {
        home(MotionLevel.Normal)
        press(Key.DirectionDown); advance(800); press(Key.DirectionRight); advance(800)
        val was = focused()
        openSettings(SettingsRoute("thor", "storage"))
        homeAgain("plain Settings", was)
    }

    /** The dock picker's focus request is made under Settings, so it waits until Settings has gone. */
    @Test fun theDockSpotIsAskedForOnceSettingsHasGone() {
        home(MotionLevel.Normal)
        storage()
        openDockNow(); back()
        onSettings("dock picker over Settings")
        var left = 4
        while (graph.shared.settings.value != null && left-- > 0) back()
        advance(1_500)
        println("FOCUS after dock picker under Settings: ${focused()}")
        check(graph.shared.settings.value == null && focused().isNotEmpty()) { "focus ${focused()}" }
    }
}
