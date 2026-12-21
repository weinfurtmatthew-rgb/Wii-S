package app.wiis.launcher.launch

import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.emulator.art.ArtRepository
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/**
 * Tester, launch round 2 fix round 3: the Play button's art read is bounded by the 350 ms pre-roll limit even when the read never returns.
 * The art file is a named pipe (opening it blocks, as a stalled disk would), so a read that is not awaited by its own job holds the launch for ever.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchPlayArtStallHomeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val graph get() = app.graph
    private val viewModels = ArrayList<HomeViewModel>()
    private lateinit var saved: () -> Double
    private var fifo: File? = null
    private val game = Game(
        "content://com.android.externalstorage.documents/tree/primary%3Aroms/document/primary%3Aroms%2Fgba%2FStall.gba",
        "com.android.externalstorage.documents", "primary:roms/gba/Stall.gba", "Stall", "Stall.gba", "gba", 1,
    )

    @Before fun setUp() {
        saved = LaunchTime.source
        LaunchTime.source = { SystemClock.uptimeMillis().toDouble() }
        graph.shared.launch.end()
        graph.artLibretro = false
    }

    @After fun tearDown() {
        // Let the blocked reader go: opening the pipe for writing ends its open, and closing it ends the read.
        fifo?.let { f -> Thread { runCatching { java.io.FileOutputStream(f).close() } }.apply { isDaemon = true }.start(); Thread.sleep(50) }
        LaunchTime.source = saved
        graph.shared.launch.end()
        graph.shared.setStage(LaunchSide.Top, false)
        viewModels.forEach { it.viewModelScope.cancel() }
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

    @Test fun `a Play launch whose art read never returns still starts at the pre-roll limit`() {
        val path = File(app.filesDir, "art/gba/${ArtRepository.sha1(game.stableKey)}.img").also { it.parentFile!!.mkdirs(); it.delete() }
        val made = runCatching { ProcessBuilder("mkfifo", path.path).start().waitFor() == 0 }.getOrDefault(false)
        assumeTrue("mkfifo is available", made)
        fifo = path
        graph.setLaunchAnimation("on"); graph.shared.setStage(LaunchSide.Top, true)
        graph.artEnabled = true
        val v = HomeViewModel(graph).also { viewModels += it; it.viewModelScope.launch { it.state.collect { } } }
        advance(50)
        graph.shared.requestLaunch(game)
        advance(100); Thread.sleep(50); advance(50)
        assertNotNull(graph.shared.launch.current)
        val run = graph.shared.launch.current!!
        assertTrue("a Play launch", run.params.fromPlay)
        // The read is stuck; the limit (350 ms) ends the wait and the first frame is drawn, so the clock runs.
        advance(900)
        val phase = graph.shared.launch.current?.phase
        assertTrue("the run went on past the pre-roll while the read is stuck: $phase", phase != null && phase != LaunchPhase.Preroll || graph.shared.launch.current == null)
    }
}
