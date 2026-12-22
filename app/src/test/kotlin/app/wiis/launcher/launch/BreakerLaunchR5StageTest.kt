package app.wiis.launcher.launch

import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.Lifecycle
import app.wiis.emulator.Game
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.companion.CompanionPresentation
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * BREAKER launch R2 pass 5 (FAILING on b18bc05).
 *
 * The bottom screen is a Presentation whose lifecycle owner is HomeActivity. When the emulator takes the top screen, HomeActivity
 * is paused and stopped while a run is still up (the design: "Black holds until Home stops"). Lifecycle ON_STOP is dispatched
 * before Activity.onStop, so by the time onStop ends the run, the window's recomposer is paused and collectAsStateWithLifecycle no
 * longer collects: the stage never hears that the run is over and never hides its GL view. The Presentation is kept for the game
 * (usesBothScreens = false), so the bottom screen keeps a full-window, touch-swallowing 3D surface for the whole game.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerLaunchR5StageTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val realProbe = app.graph.launchEglProbe

    @Before fun setUp() {
        app.graph.shared.launch.end(); app.graph.shared.endSession()
        app.graph.setLaunchAnimation("on"); app.graph.launchEglProbe = {}
    }

    @After fun tearDown() { app.graph.shared.launch.end(); app.graph.shared.endSession(); app.graph.launchEglProbe = realProbe }

    /** Looper time and real time together: a LaunchedEffect's delay runs on a real-time thread, the frames on the looper. */
    private fun idle(ms: Long) { var left = ms; while (left > 0) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16)); Thread.sleep(4); left -= 16 } }

    private fun gl(root: View): List<LaunchGlView> {
        val out = ArrayList<LaunchGlView>()
        fun walk(v: View) { if (v is LaunchGlView) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(root)
        return out
    }

    private fun bottomView(): LaunchGlView {
        val window = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        assertTrue("the bottom screen is the presentation window", window is CompanionPresentation)
        assertTrue("and it is showing", window.isShowing)
        return gl(window.window!!.decorView).single()
    }

    private fun startRun() {
        val seq = app.graph.shared.launch
        assertTrue(seq.begin(testRun(seq.newId(), needsBottom = true, startedAt = LaunchTime.now())))
        val id = seq.current!!.id
        seq.frameDrawn(LaunchSide.Top, id, LaunchTime.now())
        seq.frameDrawn(LaunchSide.Bottom, id, LaunchTime.now())
        idle(200)
    }

    private fun session() {
        val g = Game("content://x/doc/a.gba", "x", "a.gba", "A", "a.gba", "gba", 1)
        app.graph.shared.startSession(Session(g, "Emu", false, System.currentTimeMillis()))
    }

    @Test fun `FAILING the bottom 3D view is hidden when the emulator stops Home during a run`() {
        org.robolectric.shadows.ShadowDisplayManager.addDisplay("w538dp-h468dp-land-xhdpi")
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            idle(3000)
            startRun()
            assertEquals("precondition: the bottom view is up during the run", View.VISIBLE, bottomView().visibility)
            // The click has happened, the game (one screen only) has started, and its window now covers Home on the top screen.
            session()
            s.moveToState(Lifecycle.State.CREATED) // ON_PAUSE, ON_STOP, onStop: HomeViewModel.onHomeStopped() ends the run.
            idle(3000)
            assertEquals("precondition: the run is over", null, app.graph.shared.launch.current)
            val v = bottomView()
            assertFalse("the bottom 3D view still swallows every touch on the Now Playing page, 3 s after the run ended", v.isSwallowingTouches)
            assertEquals("the bottom 3D view is still in the window (its last frame covers the Now Playing page for the whole game)", View.GONE, v.visibility)
        }
    }

    /** Control: the same run ended while Home is in front does hide the view. */
    @Test fun `control - the bottom view is hidden when the run ends while Home is resumed`() {
        org.robolectric.shadows.ShadowDisplayManager.addDisplay("w538dp-h468dp-land-xhdpi")
        ActivityScenario.launch(HomeActivity::class.java).use {
            idle(3000)
            startRun()
            session()
            app.graph.shared.launch.end()
            idle(3000)
            assertEquals(View.GONE, bottomView().visibility)
            assertFalse(bottomView().isSwallowingTouches)
        }
    }

    /**
     * BREAKER (FAILING): hiding the view destroys its surface, and surfaceDestroyed writes "the surface was destroyed" over the
     * real stop reason after every run, so Settings > Report never says why drawing stopped.
     */
    @Test fun `FAILING hiding the view after a run keeps the real stop reason in the Report`() {
        LaunchGlReport.reset()
        org.robolectric.shadows.ShadowDisplayManager.addDisplay("w538dp-h468dp-land-xhdpi")
        ActivityScenario.launch(HomeActivity::class.java).use {
            idle(3000)
            val v = bottomView()
            LaunchGlReport.fact(LaunchSide.Bottom, "stop", "the run ended (the overlay was cleared)")
            // What a device does when a SurfaceView goes GONE: the surface is destroyed (Robolectric makes no surfaces).
            v.surfaceDestroyed(v.holder)
            assertTrue(LaunchGlReport.lines(), "Bottom window" in LaunchGlReport.lines() && "stopped: the run ended" in LaunchGlReport.lines())
        }
    }
}
