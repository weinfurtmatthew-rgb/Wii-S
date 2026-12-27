@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import android.app.Application
import android.content.ComponentName
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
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
import app.wiis.system.AppEntry
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The two pickers as popups on the screen: focus stays inside with long lists, touches and keys close or keep them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class NewLookPickerTest {
    @get:Rule val compose = createComposeRule()

    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val apps = (1..30).map { AppEntry("App $it", ComponentName("sample.app$it", "sample.Main"), Process.myUserHandle()) }
    private var dismissed = 0
    private var picked: String? = null
    private var behind = 0

    /** The picker over a screen that has a button of its own, which has focus before the picker opens. */
    private fun show(dark: Boolean, scale: Float, picker: @androidx.compose.runtime.Composable () -> Unit) {
        var open by mutableStateOf(false)
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            val button = remember { FocusRequester() }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); button.requestFocus(); open = true }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Box(Modifier.fillMaxSize().background(LocalWiis.current.background)) {
                        Box(Modifier.align(Alignment.TopStart).size(60.dp).testTag("behind").focusRequester(button).clickable { behind++ })
                        if (open) picker()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun dock(current: Int, dark: Boolean = false, scale: Float = 1f) = show(dark, scale) {
        DockPickerDialog(DockPicker(0, apps), current = apps[current], onPick = { picked = it.label }, onDismiss = { dismissed++ })
    }

    private fun emulators(dark: Boolean, scale: Float) = show(dark, scale) {
        val game = Game("sample:gba/a", "sample", "a", "Star Courier", "a.rom", "gba", 1)
        val options = (1..12).map { EmulatorOption(EmulatorChoice("e$it"), "Emulator $it", true) }
        EmulatorPickerDialog(EmulatorPicker(game, options), {}, { dismissed++ })
    }

    private fun focusInPopup() = compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("popup"))).fetchSemanticsNodes().size == 1

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(out, "$name.png").path)

    @Test fun `the dock picker takes focus when the current app is the first`() {
        dock(0)
        assertTrue("focus is in the picker", focusInPopup())
    }

    /** Many apps are installed: the one in the spot is often below the rows that show. */
    @Test fun `the dock picker takes focus when the current app is far down the list`() {
        dock(27)
        shot("tester-picker-dock-far")
        val anywhere = compose.onAllNodes(isFocused()).fetchSemanticsNodes().size
        assertTrue("focus is in the picker (focused nodes on the whole screen: $anywhere)", focusInPopup())
    }

    @Test fun `a long dock list keeps focus inside and reaches Cancel`() {
        dock(0)
        repeat(3) { press(Key.DirectionUp) }
        repeat(3) { press(Key.DirectionLeft) }
        assertTrue("focus stays in at the top left", focusInPopup())
        repeat(12) { press(Key.DirectionDown); assertTrue("focus stays in going down", focusInPopup()) }
        repeat(8) { press(Key.DirectionRight); assertTrue("focus stays in going right", focusInPopup()) }
        press(Key.ButtonA)
        assertEquals("A at the foot presses Cancel", 1, dismissed)
    }

    private fun dockFits(dark: Boolean) {
        dock(0, dark, 1.3f)
        shot("tester-picker-dock-13x${if (dark) "-dark" else ""}")
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val popup = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
        assertTrue("the popup $popup is on the screen $root", popup.top >= 0f && popup.bottom <= root.bottom)
        assertTrue("Cancel is inside it", compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot.bottom <= popup.bottom)
    }

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `the dock picker fits a small screen at large text`() = dockFits(false)

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `the dock picker fits a small screen at large text in dark mode`() = dockFits(true)

    @Test fun `a swipe scrolls the list and closes nothing, then taps work`() {
        dock(0)
        compose.onNodeWithText("App 9").performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertEquals(0, dismissed)
        assertEquals(null, picked)
        compose.onNodeWithText("Cancel").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(1, dismissed)
    }

    @Test fun `a tap over a button behind closes the picker and does not press the button`() {
        dock(0)
        compose.onRoot().performTouchInput { click(Offset(30f, 30f)) }
        compose.waitForIdle()
        assertEquals("button behind", 0, behind)
        assertEquals(1, dismissed)
    }

    @Test fun `the Back key closes it`() {
        dock(0)
        press(Key.Back)
        assertEquals(1, dismissed)
    }

    private fun longEmulatorList(dark: Boolean) {
        emulators(dark, 1.3f)
        assertTrue("focus is in the picker", focusInPopup())
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("Cancel is on the screen", compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot.bottom <= root.bottom)
        shot("tester-picker-emulator-top${if (dark) "-dark" else ""}")
        repeat(11) { press(Key.DirectionDown); assertTrue("focus stays in", focusInPopup()) }
        shot("tester-picker-emulator-end${if (dark) "-dark" else ""}")
        press(Key.DirectionDown)
        press(Key.ButtonA)
        assertEquals("Down from the last reaches Cancel", 1, dismissed)
    }

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `a long emulator list shows whole rows and reaches Cancel`() = longEmulatorList(false)

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `a long emulator list shows whole rows and reaches Cancel in dark mode`() = longEmulatorList(true)

    /** Down to the foot and back up: the focused row is always drawn whole, with its room, and no band is left under the list. */
    private fun upAgain(name: String) {
        repeat(14) { press(Key.DirectionDown) }
        repeat(14) {
            press(Key.DirectionUp)
            val at = compose.onNode(isFocused()).fetchSemanticsNode()
            val popup = compose.onNodeWithTag("popup").fetchSemanticsNode().boundsInRoot
            val room = 13 * compose.density.density
            assertTrue("$name: ${at.boundsInRoot} has its room in $popup", at.boundsInRoot.top - popup.top >= room && popup.bottom - at.boundsInRoot.bottom >= room)
        }
        shot(name)
        val top = compose.onNode(isFocused()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
        assertTrue("$name: Up leaves Cancel and reaches the first row, not $top", top in listOf("Emulator 1", "App 1", "App 2", "App 3"))
    }

    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `up a long emulator list the focused row is drawn whole`() {
        emulators(false, 1.3f)
        upAgain("newlook-picker-emulator-up")
    }

    @Test fun `up a long dock list the focused row is drawn whole`() {
        dock(27)
        upAgain("newlook-picker-dock-up")
    }

    /** No blank band above Cancel where the next row doesn't fit: from the last whole row to Cancel is the gap, not a row. */
    @Test @Config(qualifiers = "w641dp-h360dp-land-xhdpi") fun `no blank band under a long emulator list`() {
        emulators(false, 1.3f)
        val second = compose.onNodeWithText("Emulator 2").fetchSemanticsNode().boundsInRoot
        val cancel = compose.onNodeWithText("Cancel").fetchSemanticsNode().boundsInRoot
        val gap = (cancel.top - second.bottom) / compose.density.density
        assertTrue("$gap dp between the second row and Cancel", gap in 10f..36f)
    }
}
