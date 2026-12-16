package app.wiis.launcher.screenshots

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.settings.RevealHost
import app.wiis.launcher.theme.MotionLevel
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Round 4 breaker: [RevealHost] on its own (red Home, blue Settings), stepped 16 ms at a time.
 * A level change must never show as a jump mid-motion, and Off must be instant.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class RevealHostBreakerTest {
    @get:Rule val compose = createComposeRule()
    private var open by mutableStateOf(false)
    private var level by mutableStateOf(MotionLevel.Normal)

    private fun host(start: MotionLevel, startOpen: Boolean = false) {
        level = start; open = startOpen
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.runtime.key(run) { RevealHost(
                open = open,
                origin = { Rect(700f, 14f, 800f, 50f) },
                level = level,
                front = { Box(Modifier.fillMaxSize().background(Color.Red)) },
                back = { Box(Modifier.fillMaxSize().background(Color.Blue)) },
            ) }
        }
        advance(2_000)
    }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) { val s = minOf(left, 16); compose.mainClock.advanceTimeBy(s.toLong()); compose.waitForIdle(); left -= s }
    }

    private var n = 0
    private fun shot(): Bitmap {
        val f = java.io.File(System.getProperty("java.io.tmpdir"), "reveal-breaker-${n++}.png")
        compose.onRoot().captureRoboImage(f.path)
        return android.graphics.BitmapFactory.decodeFile(f.path)
    }

    /** Mean absolute colour change between two frames on a grid (0..255). */
    private fun step(a: Bitmap, b: Bitmap): Float {
        var sum = 0L; var n = 0
        for (y in 0 until a.height step 8) for (x in 0 until a.width step 8) {
            val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            sum += kotlin.math.abs(((p shr 16) and 255) - ((q shr 16) and 255)) + kotlin.math.abs(((p shr 8) and 255) - ((q shr 8) and 255)) + kotlin.math.abs((p and 255) - (q and 255)); n += 3
        }
        return sum / n.toFloat()
    }

    private fun blueShare(b: Bitmap): Float {
        var blue = 0; var n = 0
        for (y in 0 until b.height step 8) for (x in 0 until b.width step 8) { val p = b.getPixel(x, y); if ((p and 255) > 200 && ((p shr 16) and 255) < 60) blue++; n++ }
        return blue / n.toFloat()
    }

    /**
     * Normal opening, the level goes to Calm (latched, still drawing Normal), then the reveal is
     * reversed: the latch applies at that instant, mid-motion, so the picture jumps.
     */
    private var run by mutableStateOf(0)

    /** One reversal mid-motion: the colour change on the very frame it happens, with or without a level change pending first. */
    private fun flipStep(from: MotionLevel, to: MotionLevel, startOpen: Boolean, pending: Boolean): Float {
        run++; level = from; open = startOpen
        advance(2_000)
        open = !startOpen
        advance(32); advance(32); advance(48)
        if (pending) { level = to; advance(16) } else advance(16)
        val before = shot()
        open = startOpen // reverse mid-motion
        advance(16)
        return step(before, shot())
    }

    private fun flipWithPendingLevel(from: MotionLevel, to: MotionLevel, startOpen: Boolean) {
        host(from, startOpen)
        val control = flipStep(from, to, startOpen, pending = false)
        val withLevel = flipStep(from, to, startOpen, pending = true)
        println("FLIP $from->$to startOpen=$startOpen control=%.1f withPendingLevel=%.1f".format(control, withLevel))
        check(withLevel <= control * 1.5f + 3f) { "reversing with a pending $from -> $to level changed the picture by %.1f on average in one frame; the same reversal without a level change moves it %.1f".format(withLevel, control) }
    }

    @Test fun normalToCalmPendingThenCloseDoesNotJump() = flipWithPendingLevel(MotionLevel.Normal, MotionLevel.Calm, startOpen = false)
    @Test fun calmToNormalPendingThenCloseDoesNotJump() = flipWithPendingLevel(MotionLevel.Calm, MotionLevel.Normal, startOpen = false)
    @Test fun normalToCalmPendingThenReopenDoesNotJump() = flipWithPendingLevel(MotionLevel.Normal, MotionLevel.Calm, startOpen = true)

    /** Off means instant: switching to Off in the middle of a reveal must finish it at once (it did before the latch). */
    @Test fun offMidRevealFinishesAtOnce() {
        host(MotionLevel.Normal)
        open = true
        advance(96)
        check(blueShare(shot()) < 0.9f) { "should still be mid-reveal" }
        level = MotionLevel.Off
        advance(32)
        val share = blueShare(shot())
        check(share > 0.99f) { "Off was chosen mid-reveal, 32 ms later Settings covers only ${(share * 100).toInt()}% of the screen" }
    }

    /** The same for closing: Off mid-close must remove Settings at once. */
    @Test fun offMidCloseFinishesAtOnce() {
        host(MotionLevel.Normal, startOpen = true)
        open = false
        advance(96)
        check(blueShare(shot()) > 0.05f) { "should still be mid-close" }
        level = MotionLevel.Off
        advance(32)
        val share = blueShare(shot())
        check(share < 0.01f) { "Off was chosen mid-close, 32 ms later Settings still covers ${(share * 100).toInt()}%" }
    }
}
