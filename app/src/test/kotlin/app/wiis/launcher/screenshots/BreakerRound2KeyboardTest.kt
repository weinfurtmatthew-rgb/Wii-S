package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.settings.TextEntry
import app.wiis.launcher.settings.keyboard.KeyboardPanel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker, round 2: the bottom keyboard has no length limit, while the top screen's text popup stops at 200 characters
 * (SettingsPopups.kt, TextPopup). The same text can be typed into either screen and is saved the same way.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-xhdpi", application = Application::class)
class BreakerRound2KeyboardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bottomKeyboardStopsAtTheTopPopupsLimit() {
        var entry by mutableStateOf(TextEntry("art.key", "SteamGridDB API key", masked = true, action = "Save and test"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec().resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                KeyboardPanel(entry, onEdit = { change -> entry = change(entry) }, onCancel = {})
            }
        }
        repeat(210) {
            compose.onAllNodes(hasText("a") and hasClickAction()).onFirst().performClick()
        }
        compose.waitForIdle()
        check(entry.text.length <= 200) { "the bottom keyboard took ${entry.text.length} characters; the top popup stops at 200" }
    }
}
