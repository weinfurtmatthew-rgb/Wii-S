package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.home.CollectionEntry
import app.wiis.launcher.home.CollectionPicker
import app.wiis.launcher.ui.WholeCardsColumn
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The settle after a drag or fling of a column of cards: going back, and content that changes under it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class Round3Break6Test {
    @get:Rule val compose = createComposeRule()

    private fun settle() { compose.mainClock.advanceTimeBy(1000); compose.waitForIdle() }
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }
    private fun frames(n: Int = 150) = repeat(n) { frame() }
    private fun y(name: String) = compose.onAllNodes(hasClickAction() and hasText(name)).fetchSemanticsNodes().first().positionInRoot.y
    private fun list() = compose.onNode(hasScrollAction()).fetchSemanticsNode().boundsInRoot

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            WiisTheme(fonts = settingsFonts(), feedback = UiFeedback.None, content = content)
        }
        settle()
    }

    private fun picker() = show {
        CollectionPicker("Echo Run", List(14) { CollectionEntry("u:$it", "Collection $it", emptyList(), suggested = false) }, {}, {}, {})
    }

    private fun move(dp: Float, steps: Int, seen: () -> Unit = {}) {
        val l = compose.onNode(hasScrollAction())
        l.performTouchInput { down(center) }
        repeat(steps) { l.performTouchInput { moveBy(Offset(0f, dp.dp.toPx())) }; frame(); seen() }
    }

    /** A drag let go with no fling. */
    private fun drag(dp: Float, steps: Int, seen: () -> Unit = {}) {
        move(dp, steps, seen)
        compose.onNode(hasScrollAction()).performTouchInput { advanceEventTime(400); up() }
    }

    private fun top(): String = (0..13).map { "Collection $it" }.first { n ->
        compose.onAllNodes(hasClickAction() and hasText(n)).fetchSemanticsNodes().any { abs(it.positionInRoot.y - list().top) <= 2f }
    }

    /** Rows are 48 dp apart. A finger that goes back [dp] (the list follows it) ends where it began. */
    private fun dragBack(dp: Float) {
        picker()
        compose.mainClock.autoAdvance = false
        drag(-20f, 8)
        frames()
        val start = top()
        val at = y(start)
        var followed = 0f
        drag(dp / 10, 10) { followed = y(start) - at }
        frames()
        assertNotEquals("the list followed the finger ${followed}px, then went back: $start is at the top again", start, top())
    }

    @Test fun `a short drag back is not undone`() = dragBack(40f)

    @Test fun `a drag back of most of a row is not undone`() = dragBack(55f)

    @Test fun `a fling back does not turn round at its end`() {
        picker()
        compose.mainClock.autoAdvance = false
        repeat(2) { drag(-20f, 8); frames() }
        val name = "Collection 8"
        val seen = mutableListOf(y(name))
        move(14f, 4) { seen += y(name) }
        compose.onNode(hasScrollAction()).performTouchInput { up() }
        repeat(200) { frame(); seen += y(name) }
        // Going back through the list moves the rows down; nothing should then move them up again.
        val farthest = seen.max()
        val reversed = farthest - seen.last()
        assertTrue("flung down to $farthest then slid back ${reversed}px to ${seen.last()} (rows are 96px apart)", reversed <= 2f)
    }

    private var first by mutableStateOf(52)

    /** The glide's distance is worked out once; nothing looks again when it ends. */
    @Test fun `content that grows during the glide still leaves a card at the top`() {
        show {
            WholeCardsColumn(Modifier.fillMaxWidth().height(300.dp), spacing = 4.dp, padding = 6.dp, arrows = Color.Black) {
                repeat(20) { i ->
                    Box(Modifier.fillMaxWidth().height((if (i == 0) first else 52).dp).background(Color.Gray).clickable {}) { Text("Card $i") }
                }
            }
        }
        compose.mainClock.autoAdvance = false
        drag(-6f, 14)
        val start = y("Card 4")
        var gliding = false
        for (i in 0 until 20) {
            frame()
            if (abs(y("Card 4") - start) > 1f) { gliding = true; break }
        }
        assertTrue("no glide", gliding)
        first = 77
        frames(200)
        // 6 dp of room above a card at rest.
        val offsets = (0..19).map { y("Card $it") - list().top }
        assertTrue("rests between cards: ${offsets.filter { it > -120f && it < 240f }}", offsets.any { abs(it - 12f) <= 2f })
    }
}
