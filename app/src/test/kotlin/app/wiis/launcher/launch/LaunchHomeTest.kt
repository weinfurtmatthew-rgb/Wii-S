package app.wiis.launcher.launch

import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiEvent
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.theme.MotionLevel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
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

/**
 * The view model's launch, with the 3D sequence on and off (checks 10, 13, 14, 15, 18, 19, 20, 22, 23, 24, 25, 26). The clock is Robolectric's, so
 * the looper moves time for the view model's director and the test alike. A fake window plays the part of the GL view.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchHomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph: AppGraph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private val events = ArrayList<UiEvent>()
    private lateinit var saved: () -> Double
    private var windowDraws = false

    private fun game(system: String = "nes", n: Int = 1): Game {
        val ext = graph.registry.system(system)?.extensions?.firstOrNull() ?: "bin"
        return Game(
            "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2F$system%2FGame$n.$ext",
            "com.android.externalstorage.documents", "primary:roms/$system/Game$n.$ext", "Game $n", "Game$n.$ext", system, 1,
        )
    }

    /** Every emulator is installed, so a launch is prepared and started (Robolectric records the activity). */
    private fun installEmulators() {
        val pm = shadowOf(app.packageManager)
        for (e in graph.registry.emulators) for (t in e.targets) pm.addActivityIfNotPresent(android.content.ComponentName(t.`package`, t.activity))
    }

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.artLibretro = false
        windowDraws = false
    }

    @After fun tearDown() {
        LaunchTime.source = saved
        graph.shared.launch.end()
        graph.shared.setStage(LaunchSide.Top, false)
        graph.shared.setStage(LaunchSide.Bottom, false)
        viewModels.forEach { it.viewModelScope.cancel() }
    }

    private fun vm(): HomeViewModel = HomeViewModel(graph).also { v ->
        viewModels += v
        v.viewModelScope.launch { v.events.collect { events += it } }
        v.viewModelScope.launch { v.state.collect { } }
        advance(50)
    }

    private fun advance(ms: Long) {
        // The looper's time moves in frames; real threads (the prepare, the start) get a moment of real time too.
        var left = ms
        while (left > 0) {
            val step = minOf(left, 8L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            left -= step
            // A window draws every frame once it can; its first drawn frame starts the clock.
            if (windowDraws) graph.shared.launch.current?.let { if (it.phase == LaunchPhase.Preroll && it.picturesReady) draw() }
        }
    }


    /** The fake window: reports its first frame for the run. */
    private fun draw(side: LaunchSide = LaunchSide.Top) {
        val r = graph.shared.launch.current!!
        graph.shared.launch.frameDrawn(side, r.id, LaunchTime.now())
    }

    private fun on(setting: String) { graph.setLaunchAnimation(setting); graph.shared.setStage(LaunchSide.Top, true); windowDraws = true }

    // ---- Off ---------------------------------------------------------------------------------------

    @Test fun `check 10 - Off launches the old way - the veil, no sequence, and the error sound on failure`() {
        graph.setLaunchAnimation("off")
        graph.shared.setStage(LaunchSide.Top, true)
        val v = vm()
        v.launchGame(game())
        assertEquals(game().uri, v.state.value.launching?.uri)
        assertNull("no sequence", graph.shared.launch.current)
        assertFalse("the veil shows", v.state.value.launchAnimated)
        assertFalse(v.state.value.launchLocked)
        repeat(30) { settleIo(); advance(20) }
        // Nothing is installed in the test, so the launch fails the old way: the error sound, a message, the card free.
        assertTrue("error sound: $events", UiEvent.Error in events)
        assertFalse(UiEvent.Bump in events)
        assertNotNull(v.state.value.message)
        assertNull(v.state.value.launching)
    }

    @Test fun `with no stage the plain launch runs even when the setting is On`() {
        graph.setLaunchAnimation("on")
        val v = vm()
        v.launchGame(game())
        assertNull(graph.shared.launch.current)
        assertFalse(v.state.value.launchAnimated)
    }

    @Test fun `an unavailable renderer takes the Off path`() {
        on("on")
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("no GL"))
        val v = vm()
        v.launchGame(game())
        assertNull(graph.shared.launch.current)
        assertFalse(v.state.value.launchAnimated)
    }

    // ---- On ----------------------------------------------------------------------------------------

    @Test fun `On begins the sequence, locks the keys, shows no veil, and a second A does nothing`() {
        on("on"); installEmulators()
        val v = vm()
        val g = game("gba")
        v.launchGame(g)
        advance(20)
        val run = graph.shared.launch.current!!
        assertEquals(g.stableKey, run.gameKey)
        assertEquals(LaunchMode.On, run.mode)
        assertEquals("the system's shape", LaunchFamily.HandheldWide, run.params.family)
        assertTrue(run.params.singleScreen) // no bottom screen in the test
        assertTrue("fromPlay: no tile on screen in the test", run.params.fromPlay)
        assertTrue(v.state.value.launchLocked)
        assertTrue(v.state.value.launchAnimated)
        assertNull("the tile is hidden only after the first frame", v.state.value.launchHidden)
        v.launchGame(game("gba", 2))
        assertEquals("a second A starts nothing", run.id, graph.shared.launch.current!!.id)
        // The picture is waited for up to the pre-roll limit (350 ms), then the first frame draws.
        advance(400); settleIo(); advance(50)
        assertEquals(g.stableKey, v.state.value.launchHidden)
    }

    @Test fun `Short plays the short timeline`() {
        on("short")
        val v = vm()
        v.launchGame(game())
        assertEquals(LaunchMode.Short, graph.shared.launch.current!!.mode)
    }

    @Test fun `the tile the sequence starts from is where the focused face is`() {
        on("on")
        val pictures = graph.launchPictures
        val g = game()
        val face = LaunchPictures.Face(
            bounds = { floatArrayOf(400f, 200f, 800f, 600f) }, layoutWidth = { 400 }, container = { intArrayOf(1666, 936) },
            radiusDp = 18f, density = 2f, dark = true,
        )
        pictures.register(g.stableKey, face)
        val v = vm()
        v.launchGame(g)
        val run = graph.shared.launch.current!!
        assertFalse(run.params.fromPlay)
        // The window is 1666 x 936 px for the 833 x 468 dp world: half a pixel per world dp.
        assertEquals(200.0, run.params.tileCx - run.params.tileW / 2, 1e-6)
        assertEquals(200.0, run.params.tileW, 1e-6)
        assertTrue("the look at A is the sequence's", run.params.dark)
        pictures.unregister(g.stableKey, face)
    }

    @Test fun `check 23 - the bottom screen's Play button starts the sequence with the card in the middle`() {
        on("on"); installEmulators()
        val v = vm()
        graph.shared.requestLaunch(game())
        advance(50)
        val run = graph.shared.launch.current!!
        assertTrue(run.params.fromPlay)
        assertEquals(416.5, run.params.tileCx, 0.0)
    }

    @Test fun `check 24 - Motion makes no difference to the sequence`() {
        on("on")
        val ks = ArrayList<Pair<Double, Double>>()
        for (motion in listOf("off", "calm", "normal")) {
            graph.themes.setLook { it.copy(motion = MotionLevel.of(motion)) }
            graph.shared.launch.end()
            val v = vm()
            v.launchGame(game(n = ks.size + 1))
            val r = graph.shared.launch.current!!
            ks += r.marks.total to r.marks.click
            viewModels.remove(v); v.viewModelScope.cancel()
        }
        assertEquals(1, ks.toSet().size)
        assertEquals(2000.0 to 1340.0, ks[0])
    }

    @Test fun `B before the click turns it back with the back sound, no message, and the card is free`() {
        on("on"); installEmulators()
        val v = vm()
        v.launchGame(game())
        advance(300); settleIo(); advance(300)
        assertTrue(v.cancelLaunch())
        assertFalse("B again does nothing", v.cancelLaunch())
        advance(3_000); settleIo(); advance(200)
        assertEquals(1, events.count { it == UiEvent.Back })
        assertFalse(UiEvent.Bump in events || UiEvent.Error in events)
        assertNull(v.state.value.message)
        assertNull(v.state.value.launching)
        assertNull(graph.shared.launch.current)
        assertFalse(v.state.value.launchLocked)
        assertNull(v.state.value.launchHidden)
    }

    @Test fun `check 14 - a refused launch turns back, bumps once, shows the message, and not the error sound`() {
        on("on")
        val v = vm()
        v.launchGame(game())
        repeat(40) { settleIo(); advance(50) }
        assertEquals("one bump: $events", 1, events.count { it == UiEvent.Bump })
        assertFalse("the error sound is not also played", UiEvent.Error in events)
        assertFalse(UiEvent.Launch in events)
        assertNotNull(v.state.value.message)
        assertNull(v.state.value.launching)
        assertNull(graph.shared.launch.current)
        assertNull("the tile is back", v.state.value.launchHidden)
    }

    @Test fun `check 22 - no first frame in 350 ms - the game launches at once the old way, the tile never hidden`() {
        on("on")
        windowDraws = false
        val v = vm()
        v.launchGame(game())
        advance(200)
        assertNotNull(graph.shared.launch.current)
        assertNull(v.state.value.launchHidden)
        advance(300)
        assertNull("the run is dropped", graph.shared.launch.current)
        assertFalse(v.state.value.launchAnimated)
        repeat(20) { settleIo(); advance(20) }
        assertTrue("the plain launch ran and failed the old way: $events", UiEvent.Error in events)
        assertFalse(UiEvent.Bump in events)
    }

    @Test fun `check 18 - Home stopping before the click abandons the sequence and no game starts`() {
        on("on"); installEmulators()
        val v = vm()
        v.launchGame(game())
        advance(300); settleIo(); advance(100)
        v.onHomeStopped()
        advance(500); settleIo(); advance(100)
        assertNull(graph.shared.launch.current)
        assertNull(v.state.value.launching)
        assertTrue("no launch sound or message: $events", events.none { it == UiEvent.Launch || it == UiEvent.Error || it == UiEvent.Bump })
        assertNull(v.state.value.message)
    }

    @Test fun `check 20 - coming back to Home ends a leftover sequence and shows Home normally`() {
        on("on"); installEmulators()
        val v = vm()
        v.launchGame(game())
        advance(300); settleIo(); advance(100)
        v.onReturnedHome()
        assertNull(graph.shared.launch.current)
        advance(100)
        assertFalse(v.state.value.launchLocked)
        assertNull(v.state.value.launching)
        assertNull(v.state.value.launchHidden)
    }

    // ---- The setting -------------------------------------------------------------------------------

    @Test fun `check 25 - the default is On, Android's remove animations counts as Off until a choice, and a choice wins`() {
        assertEquals(LaunchSetting.On, LaunchSetting.effective(null, false))
        assertEquals(LaunchSetting.Off, LaunchSetting.effective(null, true))
        assertEquals(LaunchSetting.On, LaunchSetting.effective("on", true))
        assertEquals(LaunchSetting.Short, LaunchSetting.effective("short", true))
        assertEquals(LaunchSetting.Off, LaunchSetting.effective("off", false))
        assertEquals("nonsense is no choice", LaunchSetting.On, LaunchSetting.effective("sideways", false))
        assertNull(graph.launchAnimation.value)
        assertEquals(LaunchSetting.On, graph.effectiveLaunchSetting())
        assertEquals(LaunchMode.On, LaunchSetting.On.mode)
        assertNull(LaunchSetting.Off.mode)
    }

    @Test fun `check 26 - the choice persists across a restart and an unknown value is not saved`() {
        graph.setLaunchAnimation("short")
        assertEquals("short", graph.prefs.getString("launch_anim", null))
        val again = AppGraph(app)
        assertEquals("short", again.launchAnimation.value)
        graph.setLaunchAnimation("sideways")
        assertEquals("short", graph.launchAnimation.value)
        assertEquals("short", graph.prefs.getString("launch_anim", null))
        graph.prefs.edit().putString("launch_anim", "junk").commit()
        assertNull(AppGraph(app).launchAnimation.value)
    }

    @Test fun `the setting is read once, when A is pressed`() {
        on("on")
        val v = vm()
        v.launchGame(game())
        graph.setLaunchAnimation("off")
        assertEquals("a sequence that began plays on", LaunchMode.On, graph.shared.launch.current!!.mode)
    }

    @Test fun `no picture or art path is logged and no game path reaches the report line`() {
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("IllegalStateException: Shader compile: bad"))
        assertFalse(graph.shared.launchRenderer.value.line().contains("content://"))
        assertEquals("Launch renderer: off (IllegalStateException: Shader compile: bad)", graph.shared.launchRenderer.value.line())
    }

    @Test fun `the report line says how the renderer started`() {
        assertEquals("Launch renderer: not started yet", LaunchRendererStatus.Unknown.line())
        assertEquals("Launch renderer: OK (3.2 V@1, first frame 42 ms)", LaunchRendererStatus.Ok("3.2 V@1", 42).line())
        assertEquals("Launch renderer: OK (3.0)", LaunchRendererStatus.Ok("3.0", null).line())
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Ok("3.2", 10))
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Unavailable("x"))
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Ok("3.2", 10))
        assertTrue("a failure sticks", graph.shared.launchRenderer.value is LaunchRendererStatus.Unavailable)
    }

    @Test fun `a Rejected verdict sends that launch the plain way once and the next one is animated again`() {
        on("on"); installEmulators()
        val v = vm()
        v.launchGame(game())
        advance(300); settleIo(); advance(100)
        val first = graph.shared.launch.current!!
        graph.shared.setLaunchRenderer(LaunchRendererStatus.Rejected("Card not on the screen", 1))
        repeat(20) { settleIo(); advance(100) }
        assertNull("the run is dropped", graph.shared.launch.current)
        assertFalse(v.state.value.launchLocked)
        assertNull(v.state.value.launchHidden)
        val started = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertEquals("the game starts once, the plain way: $started $events", 1, started.size)
        advance(3_000)
        v.launchGame(game(n = 2))
        advance(50)
        val second = graph.shared.launch.current
        assertNotNull("the next launch is animated", second)
        assertTrue(second!!.id != first.id && second.mode == LaunchMode.On)
    }
}
