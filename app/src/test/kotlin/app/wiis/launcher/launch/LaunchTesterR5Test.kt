package app.wiis.launcher.launch

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.settings.rows.buildReport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tester round 5: the depth state over the real frame plan, on both sides, both modes, every family. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchDepthPlanTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    @Test fun `over every planned frame the effects are drawn with the depth test off and every mesh with it on`() {
        val assets = LaunchAssets(app.assets)
        val plan = FramePlan()
        var gl = false
        val depth = DepthState { gl = it }
        val seen = HashMap<DrawKind, Int>()
        for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (side in LaunchSide.entries) for (dark in listOf(false, true)) {
            val seq = LaunchSequence()
            val run = seq.playing(testRun(1, mode = mode, family = family).let { it.copy(params = testParams(mode, family, single = false, dark = dark)) })
            // The previous frame was cut short with the test on (the device bug).
            gl = true
            for (t in 0..2200 step 20) {
                LaunchFrame.plan(run, side, t.toDouble(), assets, plan)
                depth.reset()
                assertFalse("start of frame $mode $family $side t=$t", gl)
                for (i in 0 until plan.count) {
                    val kind = plan.calls[i].kind
                    val mesh = kind == DrawKind.Slot || kind == DrawKind.Card || kind == DrawKind.Cart
                    depth.want(mesh)
                    assertEquals("$mode $family $side t=$t $kind", mesh, gl)
                    seen[kind] = (seen[kind] ?: 0) + 1
                }
                depth.reset()
                assertFalse("end of frame", gl)
            }
        }
        assertEquals("every kind of call was planned: $seen", DrawKind.entries.toSet(), seen.keys)
    }
}

/** Tester round 5: the views across a fast relaunch, the pre-roll drop, a cancel and a pause in mid-run; and the Report's GL block. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class LaunchViewRelaunchTest {
    @get:Rule val compose = createComposeRule()
    private var root: View? = null
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe
    private val seq get() = app.graph.shared.launch

    @Before fun setUp() { seq.end(); app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {}; LaunchGlReport.reset() }
    @After fun tearDown() { seq.end(); app.graph.launchEglProbe = realProbe; LaunchGlReport.reset() }

    private fun views(): List<LaunchGlView> {
        val out = ArrayList<LaunchGlView>()
        fun walk(v: View) { if (v is LaunchGlView) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        root?.let { walk(it.rootView) }
        return out
    }

    private fun show() {
        compose.setContent {
            root = androidx.compose.ui.platform.LocalView.current
            CompositionLocalProvider(LocalLaunchGraph provides app.graph) { Box(Modifier.fillMaxSize()) { LaunchStage(LaunchSide.Top); LaunchStage(LaunchSide.Bottom) } }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun pass(ms: Long) { compose.mainClock.advanceTimeBy(ms); compose.waitForIdle() }
    private fun frame() { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle(); compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    private fun assertUp(why: String, swallowing: Boolean) {
        assertEquals(2, views().size)
        views().forEach { assertTrue("$why: ${it.side} in the window", it.isInWindow); assertEquals("$why: ${it.side} swallows", swallowing, it.isSwallowingTouches) }
    }
    private fun assertGone(why: String) = views().forEach { assertEquals("$why: ${it.side}", View.GONE, it.visibility); assertFalse(it.isSwallowingTouches) }

    @Test fun `a relaunch while the views are about to hide keeps them up, past the old park time`() {
        show()
        for (gap in listOf(0L, 16L, 48L, 72L)) {
            assertTrue(seq.begin(testRun(10 + gap))); frame()
            seq.end(); frame()
            if (gap > 0) pass(gap)
            assertUp("parking, $gap ms after the end", swallowing = false)
            assertTrue(seq.begin(testRun(500 + gap))); frame()
            pass(600)
            assertUp("relaunched $gap ms after the end", swallowing = true)
            seq.end(); frame(); pass(400)
            assertGone("after the relaunch ended ($gap)")
        }
    }

    @Test fun `twenty quick run and end pairs finish hidden`() {
        show()
        repeat(20) { i -> assertTrue(seq.begin(testRun(100L + i))); compose.mainClock.advanceTimeByFrame(); seq.end(); compose.mainClock.advanceTimeByFrame() }
        frame(); pass(500)
        assertGone("after 20 pairs")
        assertFalse(LaunchGlReport.lines().contains("GL view now: visible"))
    }

    @Test fun `a run dropped in the pre-roll, and a cancel played back to the end, hide the views`() {
        show()
        assertTrue(seq.begin(testRun(1))); frame(); assertUp("pre-roll", true)
        assertTrue(seq.drop(1)); frame(); pass(400); assertGone("drop")
        assertTrue(seq.begin(testRun(2))); seq.frameDrawn(LaunchSide.Top, 2, 0.0); frame()
        assertTrue(seq.cancel(100.0, TOKENS.reverseSpeed.toDouble())); frame(); assertUp("reversing after B", true)
        seq.end(2); frame(); pass(400); assertGone("cancel")
    }

    @Test fun `a window pause and resume in the middle of a run keeps the views up`() {
        show()
        assertTrue(seq.begin(testRun(1))); frame()
        views().forEach { it.onPause(); it.onResume() }
        frame(); pass(300); assertUp("resumed mid-run", true)
    }

    @Test fun `the Report names the GL view per window as it goes and comes`() {
        show()
        frame(); pass(400)
        assertEquals(2, Regex("GL view now: hidden").findAll(LaunchGlReport.lines()).count())
        assertTrue(seq.begin(testRun(1))); frame()
        assertEquals(2, Regex("GL view now: visible").findAll(LaunchGlReport.lines()).count())
        seq.end(); frame(); pass(400)
        assertEquals(2, Regex("GL view now: hidden").findAll(LaunchGlReport.lines()).count())
    }

    @Test fun `the Report's GL block carries each side's facts and notes, bounded, and a new run starts the notes again`() {
        LaunchGlReport.fact(LaunchSide.Top, "surface", "1920x1080 px")
        LaunchGlReport.fact(LaunchSide.Top, "rect", "x".repeat(500))
        LaunchGlReport.drawing(LaunchSide.Top, LaunchPhase.Preroll, 1234)
        LaunchGlReport.fact(LaunchSide.Bottom, "stop", "the run ended")
        repeat(20) { LaunchGlReport.note(LaunchSide.Top, "note $it " + "y".repeat(300)) }
        LaunchGlReport.probeMs = 7
        val text = LaunchGlReport.lines()
        assertTrue(text, "Top window: surface 1920x1080 px" in text && "stopped: the run ended" in text && "last phase Preroll at 1234 ms;" in text && "EGL probe on the main thread: 7 ms" in text)
        assertEquals("at most 8 notes", 8, Regex("note \\d").findAll(text).count())
        assertTrue("every line is bounded", text.lines().all { it.length < 260 })
        LaunchGlReport.newRun(LaunchSide.Top)
        assertFalse("note 0" in LaunchGlReport.lines())
        LaunchGlReport.reset()
        val blank = LaunchGlReport.lines()
        assertTrue(blank, "GL renderer: -" in blank && "draw check (occlusion query): not tried" in blank && "top 0, bottom 0" in blank && "GL view now: not composed" in blank && "last phase -;" in blank)
    }

    @Test fun `Settings Report holds the launch lines and the GL block, with no game name or path`() {
        show()
        assertTrue(seq.begin(LaunchRun(
            id = 1, gameKey = "content://secret/path.gba", title = "Very Secret Game", params = testParams(single = true), systemColor = 0xFFE60012.toInt(),
            cardRadiusDp = 18f, card = null, art = null, picturesReady = true, startedAtMs = 0.0, needsBottom = false,
        ))); frame()
        seq.end(); frame(); pass(400)
        val report = buildReport(app, app.graph)
        for (want in listOf("Launch animation: On", "Launch renderer:", "GL renderer:", "GL version:", "EGL config:", "Shaders:", "Last renderer error:", "draw check (occlusion query):", "Top window:", "Bottom window:", "GL view now: hidden", "Frames in the last run:")) {
            assertTrue("$want missing:\n$report", want in report)
        }
        assertFalse(report, "Very Secret Game" in report || "secret/path" in report)
    }
}
