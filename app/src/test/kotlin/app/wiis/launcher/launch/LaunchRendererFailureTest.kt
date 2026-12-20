package app.wiis.launcher.launch

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Check 38: nothing the renderer throws reaches the user. A device with no OpenGL ES 3 (here the test JVM has none at all) makes the
 * renderer report Unavailable once, later calls do nothing and throw nothing, and the sequence is not touched.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchRendererFailureTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val reports = ArrayList<LaunchRendererStatus>()

    private fun renderer(sequence: LaunchSequence, side: LaunchSide = LaunchSide.Top) =
        LaunchRenderer(side, LaunchAssets(app.assets), sequence, { 0.0 }, { reports += it })

    @Test fun `no GL is reported once as Unavailable, with no path or game name, and throws nothing`() {
        val r = renderer(LaunchSequence())
        r.onSurfaceCreated(null, null)
        val status = reports.single()
        assertTrue("$status", status is LaunchRendererStatus.Unavailable)
        val line = status.line()
        assertTrue(line, line.startsWith("Launch renderer: off ("))
        assertFalse(line, line.contains("/") && line.contains("content:"))
        assertTrue("short", line.length < 200)
        // A second surface (the window comes back) says nothing more.
        r.onSurfaceCreated(null, null)
        assertEquals(1, reports.size)
    }

    @Test fun `after a failure drawing and resizing do nothing and never throw, with a run going`() {
        val seq = LaunchSequence()
        assertTrue(seq.begin(testRun(1, LaunchMode.On, startedAt = 0.0, picturesReady = true)))
        val r = renderer(seq)
        r.onSurfaceCreated(null, null)
        r.onSurfaceChanged(null, 1666, 936)
        repeat(5) { r.onDrawFrame(null) }
        assertEquals("the run is untouched: no frame was reported", LaunchPhase.Preroll, seq.current!!.phase)
        assertEquals(1, reports.size)
    }

    @Test fun `drawing before a surface exists does nothing`() {
        val seq = LaunchSequence()
        assertTrue(seq.begin(testRun(1, LaunchMode.On, startedAt = 0.0, picturesReady = true)))
        val r = renderer(seq, LaunchSide.Bottom)
        r.onDrawFrame(null)
        assertEquals(LaunchPhase.Preroll, seq.current!!.phase)
        assertTrue(reports.isEmpty())
    }

    @Test fun `every committed mesh and shader reads through the assets the renderer uses`() {
        val assets = LaunchAssets(app.assets)
        assertEquals(LaunchAssets.SHADER_FILES.toSet(), assets.shaders.keys)
        assertTrue(assets.shaders.values.all { it.isNotBlank() })
        assertEquals(LaunchFamily.entries.toSet(), assets.meshes.keys)
        assertEquals(LaunchFamily.slots.toSet(), assets.slots.keys)
    }
}
