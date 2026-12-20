package app.wiis.launcher.launch

import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiEvent
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Breaker, launch round 2 second pass (49d99e4), on the real view model, graph and looper (the scaffold of LaunchHomeTest, with a fake window that draws its first frame).
 * Each test says what SHOULD hold.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerLaunchR2bHomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private val events = ArrayList<UiEvent>()
    private lateinit var saved: () -> Double

    private fun game(system: String = "gba", n: Int = 1): Game {
        val ext = graph.registry.system(system)?.extensions?.firstOrNull() ?: "bin"
        return Game(
            "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2F$system%2FGame$n.$ext",
            "com.android.externalstorage.documents", "primary:roms/$system/Game$n.$ext", "Game $n", "Game$n.$ext", system, 1,
        )
    }

    private fun installEmulators() {
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
    }

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.artLibretro = false
        graph.launchPictures.clear()
    }

    @After fun tearDown() {
        LaunchTime.source = saved
        graph.shared.launch.end()
        graph.shared.setStage(LaunchSide.Top, false)
        graph.shared.setStage(LaunchSide.Bottom, false)
        graph.launchPictures.clear()
        viewModels.forEach { it.viewModelScope.cancel() }
    }

    private fun vm(): HomeViewModel = HomeViewModel(graph).also { v ->
        viewModels += v
        v.viewModelScope.launch { v.events.collect { events += it } }
        v.viewModelScope.launch { v.state.collect { } }
        advance(50)
    }

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, 8L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            left -= step
            graph.shared.launch.current?.let { r -> if (r.phase == LaunchPhase.Preroll && r.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, r.id, LaunchTime.now()) }
        }
    }

    private fun settleIo() { repeat(20) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() } }
    private fun on() { graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true); installEmulators() }

    private fun startedActivities(): Int { var n = 0; while (shadowOf(app).nextStartedActivity != null) n++; return n }

    /**
     * BREAK R1, as the user meets it (High). A on a game, B at once (the card turns back to its tile), and the renderer reports Unavailable while it flies back.
     * `rendererLost` sees a run that has not clicked and runs `fallback()`: the plain launch. The emulator opens although the user cancelled.
     * Repeat: press A, press B within 1.3 s; a GL error in either 3D window in that moment (the status is process-wide and sticky, so the same happens on every later launch too).
     * Should: nothing starts.
     */
    @Test fun `B then a dead renderer does not open the emulator`() {
        on()
        val v = vm()
        v.launchGame(game())
        advance(600) // the picture is waited for up to 350 ms; the card is then in flight
        assertTrue("B turns the sequence back", v.cancelLaunch())
        advance(40)
        assertEquals(LaunchPhase.Reversing, graph.shared.launch.current?.phase)
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("GlError"))
        advance(100); settleIo(); advance(100)
        assertEquals("the user cancelled with B, yet the emulator was started", 0, startedActivities())
    }

    /** Control: the renderer dying before any B or click still launches once the plain way. */
    @Test fun `control - a dead renderer before the click launches the plain way once`() {
        on()
        val v = vm()
        v.launchGame(game())
        advance(400)
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("GlError"))
        advance(100); settleIo(); advance(100)
        assertEquals(1, startedActivities())
    }
}
