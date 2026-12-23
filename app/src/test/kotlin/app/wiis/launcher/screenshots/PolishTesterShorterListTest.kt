package app.wiis.launcher.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.ui.WholeRowsList
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tester: a list that changes its rows leaves nothing drawn or tappable under "N more". */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w538dp-h468dp-land-mdpi", application = Application::class)
class PolishTesterShorterListTest {
    @get:Rule val compose = createComposeRule()

    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle(); Thread.sleep(2) }

    /**
     * Rows as (id, height in dp) in a 300 dp list. Each case goes from one list to another, the list staying
     * the same; at rest every red pixel is a whole row and no tap lands on a row that isn't drawn.
     */
    @Test fun changedRowsLeaveNothingUnderTheLine() {
        fun rows(n: Int, h: Int) = List(n) { it to h }
        val cases = listOf(
            rows(20, 70) to rows(9, 70), rows(20, 70) to rows(5, 70), rows(20, 50) to rows(8, 80),
            rows(9, 70) to rows(20, 70), rows(5, 40) to rows(5, 70), rows(20, 70) to rows(6, 90),
            rows(20, 70) to rows(20, 70).filter { it.first % 3 == 0 },
        )
        var shown by mutableStateOf(cases.first().first)
        val tapped = mutableListOf<Int>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = ThemeSpec(), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    WholeRowsList(shown, { it.first }, jump = true, moreText = { "$it more" }, moreStyle = TextStyle(fontSize = 12.sp, color = Color.Black), modifier = Modifier.width(300.dp).height(300.dp), state = rememberLazyListState()) { (id, h) ->
                        Box(Modifier.fillMaxWidth().height(h.dp).background(Color.Red).clickable { tapped += id })
                    }
                }
            }
        }
        val bad = mutableListOf<String>()
        fun check(what: String) {
            val file = File.createTempFile("tester", ".png")
            compose.onRoot().captureRoboImage(file.path)
            val b = android.graphics.BitmapFactory.decodeFile(file.path)
            file.delete()
            val red = (0 until 300).map { b.getPixel(150, it) == 0xFFFF0000.toInt() }
            // Runs of red are rows: each must be a whole row of the list now shown.
            val runs = mutableListOf<IntRange>()
            var from = -1
            for (y in 0..300) {
                val on = y < 300 && red[y]
                if (on && from < 0) from = y
                if (!on && from >= 0) { runs += from until y; from = -1 }
            }
            val heights = shown.map { it.second }.toSet()
            if (runs.any { r -> heights.none { kotlin.math.abs(r.count() - it) <= 1 } }) bad += "$what: part rows ${runs.map { it.count() }}"
            val end = runs.lastOrNull()?.last ?: -1
            tapped.clear()
            for (y in end + 2 until 300 step 4) {
                compose.onRoot().performTouchInput { click(Offset(150.dp.toPx(), y.dp.toPx())) }
                settle()
            }
            if (tapped.isNotEmpty()) bad += "$what: taps under $end landed on ${tapped.distinct()}"
        }
        for ((i, case) in cases.withIndex()) for (drags in 0..2) {
            shown = emptyList()
            settle()
            shown = case.first
            settle()
            repeat(drags * 2) {
                compose.onRoot().performTouchInput { swipe(Offset(100.dp.toPx(), 200.dp.toPx()), Offset(100.dp.toPx(), 90.dp.toPx()), 300) }
                settle()
            }
            shown = case.second
            settle()
            check("case $i after ${drags * 2} drags")
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
