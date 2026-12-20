package app.wiis.launcher.launch

import android.graphics.Bitmap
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Breaker round 2 (launch sequence R2) on the real view model, graph and looper (the scaffold of LaunchHomeTest, with a fake window that draws its first frame).
 * Each test says what SHOULD hold and fails at f6d348e.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class BreakerLaunchR2HomeTest {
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
     * BREAK 2, as the user meets it (Medium). The view model is cleared mid-run (its scope is cancelled: the activity is finished, not just stopped), the
     * driver dies with it, and the run, which lives in SharedState, stays. The next view model starts locked and nothing ever unlocks it.
     */
    @Test fun `a view model cleared mid-run does not leave the next one locked`() {
        on()
        val first = vm()
        first.launchGame(game())
        advance(300); settleIo(); advance(100)
        assertNotNull(graph.shared.launch.current)
        first.viewModelScope.cancel()
        val second = vm()
        advance(8_000); settleIo(); advance(100)
        assertNull("nobody drives this run", graph.shared.launch.current)
        assertFalse("every key is swallowed for ever", second.state.value.launchLocked)
    }

    /**
     * BREAK 7 (Low). The renderer reports Unavailable (any window, any frame: a short hex colour in the theme, a bottom-only GL error) while a sequence runs.
     * LaunchStage then drops every GL view (status is process-wide), so nothing draws the card, yet the tile stays hidden (alpha 0) and the keys stay locked
     * until the run ends: a hole where the tile was, and a dead pad, for up to 4 s.
     */
    @Test fun `when the renderer dies mid-run the tile comes back`() {
        on()
        val v = vm()
        v.launchGame(game())
        advance(400); settleIo(); advance(300)
        assertNotNull("the tile is hidden while the card flies", v.state.value.launchHidden)
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("StringIndexOutOfBoundsException"))
        advance(100)
        assertNull("nothing draws the card now; the tile must be visible", v.state.value.launchHidden)
    }

    /**
     * BREAK 6 (Low). `LaunchPictures.picture` (the focused tile's 512 px face and the art) is held by the process-wide graph after the animation is turned
     * Off. Plan check 45: nothing is held while Off.
     */
    @Test fun `turning the animation Off frees the kept pictures`() {
        graph.setLaunchAnimation("on")
        graph.launchPictures.put(LaunchPictures.Picture("k", Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888), Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)))
        graph.setLaunchAnimation("off")
        advance(100)
        assertNull("2 MB of bitmaps are kept while Off", graph.launchPictures.picture)
    }

    /** BREAK 6, second half: the sequence is over and the game is running; the pictures are still held. */
    @Test fun `the kept pictures are freed when the overlay is gone`() {
        on()
        val v = vm()
        graph.launchPictures.put(LaunchPictures.Picture(game().stableKey, Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888), null))
        v.launchGame(game())
        advance(6_000); settleIo(); advance(200)
        assertNull("the run is over", graph.shared.launch.current)
        assertNull("the card's picture is still held", graph.launchPictures.picture)
    }

    /**
     * BREAK 9 (Low, latent). `launchGame` guards on `launching`, which `launchClear` nulls after 4 s, but not on the director. In the last 300 ms of the
     * overlay (4.0 s to 4.3 s from A) a launch request (the bottom screen's Play button: its touches are swallowed by the bottom view today, so this
     * needs that view to be absent) takes the plain path and starts the emulator a second time. With a theme `holdMs` above 4000 the window is longer.
     */
    @Test fun `a launch request while the overlay is still up does not start the emulator again`() {
        on()
        val v = vm()
        val g = game()
        v.launchGame(g)
        advance(2_500); settleIo(); advance(100)
        val first = startedActivities()
        assertEquals("the click started the emulator once", 1, first)
        advance(1_600) // 4.2 s from A: launchClear has fired, the overlay is fading out
        assertNotNull("the overlay is still up", graph.shared.launch.current)
        v.launchGame(g)
        advance(300); settleIo(); advance(100)
        assertEquals("a second start while the first game is on its way in", 0, startedActivities())
    }
}
