@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package app.wiis.launcher.screenshots

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.WiisTile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A rounded shape that counts the times the shadow asks for its outline: once each time the shadow is built. */
private class Counting(private val of: Shape = RoundedCornerShape(12.dp)) : Shape {
    var built = 0

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (Throwable().stackTrace.any { "SurfaceKt" in it.className && "raisedShadow" in it.className + it.methodName }) built++
        return of.createOutline(size, layoutDirection, density)
    }
}

/**
 * The new look, acceptance check 22: a tile whose focus is moving builds no new shadow objects from frame to frame
 * (its two shadows are built once for its size, and only cross-faded).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class NewLookShadowAllocationTest {
    @get:Rule val compose = createComposeRule()

    private var target by mutableStateOf(0)

    @Test fun `moving focus builds no shadow objects`() {
        val shape = Counting()
        val spots = List(3) { FocusRequester() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); ready = true }
            if (ready) {
                WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    Row {
                        for (i in 0..2) WiisTile(onClick = {}, shape = shape, ringRadius = 12.dp, modifier = Modifier.size(100.dp).focusRequester(spots[i])) {}
                    }
                    LaunchedEffect(target) { spots[target].requestFocus() }
                }
            }
        }
        // Each frame is drawn, as on the screen.
        fun frames(n: Int) = repeat(n) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle(); compose.onRoot().captureRoboImage(java.io.File.createTempFile("frame", ".png").path) }
        frames(60)
        assertTrue("the shadows were built to begin with", shape.built > 0)
        shape.built = 0
        compose.runOnUiThread { target = 1 }
        frames(30)
        assertEquals("shadow objects built while focus moved from one tile to the next", 0, shape.built)
    }
}
