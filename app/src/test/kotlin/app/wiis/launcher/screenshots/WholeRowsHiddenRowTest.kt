package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextStyle
import app.wiis.launcher.ui.WholeRowsList
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A list where the first row fits above the "N more" line but a later, taller one doesn't (an
 * achievement with a two-line description at large text). Every row has to be seen somewhere.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi")
class WholeRowsHiddenRowTest {
    @get:Rule val compose = createComposeRule()

    private val colours = listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow, Color.Magenta, Color.Cyan)

    /** The list as it is drawn now (needs -Pscreenshots, like the other pictures). */
    private fun shown(): android.graphics.Bitmap {
        val file = File.createTempFile("rows", ".png")
        compose.onNodeWithTag("list").captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path).also { file.delete() }
    }

    /** The colours (of rows) drawn anywhere in the list now. */
    private fun drawn(): Set<Int> {
        val bitmap = shown()
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val seen = pixels.toHashSet()
        return colours.indices.filter { colours[it].toArgb() in seen }.toSet()
    }

    @Test fun `a row taller than the space above the line is still shown`() {
        compose.setContent {
            // 100 dp less 28 for the line: 72 dp of rows. Rows are 50 dp, every other one 90 dp.
            WholeRowsList(
                colours.indices.toList(), { it }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle.Default,
                modifier = Modifier.width(300.dp).height(100.dp).testTag("list"),
            ) { i -> Box(Modifier.fillMaxWidth().height(if (i % 2 == 0) 50.dp else 90.dp).background(colours[i])) }
        }
        compose.waitForIdle()
        val ever = drawn().toMutableSet()
        repeat(30) {
            compose.onNodeWithTag("list").performTouchInput { swipe(Offset(100f, 80f), Offset(100f, 50f), 400) }
            compose.waitForIdle()
            ever += drawn()
        }
        assertEquals("rows that were drawn at some point while dragging to the end", colours.indices.toSet(), ever)
    }
}
