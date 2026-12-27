package app.wiis.launcher.screenshots

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.ui.WholeCardsColumn
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.graphics.Color as Ink

/** A card above the view that changes height while the column rests moves the arrows with the cards. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3GrowArrowsTest {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("wiis.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private var first by mutableStateOf(44)

    private fun settle() { compose.mainClock.advanceTimeBy(1000); compose.waitForIdle() }

    /** Both arrows stand 4 dp past the cards that are wholly in the list. */
    private fun assertArrowsByTheShownCards(shot: String) {
        val list = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot
        val shown = (0 until 30).map { compose.onNode(hasText("Card $it"), useUnmergedTree = false).fetchSemanticsNode() }
            .filter { it.positionInRoot.y >= list.top - 1 && it.positionInRoot.y + it.size.height <= list.bottom + 1 }
        val file = File(outDir, "$shot.png")
        compose.onRoot().captureRoboImage(file.path)
        val image = BitmapFactory.decodeFile(file.path)
        val red = (0 until image.height).filter { y ->
            (0 until image.width).any { x -> image.getPixel(x, y).let { Color.red(it) > 180 && Color.green(it) < 90 && Color.blue(it) < 90 } }
        }
        // 4 dp away, then the chevron's 5 dp point and half its 2 dp line.
        val reach = with(compose.density) { 10.dp.toPx() }
        assertEquals("$shot: the up arrow's top, ${red.size} red lines", shown.first().positionInRoot.y - reach, red.first().toFloat(), 3f)
        assertEquals("$shot: the down arrow's bottom", shown.last().positionInRoot.y + shown.last().size.height + reach, red.last().toFloat(), 3f)
    }

    @Test fun `arrows follow a card that grows above the view at rest`() {
        compose.setContent {
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().background(Ink.White)) {
                    WholeCardsColumn(Modifier.align(androidx.compose.ui.Alignment.Center).width(300.dp).height(300.dp), spacing = 4.dp, padding = 0.dp, arrows = Ink.Red) {
                        repeat(30) { i ->
                            Box(Modifier.fillMaxWidth().height((if (i == 0) first else 44).dp).background(Ink.LightGray).clickable {}) { Text("Card $i", color = Ink.Black) }
                        }
                    }
                }
            }
        }
        settle()
        repeat(2) {
            compose.onNode(hasScrollAction()).performTouchInput {
                down(center)
                repeat(8) { moveBy(Offset(0f, -13.dp.toPx())) }
                advanceEventTime(400)
                up()
            }
            settle()
        }
        assertArrowsByTheShownCards("r3-arrows-before-grow")
        first = 64
        settle()
        assertArrowsByTheShownCards("r3-arrows-after-grow")
    }
}
