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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Tester round 5: the plain path's watchdog through the view model (a hung start holds new launches for 15 s, then lets one go). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchPlainWatchdogHomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private lateinit var saved: () -> Double
    private val calls = AtomicInteger()
    private val gate = CountDownLatch(1)
    private val uncaught = Collections.synchronizedList(ArrayList<Throwable>())
    private var oldHandler: Thread.UncaughtExceptionHandler? = null

    private fun game(n: Int) = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FGame$n.gba",
        "com.android.externalstorage.documents", "primary:roms/gba/Game$n.gba", "Game $n", "Game$n.gba", "gba", 1,
    )

    @Before fun setUp() {
        oldHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.artLibretro = false
        graph.launchPictures.clear()
        // The FIRST startActivity waits on the gate; later ones return at once. Every call is counted.
        val slow = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent, options: Bundle?) { if (calls.incrementAndGet() == 1) gate.await(25, TimeUnit.SECONDS) }
        }
        val f = AppGraph::class.java.getDeclaredField("launcher\$delegate").also { it.isAccessible = true }
        f.set(graph, lazyOf(EmulatorLauncher(slow, graph.registry)))
    }

    @After fun tearDown() {
        gate.countDown()
        Thread.setDefaultUncaughtExceptionHandler(oldHandler)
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

    private fun emulators() {
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
    }

    private fun animated() { graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true); emulators() }

    private fun plainHung(): HomeViewModel {
        graph.setLaunchAnimation("off"); emulators()
        val v = vm()
        v.launchGame(game(1))
        advance(300); settleIo()
        assertEquals("the first start is in progress", 1, calls.get())
        return v
    }

    @Test fun `a hung plain start still refuses at 14 s and is freed after 15 s`() {
        val v = plainHung()
        advance(13_500)
        v.launchGame(game(2)); advance(300); settleIo()
        assertEquals("refused before the watchdog", 1, calls.get())
        advance(1_500)
        v.launchGame(game(2)); advance(500); settleIo(); advance(300)
        assertEquals("freed after 15 s", 2, calls.get())
        assertEquals("Game 2", graph.shared.session.value?.game?.title)
        gate.countDown(); advance(300); settleIo(); advance(300)
        assertEquals("the late first report changes nothing", "Game 2", graph.shared.session.value?.game?.title)
    }

    @Test fun `once the plain start is reported the next A is taken at once`() {
        val v = plainHung()
        gate.countDown(); advance(300); settleIo(); advance(300)
        v.onReturnedHome(); advance(100)
        v.launchGame(game(2)); advance(300); settleIo(); advance(300)
        assertEquals(2, calls.get())
    }

    @After fun on() { graph.setLaunchAnimation("on") }
}
