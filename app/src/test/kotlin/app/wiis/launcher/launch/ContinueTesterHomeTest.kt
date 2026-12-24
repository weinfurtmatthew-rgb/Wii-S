package app.wiis.launcher.launch

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.settings.rows.buildReport
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Continue playing, acceptance checks 8, 9, 12, 13 and 18, through the view model and the report. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class ContinueTesterHomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private lateinit var saved: () -> Double

    private fun game(system: String, name: String = "Zebra Quest", ext: String = graph.registry.system(system)!!.extensions.first()) = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2F$system%2F$name.$ext",
        "com.android.externalstorage.documents", "primary:roms/$system/$name.$ext", name, "$name.$ext", system, 1,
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
        v.viewModelScope.launch { v.events.collect { } }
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

    private fun finish(): List<Intent> {
        val sent = ArrayList<Intent>()
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            advance(100); Thread.sleep(5)
            sent += started()
            if (sent.isNotEmpty() && graph.shared.launch.current == null) break
        }
        repeat(50) { Thread.sleep(5); advance(100) }
        return sent + started()
    }

    @Test fun `B during the launch animation writes no record`() {
        val v = vm()
        v.launchGame(game("gc"))
        assertNotNull(graph.shared.launch.current)
        var tries = 0
        while (graph.shared.launch.current?.phase != LaunchPhase.Playing && tries++ < 400) { advance(8); Thread.sleep(2) }
        assertTrue("B turns it back", v.cancelLaunch())
        repeat(80) { Thread.sleep(5); advance(100) }
        assertEquals(emptyList<Intent>(), started())
        assertTrue(graph.openGames.open.value.isEmpty())
        assertTrue(v.state.value.openGames.isEmpty())
    }

    @Test fun `the bottom button and A at the same moment give one start`() {
        val v = vm()
        val g = game("gba")
        v.launchGame(g)
        finish()
        v.onReturnedHome()
        graph.shared.requestLaunch(g)
        v.launchGame(g)
        assertEquals(1, finish().size)
    }

    @Test fun `going back into a DS game starts a new session that keeps both screens for the emulator`() {
        val v = vm()
        val g = game("nds")
        v.launchGame(g)
        finish()
        assertTrue(graph.shared.endSession() != null)
        v.onReturnedHome()
        v.launchGame(g)
        assertNull(graph.shared.launch.current)
        assertEquals(1, finish().size)
        val session = graph.shared.endSession()!!
        assertEquals(g, session.game)
        assertTrue(session.usesBothScreens)
    }

    @Test fun `Start over uses the emulator the game is open in, not the default`() {
        val v = vm()
        val g = game("psx")
        val other = graph.registry.system("psx")!!.emulators[1]
        v.launchGame(g, other)
        val first = finish().single()
        v.onReturnedHome()
        v.startOver(g)
        val again = finish().single()
        assertEquals(first.component, again.component)
        val clear = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        assertEquals(clear, again.flags and clear)
    }

    @Test fun `an open GameNative game is listed without Start over`() {
        val v = vm()
        val rom = java.io.File(app.cacheDir, "Zebra.steam").apply { writeText("440\n") }
        val choice = graph.registry.systems.flatMap { s -> s.emulators.map { s.id to it } }.first { it.second.emulator == "gamenative" }
        val g = game(choice.first, ext = "steam").copy(uri = android.net.Uri.fromFile(rom).toString())
        v.launchGame(g, choice.second)
        finish()
        assertEquals(mapOf(g.stableKey to false), v.state.value.openGames)
    }

    @Test fun `Settings' report has the resume lines and nothing about the open game`() {
        val v = vm()
        v.launchGame(game("gba"))
        finish()
        val report = buildReport(app, graph)
        assertTrue(report, "resume intent, game remembered: yes" in report)
        assertTrue(report, "Don't keep activities: off" in report)
        assertFalse(report, "Zebra" in report)
    }
}
