package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.WiisTile
import app.wiis.designsystem.glassBox
import app.wiis.designsystem.LocalWiis
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Breaker, the new look: the raised surface itself. Run with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w400dp-h300dp-land-xhdpi", application = Application::class)
class BreakerNewLookSurfaceTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    /**
     * A theme that turns its shadow off with a clear shadow colour (#00000000) got none before the new look
     * (softShadow used the colour's own alpha). raisedShadow overwrites that alpha.
     */
    @Test fun aClearShadowColourDrawsNoShadow() {
        val base = ThemeSpec()
        val spec = base.copy(shape = base.shape.copy(shadowColor = "#00000000"))
        compose.setContent {
            WiisTheme(spec = spec, feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    Box(Modifier.padding(50.dp).size(120.dp).glassBox(LocalWiis.current, RoundedCornerShape(18.dp)))
                }
            }
        }
        compose.waitForIdle()
        val file = File(outDir, "breaker-clear-shadow.png")
        compose.onRoot().captureRoboImage(file.path)
        val bmp = android.graphics.BitmapFactory.decodeFile(file.path)
        val d = compose.density.density
        // 6 dp under the card's bottom edge, in the middle.
        val pixel = bmp.getPixel((110 * d).toInt(), (176 * d).toInt())
        assertEquals("under a card whose shadow colour is clear: #%08X".format(pixel), 0xFFFFFFFF.toInt(), pixel)
    }

    private class CountingShape : Shape {
        var outlines = 0
        private val inner = RoundedCornerShape(18.dp)
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            outlines++
            return inner.createOutline(size, layoutDirection, density)
        }
    }

    /**
     * Plan check 22 and Surface.kt's own comment: "drawing a frame, even mid-focus, allocates nothing". A focused,
     * bobbing tile rebuilds its draw caches (outline, path, four blurred paints, the lip's path ops) every frame.
     */
    @Test fun aFocusedBobbingTileRebuildsNoShadowPerFrame() {
        val shape = CountingShape()
        val focus = FocusRequester()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val input = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) WiisTheme(spec = ThemeSpec(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    WiisTile(
                        onClick = {}, shape = shape, fill = style.glassFill, fillFocused = style.glassFill, ringRadius = 18.dp,
                        modifier = Modifier.padding(50.dp).size(120.dp).focusRequester(focus),
                    ) { Box(Modifier.fillMaxSize()) }
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        }
        repeat(30) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        val file = File(outDir, "breaker-counting.png")
        compose.onRoot().captureRoboImage(file.path)
        compose.onNode(isFocused()).assertExists()
        val before = shape.outlines
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(file.path)
        }
        assertEquals("outlines built over 30 resting-focus frames", 0, shape.outlines - before)
    }
}
