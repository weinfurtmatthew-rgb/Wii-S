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

/**
 * Breaker, launch round 2, fourth pass (e7fd800), on the real view model. Every test says what SHOULD hold. The window's `startActivity` is held (as a busy
 * system_server would) so the emulator's start is unreported for as long as the test wants.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerLaunchR4HomeTest {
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

    /**
     * BREAK W1 (Medium). A start that is unreported for 15 s stops counting as in flight, so the user launches game 2; game 2's emulator opens and Home records its Session.
     * When game 1's start finally comes back, its late report is handled as if it were current: `onLaunchResult` ends game 2's Session (booking it as a few seconds) and
     * starts a Session for game 1. Home now believes game 1 is the one running, so when the user comes back from game 2 the play time, "Recently played" and the focus
     * all go to game 1. Repeat: A on game 1 while the system is slow to start the emulator (over 15 s), A on game 2 after the watchdog, then game 1's start returns.
     * Should: a report of a start that timed out never replaces the Session of a newer launch (it is dropped, or only logged).
     */
    @Test fun `a late report of a timed-out start does not replace the Session of the newer launch`() {
        animated()
        val v = vm()
        v.launchGame(game(1))
        advance(4_800)
        assertEquals("game 1 asked the system to start it", 1, calls.get())
        advance(14_000)   // the 15 s watchdog (from the click, a second or two after A) has fired
        v.launchGame(game(2))
        advance(2_800); settleIo(); advance(300)
        assertEquals("game 2 started once the watchdog freed the card", 2, calls.get())
        assertEquals("game 2 is the running session", "Game 2", graph.shared.session.value?.game?.title)
        gate.countDown()          // game 1's start finally returns
        advance(300); settleIo(); advance(300)
        assertEquals("game 1's late report must not replace game 2's session", "Game 2", graph.shared.session.value?.game?.title)
    }

    /** Control: the late report of a start that timed out is not a second start (no emulator is asked twice for game 1). */
    @Test fun `control - a late report asks no emulator to start again`() {
        animated()
        val v = vm()
        v.launchGame(game(1))
        advance(4_800)
        advance(11_000)
        gate.countDown()
        advance(300); settleIo(); advance(300)
        assertEquals(1, calls.get())
        assertEquals("Game 1", graph.shared.session.value?.game?.title)
    }

    /**
     * BREAK W2 (Medium). `busy` guards only the animated path. A launch that goes the plain way (Launch animation Off, "remove animations", no renderer, or a first frame that
     * never came) is guarded by `launching`, which the 4 s feedback timer clears whether or not the emulator's start has been reported. A start that takes over 4 s (a busy
     * system, a slow SD card for the first line of the ROM) is then started again by the next A: two emulator launches. Repeat: Settings > Launch animation > Off, A on a game while
     * the system is slow, A again after 4 s.
     * Should: the same rule as the animated path: a launch whose start is unreported (up to the watchdog) refuses the next one.
     */
    @Test fun `with the animation Off a second A after 4 s does not start the emulator again while the first start is unreported`() {
        graph.setLaunchAnimation("off"); emulators()
        val v = vm()
        v.launchGame(game(1))
        advance(300); settleIo()
        assertEquals("the first start is in progress", 1, calls.get())
        advance(4_500)
        v.launchGame(game(1))
        advance(300); settleIo(); advance(300)
        assertEquals("the second A started the emulator again", 1, calls.get())
    }

    /**
     * BREAK W3 (Medium). `awaitBlocking` only catches `Exception`. The Play button's art read used to be `runCatching` (catches everything, so a decode that runs out of memory
     * gave the stand-in card); now an OutOfMemoryError from the read escapes `pictures()`, is thrown from the director's picture job, and reaches the thread's uncaught
     * handler: the app crashes on pressing Play for a game with a large or odd art file.
     * Repeat: bottom screen Play on a game whose art decode throws OutOfMemoryError (here the art cache read throws it).
     * Should: the launch carries on with the stand-in card and nothing is uncaught.
     */
    @Test fun `an out-of-memory art read on the Play button is not an uncaught crash`() {
        animated()
        // `art.load` migrates old art files first: make that step fail the way a decode that cannot get memory does (the rename map throws when it is walked).
        val art = graph.art
        val boom = object : AbstractMap<String, String>() { override val entries: Set<Map.Entry<String, String>> get() = throw OutOfMemoryError("test") }
        val m = Class.forName("app.wiis.emulator.art.ArtRepository\$Migration").getDeclaredConstructor(Map::class.java).also { it.isAccessible = true }.newInstance(boom)
        art.javaClass.getDeclaredField("migration").also { it.isAccessible = true }.set(art, m)
        graph.artEnabled = true
        val v = vm()
        v.launchGame(game(1), fromPlay = true)
        advance(1_000); settleIo(); advance(500); settleIo()
        assertTrue("uncaught: $uncaught", uncaught.isEmpty())
    }
}
