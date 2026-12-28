package app.wiis.launcher.screenshots

import org.junit.Assert.assertEquals
import app.wiis.system.AppEntry
import app.wiis.launcher.home.DockPickerDialog
import app.wiis.launcher.home.DockPicker
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.LaunchedEffect
import android.os.Process
import android.content.ComponentName
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.emulator.EmulatorChoice
import app.wiis.emulator.Game
import app.wiis.launcher.home.EmulatorOption
import app.wiis.launcher.home.EmulatorPicker
import app.wiis.launcher.home.EmulatorPickerDialog
import app.wiis.launcher.home.NameEntry
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The plain buttons on a dialog and on a popup's glass, light and dark. Run with -Pscreenshots. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class NewLookDialogTest {
    @get:Rule val compose = createComposeRule()

    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun emulatorPicker(dark: Boolean) {
        val game = Game("sample:gba/a", "sample", "a", "Star Courier", "a.rom", "gba", 1)
        val options = listOf(
            EmulatorOption(EmulatorChoice("one"), "First emulator", true),
            EmulatorOption(EmulatorChoice("two"), "Second emulator", false),
        )
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().background(LocalWiis.current.background)) {
                    EmulatorPickerDialog(EmulatorPicker(game, options), {}, {})
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(out, "newlook-dialog-emulator${if (dark) "-dark" else ""}.png").path)
    }

    private fun nameEntry(dark: Boolean) {
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().background(LocalWiis.current.background)) { NameEntry("Name the collection", "Favourites", {}, {}) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(out, "newlook-popup-name${if (dark) "-dark" else ""}.png").path)
    }

    @Test fun emulatorPickerLight() = emulatorPicker(false)

    @Test fun emulatorPickerDark() = emulatorPicker(true)

    @Test fun nameEntryLight() = nameEntry(false)

    @Test fun nameEntryDark() = nameEntry(true)

    // ---- Both pickers are popups on the screen, with the dialogs' keys and touches ----------------------

    private val dock = listOf("Music", "Camera", "Files", "Store").map { AppEntry(it, ComponentName("sample.${it.lowercase()}", "sample.Main"), Process.myUserHandle()) }
    private var dismissed = 0
    private var picked: String? = null

    private fun dockPicker(dark: Boolean) {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            WiisTheme(spec = ThemeSpec().resolve(dark), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().background(LocalWiis.current.background)) {
                    DockPickerDialog(DockPicker(0, dock), current = dock[1], onPick = { picked = it.label }, onDismiss = { dismissed++ })
                }
            }
        }
        compose.waitForIdle()
    }

    private fun dockShot(dark: Boolean) {
        dockPicker(dark)
        compose.onRoot().captureRoboImage(File(out, "newlook-popup-dock${if (dark) "-dark" else ""}.png").path)
    }

    @Test fun dockPickerLight() = dockShot(false)

    @Test fun dockPickerDark() = dockShot(true)

    @Test fun theDockPickerStartsOnTheAppAlreadyThereAndAPicksIt() {
        dockPicker(false)
        compose.onNode(isFocused()).assertTextContains("Camera")
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonA) }
        assertEquals("Camera", picked)
    }

    @Test fun bClosesIt() {
        dockPicker(false)
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.ButtonB) }
        assertEquals(1, dismissed)
    }

    @Test fun aTapOutsideClosesItAndOneInsideDoesNot() {
        dockPicker(false)
        compose.onNodeWithTag("popup").performTouchInput { click(Offset(width / 2f, 12f)) }
        compose.waitForIdle()
        assertEquals("a tap on the popup", 0, dismissed)
        compose.onRoot().performTouchInput { click(Offset(10f, 10f)) }
        compose.waitForIdle()
        assertEquals("a tap outside it", 1, dismissed)
    }

    @Test fun thePickerIsNoSeparateWindow() {
        dockPicker(true)
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        compose.onNodeWithTag("popup").assertExists()
    }
}
