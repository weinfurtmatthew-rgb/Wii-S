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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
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
import app.wiis.launcher.home.HomeView
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.LibraryStatus
import app.wiis.launcher.home.SystemEntry
import app.wiis.launcher.screenshots.NoActions
import app.wiis.launcher.screenshots.settingsFonts
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.system.AppEntry
import app.wiis.system.DeviceStatus
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Breaker: focus return after popups (home/FocusMemory.kt) and the pickers' lists. Run with -Pscreenshots. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class BreakerR8FocusTest {
    @get:Rule val compose = createComposeRule()

    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val launched = mutableListOf<String>()
    private var picked: String? = null

    private val games = (1..18).map { Game("sample:gba/$it", "sample", "$it", "Game $it", "$it.rom", "gba", 1) }
    private var state by mutableStateOf(HomeUiState())

    private fun base(focus: String) = HomeUiState(
        library = LibraryStatus.Ready, hero = games[0], pinned = games.subList(1, 6),
        systems = listOf("gba", "nds", "n64").map { SystemEntry(it, "Console $it", 6) }, heroFocus = HeroFocus(focus, 1L),
    )

    private fun options(n: Int) = (1..n).map { EmulatorOption(EmulatorChoice("e$it"), "Core $it", true) }

    private fun settle() = repeat(20) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }

    private fun focused(): SemanticsNode? = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

    private fun texts(n: SemanticsNode): String = (n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: "") +
        (n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "") + n.children.joinToString("") { texts(it) }

    private fun name(n: SemanticsNode? = focused()): String = if (n == null) "nothing" else "'${texts(n)}' at ${n.boundsInRoot}"

    private fun press(k: Key) {
        val at = compose.onAllNodes(isFocused())
        if (at.fetchSemanticsNodes().isEmpty()) compose.onRoot().performKeyInput { pressKey(k) } else at[0].performKeyInput { pressKey(k) }
    }

    private fun key(k: Key) { press(k); settle() }

    private fun show(initial: HomeUiState) {
        state = initial
        var token = 10L
        val actions = object : HeroActions by NoActions {
            override fun openPicker(game: Game) { state = state.copy(picker = EmulatorPicker(game, options(3))) }
            override fun openSettings(page: String?) { state = state.copy(settings = SettingsRoute("wiis", "clock")) }
            override fun onStart() { state = state.copy(settings = if (state.settings == null) SettingsRoute("wiis", "clock") else null) }
            override fun launchGame(game: Game) { launched += game.title }
            override fun focusApplied() { state = state.copy(heroFocus = null) }
            // As HomeViewModel.togglePin does it.
            override fun togglePin(game: Game, fromRow: Boolean) {
                val before = state.pinned
                val after = before.filter { it.uri != game.uri }
                val i = before.indexOfFirst { it.uri == game.uri }
                val next = after.getOrNull(i) ?: after.lastOrNull()
                state = state.copy(pinned = after, heroFocus = if (fromRow && next != null) HeroFocus(HomeViewModel.pinKey(next), token++) else state.heroFocus)
            }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) {
                    HeroHomeScreen(state, DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions) { _, _ -> }
                    state.picker?.let { p -> EmulatorPickerDialog(p, { picked = it.emulator }, { state = state.copy(picker = null) }) }
                }
            }
        }
        settle()
    }

    /** Opens the Select menu on what has focus and runs the line whose words contain [line]. */
    private fun menu(line: String) {
        key(Key.ButtonSelect)
        repeat(8) {
            if (focused()?.let { texts(it) }?.contains(line) == true) { key(Key.ButtonA); return }
            key(Key.DirectionDown)
        }
        error("no menu line '$line', stopped on ${name()}")
    }

    private fun sameSpot(a: SemanticsNode, b: SemanticsNode?) = b != null &&
        kotlin.math.abs(a.boundsInRoot.center.x - b.boundsInRoot.center.x) < 3 && kotlin.math.abs(a.boundsInRoot.center.y - b.boundsInRoot.center.y) < 8

    // ---- The item is gone ------------------------------------------------------------------------

    private fun goneWhile(open: () -> Unit, close: () -> Unit) {
        show(base(HomeViewModel.pinKey(games[3])))
        println("BR8 gone: start ${name()}")
        open()
        // The bottom screen's Unpin while the popup is up.
        state = state.copy(pinned = state.pinned.filter { it.uri != games[3].uri })
        settle()
        close()
        settle()
        println("BR8 gone: after ${name()}")
        check(focused() != null) { "nothing has focus once the popup is closed" }
    }

    @Test fun pinnedGameGoneUnderThePicker() = goneWhile({ key(Key.ButtonY) }, { key(Key.ButtonB) })

    @Test fun pinnedGameGoneUnderSettings() = goneWhile({ key(Key.ButtonStart); check(state.settings != null) { "Start opened nothing" } }, { state = state.copy(settings = null) })

    @Test fun settingsFromStartGiveThePinnedGameBack() {
        show(base(HomeViewModel.pinKey(games[3])))
        val before = focused()!!
        key(Key.ButtonStart)
        check(state.settings != null) { "Start opened nothing" }
        state = state.copy(settings = null)
        settle()
        println("BR8 settings back: ${name()}")
        check(sameSpot(before, focused())) { "focus is on ${name()}, it was on ${name(before)}" }
    }

    // ---- Keys pressed right after Y --------------------------------------------------------------

    private fun chord(second: Key) {
        show(base(HomeViewModel.pinKey(games[3])))
        press(Key.ButtonY)
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        press(second)
        settle()
    }

    @Test fun aJustAfterYDoesNotLaunchBehindThePicker() {
        chord(Key.ButtonA)
        println("BR8 chord A: launched=$launched picked=$picked picker=${state.picker != null}")
        check(launched.isEmpty()) { "A one frame after Y launched $launched behind the opening picker" }
    }

    @Test fun downJustAfterYStillReturnsToTheGame() {
        show(base(HomeViewModel.pinKey(games[3])))
        val before = focused()!!
        press(Key.ButtonY)
        compose.mainClock.advanceTimeByFrame(); compose.waitForIdle()
        press(Key.DirectionUp)
        settle()
        key(Key.ButtonB)
        check(sameSpot(before, focused())) { "focus is on ${name()}, it was on ${name(before)}" }
    }

    // ---- Picker lists: none, one, very many ------------------------------------------------------

    private fun emulatorsOf(n: Int) {
        show(base(HomeViewModel.pinKey(games[3])))
        state = state.copy(picker = EmulatorPicker(games[3], options(n)))
        settle()
    }

    @Test fun noEmulatorsStillHasCancel() {
        emulatorsOf(0)
        compose.onRoot().captureRoboImage(File(out, "br8-emu-0.png").path)
        check(focused()?.let { texts(it) } == "Cancel") { "focus is on ${name()}" }
        key(Key.DirectionUp); key(Key.DirectionDown)
        check(focused()?.let { texts(it) } == "Cancel") { "focus left to ${name()}" }
        key(Key.ButtonA)
        check(state.picker == null && launched.isEmpty()) { "A on Cancel: picker=${state.picker != null} launched=$launched" }
    }

    @Test fun oneEmulator() {
        emulatorsOf(1)
        compose.onRoot().captureRoboImage(File(out, "br8-emu-1.png").path)
        check(focused()?.let { texts(it) } == "Core 1") { "focus is on ${name()}" }
        key(Key.DirectionDown)
        check(focused()?.let { texts(it) } == "Cancel") { "Down went to ${name()}" }
        key(Key.DirectionUp)
        key(Key.ButtonA)
        check(picked == "e1") { "picked $picked" }
    }

    private fun walkThirty(tag: String) {
        emulatorsOf(30)
        val seen = mutableListOf<String>()
        val cut = mutableListOf<String>()
        fun note() {
            val at = focused() ?: return run { seen += "nothing" }
            seen += texts(at)
            if (at.boundsInRoot.height < at.size.height - 1) cut += "${texts(at)} ${at.boundsInRoot.height}/${at.size.height}"
        }
        repeat(32) { note(); key(Key.DirectionDown) }
        val down = seen.distinct()
        seen.clear()
        repeat(32) { note(); key(Key.DirectionUp) }
        println("BR8 thirty $tag down=$down up=${seen.distinct()} cut=$cut")
        check(down == (1..30).map { "Core $it" } + "Cancel") { "Down went through $down" }
        check(seen.distinct() == listOf("Cancel") + (30 downTo 1).map { "Core $it" }) { "Up went through ${seen.distinct()}" }
        check(cut.isEmpty()) { "cut: $cut" }
    }

    @Test fun thirtyEmulators() = walkThirty("thor")

    @Config(qualifiers = "w641dp-h360dp-land-xhdpi", fontScale = 1.3f)
    @Test fun thirtyEmulatorsSmallAndLarge() = walkThirty("small")

    private fun dockOnly(n: Int, current: Int) {
        val apps = (0 until n).map { AppEntry("App %03d".format(it), ComponentName("sample.app$it", "sample.Main"), Process.myUserHandle()) }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) { DockPickerDialog(DockPicker(0, apps), apps.getOrNull(current), { picked = it.label }, {}) }
            }
        }
        settle()
    }

    @Test fun dockPickerWithNoApps() {
        dockOnly(0, 0)
        check(focused()?.let { texts(it) } == "Cancel") { "focus is on ${name()}" }
    }

    @Test fun dockPickerWithOneApp() {
        dockOnly(1, 0)
        check(focused()?.let { texts(it) }?.contains("App 000") == true) { "focus is on ${name()}" }
        key(Key.DirectionRight); println("BR8 one app: Right ${name()}"); key(Key.DirectionLeft); println("BR8 one app: Left ${name()}"); key(Key.DirectionUp); println("BR8 one app: Up ${name()}"); key(Key.ButtonA)
        check(picked == "App 000") { "picked $picked" }
    }

    private fun farDown(current: Int) {
        dockOnly(301, current)
        val at = focused()
        println("BR8 dock current=$current focus=${name(at)}")
        check(at != null && texts(at).contains("App %03d".format(current))) { "focus is on ${name(at)}, the current app is App $current" }
        check(at.boundsInRoot.height >= at.size.height - 1) { "the current app is cut: ${name(at)}" }
    }

    @Test fun dockPickerStartsOnTheLastOfThreeHundred() = farDown(300)
    @Test fun dockPickerStartsInTheMiddleOfThreeHundred() = farDown(151)

    @Config(qualifiers = "w641dp-h360dp-land-xhdpi", fontScale = 1.3f)
    @Test fun dockPickerStartsFarDownSmallAndLarge() = farDown(200)

    // ---- Touch in the picker lists ------------------------------------------------------------------

    private fun tap(x: Float, y: Float) {
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(x, y)) }
        settle()
    }

    private fun row(n: Int) = compose.onNode(androidx.compose.ui.test.hasText("Core $n") and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNode().boundsInRoot

    /** Every part of a row's button picks that emulator, its bottom edge and top edge too. */
    @Test fun theWholeOfAPickerButtonTakesATap() {
        emulatorsOf(6)
        val dead = mutableListOf<String>()
        for (n in 1..3) {
            val r = row(n)
            for ((where, y) in listOf("top" to r.top + 3, "middle" to r.center.y, "bottom" to r.bottom - 3)) {
                picked = null
                tap(r.center.x, y)
                if (picked != "e$n") dead += "Core $n $where picked $picked"
            }
        }
        val r = row(1)
        val band = (1..24).filter { up -> picked = null; tap(r.center.x, r.bottom - up + 0.5f); picked != "e1" }
        println("BR8 dead band under Core 1, px up from its foot: $band of ${r.height} px")
        check(dead.isEmpty()) { "$dead; dead px up from the foot of Core 1: $band" }
    }

    /** After a finger drags the list, a tap picks the button under it, and nothing from outside the list. */
    @Test fun aTapAfterADragPicksWhatIsUnderIt() {
        emulatorsOf(30)
        val from = row(3).center
        compose.onRoot().performTouchInput { down(from) }
        for (k in 1..20) { compose.onRoot().performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(from.x, from.y - k * 15f), 16) }; compose.mainClock.advanceTimeBy(16); compose.waitForIdle() }
        compose.onRoot().performTouchInput { up() }
        settle()
        check(picked == null) { "the drag picked $picked" }
        val shown = (1..30).filter { n -> compose.onAllNodes(androidx.compose.ui.test.hasText("Core $n") and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().any { it.boundsInRoot.height > 20 } }
        val n = shown[1]
        val r = row(n)
        tap(r.center.x, r.center.y)
        println("BR8 after drag shown=$shown tapped Core $n got $picked")
        check(picked == "e$n") { "tapped Core $n, picked $picked" }
    }

    @Test fun theFootOfADockPickerTileTakesATap() {
        dockOnly(30, 0)
        val r = compose.onNode(androidx.compose.ui.test.hasText("App 000") and androidx.compose.ui.test.hasClickAction()).fetchSemanticsNode().boundsInRoot
        val band = (1..24).filter { up -> picked = null; tap(r.center.x, r.bottom - up + 0.5f); picked != "App 000" }
        println("BR8 dock dead band, px up from the foot: $band of ${r.height} px")
        check(band.isEmpty()) { "dead px up from the foot of App 000: $band of ${r.height}" }
    }

    /** The bottom screen opens Settings over an open picker, and closes it: the controller still reaches the picker. */
    @Test fun settingsFromTheBottomScreenOverAPickerLeaveItUsable() {
        show(base(HomeViewModel.pinKey(games[3])))
        key(Key.ButtonY)
        state = state.copy(settings = SettingsRoute("wiis", "clock"))
        settle()
        state = state.copy(settings = null)
        settle()
        println("BR8 over picker: picker=${state.picker != null} focus=${name()}")
        key(Key.DirectionDown)
        println("BR8 over picker: after Down ${name()}")
        check(state.picker == null || focused()?.let { texts(it) }?.let { it.startsWith("Core") || it == "Cancel" } == true) { "the picker is open and focus is on ${name()}" }
    }
}
