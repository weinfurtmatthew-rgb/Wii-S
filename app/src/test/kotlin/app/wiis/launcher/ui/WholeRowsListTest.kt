package app.wiis.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Whole rows only: the touch list with "N more" and the column that leaves out what doesn't fit. */
@RunWith(AndroidJUnit4::class)
// Real text metrics: the list makes its "N more" line as tall as the words.
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi")
class WholeRowsListTest {
    @get:Rule val compose = createComposeRule()
    private val state = LazyListState()

    /** Rows of 50 dp with 6 dp between, in a list [height] dp tall (mdpi: 1 dp is 1 px). */
    private fun show(rows: Int, height: Int, jump: Boolean = false, rowHeight: Int = 50) {
        compose.setContent {
            WholeRowsList(
                (1..rows).toList(), { it }, jump, moreText = { "$it more" }, moreStyle = TextStyle.Default,
                modifier = Modifier.width(300.dp).height(height.dp).testTag("list"), state = state,
            ) { Box(Modifier.fillMaxWidth().height(rowHeight.dp)) { Text("row $it") } }
        }
        compose.waitForIdle()
    }

    private fun drag(dy: Float, millis: Long = 300) {
        compose.onNodeWithTag("list").performTouchInput { swipe(Offset(100f, height * 0.75f), Offset(100f, height * 0.75f - dy), millis) }
        compose.waitForIdle()
    }

    private fun none(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()

    @Test fun `what fits has no line`() {
        // Four rows are 218 dp: they fit the whole height, though not with the line under them.
        show(rows = 4, height = 220)
        assertTrue(none("more"))
    }

    @Test fun `the line counts the rows below the last whole one`() {
        // 200 dp less 28 for the line holds three rows of 50.
        show(rows = 12, height = 200)
        compose.onNodeWithText("9 more").assertExists()
    }

    @Test fun `every drag ends with a row at the top, to the very end`() {
        show(rows = 12, height = 200)
        for (dy in listOf(40f, 80f, 130f, 25f)) {
            drag(dy)
            assertEquals("after $dy", 0, state.firstVisibleItemScrollOffset)
        }
        repeat(12) { drag(140f, 100) }
        assertEquals(0, state.firstVisibleItemScrollOffset)
        assertEquals("the last three rows rest at the top", 9, state.firstVisibleItemIndex)
        assertTrue("the line is blank at the end", none("more"))
    }

    @Test fun `with Motion off the drag still ends on a row`() {
        show(rows = 12, height = 200, jump = true)
        for (dy in listOf(40f, 90f, -30f)) {
            drag(dy)
            assertEquals("after $dy", 0, state.firstVisibleItemScrollOffset)
        }
    }

    @Test fun `when not one row fits it scrolls like any list`() {
        show(rows = 4, height = 100, rowHeight = 90)
        assertTrue(none("more"))
        drag(40f, 1_000)
        assertTrue("a plain scroll rests anywhere", state.firstVisibleItemScrollOffset > 0)
    }

    @Test fun `a column leaves out rows that don't fit whole`() {
        compose.setContent {
            WholeRowsColumn(Modifier.width(300.dp).height(130.dp), spacing = 10.dp) {
                (1..4).forEach { Box(Modifier.height(50.dp)) { Text("card $it") } }
            }
        }
        compose.onNodeWithText("card 1").assertExists()
        compose.onNodeWithText("card 2").assertExists()
        compose.onNodeWithText("card 3").assertIsNotDisplayed()
        compose.onNodeWithText("card 4").assertIsNotDisplayed()
    }
}
