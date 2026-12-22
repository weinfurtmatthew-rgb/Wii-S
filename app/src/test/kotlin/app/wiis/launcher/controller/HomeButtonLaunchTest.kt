package app.wiis.launcher.controller

import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.launch.LaunchPhase
import app.wiis.launcher.launch.LaunchSide
import app.wiis.launcher.launch.LaunchTime
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Tester round 1: coming Home (as the controller Home button does) during and after a launch animation. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HomeButtonLaunchTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph get() = app.graph
    private lateinit var saved: () -> Double
    private var vm: HomeViewModel? = null

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.shared.endSession()
        graph.artLibretro = false
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
        graph.setLaunchAnimation("on")
        graph.shared.setStage(LaunchSide.Top, true)
    }

    @After fun tearDown() {
        LaunchTime.source = saved
        graph.shared.launch.end()
        graph.shared.setStage(LaunchSide.Top, false)
        vm?.viewModelScope?.cancel()
    }

    private val game = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FHB.gba",
        "com.android.externalstorage.documents", "primary:roms/gba/HB.gba", "HB", "HB.gba", "gba", 1,
    )

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8))
            Thread.sleep(1)
            left -= 8
            graph.shared.launch.current?.let { if (it.phase == LaunchPhase.Preroll && it.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, it.id, LaunchTime.now()) }
        }
    }

    private fun model() = HomeViewModel(graph).also { v ->
        vm = v
        v.viewModelScope.launch { v.state.collect { } }
        advance(50)
    }

    @Test fun comingHomeBeforeTheClickLaunchesAndRecordsNothing() {
        val v = model()
        val before = graph.playtime.totalMillis(game.stableKey)
        v.launchGame(game)
        advance(50)
        assertNotNull(graph.shared.launch.current)
        v.onReturnedHome()
        advance(6_000)
        assertNull(graph.shared.session.value)
        assertEquals(before, graph.playtime.totalMillis(game.stableKey))
    }

    @Test fun comingHomeAfterTheStartRecordsOnce() {
        val v = model()
        v.launchGame(game)
        var waited = 0
        while (graph.shared.session.value == null && waited < 20_000) { advance(100); waited += 100 }
        assertNotNull("the game never started", graph.shared.session.value)
        val before = graph.playtime.totalMillis(game.stableKey)
        Thread.sleep(30)
        v.onReturnedHome()
        val after = graph.playtime.totalMillis(game.stableKey)
        v.onReturnedHome()
        advance(1_000)
        assertNull(graph.shared.session.value)
        assertEquals(after, graph.playtime.totalMillis(game.stableKey))
        org.junit.Assert.assertTrue("$before $after", after > before)
    }
}
