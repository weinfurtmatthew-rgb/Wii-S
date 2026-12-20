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
 * Launch round 2, fix round 3, on the real view model: a launch is "busy" while a sequence runs or its start is unreported, and a second A or the
 * emulator picker then does nothing (it never launches the plain way). The window's `startActivity` is held so the start is still unreported at 4 s.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchR3FixesHomeTest {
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

    private fun pmSetUp() {
        graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true)
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
    }

    @Test fun `a second A, a third and the picker all do nothing while the first start is unreported`() {
        pmSetUp()
        val v = vm()
        v.launchGame(game(1))
        advance(4_800)
        assertEquals(1, calls.get())
        for (n in 2..4) { v.launchGame(game(n)); advance(300) }
        v.openPicker(game(5))
        advance(200)
        assertEquals("nobody started a second time", 1, calls.get())
        assertEquals("the picker did not open", null, v.state.value.picker)
    }

    @Test fun `once the start is reported the next launch begins`() {
        pmSetUp()
        val v = vm()
        v.launchGame(game(1))
        advance(4_800)
        gate.countDown()
        advance(300); settleIo(); advance(300)
        advance(4_000)
        v.launchGame(game(2))
        advance(2_500); settleIo(); advance(300)
        assertEquals("the second launch ran", 2, calls.get())
    }
}
