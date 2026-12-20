package app.wiis.launcher.launch

import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Breaker, launch round 2, third pass (4585c69), on the real view model: the "one start in flight" fix (B3) as the user meets it.
 * The window's `startActivity` is held (a busy system) so the first start is still unreported when the overlay is released at 4 s.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerLaunchR3HomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private lateinit var saved: () -> Double
    private val calls = AtomicInteger()
    private val gate = CountDownLatch(1)

    private fun game(n: Int) = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FGame$n.gba",
        "com.android.externalstorage.documents", "primary:roms/gba/Game$n.gba", "Game $n", "Game$n.gba", "gba", 1,
    )

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.artLibretro = false
        graph.launchPictures.clear()
        // The first startActivity of the emulator waits on the gate (as a busy system_server would); later ones return at once. Every call is counted.
        val slow = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent, options: Bundle?) { if (calls.incrementAndGet() == 1) gate.await(25, TimeUnit.SECONDS) }
        }
        val f = AppGraph::class.java.getDeclaredField("launcher\$delegate").also { it.isAccessible = true }
        f.set(graph, lazyOf(EmulatorLauncher(slow, graph.registry)))
    }

    @After fun tearDown() {
        gate.countDown()
        LaunchTime.source = saved
        graph.shared.launch.end()
        graph.shared.setStage(LaunchSide.Top, false)
        graph.launchPictures.clear()
        viewModels.forEach { it.viewModelScope.cancel() }
        val f = AppGraph::class.java.getDeclaredField("launcher\$delegate").also { it.isAccessible = true }
        f.set(graph, lazy { EmulatorLauncher(app, graph.registry) })
    }

    private fun vm(): HomeViewModel = HomeViewModel(graph).also { v ->
        viewModels += v
        v.viewModelScope.launch { v.state.collect { } }
        advance(50)
    }

    /** Looper time in 8 ms steps, with a real pause now and then so the IO threads (prepare, start) get their turn. */
    private fun advance(ms: Long) {
        var left = ms; var n = 0
        while (left > 0) {
            val step = minOf(left, 8L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            left -= step
            graph.shared.launch.current?.let { r -> if (r.phase == LaunchPhase.Preroll && r.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, r.id, LaunchTime.now()) }
            if (++n % 6 == 0) Thread.sleep(2)
        }
    }

    /**
     * BREAK S1 (High). The fix for a second launch while a start is unreported (`startInFlight`) makes `LaunchDirector.begin` return false. `HomeViewModel.launchGame` reads
     * a false `begin` as "no animation for this one" (`if (!startSequence(...)) launchPlain(...)`), so the refused launch is run the plain way at once: the emulator is
     * started a SECOND time, which is exactly what the flag was to prevent. (The card guard `launching` and `director.active` are both clear after the release at 4 s.)
     * Repeat: A on a game while the system is slow to open the emulator (the start has not returned after 4 s); A on a game again.
     * Should: the second A does nothing (or waits); the emulator is started once.
     */
    @Test fun `a second A while the first start is still unreported does not start the emulator again`() {
        graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true)
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
        val v = vm()
        v.launchGame(game(1))
        advance(4_800)
        assertEquals("the first start is held and unreported", 1, calls.get())
        assertEquals("the overlay is gone (released at 4 s)", null, graph.shared.launch.current)
        v.launchGame(game(2))
        advance(600); Thread.sleep(150); advance(100)
        assertEquals("the emulator was started a second time while the first start was unreported", 1, calls.get())
    }
}
