package app.wiis.launcher.breaker

import android.app.Application
import android.content.ComponentName
import android.os.Process
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.Game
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
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.screenshots.NoActions
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Breaker, after the first review: the emulator and dock pickers as popups on the screen. Run with -Pscreenshots. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class BreakerR7PickerTest {
    @get:Rule val compose = createComposeRule()

    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val launched = mutableListOf<String>()
    private var picked: String? = null

    private fun app(label: String) = AppEntry(label, ComponentName("sample.${label.lowercase().replace(' ', '.')}", "sample.Main"), Process.myUserHandle())

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun focused(): SemanticsNode? = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

    private fun name(n: SemanticsNode?): String = if (n == null) "nothing" else
        (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "a node without text at ${n.boundsInRoot}")

    private fun inPopup(n: SemanticsNode?): Boolean {
        var at = n
        while (at != null) {
            if (at.config.getOrNull(SemanticsProperties.TestTag) == "popup") return true
            at = at.parent
        }
        return false
    }

    private fun key(k: Key) {
        compose.onAllNodes(isFocused())[0].performKeyInput { pressKey(k) }
        settle()
    }

    /** Home with its pickers, put together as HeroHome does it: the pickers follow HeroHomeScreen on the same screen. */
    private fun dockHome(apps: List<AppEntry>, dock: List<AppEntry>) {
        var state by mutableStateOf(
            HomeUiState(
                library = LibraryStatus.Ready,
                hero = Game("sample:gba/a", "sample", "a", "A", "a.rom", "gba", 1),
                systems = listOf(SystemEntry("gba", "Game Boy Advance", 1)),
                dock = dock,
                apps = apps,
                heroFocus = HeroFocus(HomeViewModel.dockKey(0), 1L),
            ),
        )
        val actions = object : HeroActions by NoActions {
            override fun launchApp(app: AppEntry) { launched += app.label }
            override fun openDockPicker(slot: Int) { state = state.copy(dockPicker = DockPicker(slot, apps)) }
            override fun focusApplied() { state = state.copy(heroFocus = null) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) {
                    HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                    state.dockPicker?.let { p ->
                        DockPickerDialog(p, state.dock.getOrNull(p.slot), onPick = { picked = it.label; state = state.copy(dockPicker = null) }, onDismiss = { state = state.copy(dockPicker = null) })
                    }
                }
            }
        }
        settle()
    }

    private fun openDockPickerOn(currentIndex: Int) {
        val apps = (0 until 40).map { app("App %02d".format(it)) }
        dockHome(apps, listOf(apps[currentIndex], apps[1], apps[2]))
        check(focused() != null && !inPopup(focused())) { "setup: a dock app has focus on Home, not ${name(focused())}" }
        // Y on the dock app.
        key(Key.ButtonY)
        compose.onNodeWithTag("popup").assertExists()
        compose.onRoot().captureRoboImage(File(out, "br7-dock-picker-$currentIndex.png").path)
    }

    /** The app already on the dock is far down the alphabet: the picker must still take the buttons. */
    @Test fun dockPickerTakesFocusWhenTheCurrentAppIsFarDownTheList() {
        openDockPickerOn(30)
        val at = focused()
        val before = name(at)
        val inside = inPopup(at)
        if (at != null) key(Key.ButtonA)
        check(inside) { "with the picker open focus is on $before behind it; A then launched $launched (picked $picked)" }
    }

    /** The same, then moving: nothing behind the picker is ever reached. */
    @Test fun dockPickerKeepsTheButtonsWhenTheCurrentAppIsFarDownTheList() {
        openDockPickerOn(30)
        val reached = mutableListOf<String>()
        for (k in listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionUp, Key.DirectionUp)) {
            if (focused() == null) break
            key(k)
            if (!inPopup(focused())) reached += name(focused())
        }
        if (focused() != null) key(Key.ButtonA)
        check(reached.isEmpty() && launched.isEmpty()) { "under the open picker the d-pad reached $reached and A launched $launched" }
    }

    /** Control: with the current app in the first row the picker does take focus. */
    @Test fun dockPickerTakesFocusWhenTheCurrentAppIsNearTheTop() {
        openDockPickerOn(0)
        check(inPopup(focused()) && name(focused()).contains("App 00")) { "focus is on ${name(focused())}" }
    }

    private fun emulators(count: Int): List<EmulatorOption> = (1..count).map {
        EmulatorOption(EmulatorChoice("e$it"), "RetroArch · Very Long Core Name Number $it", it % 2 == 1)
    }

    private fun emulatorPicker(count: Int) {
        val game = Game("sample:gba/a", "sample", "a", "The Extremely Long Title of a Game That Goes On and On: Special Edition (Revision 2)", "a.rom", "gba", 1)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) {
                    EmulatorPickerDialog(EmulatorPicker(game, emulators(count)), { picked = it.emulator }, {})
                }
            }
        }
        settle()
    }

    /** Every row can be reached with Down, is whole on screen when it has focus, and Cancel is after the last. */
    private fun walkEmulators(tag: String) {
        emulatorPicker(9)
        val screen = compose.onRoot().fetchSemanticsNode().size
        val seen = mutableListOf<String>()
        val cut = mutableListOf<String>()
        for (step in 0..11) {
            val at = focused()
            val label = name(at)
            seen += label.substringAfter("Number ", label)
            if (at != null) {
                val b = at.boundsInRoot
                if (b.height < at.size.height - 1 || b.top < 0 || b.bottom > screen.height) cut += "$label shown $b of ${at.size}"
            }
            if (step == 3) compose.onRoot().captureRoboImage(File(out, "br7-emulators-$tag.png").path)
            key(Key.DirectionDown)
        }
        val popup = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
        println("BR7 $tag screen=$screen popup=$popup seen=$seen cut=$cut")
        check(seen.take(10).map { it.substringBefore(' ') } == (1..9).map { "$it" } + "Cancel") { "Down went through $seen" }
        check(cut.isEmpty()) { "a focused row is cut: $cut" }
        check(popup.top >= 0 && popup.bottom <= screen.height) { "the popup $popup runs off the screen $screen" }
        // Back up to the first.
        repeat(12) { key(Key.DirectionUp) }
        check(name(focused()).contains("Number 1")) { "Up ended on ${name(focused())}" }
    }

    @Test fun emulatorPickerNineRows() = walkEmulators("thor")

    @Config(qualifiers = "w641dp-h360dp-land-xhdpi", fontScale = 1.3f)
    @Test fun emulatorPickerNineRowsSmallAndLarge() = walkEmulators("small")

    /** Forty apps from the top: Down reaches the end of the list and then Cancel, with whole tiles all the way. */
    private fun walkDock(tag: String) {
        openDockPickerOn(0)
        val screen = compose.onRoot().fetchSemanticsNode().size
        val seen = mutableListOf<String>()
        val cut = mutableListOf<String>()
        for (step in 0..22) {
            val at = focused()
            seen += name(at)
            if (at != null) {
                val b = at.boundsInRoot
                if (b.height < at.size.height - 1) cut += "${name(at)} ${b.height} of ${at.size.height}"
                if (!inPopup(at)) cut += "outside the popup: ${name(at)}"
            }
            if (step == 5) compose.onRoot().captureRoboImage(File(out, "br7-dock-walk-$tag.png").path)
            key(Key.DirectionDown)
        }
        val popup = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
        println("BR7 dock $tag screen=$screen popup=$popup seen=$seen cut=$cut")
        check(seen.any { it.contains("Cancel") }) { "Cancel is never reached: $seen" }
        check(cut.isEmpty()) { "cut or outside: $cut" }
    }

    @Test fun dockPickerWalk() = walkDock("thor")

    @Config(qualifiers = "w641dp-h360dp-land-xhdpi", fontScale = 1.3f)
    @Test fun dockPickerWalkSmallAndLarge() = walkDock("small")

    /** The tenth app of forty, A to Z, is enough: the picker's first rows end before it. */
    @Test fun dockPickerTakesFocusWhenTheCurrentAppIsTenth() {
        openDockPickerOn(9)
        check(inPopup(focused())) { "with the picker open focus is still on ${name(focused())} behind it" }
    }

    private fun homeWithPicker(initial: HomeUiState) {
        var state by mutableStateOf(initial)
        val actions = object : HeroActions by NoActions {
            override fun openPicker(game: Game) { state = state.copy(picker = EmulatorPicker(game, emulators(3))) }
            override fun focusApplied() { state = state.copy(heroFocus = null) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) {
                    HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                    state.picker?.let { p -> EmulatorPickerDialog(p, {}, { state = state.copy(picker = null) }) }
                }
            }
        }
        settle()
    }

    private fun yThenBKeepsFocus() {
        val before = focused()!!.boundsInRoot
        key(Key.ButtonY)
        check(inPopup(focused())) { "Y did not open the picker: ${name(focused())}" }
        key(Key.ButtonB)
        val after = focused()?.boundsInRoot
        println("BR7 before=$before after=$after")
        check(after != null && kotlin.math.abs(after.center.x - before.center.x) < 2 && kotlin.math.abs(after.center.y - before.center.y) < 6) {
            "after B focus is at $after, it was on the game at $before"
        }
    }

    private val six = (1..18).map { Game("sample:gba/$it", "sample", "$it", "Game $it", "$it.rom", "gba", 1) }

    /** Y on a pinned game, then B: focus is still on that game. */
    @Test fun emulatorPickerGivesFocusBackToAPinnedGame() {
        homeWithPicker(
            HomeUiState(library = LibraryStatus.Ready, hero = six[0], pinned = six.take(6), systems = listOf(SystemEntry("gba", "Game Boy Advance", 18)),
                heroFocus = HeroFocus(HomeViewModel.pinKey(six[3]), 1L)),
        )
        yThenBKeepsFocus()
    }

    /** Y on a game in a system's grid, then B: focus is still on that game. */
    @Test fun emulatorPickerGivesFocusBackToAGameInTheGrid() {
        homeWithPicker(
            HomeUiState(library = LibraryStatus.Ready, hero = six[0], systems = listOf(SystemEntry("gba", "Game Boy Advance", 18)),
                view = app.wiis.launcher.home.HomeView.InSystem("gba"), viewGames = six, heroFocus = HeroFocus(HomeViewModel.gridKey(six[8]), 1L)),
        )
        yThenBKeepsFocus()
    }
}
