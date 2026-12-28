package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.wiisBackground
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeScreen
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.home.Section
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.SettingsScreen
import app.wiis.launcher.settings.controls.LocalSystemControls
import app.wiis.launcher.theme.MotionLevel
import app.wiis.system.controls.PreviewSystemControls
import org.junit.After
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.input.key.Key
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Right from every card row lands on the pane's first control and Left
 * comes back to that very row. A slider keeps Left for its value; B comes back from it. After the pane has been used to its foot, Right
 * still goes into the pane, on a control drawn whole (not always the first: the pane stays scrolled).
 */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookPaneRightLeftTest {
    @get:Rule val compose = createComposeRule()
    private val graph get() = ApplicationProvider.getApplicationContext<WiisApplication>().graph

    @After fun close() { graph.shared.closeSettings(); RuntimeEnvironment.setFontScale(1f) }

    private fun settle() = repeat(25) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(3) }

    private val cards = listOf("thor" to "wifi bluetooth controllers screen sound battery storage time", "wiis" to "theme clock sounds art widgets games bottom homeapp", "help" to "ra report about android")

    private fun focused() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()
    private fun words(n: SemanticsNode?): String = if (n == null) "nothing" else ((n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "") + n.children.joinToString(" ") { words(it) }).trim().take(40) + " @${n.positionInRoot.x.toInt()},${n.positionInRoot.y.toInt()}"
    private fun press(key: Key) { compose.onAllNodes(isFocused())[0].performKeyInput { pressKey(key) }; settle() }
    private fun slider(n: SemanticsNode?) = n != null && (n.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null || words(n).let { it.startsWith("Brightness") || it.startsWith("Media volume") })

    private fun walk(scale: Float, embedded: Boolean) {
        RuntimeEnvironment.setFontScale(scale)
        graph.setAppearance("light")
        val vm = if (embedded) HomeViewModel(graph) else null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val spec by graph.themes.spec.collectAsState()
            val s = if (embedded) spec.copy(layout = spec.layout.copy(games = "grid")) else spec
            WiisTheme(spec = s.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                CompositionLocalProvider(LocalSystemControls provides PreviewSystemControls(), LocalSettingsMotion provides MotionLevel.Off) {
                    Box(Modifier.fillMaxSize().wiisBackground(LocalWiis.current)) {
                        if (vm != null) HomeScreen(vm) else {
                            val r by graph.shared.settings.collectAsState()
                            r?.let { SettingsScreen(it, onClose = {}, onPickRomFolder = {}) }
                        }
                    }
                }
            }
        }
        settle()
        if (vm != null) { compose.runOnIdle { vm.selectSection(Section.Collections) }; settle(); settle() }
        val wrong = mutableListOf<String>()
        val log = StringBuilder()
        for ((card, rows) in cards) for (row in rows.split(" ")) {
            val name = "$card-$row"
            graph.shared.closeSettings(); settle()
            if (vm != null) { compose.runOnIdle { vm.selectSection(Section.Games) }; settle(); compose.runOnIdle { vm.selectSection(Section.Collections) }; settle() }
            graph.shared.openSettings(SettingsRoute(card, row)); settle(); settle()
            val at = focused()
            if (at == null || at.positionInRoot.x > 600f) { wrong += "$name: not on the row at the start: ${words(at)}"; continue }
            val rowId = at.id
            val pane = compose.onAllNodes(isFocusable()).fetchSemanticsNodes().filter { it.positionInRoot.x > 700f }
                .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
            press(Key.DirectionRight)
            val first = focused()
            log.appendLine("$name ${words(at)} | Right -> ${words(first)} | pane has ${pane.size}")
            if (pane.isEmpty()) {
                if (first?.id != rowId) wrong += "$name: no control in the pane, Right went to ${words(first)}"
                continue
            }
            if (first?.id != pane.first().id) wrong += "$name: Right went to ${words(first)}, the first control is ${words(pane.first())}"
            if (first == null) continue
            if (first.boundsInRoot.height < first.size.height - 1.5f) wrong += "$name: the first control is cut: ${first.boundsInRoot.height} of ${first.size.height}"
            if (slider(first)) press(Key.ButtonB) else press(Key.DirectionLeft)
            if (focused()?.id != rowId) { wrong += "$name: ${if (slider(first)) "B" else "Left"} came back to ${words(focused())}"; continue }
            // Again, after going to the foot of the pane.
            press(Key.DirectionRight); repeat(pane.size + 1) { press(Key.DirectionDown) }
            val foot = focused()
            if (foot != null && foot.positionInRoot.x > 700f) {
                if (slider(foot)) press(Key.ButtonB) else press(Key.DirectionLeft)
                if (focused()?.id != rowId) { wrong += "$name: from the foot (${words(foot)}) came back to ${words(focused())}"; continue }
                press(Key.DirectionRight)
                val again = focused()
                if (again == null || pane.none { it.id == again.id }) wrong += "$name: Right again left the pane: ${words(again)}"
                else again.let { if (it.boundsInRoot.height < it.size.height - 1.5f) wrong += "$name: Right again: the control is cut: ${it.boundsInRoot.height} of ${it.size.height}" }
            } else wrong += "$name: Down in the pane left it: ${words(foot)}"
        }
        println("RL $scale embedded=$embedded\n$log")
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun full1() = walk(1f, false)
    @Test fun full115() = walk(1.15f, false)
    @Test fun full13() = walk(1.3f, false)
    @Test fun older1() = walk(1f, true)
    @Test fun older115() = walk(1.15f, true)
    @Test fun older13() = walk(1.3f, true)
}
