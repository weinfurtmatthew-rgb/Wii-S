package app.wiis.launcher.breaker

import androidx.compose.runtime.CompositionLocalProvider
import app.wiis.launcher.home.DockPicker
import app.wiis.launcher.home.DockPickerDialog
import app.wiis.launcher.home.EmulatorOption
import app.wiis.launcher.home.EmulatorPicker
import app.wiis.launcher.home.EmulatorPickerDialog
import app.wiis.launcher.home.HeroActions
import app.wiis.launcher.home.HeroFocus
import app.wiis.launcher.home.HeroHomeScreen
import app.wiis.launcher.home.HomeUiState
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.Section
import app.wiis.launcher.home.SystemEntry
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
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
class BreakerR13HandoverTest {
    @get:Rule val compose = createComposeRule()

    private val graph: AppGraph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph
    private val launched = mutableListOf<String>()
    private val done = mutableListOf<String>()
    private var dockApps by mutableStateOf(emptyList<AppEntry>())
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
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: SettingsRoute) = graph.shared.openSettings(route)
            override fun launchGame(game: Game) { launched += game.title }
            override fun togglePin(game: Game, fromRow: Boolean) { done += "pin/unpin ${game.title}" }
            override fun openPicker(game: Game) { done += "picker for ${game.title}" }
            override fun launchApp(app: AppEntry) { done += "launched app ${app.label}" }
            // As the view model: an applied request is gone.
            override fun focusApplied() { asked = null }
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

    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    /** Select on Jump back in: the menu, then the bottom screen opens Settings. */
    private fun menuUnderSettings() {
        home(MotionLevel.Normal)
        press(Key.ButtonSelect); advance(1_500)
        check(ids("Wii-s settings").isNotEmpty()) { "harness: no menu" }
        println("BR13 menu: ${focused().take(40)}")
        openSettings(SettingsRoute("thor", "storage"))
        compose.onRoot().captureRoboImage(File(out, "br13-menu-under-settings.png").path)
        println("BR13 menu then settings: focus ${focused().take(60)}")
    }

    @Test fun aWithTheMenuUnderSettingsDoesNothing() {
        menuUnderSettings()
        press(Key.ButtonA); advance(1_500)
        println("BR13 after A: launched=$launched settings=${graph.shared.settings.value != null} focus ${focused().take(60)}")
        check(launched.isEmpty() && done.isEmpty()) { "Settings is on screen and A did, from the menu hidden under it: launched $launched, $done" }
    }

    @Test fun theMenuUnderSettingsDoesNotHaveTheController() {
        menuUnderSettings()
        check("Storage" in focused() || "Clear box art" in focused() || "Manage storage" in focused()) { "Settings is on screen and the controller is on ${focused()}" }
    }

    @Test fun settingsStaysReadableOverAMenu() {
        menuUnderSettings()
        val rows = rows()
        println("BR13 rows reachable over the menu: ${reachable(rows)} of ${rows.size}")
        check(rows.isNotEmpty() && reachable(rows) == rows.size) { "Settings is what shows, and a screen reader gets ${reachable(rows)} of ${rows.size} of its rows" }
    }

    /** Both orders, then Settings closed with B as many times as it takes: Home has its item again. */
    private fun homeGetsItBack(pickerFirst: Boolean?) {
        home(MotionLevel.Normal)
        press(Key.DirectionDown); advance(400); press(Key.DirectionRight); advance(400)
        val was = focused()
        if (pickerFirst == true) openPickerNow()
        openSettings(SettingsRoute("thor", "storage"))
        if (pickerFirst == true) back()
        var n = 0
        while (graph.shared.settings.value != null && n++ < 4) back()
        println("BR13 home back pickerFirst=$pickerFirst: was ${was.take(30)} now ${focused().take(30)}")
        check(focused() == was) { "focus ${focused()}, was $was" }
    }

    @Test fun homeGetsItsItemBackPickerFirst() = homeGetsItBack(true)
    /** Control: no picker at all, Settings opened from the bottom screen and closed. */
    @Test fun homeGetsItsItemBackNoPicker() = homeGetsItBack(null)

    /** The bottom screen closes Settings while the picker is still up, then B, [gap] ms later. */
    private fun settingsGoneUnderThePicker(gap: Int) {
        home(MotionLevel.Normal)
        press(Key.DirectionDown); advance(400); press(Key.DirectionRight); advance(400)
        val was = focused()
        openPickerNow(); openSettings(SettingsRoute("thor", "storage"))
        graph.shared.closeSettings(); compose.waitForIdle(); advance(gap)
        back()
        println("BR13 closed under picker gap=$gap: picker=${picker != null} focus ${focused().take(30)}")
        check(picker == null && focused() == was) { "picker=${picker != null} focus ${focused()}, was $was" }
    }

    @Test fun settingsClosedUnderThePickerAtOnce() = settingsGoneUnderThePicker(40)
    @Test fun settingsClosedUnderThePickerSettled() = settingsGoneUnderThePicker(1_500)

    /** The bottom screen opens, closes and opens Settings again quickly, both around a picker. */
    private fun rapid(gap: Int) {
        home(MotionLevel.Normal)
        openPickerNow()
        repeat(3) {
            graph.shared.openSettings(SettingsRoute("thor", "storage")); compose.waitForIdle(); advance(gap)
            graph.shared.closeSettings(); compose.waitForIdle(); advance(gap)
        }
        openSettings(SettingsRoute("thor", "storage")); back()
        println("BR13 rapid gap=$gap: picker=${picker != null} focus ${focused().take(30)}")
        onSettings("after quick open and close, gap $gap")
    }

    @Test fun rapidAt40() = rapid(40)
    @Test fun rapidAt150() = rapid(150)

    /** B on the picker and, before Settings has its focus back, A. */
    private fun aRightAfterB(gap: Int, settingsFirst: Boolean) {
        home(MotionLevel.Normal)
        if (settingsFirst) storage()
        openPickerNow()
        if (!settingsFirst) openSettings(SettingsRoute("thor", "storage"))
        press(Key.ButtonB); advance(gap); press(Key.ButtonA); advance(1_500)
        println("BR13 A $gap ms after B, settingsFirst=$settingsFirst: launched=$launched picker=${picker != null} popup=${graph.shared.settings.value?.popup} focus ${focused().take(30)}")
        check(launched.isEmpty() && !focused().contains("Game ") && focused().isNotEmpty()) { "launched $launched focus ${focused()}" }
    }

    @Test fun aRightAfterBPickerFirst() = aRightAfterB(0, false)
    @Test fun aRightAfterBSettingsFirst() = aRightAfterB(0, true)
    @Test fun aSoonAfterBPickerFirst() = aRightAfterB(40, false)

    /** Quick panel up, the bottom screen opens Settings, B closes the panel: the controller is in Settings. */
    @Test fun quickPanelThenSettingsThenB() {
        home(MotionLevel.Normal)
        tapPill(); advance(1_000)
        openSettings(SettingsRoute("thor", "storage")); back()
        println("BR13 quick then settings, B: settings=${graph.shared.settings.value != null} focus ${focused().take(40)}")
        onSettings("quick panel closed over Settings")
    }

    /** Focus on a dock app, Select (Open comes first), the bottom screen opens Settings, A. */
    @Test fun aWithSettingsOnScreenOpensNoApp() {
        dockApps = listOf(AppEntry("Camera", ComponentName("p", "p.A"), Process.myUserHandle()))
        asked = HeroFocus(HomeViewModel.dockKey(0), 7L)
        home(MotionLevel.Normal)
        println("BR13 dock start: ${focused()}")
        press(Key.ButtonSelect); advance(1_500)
        openSettings(SettingsRoute("thor", "storage"))
        println("BR13 dock menu under settings: focus ${focused().take(40)}")
        press(Key.ButtonA); advance(1_500)
        println("BR13 dock menu after A: done=$done settings=${graph.shared.settings.value != null}")
        check(done.isEmpty()) { "Settings is on screen and A did: $done" }
    }

    /** The same with the collection picker, which also sits under Settings. */
    @Test fun theCollectionPickerUnderSettingsDoesNotHaveTheController() {
        home(MotionLevel.Normal)
        press(Key.ButtonSelect); advance(1_500)
        press(Key.DirectionDown); advance(300)
        check("Add to collection" in focused()) { "harness: ${focused()}" }
        press(Key.ButtonA); advance(1_500)
        println("BR13 collection picker: ${focused().take(40)}")
        openSettings(SettingsRoute("thor", "storage"))
        val at = focused()
        println("BR13 collection picker under settings: focus ${at.take(40)}")
        check("Storage" in at || "Clear box art" in at || "Manage storage" in at) { "Settings is on screen and the controller is on $at" }
    }

    @Test fun settingsClosedUnderThePickerAt100() = settingsGoneUnderThePicker(100)
    @Test fun settingsClosedUnderThePickerAt200() = settingsGoneUnderThePicker(200)
    @Test fun settingsClosedUnderThePickerAt300() = settingsGoneUnderThePicker(300)
}
