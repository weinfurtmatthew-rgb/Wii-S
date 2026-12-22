package app.wiis.launcher.launch

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.GlbMesh
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.TileRect
import app.wiis.launcher.WiisApplication
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Tester round 6: the cartridge waits behind the card and slides out of it, so for the first frames of the unbox a real GPU's depth test leaves it no
 * sample at all, on a perfectly healthy device. The occlusion check must not take that for a broken driver. The pretend GL is told "no samples" for
 * the cartridge exactly on the frames where the geometry puts every one of its vertices behind the card (inside the card's quad and deeper).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [BreakerShadowGles30::class, BreakerShadowGles30Queries::class])
class LaunchR6HiddenCartTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }
    private val points = HashMap<LaunchFamily, FloatArray>()

    private fun vertices(f: LaunchFamily) = points.getOrPut(f) {
        val (data, _) = assets.meshes.getValue(f).interleaved()
        FloatArray(data.size / GlbMesh.FLOATS_PER_VERTEX * 3) { data[it / 3 * GlbMesh.FLOATS_PER_VERTEX + it % 3] }
    }

    private fun mul(m: FloatArray, x: Float, y: Float, z: Float) = FloatArray(4) { r -> m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r] }

    /** True when the card is drawn and every vertex of the cartridge is behind it. */
    private fun hidden(plan: FramePlan): Boolean {
        var card: DrawCall? = null; var cart: DrawCall? = null
        for (i in 0 until plan.count) { val c = plan.calls[i]; if (c.kind == DrawKind.Card) card = c; if (c.kind == DrawKind.Cart) cart = c }
        val k = card ?: return false
        val c = cart ?: return false
        val world = listOf(-0.5f to -0.5f, 0.5f to -0.5f, 0.5f to 0.5f, -0.5f to 0.5f).map { mul(k.model, it.first, it.second, 0f) }
        val quad = world.map { w -> val p = mul(plan.viewProjection, w[0], w[1], w[2]); p[0] / p[3] to p[1] / p[3] }
        val cardZ = world.minOf { it[2] }
        val v = vertices(c.mesh)
        for (i in v.indices step 3) {
            val w = mul(c.model, v[i], v[i + 1], v[i + 2])
            if (w[2] >= cardZ) return false
            val p = mul(plan.viewProjection, w[0], w[1], w[2])
            val x = p[0] / p[3]; val y = p[1] / p[3]
            var plus = false; var minus = false
            for (e in 0 until 4) {
                val (ax, ay) = quad[e]; val (bx, by) = quad[(e + 1) % 4]
                val cross = (bx - ax) * (y - ay) - (by - ay) * (x - ax)
                if (cross > 0) plus = true else minus = true
            }
            if (plus && minus) return false
        }
        return true
    }

    private val tiles = linkedMapOf<String, TileRect?>(
        "hero" to TileRect(20.0, 60.0, 376.0, 219.0),
        "196 dp tile" to TileRect(100.0, 120.0, 196.0, 196.0),
        "pinned tile" to TileRect(100.0, 300.0, 92.0, 92.0),
        "Play button" to null,
    )

    /** Plays one healthy run through the real renderer, [hz] frames a second; returns (whether it was declared failed, the most hidden frames in a row). */
    private fun play(tile: TileRect?, family: LaunchFamily, hz: Int, mode: LaunchMode = LaunchMode.On): Pair<Boolean, Int> {
        BreakerShadowGles30.reset(); LaunchGlReport.reset()
        val reports = ArrayList<LaunchRendererStatus>()
        var now = 0.0
        val seq = LaunchSequence()
        val r = LaunchRenderer(LaunchSide.Top, assets, seq, { now }, { reports += it })
        r.onSurfaceCreated(null, null)
        r.onSurfaceChanged(null, 1920, 1080)
        val base = testRun(1, mode, family = family)
        val run = base.copy(params = testParams(mode, family, tile = tile))
        assertTrue(seq.begin(run))
        val plan = FramePlan()
        var row = 0; var most = 0
        while (now < run.marks.total) {
            val live = seq.current ?: break
            LaunchFrame.plan(live, LaunchSide.Top, now, assets, plan)
            val h = hidden(plan)
            row = if (h) row + 1 else 0
            most = maxOf(most, row)
            BreakerShadowGles30.cartRejected = h
            r.onDrawFrame(null)
            now += 1000.0 / hz
        }
        return reports.any { it is LaunchRendererStatus.Unavailable } to most
    }

    private fun healthy(hz: Int) {
        val bad = ArrayList<String>()
        val rows = ArrayList<String>()
        for ((name, tile) in tiles) for (family in LaunchFamily.entries) {
            val (failed, most) = play(tile, family, hz)
            rows += "$name $family: $most"
            if (failed) bad += "$name $family ($most hidden frames in a row)"
        }
        println("HIDDEN $hz Hz: $rows")
        assertTrue("at $hz Hz a healthy launch was declared failed (the cartridge is behind the card): $bad", bad.isEmpty())
    }

    @Test fun `a healthy launch is never declared failed while the cartridge is behind the card, 60 Hz`() = healthy(60)
    @Test fun `a healthy launch is never declared failed while the cartridge is behind the card, 120 Hz`() = healthy(120)

    @Test fun `control - Short mode hides nothing and a healthy launch is kept, 120 Hz`() {
        for ((name, tile) in tiles) for (family in LaunchFamily.entries) {
            val (failed, most) = play(tile, family, 120, LaunchMode.Short)
            assertTrue("$name $family: failed=$failed, $most hidden in a row", !failed)
        }
    }
}
