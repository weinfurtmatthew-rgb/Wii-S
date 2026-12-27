package app.wiis.launcher.launch

import android.content.ComponentName
import android.content.Intent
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
import app.wiis.system.AppEntry
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Continue playing through the view model, with the 3D launch animation On. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ContinueHomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private val events = ArrayList<UiEvent>()
    private lateinit var saved: () -> Double
    private val retroarch = "com.retroarch.aarch64"

    private val game = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FGame.gba",
        "com.android.externalstorage.documents", "primary:roms/gba/Game.gba", "Game", "Game.gba", "gba", 1,
    )

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.artLibretro = false
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(ComponentName(t.`package`, t.activity))
        graph.setLaunchAnimation("on")
        graph.shared.setStage(LaunchSide.Top, true)
    }

    @After fun tearDown() {
        LaunchTime.source = saved
        graph.shared.launch.end()
        graph.shared.setStage(LaunchSide.Top, false)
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
            graph.shared.launch.current?.let { if (it.phase == LaunchPhase.Preroll && it.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, it.id, LaunchTime.now()) }
        }
    }

    private fun started() = generateSequence { shadowOf(app).nextStartedActivity }.toList()

    /** Runs a launch to its end and returns the intents it sent. */
    private fun finish(v: HomeViewModel): List<Intent> {
        val sent = ArrayList<Intent>()
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            advance(100); Thread.sleep(5)
            sent += started()
            if (sent.isNotEmpty() && graph.shared.launch.current == null) break
        }
        // The start runs on a real thread: give its report time to reach the main looper.
        repeat(50) { Thread.sleep(5); advance(100) }
        return sent + started()
    }

    @Test fun `a first start animates - going back in does not, and Start over does`() {
        val v = vm()
        v.launchGame(game)
        assertNotNull("animated", graph.shared.launch.current)
        assertEquals(1, finish(v).size)
        assertEquals(mapOf(game.stableKey to true), v.state.value.openGames)
        v.onReturnedHome()
        events.clear()

        v.launchGame(game)
        assertNull("straight back", graph.shared.launch.current)
        advance(8)
        assertEquals("the card's veil", game, v.state.value.launching)
        // A second A while starting does nothing.
        v.launchGame(game)
        val again = finish(v)
        assertEquals(1, again.size)
        assertEquals(0, again.single().flags and Intent.FLAG_ACTIVITY_CLEAR_TASK)
        assertTrue("the usual launch sound: $events", UiEvent.Launch in events)
        v.onReturnedHome()

        v.startOver(game)
        assertNotNull("animated again", graph.shared.launch.current)
        assertTrue(finish(v).single().flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
    }

    @Test fun `the bottom screen's Play goes straight back too`() {
        val v = vm()
        v.launchGame(game)
        finish(v)
        v.onReturnedHome()
        graph.shared.requestLaunch(game)
        advance(20)
        assertNull(graph.shared.launch.current)
        assertEquals(1, finish(v).size)
    }

    @Test fun `opening the emulator as an app, from either screen, is noted`() {
        val v = vm()
        v.launchGame(game)
        finish(v)
        val entry = AppEntry("RetroArch", ComponentName(retroarch, "Main"), android.os.Process.myUserHandle())
        // The top screen's dock and Apps, a shortcut tile, and the bottom screen's dock (which calls the graph).
        for (open in listOf({ v.launchApp(entry) }, { v.openShortcut("emu:$retroarch") }, { graph.openApp(entry); Unit })) {
            graph.openGames.save(graph.openGames.record(retroarch)!!.copy(openedAsApp = false))
            open()
            assertTrue(graph.openGames.record(retroarch)!!.openedAsApp)
        }
    }

    @Test fun `coming back to Home drops a game whose emulator was removed`() {
        val v = vm()
        v.launchGame(game)
        finish(v)
        val pm = shadowOf(app.packageManager)
        pm.removePackage(retroarch)
        v.onReturnedHome()
        advance(20)
        assertTrue(v.state.value.openGames.isEmpty())
    }
}
