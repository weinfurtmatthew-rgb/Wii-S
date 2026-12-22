package app.wiis.launcher.launch

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.TileRect
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * BREAKER launch R2 pass 9 (the FAILING test fails on 2e16633; the control passes).
 *
 * Turning Launch animation Off and On again forgets a failed renderer ("the next On looks again"), but the verdict count now lives in the
 * process's LaunchSequence and is not forgotten with it. The first verdict after Off and On is counted as the second or third in a row, so the
 * animation goes straight off again, without the one plain launch the first verdict is meant to get. (Before fix round 9 the count lived in the
 * renderer, which Off removes.)
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [SoftGles20::class, SoftGles30::class])
class BreakerLaunchR9Test {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph get() = app.graph
    private val assets by lazy { LaunchAssets(app.assets) }
    private var now = 0.0

    @Before fun setUp() { SoftGles20.reset(); SoftGles30.lag = 0; LaunchGlReport.reset(); graph.shared.launch.end() }

    /** A top window's renderer as LaunchStage makes it: the process's sequence, reporting to the graph. */
    private fun renderer(): LaunchRenderer {
        SoftGles20.reset() // a new context numbers its programs from 1
        return LaunchRenderer(LaunchSide.Top, assets, graph.shared.launch, { now }, graph::reportLaunchRenderer).also {
            it.onSurfaceCreated(null, null); it.onSurfaceChanged(null, 1920, 1080)
        }
    }

    /** One launch on a driver that draws neither card nor cartridge; returns the status the graph is left with. */
    private fun brokenLaunch(r: LaunchRenderer): LaunchRendererStatus {
        SoftGles20.rejectCard = true; SoftGles20.rejectCart = true
        val seq = graph.shared.launch
        val run = LaunchRun(
            id = seq.newId(), gameKey = "g", title = "Game", params = testParams(LaunchMode.On, LaunchFamily.Cart, single = true, tile = TileRect(100.0, 120.0, 196.0, 196.0)),
            systemColor = 0xFFE60012.toInt(), cardRadiusDp = 18f, card = null, art = null, startedAtMs = now, needsBottom = false,
        )
        assertTrue(seq.begin(run))
        val start = now
        while (now - start < run.marks.total) {
            r.onDrawFrame(null)
            val s = graph.shared.launchRenderer.value
            if (s is LaunchRendererStatus.Rejected || s is LaunchRendererStatus.Unavailable) break
            now += 1000.0 / 120
        }
        seq.end()
        r.onDrawFrame(null)
        return graph.shared.launchRenderer.value
    }

    private fun offAndOn() {
        graph.setLaunchAnimation("off")
        graph.setLaunchAnimation("on")
        assertTrue(graph.shared.launchRenderer.value is LaunchRendererStatus.Unknown)
    }

    @Test fun `control - the first verdict of a process keeps the renderer, the second switches it off`() {
        val r = renderer()
        val first = brokenLaunch(r)
        assertTrue("$first", first is LaunchRendererStatus.Rejected)
        val second = brokenLaunch(r)
        assertTrue("$second", second is LaunchRendererStatus.Unavailable)
    }

    @Test fun `FAILING - after Off and On the first verdict is a first one again`() {
        val r = renderer()
        brokenLaunch(r)
        assertTrue(brokenLaunch(r) is LaunchRendererStatus.Unavailable)
        offAndOn()
        val after = brokenLaunch(renderer())
        assertTrue("the first launch after Off and On: $after", after is LaunchRendererStatus.Rejected)
    }
}
