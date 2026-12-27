@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import app.wiis.launcher.settings.SettingsMotion
import app.wiis.launcher.settings.FadeHost
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.glassBox
import app.wiis.launcher.settings.slideLayer
import app.wiis.launcher.theme.MotionLevel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The new look, acceptance check 8: a card on a page that is sliding (and so partly faded) keeps its shadow under it;
 * it must not be cut at the page's edge and pop in when the slide ends. The page here is 200 x 100 dp with a card
 * filling it, as the Settings panes fill theirs.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w300dp-h200dp-land-xhdpi")
class NewLookFadingShadowsTest {
    @get:Rule val compose = createComposeRule()

    private fun shadowBelow(level: MotionLevel, phase: Float): Int {
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                Box(Modifier.fillMaxSize().background(Color.White).padding(start = 30.dp, top = 30.dp)) {
                    Box(Modifier.size(200.dp, 100.dp).slideLayer({ phase }, level)) {
                        Box(Modifier.fillMaxSize().glassBox(style))
                    }
                }
            }
        }
        val file = File.createTempFile("slide", ".png")
        compose.onRoot().captureRoboImage(file.path)
        val shot = android.graphics.BitmapFactory.decodeFile(file.path)
        // Under the middle of the card, 6 dp below its foot (the card is shifted sideways by the slide, not down).
        return 255 - android.graphics.Color.red(shot.getPixel(2 * 150, 2 * (30 + 100 + 6)))
    }

    @Test fun `at rest the card has a shadow under it`() {
        assertTrue(shadowBelow(MotionLevel.Normal, 0f) >= 10)
    }

    @Test fun `mid slide the card keeps its shadow`() {
        val dark = shadowBelow(MotionLevel.Normal, 0.1f)
        assertTrue("shadow under a sliding card is only $dark of 255", dark >= 10)
    }

    @Test fun `mid Calm slide the card keeps its shadow`() {
        val dark = shadowBelow(MotionLevel.Calm, 0.1f)
        assertTrue("shadow under a fading card is only $dark of 255", dark >= 10)
    }

    /** A Settings detail pane changing rows cross-fades: its card keeps its shadow while both pages are part faded. */
    @Test fun `mid cross-fade the detail pane keeps its shadow`() {
        var row by mutableStateOf("a")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                Box(Modifier.fillMaxSize().background(Color.White).padding(start = 30.dp, top = 30.dp)) {
                    FadeHost(row, Modifier.size(200.dp, 100.dp), MotionLevel.Normal) { Box(Modifier.fillMaxSize().glassBox(style)) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        row = "b"
        compose.mainClock.advanceTimeBy((SettingsMotion.fadeMs(MotionLevel.Normal) / 2).toLong())
        compose.waitForIdle()
        val file = File.createTempFile("fade", ".png")
        compose.onRoot().captureRoboImage(file.path)
        val shot = android.graphics.BitmapFactory.decodeFile(file.path)
        val dark = 255 - android.graphics.Color.red(shot.getPixel(2 * 130, 2 * (30 + 100 + 6)))
        assertTrue("shadow under a cross-fading pane is only $dark of 255", dark >= 10)
    }
}
