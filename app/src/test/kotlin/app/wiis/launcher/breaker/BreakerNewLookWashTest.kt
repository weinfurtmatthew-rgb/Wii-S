package app.wiis.launcher.breaker

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ConsoleSolidGlyph
import app.wiis.designsystem.GlassTokens
import app.wiis.designsystem.LocalWiis
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisFonts
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.ui.ActionTile
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi", application = Application::class)
class BreakerNewLookWashTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String): android.graphics.Bitmap {
        val dir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        val file = File(dir, "$name.png")
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path)
    }

    private fun lum(c: Int): Double {
        fun lin(v: Int) = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(android.graphics.Color.red(c)) + 0.7152 * lin(android.graphics.Color.green(c)) + 0.0722 * lin(android.graphics.Color.blue(c))
    }

    private fun contrast(a: Int, b: Int) = (maxOf(lum(a), lum(b)) + 0.05) / (minOf(lum(a), lum(b)) + 0.05)

    /** A theme with a light background and dark text, but dark glass with light text: a popup's Cancel must still read. */
    @Test fun breakerPlainButtonOnDarkGlassKeepsItsLabelReadable() {
        val theme = ThemeSpec().copy(glass = GlassTokens(fill = "#22243A", border = "#454B78", text = "#F0F0FF", textMuted = "#C0C2E0"))
        compose.setContent {
            WiisTheme(spec = theme, fonts = WiisFonts(), feedback = UiFeedback.None) {
                Box(Modifier.background(LocalWiis.current.glassFill).padding(20.dp)) { ActionTile("Cancel", onClick = {}, modifier = Modifier.width(200.dp)) }
            }
        }
        compose.waitForIdle()
        val bmp = shot("breaker3-action-tile-dark-glass")
        // Inside the tile: it starts 20 dp in, 200 dp wide.
        val inside = buildList { for (x in 60 until 420) for (y in 52 until 100) add(bmp.getPixel(x, y)) }
        val fill = inside.groupingBy { it }.eachCount().maxBy { it.value }.key
        val best = inside.maxOf { contrast(it, fill) }
        check(best >= 3.0) { "\"Cancel\" is %.2f:1 on its button (fill #%06X)".format(best, fill and 0xFFFFFF) }
    }

    /** The drawing's little shadow fades out; the glyph's own layer must not cut it off along the bottom edge. */
    @Test fun breakerSolidDrawingShadowIsNotCutByItsLayer() {
        val green = Color(0xFF2FB56B)
        compose.setContent {
            Box(Modifier.background(green).padding(12.dp)) { ConsoleSolidGlyph("gc", 57.dp, Color.White, green) }
        }
        compose.waitForIdle()
        val bmp = shot("breaker3-glyph-shadow")
        // Down the middle of the drawing, across the glyph's bottom edge (12 dp + 57 dp, 2x).
        val edge = 24 + 114
        fun g(y: Int) = android.graphics.Color.green(bmp.getPixel(24 + 57, y))
        val step = g(edge) - g(edge - 1)
        check(step <= 6) { "the shadow ends in a step of $step levels at the glyph's edge (${(edge - 3..edge + 2).map(::g)})" }
    }
}
