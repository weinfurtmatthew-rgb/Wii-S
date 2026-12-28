package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ConsoleGlyph
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.designsystem.contrastOf
import app.wiis.designsystem.glass
import app.wiis.designsystem.titleInk
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The drawing beside a console page's title, for every console, against the pixels it is drawn on. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class NewLookNameAndInkTest {
    @get:Rule val compose = createComposeRule()

    private val out = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun drawings(dark: Boolean) {
        val spec = ThemeSpec().resolve(dark)
        val ids = spec.systemColors.keys.toList() - "recent"
        val inks = HashMap<String, Color>()
        compose.setContent {
            WiisTheme(spec = spec, fonts = settingsFonts(), feedback = UiFeedback.None) {
                val style = LocalWiis.current
                Column(Modifier.fillMaxSize().background(style.background).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    ids.chunked(6).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            row.forEach { id ->
                                val ink = titleInk(style.systemColor(id), style.glassFill)
                                inks[id] = ink
                                Box(Modifier.size(64.dp).testTag(id).glass(style, CircleShape, raised = false), contentAlignment = Alignment.Center) {
                                    ConsoleGlyph(id, 40.dp, ink)
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val file = File(out, "tester-title-drawings${if (dark) "-dark" else ""}.png")
        compose.onRoot().captureRoboImage(file.path)
        val shot = android.graphics.BitmapFactory.decodeFile(file.path)
        assertEquals("consoles", 18, ids.size)
        val low = mutableListOf<String>()
        for (id in ids) {
            val b = compose.onNodeWithTag(id).fetchSemanticsNode().boundsInRoot
            // Bare card round the drawing: near the circle's top, foot, left and right.
            val grounds = listOf(b.center.x to b.top + 8f, b.center.x to b.bottom - 9f, b.left + 8f to b.center.y, b.right - 9f to b.center.y)
                .map { (x, y) -> Color(shot.getPixel(x.toInt(), y.toInt())) }
            val worst = grounds.minOf { contrastOf(inks.getValue(id), it) }
            if (worst < 3.0) low += "$id %.2f".format(worst)
        }
        assertTrue("under 3:1 on the card: $low", low.isEmpty())
    }

    @Test fun `all 18 title drawings are 3 to 1 on a light card`() = drawings(false)

    @Test fun `all 18 title drawings are 3 to 1 on a dark card`() = drawings(true)
}
