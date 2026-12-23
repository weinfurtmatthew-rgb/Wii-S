package app.wiis.launcher.launch

import android.content.ComponentName
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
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

/** Tester round 8: a Rejected launch at any moment starts its game exactly once, and the next launch is animated and starts exactly once. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchR8HomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph get() = app.graph
    private var vm: HomeViewModel? = null
    private lateinit var saved: () -> Double

    private fun game(n: Int): Game {
        val ext = graph.registry.system("gba")!!.extensions.first()
        return Game(
            "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FGame$n.$ext",
            "com.android.externalstorage.documents", "primary:roms/gba/Game$n.$ext", "Game $n", "Game$n.$ext", "gba", 1,
        )
    }

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end(); graph.artLibretro = false
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(ComponentName(t.`package`, t.activity))
        graph.shared.setStage(LaunchSide.Top, true)
        vm = HomeViewModel(graph).also { v -> v.viewModelScope.launch { v.state.collect { } } }
        advance(50)
    }

    @After fun tearDown() {
        LaunchTime.source = saved; graph.shared.launch.end(); graph.shared.setStage(LaunchSide.Top, false); vm?.viewModelScope?.cancel()
    }

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, 8L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step)); left -= step
            graph.shared.launch.current?.let { if (it.phase == LaunchPhase.Preroll && it.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, it.id, LaunchTime.now()) }
        }
    }

    private fun settle(ms: Long) { repeat((ms / 200).toInt()) { settleIo(); advance(200) } }
    private fun starts(): Int { var n = 0; while (shadowOf(app).nextStartedActivity != null) n++; return n }

    private fun sweep(setting: String, moments: List<Long>) {
        graph.setLaunchAnimation(setting)
        val bad = ArrayList<String>()
        var n = 0
        for (at in moments) {
            // As a window reports it: every run's first frame says Ok, so the next verdict is a change.
            graph.shared.setLaunchRenderer(LaunchRendererStatus.Ok("3.2", 1))
            advance(16)
            starts()
            vm!!.launchGame(game(++n))
            var waited = 0L
            while (waited < at) { if (waited % 96 == 0L) settleIo(); advance(16); waited += 16 }
            val running = graph.shared.launch.current != null
            graph.shared.setLaunchRenderer(LaunchRendererStatus.Rejected("Card not on the screen", 1))
            settle(1600)
            val first = starts()
            vm!!.onReturnedHome(); advance(50)
            settle(200)
            if (first != 1) bad += "at $at (running $running): the rejected launch started its game $first times"
            graph.shared.setLaunchRenderer(LaunchRendererStatus.Ok("3.2", 1))
            vm!!.launchGame(game(++n)); advance(50)
            if (graph.shared.launch.current == null) bad += "at $at: the next launch is not animated"
            var t = 0
            while (graph.shared.launch.current?.seated != true && t < 6000) { if (t % 96 == 0) settleIo(); advance(16); t += 16 }
            settle(1600)
            val second = starts()
            if (second != 1) bad += "at $at: the next launch started its game $second times"
            vm!!.onReturnedHome(); advance(50); settle(200)
        }
        println("HOME $setting: ${moments.size} moments, bad ${bad.size}: $bad")
        assertEquals("$bad", 0, bad.size)
    }

    @Test fun `On - Rejected at any moment, then the next launch animates and each starts once`() = sweep("on", listOf(0L, 16, 48, 100, 200, 300, 400, 600, 800, 1000, 1200, 1300, 1340, 1400, 1600))
    @Test fun `Short - Rejected at any moment, then the next launch animates and each starts once`() = sweep("short", listOf(0L, 16, 48, 100, 200, 300, 400, 500, 600, 660, 700, 800, 1000))
}
