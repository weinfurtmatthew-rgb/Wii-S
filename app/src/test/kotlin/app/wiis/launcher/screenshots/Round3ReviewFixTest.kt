package app.wiis.launcher.screenshots

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.home.MenuEntry
import app.wiis.launcher.home.QuickMenu
import app.wiis.launcher.settings.SettingsRoute
import app.wiis.launcher.settings.hintsFor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3ReviewFixTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `a long menu is tight from its first frame`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(feedback = UiFeedback.None) {
                QuickMenu("Game", "System", List(10) { MenuEntry("Line $it", "pin") {} }, onDismiss = {})
            }
        }
        val row = compose.onNode(hasText("Line 0") and hasClickAction()).fetchSemanticsNode()
        assertEquals(with(compose.density) { 36.dp.roundToPx() }, row.size.height)
    }

    @Test fun `an empty list shows one button for A and no Y`() {
        val wifi = SettingsRoute("thor", "wifi", page = "networks")
        assertEquals(listOf("A" to "Scan", "B" to "Back"), hintsFor(wifi.copy(item = "no-networks")))
        val devices = SettingsRoute("thor", "bluetooth", page = "devices")
        assertEquals(listOf("A" to "Search", "B" to "Back"), hintsFor(devices.copy(item = "nothing-found")))
    }

    @Test fun `a long collection list shows whole rows with an arrow`() {
        compose.setContent {
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) {
                app.wiis.launcher.home.CollectionPicker("Echo Run", List(14) { app.wiis.launcher.home.CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }, {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(java.io.File("build/screenshots/r3-add-to-collection-long.png").path)
    }
}
