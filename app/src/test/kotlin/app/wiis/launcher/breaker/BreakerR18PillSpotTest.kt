package app.wiis.launcher.breaker

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.settings.PillAnchor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The travelling copies of the date and time are laid out as their own texts and placed by their left
 * edge, so [PillAnchor] has to give the left edge of each part, in right-to-left text too.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR18PillSpotTest {
    @get:Rule val compose = createComposeRule()

    private fun check(date: String, time: String, direction: LayoutDirection, part: String) {
        val clock = "$date  $time"
        lateinit var layout: TextLayoutResult
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                layout = rememberTextMeasurer().measure(clock, TextStyle(fontSize = 13.sp), maxLines = 1, softWrap = false)
            }
        }
        compose.waitForIdle()
        val pill = PillAnchor().apply { clockAt = Offset.Zero; clockLayout = layout }
        fun leftOf(range: IntRange) = range.minOf { layout.getBoundingBox(it).left }
        val dateLeft = leftOf(0 until date.length)
        val timeLeft = leftOf(date.length + 2 until clock.length)
        if (part == "date") assertEquals("date's left edge in '$clock'", dateLeft, pill.date()!!.second.x, 2f)
        else assertEquals("time's left edge in '$clock'", timeLeft, pill.timeSpot()!!.x, 2f)
    }

    private fun english(part: String) = check("Dec 28, 2026", "8:52 PM", LayoutDirection.Ltr, part)
    private fun hebrew(part: String) = check("28 בדצמ׳ 2026", "8:52 אחה״צ", LayoutDirection.Rtl, part)
    private fun arabic(part: String) = check("٢٨‏/١٢‏/٢٠٢٦", "٨:٥٢ م", LayoutDirection.Rtl, part)

    @Test fun englishDate() = english("date")
    @Test fun englishTime() = english("time")
    @Test fun hebrewDate() = hebrew("date")
    @Test fun hebrewTime() = hebrew("time")
    @Test fun arabicDate() = arabic("date")
    @Test fun arabicTime() = arabic("time")
}
