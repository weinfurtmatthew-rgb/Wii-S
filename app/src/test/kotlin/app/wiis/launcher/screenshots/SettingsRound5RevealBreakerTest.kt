package app.wiis.launcher.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import app.wiis.launcher.settings.LocalSettingsMotion
import app.wiis.launcher.settings.RevealHost
import app.wiis.launcher.theme.MotionLevel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Round 5 breaker tests for RevealHost's level latch (Off applies at once, Calm/Normal wait for the reveal to settle).
 * Two hosts side by side share open/close; the left one's level is changed at chosen moments, the right is the control.
 * Front is red, Settings is blue.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w600dp-h200dp-land-xhdpi")
class SettingsRound5RevealBreakerTest {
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

    private val file = java.io.File(System.getProperty("java.io.tmpdir"), "reveal-r5.png")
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

    /** Frames of 16 ms until A's sample pixel is no longer Settings (a motion that has really begun), at most 90. */
    private fun untilLeftSettings(): Int {
        var n = 0
        while (n < 90 && isBlue(px(shot(), 0))) { advance(16); n++ }
        check(n < 90) { "A never left Settings" }
        return n
    }

    /** Frame by frame: the colours of A's sample pixel for [n] frames. */
    private fun frames(n: Int): List<Triple<Int, Int, Int>> = List(n) { advance(16); px(shot(), 0) }

    /** Off chosen in the middle of a Normal close: Home must show at once; no frame may flash the whole of Settings. */
    @Test fun offMidCloseNeverFlashesSettingsAtFullStrength() {
        setup(MotionLevel.Normal)
        open = true; advance(1000)
        open = false
        untilLeftSettings()
        check(!isRed(px(shot(), 0))) { "should be mid-close: ${px(shot(), 0)}" }
        levelA = MotionLevel.Off
        val seen = frames(6)
        seen.forEachIndexed { i, c -> check(!isBlue(c)) { "frame $i after Off mid-close shows Settings at full strength: $c (all: $seen)" } }
        check(isRed(seen.last())) { "Off mid-close did not end on Home: ${seen.last()}" }
    }

    /** Same with Calm (the fade): Off mid-close must not pop Settings to full opacity for a frame. */
    @Test fun offMidCalmCloseNeverFlashesSettingsAtFullStrength() {
        setup(MotionLevel.Calm)
        open = true; advance(1000)
        open = false
        untilLeftSettings()
        check(!isRed(px(shot(), 0))) { "should be mid-fade: ${px(shot(), 0)}" }
        levelA = MotionLevel.Off
        val seen = frames(6)
        seen.forEachIndexed { i, c -> check(!isBlue(c)) { "frame $i after Off mid-Calm-close shows Settings at full strength: $c (all: $seen)" } }
    }

    /** Off chosen mid-open, then Home must not flash either: the frame after Off is Settings whole, never Home dimmed backwards. (Sanity: opening snaps forward only.) */
    @Test fun offMidOpenOnlyMovesForward() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 4)
        levelA = MotionLevel.Off
        val seen = frames(6)
        check(isBlue(seen.last())) { "Off mid-open did not end on Settings: $seen" }
        var blueSeen = false
        seen.forEach { c -> if (isBlue(c)) blueSeen = true else check(!blueSeen) { "went back from Settings after Off mid-open: $seen" } }
    }

    /** Off and then Normal again in the same motion: the next close must animate (Normal is applied once settled), not stay Off. */
    @Test fun offThenNormalInTheSameMotionAnimatesTheNextClose() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 4)
        levelA = MotionLevel.Off
        advance(32)
        levelA = MotionLevel.Normal
        advance(500)
        check(isBlue(px(shot(), 0))) { "not open at the end: ${px(shot(), 0)}" }
        open = false
        advance(16)
        untilLeftSettings()
        val c = px(shot(), 0)
        check(!isRed(c)) { "the close after Off then Normal snapped instead of animating: $c" }
    }

    /** Off then Normal inside one frame (before the effect ran) is a no-op: the motion carries on and matches the control. */
    @Test fun offAndBackToNormalWithinOneFrameChangesNothing() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 4)
        levelA = MotionLevel.Off
        levelA = MotionLevel.Normal
        repeat(30) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i: A and the control differ by $w" }
        }
    }

    /** A level change waits through any amount of rapid open and close; once the toggling stops and the reveal settles, the next motion uses it. */
    @Test fun rapidToggleThenSettleAppliesPendingCalm() {
        setup(MotionLevel.Normal, MotionLevel.Calm)
        levelA = MotionLevel.Calm
        repeat(40) { open = !open; advance(70) }
        open = false
        advance(2000)
        check(isRed(px(shot(), 0)) && isRed(px(shot(), 1))) { "not both closed: ${px(shot(), 0)} ${px(shot(), 1)}" }
        open = true
        repeat(30) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i: the pending Calm never applied (A differs from the Calm control by $w)" }
        }
    }

    /** Pending Calm, motion reversed mid-flight: the reversal keeps drawing Normal (the latch is not lifted by an open flip). */
    @Test fun reversalDoesNotLiftThePendingLevel() {
        setup(MotionLevel.Normal)
        open = true
        advance(16 * 5)
        levelA = MotionLevel.Calm
        advance(16)
        open = false
        repeat(40) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i of the reversal: A differs from the Normal control by $w" }
        }
    }

    /** Level and open flip in the same frame: Calm to Off while closing, with open flipping to true in that frame, snaps open. */
    @Test fun offAndOpenInTheSameFrameSnaps() {
        setup(MotionLevel.Calm)
        open = true
        advance(16 * 3)
        open = false
        advance(16)
        levelA = MotionLevel.Off
        open = true
        advance(48)
        check(isBlue(px(shot(), 0))) { "Off + open in one frame did not snap open: ${px(shot(), 0)}" }
        levelA = MotionLevel.Calm
        advance(48)
        open = false
        advance(16)
        untilLeftSettings()
        val c = px(shot(), 0)
        check(!isRed(c)) { "Calm after Off in the same motion applied instantly (should animate): $c" }
    }

    /** The pending level is Calm, the reveal is settled open, and the host is told closed while the level flips in the same frame: no stale latch. */
    @Test fun levelAndCloseInTheSameFrameWhenSettledUsesTheNewLevel() {
        setup(MotionLevel.Normal, MotionLevel.Calm)
        open = true; advance(1000)
        levelA = MotionLevel.Calm
        open = false
        repeat(30) { i ->
            advance(16)
            val w = worstDiff(shot())
            check(w <= 0.01f) { "frame $i: settled + level change + close in one frame should use the new level (diff $w)" }
        }
    }

    // ---- Whole Home screen: Start, B and level changes hammered together ----

    private val graph get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<app.wiis.launcher.WiisApplication>().graph
    private var homeLevel by mutableStateOf(MotionLevel.Normal)

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun pressRoot(key: androidx.compose.ui.input.key.Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }

    /** Random Start / B presses and level changes (Off, Calm, Normal) at random moments in the reveal: it always ends clean, one page, focus on it, and the level in force is the one last chosen. */
    @Test fun hammeredStartBAndLevelChangesEndClean() {
        graph.setAppearance("light"); graph.shared.closeSettings()
        val actions = object : app.wiis.launcher.home.HeroActions by NoActions {
            override fun onStart() = if (graph.shared.settings.value == null) graph.shared.openSettings() else graph.shared.closeSettings()
            override fun closeSettings() = graph.shared.closeSettings()
            override fun openSettingsAt(route: app.wiis.launcher.settings.SettingsRoute) = graph.shared.openSettings(route)
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
            var ready by androidx.compose.runtime.remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(Unit) { inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard); ready = true }
            if (ready) {
                val spec by graph.themes.spec.collectAsState()
                WiisTheme(spec = spec.resolve(false), fonts = settingsFonts(), feedback = UiFeedback.None) {
                    CompositionLocalProvider(app.wiis.launcher.settings.controls.LocalSystemControls provides app.wiis.system.controls.PreviewSystemControls(), LocalSettingsMotion provides homeLevel) {
                        val r by graph.shared.settings.collectAsState()
                        app.wiis.launcher.home.HeroHomeScreen(
                            app.wiis.launcher.home.HomeUiState(section = app.wiis.launcher.home.Section.Games, library = app.wiis.launcher.home.LibraryStatus.Ready).copy(settings = r),
                            app.wiis.system.DeviceStatus(batteryPercent = 76, online = true, wifi = true), actions,
                        ) { route, close -> app.wiis.launcher.settings.SettingsScreen(route, onClose = close, onPickRomFolder = {}) }
                    }
                }
            }
        }
        advance(2_000)
        val rnd = java.util.Random(5)
        val levels = MotionLevel.values()
        repeat(60) { i ->
            when (rnd.nextInt(4)) {
                0 -> pressRoot(androidx.compose.ui.input.key.Key.ButtonStart)
                1 -> if (graph.shared.settings.value != null) pressRoot(androidx.compose.ui.input.key.Key.ButtonB)
                else -> homeLevel = levels[rnd.nextInt(levels.size)]
            }
            advance(rnd.nextInt(130))
        }
        advance(3_000)
        val open = graph.shared.settings.value != null
        val mine = compose.onAllNodesWithText("My Thor").fetchSemanticsNodes().size
        check(open == (mine > 0)) { "route open=$open but 'My Thor' nodes=$mine (both pages or neither)" }
        check(compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().isNotEmpty()) { "nothing has focus (open=$open)" }
        // The last level chosen governs the next motion: Off snaps in a frame.
        homeLevel = MotionLevel.Off; advance(100)
        pressRoot(androidx.compose.ui.input.key.Key.ButtonStart); advance(64)
        check(open != (graph.shared.settings.value != null)) { "Start did not toggle" }
        val nowOpen = graph.shared.settings.value != null
        check(nowOpen == (compose.onAllNodesWithText("My Thor").fetchSemanticsNodes().isNotEmpty())) { "Off: the page did not swap in 64 ms (open=$nowOpen)" }
    }
}
