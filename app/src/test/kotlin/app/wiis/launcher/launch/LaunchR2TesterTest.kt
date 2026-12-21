package app.wiis.launcher.launch

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiEvent
import app.wiis.emulator.EmulatorDef
import app.wiis.emulator.EmulatorLauncher
import app.wiis.emulator.Game
import app.wiis.emulator.IntentSpec
import app.wiis.emulator.LaunchSpec
import app.wiis.emulator.LaunchResult
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean

/** Tester round 2 of the launch sequence: what the fix round's own tests left open (a hung preflight's message, an interruptible preflight). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchR2TesterTest {
    private val def = EmulatorDef("e", "Emu", emptyList(), LaunchSpec())

    private class Ops(val hang: Boolean) : LaunchOps {
        val refused = ArrayList<LaunchResult>()
        var finished = 0
        override suspend fun prepare(): EmulatorLauncher.Prepared { if (hang) awaitCancellation(); throw IllegalStateException() }
        override suspend fun start(ready: EmulatorLauncher.Ready): LaunchResult = throw IllegalStateException()
        override fun cue(event: UiEvent) {}
        override fun started(result: LaunchResult.Launched) {}
        override fun refused(result: LaunchResult) { refused += result }
        override fun fallback() {}
        override fun finished() { finished++ }
        override suspend fun pictures(): LaunchPictures.Picture? = null
    }

    /** Plan: a preflight that never comes back ends the run the way a refusal does, with the plain message, once (not just a silent release). */
    @Test fun `a preflight that never returns ends with one refusal and the plain message`() = runTest {
        val seq = LaunchSequence()
        val now = { testScheduler.currentTime.toDouble() }
        val vmScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val dir = LaunchDirector(vmScope, seq, StandardTestDispatcher(testScheduler), now)
        val ops = Ops(hang = true)
        dir.begin(testRun(1, startedAt = now()), ops, LaunchDirector::singleWorld)
        vmScope.launch { kotlinx.coroutines.delay(16); seq.frameDrawn(LaunchSide.Top, 1, now()) }
        advanceTimeBy(10_000); runCurrent()
        val left = seq.current
        vmScope.cancel()
        assertNull(left)
        assertEquals(1, ops.refused.size)
        assertEquals("Couldn't get it ready", (ops.refused.single() as LaunchResult.Failed).reason)
        assertEquals(1, ops.finished)
    }

    class Stalled : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            entered.set(true)
            try { Thread.sleep(60_000) } catch (e: InterruptedException) { interrupted.set(true) }
            throw java.io.FileNotFoundException("stalled")
        }
        companion object { val entered = AtomicBoolean(); val interrupted = AtomicBoolean() }
    }

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private var saved: () -> Double = { 0.0 }
    private val vms = ArrayList<HomeViewModel>()

    @Before fun setUp() { saved = LaunchTime.source; LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }; app.graph.shared.launch.end() }
    @After fun tearDown() {
        LaunchTime.source = saved
        app.graph.shared.launch.end(); app.graph.shared.setStage(LaunchSide.Top, false); app.graph.launchPictures.clear()
        vms.forEach { it.viewModelScope.cancel() }
    }

    /**
     * Plan (preflight never holds the screen): the ROM's first line is read through a provider that stalls. When the run lets go (4 s from A)
     * the stalled read is interrupted, not left holding an IO thread. (A game of GameNative reads the first line: {rom.contents}.)
     */
    @Test fun `a stalled read of the ROM is interrupted when the run lets go`() {
        Stalled.entered.set(false); Stalled.interrupted.set(false)
        val authority = "tester.r2.stalled"
        Robolectric.buildContentProvider(Stalled::class.java).create(authority)
        val graph = app.graph
        graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true)
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
        val v = HomeViewModel(graph).also { vms += it; it.viewModelScope.launch { it.state.collect { } } }
        val game = Game("content://$authority/doc/Game.steam", authority, "Game.steam", "Game", "Game.steam", "steam", 1)
        v.launchGame(game)
        // Wait in real time until the preflight is inside the stalled read, then advance the clock past the limit (on a loaded machine the thread starts late).
        val started = System.currentTimeMillis() + 10_000
        while (!Stalled.entered.get() && System.currentTimeMillis() < started) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8)); Thread.sleep(5) }
        assertTrue("the preflight reached the stalled provider", Stalled.entered.get())
        var left = 5_200L
        while (left > 0) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8)); left -= 8
            graph.shared.launch.current?.let { r -> if (r.phase == LaunchPhase.Preroll && r.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, r.id, LaunchTime.now()) }
        }
        val end = System.currentTimeMillis() + 5_000
        while (!Stalled.interrupted.get() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue("the preflight reached the stalled provider", Stalled.entered.get())
        assertTrue("the stalled read was interrupted when the run let go", Stalled.interrupted.get())
        assertNull(graph.shared.launch.current)
    }

    /** Item 9: the picker (Y) is also refused while the overlay is still up, after the card's own dimming has gone (4 s from A). */
    @Test fun `the emulator picker does not open while the overlay is still up`() {
        val graph = app.graph
        graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true)
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
        val v = HomeViewModel(graph).also { vms += it; it.viewModelScope.launch { it.state.collect { } } }
        val ext = graph.registry.system("gba")?.extensions?.firstOrNull() ?: "bin"
        val g = Game("content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FGame1.$ext",
            "com.android.externalstorage.documents", "primary:roms/gba/Game1.$ext", "Game 1", "Game1.$ext", "gba", 1)
        v.launchGame(g)
        var left = 4_200L
        while (left > 0) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8)); left -= 8
            graph.shared.launch.current?.let { r -> if (r.phase == LaunchPhase.Preroll && r.picturesReady) graph.shared.launch.frameDrawn(LaunchSide.Top, r.id, LaunchTime.now()) }
        }
        assertTrue("the overlay is still up", graph.shared.launch.current != null)
        v.openPicker(g)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull("the picker opened under the overlay", v.state.value.picker)
    }
}
