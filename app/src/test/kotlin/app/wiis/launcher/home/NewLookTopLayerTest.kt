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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** "What is drawn on top has the controller and B": layers arriving in many orders, then taken off with B. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookTopLayerTest {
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

    private fun arrive(what: String) {
        when (what) {
            "settings" -> graph.shared.openSettings(SettingsRoute("thor", "storage"))
            "confirm" -> graph.shared.openSettings(SettingsRoute("thor", "storage").copy(popup = SettingsPopup.Confirm("storage.clearArt")))
            "choice" -> graph.shared.openSettings(SettingsRoute("thor", "screen").copy(popup = SettingsPopup.Choice("screen.timeout", null)))
            "password" -> { graph.shared.setText(app.wiis.launcher.settings.TextEntry("ra.key", "Web API key", masked = true, action = "Save")); graph.shared.openSettings(SettingsRoute("thor", "storage").copy(popup = SettingsPopup.Text("ra.key"))) }
            "emulator" -> picker = EmulatorPicker(games[0], one)
            "dock" -> dock = DockPicker(0, listOf(AppEntry("Some App", ComponentName("p", "p.A"), Process.myUserHandle())))
            "bottomCloses" -> graph.shared.closeSettings()
            "quick" -> tapPill()
            "menu" -> press(Key.ButtonSelect)
            "collections" -> { press(Key.ButtonSelect); advance(1_500); compose.onNodeWithText("Add to collection").performClick() }
            "name" -> { press(Key.ButtonSelect); advance(1_500); compose.onNodeWithText("Add to collection").performClick(); advance(1_500); compose.onNodeWithText("New collection").performClick() }
        }
        compose.waitForIdle(); advance(1_500)
    }

    private fun panes(n: SemanticsNode): List<String> = generateSequence(n) { it.parent }.mapNotNull { it.config.getOrNull(SemanticsProperties.PaneTitle) }.toList()

    /** Which layer has the controller. "nothing": no focus a screen reader or a player could see. */
    private fun holder(): String {
        val f = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
        if (f.size != 1) return if (f.isEmpty()) "nothing" else "${f.size} things"
        val pane = panes(f[0]).firstOrNull()
        return when {
            pane == "Play Game 1 with\u2026" -> "emulator"
            pane == "App for this spot" -> "dock"
            pane == "Quick settings" -> "quick"
            pane == "Web API key" -> "password"
            pane == "Clear box art?" -> "confirm"
            pane == "Screen off after" -> "choice"
            pane == "Add to collection" -> "collections"
            pane == "New collection" -> "name"
            pane != null -> "menu"
            Regex("Game \\d|Game Boy|Jump back in|Docked").containsMatchIn(words(f[0])) -> "home"
            graph.shared.settings.value != null -> "settings"
            else -> "home"
        }
    }

    private fun layers(): String = listOfNotNull(
        picker?.let { "emulator" }, dock?.let { "dock" },
        graph.shared.settings.value?.let { r -> "settings(${r.card ?: "landing"}${r.popup?.let { "+popup" } ?: ""})" },
    ).joinToString(",")

    private fun atHome() = holder() == "home" && graph.shared.settings.value == null && picker == null && dock == null

    /** [steps]: what arrives, each with who must then have the controller. Then B until Home, noting every step. */
    private fun script(name: String, level: MotionLevel, vararg steps: Pair<String, String>) {
        home(level)
        val wrong = mutableListOf<String>()
        val log = mutableListOf<String>()
        for ((what, top) in steps) {
            arrive(what)
            val h = holder()
            log += "$what -> $h [${layers()}]"
            if (h != top) wrong += "after $what: $h has the controller, $top is on top"
        }
        var presses = 0
        while (presses < 7 && !atHome()) {
            val before = holder()
            val was = layers()
            back(); presses++
            val now = holder()
            log += "B on $before -> $now [${layers()}]"
            if (now == "nothing" || now.endsWith("things")) { wrong += "B on $before: $now has the controller"; break }
            if (before == now && was == layers() && before != "settings") { wrong += "B on $before did nothing"; break }
            if (before == "emulator" && picker != null) wrong += "B left the emulator picker up"
            if (before == "dock" && dock != null) wrong += "B left the dock picker up"
            // B on a picker or the quick panel takes that layer only.
            if (before in listOf("emulator", "dock", "quick") && was.substringAfter("settings", "") != layers().substringAfter("settings", "")) wrong += "B on $before also moved Settings: $was -> ${layers()}"
        }
        if (!atHome()) wrong += "not back on Home: ${holder()} [${layers()}]"
        if (launched.isNotEmpty()) wrong += "launched $launched"
        println("FOCUS $name: ${log.joinToString("; ")}")
        check(wrong.isEmpty()) { "$name: ${wrong.joinToString("; ")} || ${log.joinToString("; ")}" }
    }

    private val n = MotionLevel.Normal

    @Test fun s01() = script("settings, quick, emulator", n, "settings" to "settings", "quick" to "quick", "emulator" to "emulator")
    @Test fun s02() = script("quick, emulator", n, "quick" to "quick", "emulator" to "emulator")
    @Test fun s03() = script("quick, dock", n, "quick" to "quick", "dock" to "dock")
    @Test fun s04() = script("quick, settings", n, "quick" to "quick", "settings" to "quick")
    @Test fun s05() = script("quick, settings, emulator", n, "quick" to "quick", "settings" to "quick", "emulator" to "emulator")
    @Test fun s06() = script("confirm, emulator", n, "confirm" to "confirm", "emulator" to "emulator")
    @Test fun s07() = script("choice, dock", n, "choice" to "choice", "dock" to "dock")
    @Test fun s08() = script("emulator, confirm", n, "emulator" to "emulator", "confirm" to "emulator")
    @Test fun s09() = script("emulator, settings", n, "emulator" to "emulator", "settings" to "emulator")
    @Test fun s10() = script("menu, settings", n, "menu" to "menu", "settings" to "settings")
    @Test fun s11() = script("collections, settings", n, "collections" to "collections", "settings" to "settings")
    @Test fun s12() = script("name, confirm", n, "name" to "name", "confirm" to "confirm")
    @Test fun s13() = script("menu, emulator", n, "menu" to "menu", "emulator" to "emulator")
    @Test fun s14() = script("name, dock", n, "name" to "name", "dock" to "dock")
    @Test fun s15() = script("menu, settings, emulator", n, "menu" to "menu", "settings" to "settings", "emulator" to "emulator")
    @Test fun s16() = script("settings, quick, bottom closes", n, "settings" to "settings", "quick" to "quick", "bottomCloses" to "quick")
    @Test fun s17() = script("confirm, bottom closes", n, "confirm" to "confirm", "bottomCloses" to "home")
    @Test fun s18() = script("settings, emulator, bottom closes", n, "settings" to "settings", "emulator" to "emulator", "bottomCloses" to "emulator")
    @Test fun s19() = script("settings, closes, again", n, "settings" to "settings", "bottomCloses" to "home", "settings" to "settings", "emulator" to "emulator")
    @Test fun s20() = script("settings, emulator, confirm asked, closes", n, "settings" to "settings", "emulator" to "emulator", "confirm" to "emulator", "bottomCloses" to "emulator")
    @Test fun s21() = script("off: settings, quick, emulator", MotionLevel.Off, "settings" to "settings", "quick" to "quick", "emulator" to "emulator")
    @Test fun s22() = script("off: confirm, emulator", MotionLevel.Off, "confirm" to "confirm", "emulator" to "emulator")
    @Test fun s23() = script("off: menu, settings", MotionLevel.Off, "menu" to "menu", "settings" to "settings")
    @Test fun s24() = script("calm: quick, emulator", MotionLevel.Calm, "quick" to "quick", "emulator" to "emulator")
    @Test fun s25() = script("calm: choice, dock, bottom closes", MotionLevel.Calm, "choice" to "choice", "dock" to "dock", "bottomCloses" to "dock")

    @Test fun s26() = script("password, emulator", n, "password" to "password", "emulator" to "emulator")
    @Test fun s27() = script("password, dock, bottom closes", n, "password" to "password", "dock" to "dock", "bottomCloses" to "dock")

    /** A layer arriving while the one before is still on its way out. */
    private fun midway(name: String, first: () -> Unit, then: String, top: String) {
        home(n)
        first()
        advance(60)
        arrive(then)
        advance(1_500)
        println("FOCUS $name: ${holder()} [${layers()}]")
        check(holder() == top) { "$name: ${holder()} has the controller, $top is on top [${layers()}]" }
    }

    @Test fun m1() = midway("quick closing, emulator", { arrive("quick"); press(Key.ButtonB) }, "emulator", "emulator")
    @Test fun m2() = midway("settings closing, emulator", { arrive("settings"); graph.shared.closeSettings() }, "emulator", "emulator")
    @Test fun m3() = midway("settings closing, settings again", { arrive("settings"); graph.shared.closeSettings() }, "settings", "settings")
    @Test fun m4() = midway("popup closing as Settings goes", { arrive("confirm"); press(Key.ButtonB) }, "bottomCloses", "home")
    @Test fun m5() = midway("picker closing, settings", { arrive("emulator"); press(Key.ButtonB) }, "settings", "settings")
    @Test fun m6() = midway("quick closing as Settings goes", { arrive("settings"); arrive("quick"); press(Key.ButtonB) }, "bottomCloses", "home")
}
