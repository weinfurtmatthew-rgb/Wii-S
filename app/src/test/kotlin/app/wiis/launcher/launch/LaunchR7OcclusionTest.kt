package app.wiis.launcher.launch

import android.opengl.GLES20
import android.opengl.GLES30
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.TileRect
import app.wiis.launcher.WiisApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.nio.Buffer
import java.nio.FloatBuffer

/**
 * A pretend GL that drops fragments for all three reasons a healthy driver does: behind the card (depth), below the slot's clip line
 * (lit.frag discards world y > uClipY) and outside the window. A mesh passes when at least one of its vertices survives all three, so
 * "no samples" errs on the strict side. [rejectCard]/[rejectCart] make it a broken driver.
 */
@Implements(GLES20::class)
class StrictGles20 {
    companion object {
        var rejectCard = false
        var rejectCart = false
        private var programs = 0
        private var program = 0
        private val vp = FloatArray(16)
        private val model = FloatArray(16)
        private var clipY = 1e9f
        private var cardQuad: Array<DoubleArray>? = null
        private var depthOn = false
        private val meshes = HashMap<Int, FloatArray>()
        private val names = listOf("uVP", "uModel", "uClipY")

        fun reset() { rejectCard = false; rejectCart = false; programs = 0; program = 0; clipY = 1e9f; cardQuad = null; depthOn = false; meshes.clear(); HealthyGles20.reset() }

        @JvmStatic @Implementation fun glGetString(name: Int): String = if (name == GLES30.GL_VERSION) "OpenGL ES 3.2" else "strict"
        @JvmStatic @Implementation fun glCreateShader(type: Int): Int = 1
        @JvmStatic @Implementation fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = 1 }
        @JvmStatic @Implementation fun glCreateProgram(): Int = ++programs
        @JvmStatic @Implementation fun glGetProgramiv(p: Int, pname: Int, params: IntArray, offset: Int) { params[offset] = if (pname == GLES30.GL_ACTIVE_UNIFORMS) names.size else 1 }
        @JvmStatic @Implementation fun glGetActiveUniform(p: Int, index: Int, size: IntArray, so: Int, type: IntArray, to: Int): String = names[index]
        @JvmStatic @Implementation fun glGetUniformLocation(p: Int, name: String): Int = p * 100 + names.indexOf(name)
        @JvmStatic @Implementation fun glUseProgram(p: Int) { program = p }
        @JvmStatic @Implementation fun glUniform1f(location: Int, x: Float) { if (location % 100 == names.indexOf("uClipY") && location >= 0) clipY = x }
        @JvmStatic @Implementation fun glUniformMatrix4fv(location: Int, count: Int, transpose: Boolean, value: FloatArray, offset: Int) {
            if (location % 100 == 0) value.copyInto(vp, 0, offset, offset + 16) else value.copyInto(model, 0, offset, offset + 16)
        }
        @JvmStatic @Implementation fun glBufferData(target: Int, size: Int, data: Buffer, usage: Int) {
            if (target == GLES20.GL_ARRAY_BUFFER && data is FloatBuffer && size % 36 == 0) meshes[HealthyGles20.vao] = FloatArray(size / 4) { data.get(it) }
        }
        @JvmStatic @Implementation fun glEnable(cap: Int) { if (cap == GLES20.GL_DEPTH_TEST) depthOn = true }
        @JvmStatic @Implementation fun glDisable(cap: Int) { if (cap == GLES20.GL_DEPTH_TEST) depthOn = false }
        @JvmStatic @Implementation fun glClear(mask: Int) { cardQuad = null; HealthyGles30.frame++ }
        @JvmStatic @Implementation fun glDrawArrays(mode: Int, first: Int, count: Int) { HealthyGles30.passed() }

        private fun world(x: Double, y: Double, z: Double): DoubleArray {
            val m = model
            return doubleArrayOf(m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13], m[2] * x + m[6] * y + m[10] * z + m[14])
        }

        private fun screen(w: DoubleArray): DoubleArray {
            val v = vp
            val d = v[3] * w[0] + v[7] * w[1] + v[11] * w[2] + v[15]
            return doubleArrayOf((v[0] * w[0] + v[4] * w[1] + v[8] * w[2] + v[12]) / d, (v[1] * w[0] + v[5] * w[1] + v[9] * w[2] + v[13]) / d, (v[2] * w[0] + v[6] * w[1] + v[10] * w[2] + v[14]) / d)
        }

        private fun behind(p: DoubleArray, q: Array<DoubleArray>): Boolean {
            var sign = 0.0
            for (i in 0 until 4) {
                val a = q[i]; val b = q[(i + 1) % 4]
                val cross = (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])
                if (sign == 0.0) sign = cross else if (cross * sign < 0) return false
            }
            val a = q[0]; val b = q[1]; val c = q[2]
            val det = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1])
            val l1 = ((p[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (p[1] - a[1])) / det
            val l2 = ((b[0] - a[0]) * (p[1] - a[1]) - (p[0] - a[0]) * (b[1] - a[1])) / det
            return p[2] > a[2] + l1 * (b[2] - a[2]) + l2 * (c[2] - a[2])
        }

        @JvmStatic @Implementation fun glDrawElements(mode: Int, count: Int, type: Int, offset: Int) {
            if (program == 2) {
                if (rejectCard) return
                val q = arrayOf(-0.5 to -0.5, 0.5 to -0.5, 0.5 to 0.5, -0.5 to 0.5).map { screen(world(it.first, it.second, 0.0)) }.toTypedArray()
                if (depthOn) cardQuad = q
                if (q.maxOf { it[0] } > -1 && q.minOf { it[0] } < 1 && q.maxOf { it[1] } > -1 && q.minOf { it[1] } < 1) HealthyGles30.passed()
                return
            }
            if (HealthyGles30.active == 0 || rejectCart) return
            val q = cardQuad
            val d = meshes.getValue(HealthyGles20.vao)
            val visible = (0 until d.size / 9).any {
                val w = world(d[it * 9].toDouble(), d[it * 9 + 1].toDouble(), d[it * 9 + 2].toDouble())
                if (w[1] > clipY) false else {
                    val s = screen(w)
                    kotlin.math.abs(s[0]) <= 1 && kotlin.math.abs(s[1]) <= 1 && (q == null || !behind(s, q))
                }
            }
            if (visible) HealthyGles30.passed()
        }
    }
}

/** Tester round 7: the occlusion verdicts over every shape, tile, rate, result lag, mode and world, healthy and broken. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [StrictGles20::class, HealthyGles30::class])
class LaunchR7OcclusionTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val assets by lazy { LaunchAssets(app.assets) }

    @Before fun setUp() { StrictGles20.reset(); LaunchGlReport.reset() }

    private val tiles = linkedMapOf<String, TileRect?>(
        "hero" to TileRect(20.0, 60.0, 376.0, 219.0), "196" to TileRect(100.0, 120.0, 196.0, 196.0),
        "pinned 92" to TileRect(100.0, 300.0, 92.0, 92.0), "cover" to TileRect(300.0, 120.0, 150.0, 210.0), "Play" to null,
    )
    /** World (two screens?) and the window the renderer draws. */
    private val windows = listOf(false to LaunchSide.Top, true to LaunchSide.Top, true to LaunchSide.Bottom)

    private fun run(mode: LaunchMode, family: LaunchFamily, tile: TileRect?, two: Boolean, id: Long = 1) = LaunchRun(
        id = id, gameKey = "g", title = "Game", params = testParams(mode, family, single = !two, tile = tile), systemColor = 0xFFE60012.toInt(),
        cardRadiusDp = 18f, card = null, art = null, startedAtMs = 0.0, needsBottom = two,
    )

    private class Rig(val renderer: LaunchRenderer, val seq: LaunchSequence, val reports: ArrayList<LaunchRendererStatus>, var now: Double = 0.0)

    private fun rig(side: LaunchSide): Rig {
        val reports = ArrayList<LaunchRendererStatus>()
        val seq = LaunchSequence()
        lateinit var rig: Rig
        val r = LaunchRenderer(side, assets, seq, { rig.now }, { reports += it })
        rig = Rig(r, seq, reports)
        r.onSurfaceCreated(null, null)
        if (side == LaunchSide.Top) r.onSurfaceChanged(null, 1920, 1080) else r.onSurfaceChanged(null, 1080, 1240)
        return rig
    }

    /** Plays [run] on [rig] to its end; [cancelAt] presses B then. Returns what was reported during this run. */
    private fun Rig.play(side: LaunchSide, run: LaunchRun, hz: Int, cancelAt: Double? = null): List<LaunchRendererStatus> {
        val before = reports.size
        now = 0.0
        assertTrue(seq.begin(run))
        if (run.needsBottom) seq.frameDrawn(if (side == LaunchSide.Top) LaunchSide.Bottom else LaunchSide.Top, run.id, 0.0)
        var cancelled = false
        while (now < run.marks.total) {
            if (cancelAt != null && !cancelled && now >= cancelAt) { if (!seq.cancel(now, run.params.tokens.reverseSpeed.toDouble())) break; cancelled = true }
            renderer.onDrawFrame(null); now += 1000.0 / hz
            if (cancelled) seq.finishReverse(now, 0.0)
            if (seq.current?.phase == LaunchPhase.Releasing || seq.current == null) break
        }
        seq.end()
        renderer.onDrawFrame(null)
        return reports.subList(before, reports.size).toList()
    }

    private fun verdict(l: List<LaunchRendererStatus>) = l.firstOrNull { it is LaunchRendererStatus.Rejected || it is LaunchRendererStatus.Unavailable }

    /** One healthy run on a fresh renderer; a description when it got a verdict. */
    private fun healthy(mode: LaunchMode, family: LaunchFamily, t: String, two: Boolean, side: LaunchSide, hz: Int, lag: Int, cancelAt: Double? = null): String? {
        StrictGles20.reset(); LaunchGlReport.reset(); HealthyGles30.lag = lag
        val v = verdict(rig(side).play(side, run(mode, family, tiles[t], two), hz, cancelAt)) ?: return null
        return "$hz Hz lag $lag $mode $family $t ${if (two) "two" else "one"}/$side B=$cancelAt: $v"
    }

    @Test fun `healthy - every mode, shape, tile, rate, lag and world keeps the renderer with no verdict`() {
        val bad = ArrayList<String>(); var n = 0
        for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (t in tiles.keys) for ((two, side) in windows) for (hz in listOf(60, 120)) for (lag in 0..3) {
            n++; healthy(mode, family, t, two, side, hz, lag)?.let { bad += it }
        }
        println("HEALTHY runs $n, verdicts ${bad.size}")
        assertEquals("healthy launches with a verdict: ${bad.take(8)}", 0, bad.size)
    }

    @Test fun `healthy - B at every 10 ms through the unbox never gets a verdict`() {
        val bad = ArrayList<String>(); var n = 0
        val end = testParams().marks.click
        var at = 400.0
        while (at <= end + 10) {
            for ((two, side) in windows) {
                for (family in LaunchFamily.entries) for (hz in listOf(60, 120)) for (lag in listOf(0, 3)) { n++; healthy(LaunchMode.On, family, "196", two, side, hz, lag, at)?.let { bad += it } }
                for (t in tiles.keys) for (lag in 1..2) { n++; healthy(LaunchMode.On, LaunchFamily.Cart, t, two, side, 120, lag, at)?.let { bad += it } }
            }
            at += 10
        }
        println("CANCEL runs $n (B from 400 to $end ms), verdicts ${bad.size}")
        assertEquals("healthy cancels with a verdict: ${bad.take(8)}", 0, bad.size)
    }

    /** The Thor's depth bug: the card and the cartridge both rejected. Every launch must get a verdict from one of its windows. */
    private fun missed(mode: LaunchMode): List<String> {
        val missed = ArrayList<String>()
        for (family in LaunchFamily.entries) for (t in tiles.keys) for (two in listOf(false, true)) for (hz in listOf(60, 120)) for (lag in 0..3) {
            val found = windows.filter { it.first == two }.any { (_, side) ->
                StrictGles20.reset(); LaunchGlReport.reset(); HealthyGles30.lag = lag
                StrictGles20.rejectCard = true; StrictGles20.rejectCart = true
                verdict(rig(side).play(side, run(mode, family, tiles[t], two), hz)) != null
            }
            if (!found) missed += "$hz Hz lag $lag $family $t ${if (two) "two" else "one"}"
        }
        println("MISSED $mode ${missed.size}: " + missed.joinToString("; "))
        return missed
    }

    @Test fun `broken driver - On mode, every launch gets a verdict`() = assertEquals(emptyList<String>(), missed(LaunchMode.On))
    @Test fun `broken driver - Short mode, every launch gets a verdict`() = assertEquals(emptyList<String>(), missed(LaunchMode.Short))

    @Test fun `a Rejected launch leaves the next launch animated, and a passing run resets the count`() {
        HealthyGles30.lag = 1
        val rig = rig(LaunchSide.Top)
        StrictGles20.rejectCard = true; StrictGles20.rejectCart = true
        val first = rig.play(LaunchSide.Top, run(LaunchMode.On, LaunchFamily.Cart, tiles["196"], false, 1), 120)
        assertTrue("$first", first.last() is LaunchRendererStatus.Rejected)
        StrictGles20.rejectCard = false; StrictGles20.rejectCart = false
        LaunchGlReport.reset()
        val second = rig.play(LaunchSide.Top, run(LaunchMode.On, LaunchFamily.Cart, tiles["196"], false, 2), 120)
        assertTrue("$second", second.single() is LaunchRendererStatus.Ok)
        assertTrue("the second launch is drawn and judged: ${LaunchGlReport.lines()}", "card query: drawn" in LaunchGlReport.lines())
        StrictGles20.rejectCard = true; StrictGles20.rejectCart = true
        val third = rig.play(LaunchSide.Top, run(LaunchMode.On, LaunchFamily.Cart, tiles["196"], false, 3), 120)
        assertTrue("the pass reset the count: $third", third.last() is LaunchRendererStatus.Rejected)
        val fourth = rig.play(LaunchSide.Top, run(LaunchMode.On, LaunchFamily.Cart, tiles["196"], false, 4), 120)
        assertTrue("two in a row: $fourth", fourth.last() is LaunchRendererStatus.Unavailable)
    }

    private fun twoInARow(mode: LaunchMode, rejectCard: Boolean, rejectCart: Boolean): List<LaunchRendererStatus> {
        HealthyGles30.lag = 1
        val rig = rig(LaunchSide.Top)
        StrictGles20.rejectCard = rejectCard; StrictGles20.rejectCart = rejectCart
        val all = ArrayList<LaunchRendererStatus>()
        for (id in 1L..3L) all += verdict(rig.play(LaunchSide.Top, run(mode, LaunchFamily.Cart, tiles["196"], false, id), 120)) ?: LaunchRendererStatus.Unknown
        return all
    }

    @Test fun `a second verdict in a row switches the renderer off - Short, only the cartridge rejected`() {
        val l = twoInARow(LaunchMode.Short, rejectCard = false, rejectCart = true)
        println("CART ONLY Short $l")
        assertTrue("verdicts of three launches in a row: $l", l[1] is LaunchRendererStatus.Unavailable)
    }

    @Test fun `the Report line for a Rejected launch`() {
        assertEquals("Launch renderer: a draw check failed once (Card not on the screen); the animation stays on and is checked again on the next launch", LaunchRendererStatus.Rejected("Card not on the screen", 1).line())
    }
}
