package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiFeedback
import app.wiis.designsystem.WiisTheme
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.RevealHost
import app.wiis.launcher.theme.MotionLevel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Round 4: RevealHost latches the Calm/Normal level for one motion (Off is never latched: it applies at once). Two hosts side by side get the same
 * open/close; the left one's level is changed at chosen moments, the right one is the control.
 * Front is red, Settings is blue, so a pixel says which page, dimmed or half faded, is showing.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w600dp-h200dp-land-xhdpi")
class SettingsRevealLevelLatchTest {
    @get:Rule val compose = createComposeRule()
    private var open by mutableStateOf(false)
    private var levelA by mutableStateOf(MotionLevel.Normal)
    private var levelB by mutableStateOf(MotionLevel.Normal)
    private val d = 2f

    private fun setup(a: MotionLevel, b: MotionLevel = a) {
        levelA = a; levelB = b; open = false
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WiisTheme(spec = androidx.test.core.app.ApplicationProvider.getApplicationContext<app.wiis.launcher.WiisApplication>().graph.themes.spec.value.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                Box(Modifier.fillMaxSize()) {
                    host(0, levelA)
                    host(300, levelB)
                }
            }
        }
        advance(100)
    }

    @androidx.compose.runtime.Composable
    private fun host(x: Int, level: MotionLevel) {
        Box(Modifier.offset(x.dp, 0.dp).width(300.dp).height(200.dp)) {
            // The pill sits at the top right of its own host.
            RevealHost(
                open = open,
                origin = { Rect((x + 230) * d, 10 * d, (x + 290) * d, 40 * d) },
                level = level,
                front = { Box(Modifier.fillMaxSize().background(Color(0xFFFF0000))) },
                back = { Box(Modifier.fillMaxSize().background(Color(0xFF0000FF))) },
            )
        }
    }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val step = minOf(left, 16); compose.mainClock.advanceTimeBy(step.toLong()); compose.waitForIdle(); left -= step }
    }

    private val file = java.io.File(System.getProperty("java.io.tmpdir"), "reveal-latch.png")
    private fun shot(): android.graphics.Bitmap {
        compose.onRoot().captureRoboImage(file.path)
        return android.graphics.BitmapFactory.decodeFile(file.path)
    }

    /** Centre-left pixel (away from the pill) of host A (0) or B (1), as r,g,b. */
    private fun px(b: android.graphics.Bitmap, host: Int, x: Int = 60, y: Int = 150): Triple<Int, Int, Int> {
        val p = b.getPixel(((host * 300 + x) * d).toInt(), (y * d).toInt())
        return Triple((p shr 16) and 255, (p shr 8) and 255, p and 255)
    }

    /** The share (0..1) of sampled pixels where A and the control differ by more than 8: a pure jump moves a region, a hairline of anti-aliasing does not. */
    private fun worstDiff(b: android.graphics.Bitmap): Float {
        var n = 0; var bad = 0
        for (y in 0 until b.height step 4) for (x in 0 until (300 * d).toInt() step 4) {
            val p = b.getPixel(x, y); val q = b.getPixel(x + (300 * d).toInt(), y); n++
            val diff = maxOf(kotlin.math.abs(((p shr 16) and 255) - ((q shr 16) and 255)), kotlin.math.abs(((p shr 8) and 255) - ((q shr 8) and 255)), kotlin.math.abs((p and 255) - (q and 255)))
            if (diff > 8) bad++
        }
        return bad / n.toFloat()
    }

    private fun isBlue(c: Triple<Int, Int, Int>) = c.first < 8 && c.second < 8 && c.third > 247
    private fun isRed(c: Triple<Int, Int, Int>) = c.first > 247 && c.second < 8 && c.third < 8

    /** Normal to Calm while Settings is arriving: no frame differs from the plain Normal control until it settles. */
    @Test fun normalToCalmMidOpenKeepsDrawingNormal() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 6)
        levelA = MotionLevel.Calm
        repeat(40) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i after the level change: A and the control differ by $w" }
        }
        check(isBlue(px(shot(), 0))) { "A did not settle open" }
    }

    /** Normal to Calm while Settings is leaving: same. */
    @Test fun normalToCalmMidCloseKeepsDrawingNormal() {
        setup(MotionLevel.Normal)
        open = true; advance(800)
        open = false
        advance(16 * 5)
        levelA = MotionLevel.Calm
        repeat(40) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i after the level change during close: A and the control differ by $w" }
        }
        check(isRed(px(shot(), 0))) { "A did not settle closed: ${px(shot(), 0)}" }
    }

    /** Calm to Normal mid-motion also keeps Calm drawing until the end. */
    @Test fun calmToNormalMidOpenKeepsDrawingCalm() {
        setup(MotionLevel.Calm)
        open = true
        advance(16 * 5)
        levelA = MotionLevel.Normal
        repeat(30) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i: A and the Calm control differ by $w" }
        }
    }

    /** A level change while settled applies to the very next motion: Off then snaps in one frame, while the control (Normal) is still moving. */
    @Test fun offWhileSettledSnapsTheNextOpenAndClose() {
        setup(MotionLevel.Normal)
        levelA = MotionLevel.Off
        advance(50)
        open = true
        advance(48)
        check(isBlue(px(shot(), 0))) { "Off did not snap open after a settled change: ${px(shot(), 0)}" }
        check(!isBlue(px(shot(), 1))) { "the Normal control should still be moving" }
        advance(800)
        open = false
        advance(48)
        check(isRed(px(shot(), 0))) { "Off did not snap closed: ${px(shot(), 0)}" }
    }

    /** Off chosen in the middle of a Calm motion takes effect at once (Off is never latched): the reveal finishes in a frame, and the next close and open snap. */
    @Test fun offAfterLatchedCalmMotionSnapsOnTheNextOpenAndClose() {
        setup(MotionLevel.Calm)
        open = true
        advance(16 * 5)
        check(!isBlue(px(shot(), 0))) { "should still be mid-motion before Off is chosen" }
        levelA = MotionLevel.Off
        advance(32)
        // The motion that was running finishes at once; the Calm control is still going.
        check(isBlue(px(shot(), 0))) { "Off chosen mid-Calm did not finish the reveal at once: ${px(shot(), 0)}" }
        check(!isBlue(px(shot(), 1))) { "the Calm control should still be moving" }
        advance(300)
        check(isBlue(px(shot(), 0))) { "Settings not open at the end" }
        // The next close is Off: one frame.
        open = false
        advance(48)
        check(isRed(px(shot(), 0))) { "Off after a Calm motion did not snap the close: ${px(shot(), 0)}" }
        open = true
        advance(48)
        check(isBlue(px(shot(), 0))) { "Off after a Calm motion did not snap the next open: ${px(shot(), 0)}" }
    }

    /** The level changes during a motion and the motion turns round at once: the new level is used for the reversal. */
    @Test fun reversalAfterLevelChangeUsesTheNewLevel() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 5)
        levelA = MotionLevel.Off
        advance(16 * 2)
        open = false
        advance(48)
        check(isRed(px(shot(), 0))) { "a reversal after choosing Off should snap closed: ${px(shot(), 0)}" }
        // Nothing is left half open afterwards.
        advance(1000)
        check(isRed(px(shot(), 0))) { "left half open: ${px(shot(), 0)}" }
    }

    /** Round 5: Calm chosen mid-open, then the reveal reverses: the reversal keeps the level being drawn (Normal), so no frame differs from the Normal control. */
    @Test fun normalToCalmMidOpenThenReverseKeepsNormal() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 5)
        levelA = MotionLevel.Calm
        advance(16)
        open = false
        repeat(40) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i after the reversal: A and the Normal control differ by $w" }
        }
        check(isRed(px(shot(), 0))) { "A did not settle closed: ${px(shot(), 0)}" }
        open = true
        advance(16 * 4)
        advance(1000)
        check(isBlue(px(shot(), 0))) { "A did not open after settling" }
    }

    /** Round 5: Off chosen mid-Normal-open snaps the reveal to open within a frame while the Normal control is still moving. */
    @Test fun offMidNormalOpenSnapsOpenAtOnce() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 4)
        check(!isBlue(px(shot(), 0))) { "should be mid-motion before Off is chosen" }
        levelA = MotionLevel.Off
        advance(32)
        check(isBlue(px(shot(), 0))) { "Off did not finish the open at once: ${px(shot(), 0)}" }
        check(!isBlue(px(shot(), 1))) { "the Normal control should still be moving" }
    }

    /** Round 5: Off chosen mid-Normal-close snaps closed within a frame; a later open snaps open. */
    @Test fun offMidNormalCloseSnapsClosedAtOnce() {
        setup(MotionLevel.Normal)
        open = true; advance(800)
        open = false
        advance(16 * 3)
        check(!isRed(px(shot(), 0))) { "should be mid-motion before Off is chosen" }
        levelA = MotionLevel.Off
        advance(32)
        check(isRed(px(shot(), 0))) { "Off did not finish the close at once: ${px(shot(), 0)}" }
        open = true
        advance(48)
        check(isBlue(px(shot(), 0))) { "Off did not snap the next open: ${px(shot(), 0)}" }
    }
}
