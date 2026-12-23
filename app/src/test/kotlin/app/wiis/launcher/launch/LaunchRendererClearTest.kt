package app.wiis.launcher.launch

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.WiisApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The dim of a run must never stay on a window. The GL calls need a device, so these watch the renderer's clear: every way a run can end (and a
 * renderer that fails, and a new surface) leaves the next frame clearing the window, on both sides. Also what the Report's GL lines hold.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchRendererClearTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    private class Rig(app: WiisApplication, val side: LaunchSide) {
        val seq = LaunchSequence()
        val clears = ArrayList<Pair<Int, Int>>()
        val renderer = LaunchRenderer(side, LaunchAssets(app.assets), seq, { 0.0 }, {}).also { r ->
            r.clearer = { w, h -> clears += w to h }
            r.sizeForTest(1280, 720)
        }
        fun frameAfter(): Int { val n = clears.size; renderer.onDrawFrame(null); return clears.size - n }
    }

    private fun eachSide(body: (Rig) -> Unit) = LaunchSide.entries.forEach { body(Rig(app, it)) }

    @Test fun `a run ended by the window going (end) clears the next frame`() = eachSide { r ->
        r.seq.begin(testRun(1)); assertTrue(r.seq.end()); assertEquals(1, r.frameAfter())
    }

    @Test fun `a run ended by its id clears the next frame`() = eachSide { r ->
        r.seq.begin(testRun(2)); assertTrue(r.seq.end(2)); assertEquals(1, r.frameAfter())
    }

    @Test fun `a run dropped before the first frame clears the next frame`() = eachSide { r ->
        r.seq.begin(testRun(3)); assertTrue(r.seq.drop(3)); assertEquals(1, r.frameAfter())
    }

    @Test fun `a run that fades out (release) clears the next frame`() = eachSide { r ->
        r.seq.begin(testRun(4)); r.seq.frameDrawn(LaunchSide.Top, 4, 0.0)
        r.seq.release(1_000.0, 300.0); r.seq.finishRelease(5_000.0)
        assertEquals("the run is over", null, r.seq.current)
        assertEquals(1, r.frameAfter())
    }

    @Test fun `an idle window clears every frame it is asked for, not only the first`() = eachSide { r ->
        assertEquals(1, r.frameAfter()); assertEquals(1, r.frameAfter()); assertEquals(1, r.frameAfter())
    }

    @Test fun `a window that is parked still clears`() = eachSide { r ->
        r.renderer.sizeForTest(1, 1)
        assertEquals(1, r.frameAfter())
    }

    @Test fun `a renderer that fails to start clears what its window shows`() = eachSide { r ->
        // No GL here: the first call fails, as a driver error would.
        r.renderer.onSurfaceCreated(null, null)
        assertTrue("cleared when it failed", r.clears.isNotEmpty())
        val n = r.clears.size
        r.renderer.onDrawFrame(null)
        assertEquals("a failed renderer draws nothing more", n, r.clears.size)
    }

    @Test fun `the report's GL lines hold numbers and driver words only`() {
        LaunchGlReport.reset()
        LaunchGlReport.renderer = "Adreno (TM) 740"; LaunchGlReport.version = "OpenGL ES 3.2"; LaunchGlReport.config = "r8 g8 b8 a8 depth16 samples4"
        LaunchGlReport.shader("lit.frag", "ok"); LaunchGlReport.shader("fx.vert", "FAILED 0:3: syntax")
        LaunchGlReport.frame(LaunchSide.Top, 1); LaunchGlReport.frame(LaunchSide.Top, 1); LaunchGlReport.frame(LaunchSide.Bottom, 1)
        LaunchGlReport.frame(LaunchSide.Top, 2)
        LaunchGlReport.error(IllegalStateException("GL error 0x502 in Card"))
        val text = LaunchGlReport.lines()
        assertTrue(text, "GL renderer: Adreno (TM) 740" in text && "EGL config: r8 g8 b8 a8 depth16 samples4" in text)
        assertTrue(text, "fx.vert FAILED 0:3: syntax; lit.frag ok" in text)
        assertTrue(text, "Last renderer error: IllegalStateException: GL error 0x502 in Card" in text)
        assertTrue("the frame count starts again for a new run: $text", "top 1, bottom 1" in text)
        assertFalse(text, "/" in text.replace("a/b", ""))
        LaunchGlReport.reset()
    }
}
