package app.wiis.launcher.screenshots

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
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
import app.wiis.launcher.ui.rememberLazyWholeRows
import app.wiis.launcher.ui.wholeRow
import app.wiis.launcher.ui.wholeRowArrows
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** The same settle in a lazy list of whole rows (the board's library). */
@OptIn(ExperimentalTestApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3LazySettleTest {
    @get:Rule val compose = createComposeRule()

    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun frames(n: Int = 150) = repeat(n) { frame() }
    private fun list() = compose.onNode(hasScrollAction())
    private fun rows() = compose.onAllNodes(hasText("Row ", substring = true)).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
    private fun y(n: Int) = compose.onAllNodes(hasText("Row $n")).fetchSemanticsNodes().first().positionInRoot.y
    private fun onARow() = rows().any { abs(it.positionInRoot.y - list().fetchSemanticsNode().positionInRoot.y) <= 1f }

    private fun show() {
        compose.setContent {
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None) {
                val whole = rememberLazyWholeRows()
                CompositionLocalProvider(LocalBringIntoViewSpec provides whole) {
                    LazyColumn(
                        Modifier.fillMaxWidth().height(300.dp).background(androidx.compose.ui.graphics.Color.White).wholeRowArrows(whole, androidx.compose.ui.graphics.Color.Gray),
                        state = whole.state,
                        contentPadding = PaddingValues(bottom = with(LocalDensity.current) { whole.room.toDp() }),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items((0 until 30).toList()) { i ->
                            Box(Modifier.fillMaxWidth().height(44.dp).wholeRow(whole, i)) { Text("Row $i", color = androidx.compose.ui.graphics.Color.Black) }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun move(dp: Float, steps: Int, seen: () -> Unit = {}) {
        list().performTouchInput { down(center) }
        repeat(steps) { list().performTouchInput { moveBy(Offset(0f, dp.dp.toPx())) }; frame(); seen() }
    }

    private fun drag(dp: Float, steps: Int) {
        move(dp, steps)
        list().performTouchInput { advanceEventTime(400); up() }
    }

    private fun back(fling: Boolean) {
        show()
        repeat(2) { drag(-20f, 8); frames() }
        val name = 8
        val seen = mutableListOf(y(name))
        move(if (fling) 14f else 6f, if (fling) 4 else 5) { seen += y(name) }
        list().performTouchInput { if (!fling) advanceEventTime(400); up() }
        repeat(200) { frame(); seen += y(name) }
        assertTrue("turned round: ${seen.distinct()}", seen.zipWithNext().all { (a, b) -> b >= a - 0.5f })
        assertTrue("undone: $seen", seen.last() > seen.first() + 10f)
        assertTrue("rests between rows", onARow())
    }

    @Test fun `a lazy list dragged back settles on back`() = back(fling = false)

    @Test fun `a lazy list flung back settles on back`() = back(fling = true)

    @Test fun `a lazy list blanks no row between the lift and the glide`() {
        show()
        drag(-6f, 14)
        val blank = (0 until 8).flatMap { at ->
            val file = File.createTempFile("lazy", ".png")
            compose.onRoot().captureRoboImage(file.path)
            val image = BitmapFactory.decodeFile(file.path)
            file.delete()
            val box = list().fetchSemanticsNode()
            val top = box.positionInRoot.y
            val bottom = top + box.size.height
            val gone = rows().filter { row ->
                val from = maxOf(row.positionInRoot.y, top)
                val to = minOf(row.positionInRoot.y + row.size.height, bottom)
                to - from >= row.size.height * 0.7f && (from.toInt() until to.toInt()).none { y ->
                    (0 until 200).any { x -> Color.luminance(image.getPixel(x, y)) < 0.2f }
                }
            }
            frame()
            gone.map { "frame $at: ${it.positionInRoot.y - top}" }
        }
        assertEquals("rows blank after the finger lifted", emptyList<String>(), blank)
        frames()
        assertTrue("rests between rows", onARow())
    }
}
