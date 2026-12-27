package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isDialog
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
        compose.onNode(isDialog()).captureRoboImage(File(out, "newlook-dialog-emulator${if (dark) "-dark" else ""}.png").path)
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
}
