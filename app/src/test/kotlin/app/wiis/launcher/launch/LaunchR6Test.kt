package app.wiis.launcher.launch

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.launcher.WiisApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Fix round 6: the occlusion-query card check in every mode, and a parked frame that is cleared. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [BreakerShadowGles30::class, BreakerShadowGles30Queries::class])
class LaunchR6Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val reports = ArrayList<LaunchRendererStatus>()

    @Before fun setUp() { BreakerShadowGles30.reset(); LaunchGlReport.reset(); reports.clear() }

    private val unavailable get() = reports.any { it is LaunchRendererStatus.Unavailable || it is LaunchRendererStatus.Rejected }

    private fun play(run: LaunchRun, step: Double = 16.0): LaunchRenderer {
        var now = 0.0
        val seq = LaunchSequence()
        val r = LaunchRenderer(LaunchSide.Top, LaunchAssets(app.assets), seq, { now }, { reports += it })
        r.onSurfaceCreated(null, null)
        r.onSurfaceChanged(null, 1920, 1080)
        assertTrue(reports.toString(), reports.single() is LaunchRendererStatus.Ok)
        assertTrue(seq.begin(run))
        while (now < run.marks.total) { r.onDrawFrame(null); now += step }
        return r
    }

    @Test fun `Short mode - a card whose draws are rejected is found`() {
        BreakerShadowGles30.cardRejected = true
        play(testRun(1, LaunchMode.Short))
        assertTrue("card draws ${BreakerShadowGles30.cardDraws}, check: ${LaunchGlReport.lines()}", unavailable)
    }

    @Test fun `Short mode - a cartridge whose draws are rejected is found`() {
        BreakerShadowGles30.cartRejected = true
        play(testRun(1, LaunchMode.Short))
        assertTrue(LaunchGlReport.lines(), unavailable)
    }

    @Test fun `every mode - the depth bug (every mesh rejected) is found`() {
        for (mode in LaunchMode.entries) {
            setUp(); BreakerShadowGles30.cardRejected = true; BreakerShadowGles30.cartRejected = true
            play(testRun(1, mode))
            assertTrue("$mode: ${LaunchGlReport.lines()}", unavailable)
        }
    }

    @Test fun `every mode - a healthy launch keeps the renderer and the check says ok`() {
        for (mode in LaunchMode.entries) {
            setUp()
            play(testRun(1, mode))
            assertTrue("$mode", !unavailable)
            assertEquals("$mode", "ok", LaunchGlReport.drawCheck)
        }
    }

    @Test fun `the check reads no pixels, so a see-through picture cannot fail it`() {
        play(testRun(1, LaunchMode.On))
        assertEquals("no glReadPixels at all", 0, BreakerShadowGles30.reads)
        assertTrue(!unavailable)
    }

    @Test fun `a parked window with a run up still clears its frame`() {
        val seq = LaunchSequence()
        val clears = ArrayList<Pair<Int, Int>>()
        val r = LaunchRenderer(LaunchSide.Top, LaunchAssets(app.assets), seq, { 0.0 }, {}).also { it.clearer = { w, h -> clears += w to h }; it.sizeForTest(1, 1) }
        assertTrue(seq.begin(testRun(1)))
        r.onDrawFrame(null)
        assertEquals(1, clears.size)
    }

    @Test fun `a verdict takes one launch plain and keeps the renderer, a second in a row switches it off`() {
        BreakerShadowGles30.cardRejected = true
        play(testRun(1, LaunchMode.On))
        assertTrue("first verdict: only this launch", reports.last() is LaunchRendererStatus.Rejected)
        assertTrue(reports.none { it is LaunchRendererStatus.Unavailable })
    }

    @Test fun `a second verdict in a row switches the renderer off`() {
        BreakerShadowGles30.cardRejected = true
        var now = 0.0
        val seq = LaunchSequence()
        val r = LaunchRenderer(LaunchSide.Top, LaunchAssets(app.assets), seq, { now }, { reports += it })
        r.onSurfaceCreated(null, null); r.onSurfaceChanged(null, 1920, 1080)
        for (id in 1L..2L) {
            val run = testRun(id, LaunchMode.On)
            assertTrue(seq.begin(run))
            now = 0.0
            while (now < 600) { r.onDrawFrame(null); now += 16.0 }
            seq.end()
        }
        assertTrue(reports.toString(), reports.any { it is LaunchRendererStatus.Rejected })
        assertTrue(reports.toString(), reports.last() is LaunchRendererStatus.Unavailable)
    }
}
