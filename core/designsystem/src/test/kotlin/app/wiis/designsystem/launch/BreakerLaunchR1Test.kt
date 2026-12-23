package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.ThemeSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min

/**
 * Breaker proofs for launch round 1. Every test here is written to FAIL on the code as built: a
 * failure is a break. None of these change app code. Each name starts with the break's id (see the report).
 */
class BreakerLaunchR1Test {
    private val defaults = LaunchTokens()

    /** An imported theme file with only a `launch` group, parsed the way the app parses it. */
    private fun theme(launch: String): LaunchTokens = ThemeSpec.parse("""{"launch":$launch}""").launch

    private fun params(
        k: LaunchTokens, mode: LaunchMode = LaunchMode.On, family: LaunchFamily = LaunchFamily.Cart,
        dark: Boolean = false, single: Boolean = false, tile: TileRect? = TileRect(100.0, 130.0, 196.0, 196.0),
    ) = SceneParams(k, mode, family, dark, single, tile)

    private fun finite(s: SceneState): List<String> {
        val a = DoubleArray(SceneState.FIELDS.size); s.toArray(a)
        return SceneState.FIELDS.filterIndexed { i, _ -> !a[i].isFinite() }
    }

    // ---------------------------------------------------------------- themes: values nothing validates

    /** B1: a theme whose fade starts before 0 makes the clock's total negative; timeAt then throws. */
    @Test fun `B1 a theme with a negative total does not crash the clock`() {
        val k = theme("""{"on":{"fadeAtMs":-5000,"fadeMs":100}}""")
        // The fix (M1) clamps the fade to start at the click, so this theme can no longer make a negative total; the clock must still not throw if one is ever handed in.
        val total = minOf(LaunchMarks(k.on).total, -4900.0)
        assertTrue("total is $total", total < 0)
        try {
            LaunchClock(0.0, total).timeAt(10.0)
        } catch (e: IllegalArgumentException) {
            fail("LaunchClock.timeAt throws ${e.message}")
        }
    }

    /** B2: the fade can start before the cartridge clicks in (the slider allows fadeAtMs 200), so the game never starts. */
    @Test fun `B2 the sequence always lasts past the click`() {
        val k = theme("""{"on":{"fadeAtMs":200}}""")
        val m = LaunchMarks(k.on)
        assertTrue("total ${m.total} must reach the click at ${m.click}", m.total >= m.click)
        val s = theme("""{"short":{"fadeAtMs":200}}""")
        val ms = LaunchMarks(s.short)
        assertTrue("short total ${ms.total} must reach the click at ${ms.click}", ms.total >= ms.click)
    }

    /** B3: B may cancel after the click when cancelUntilMs is past it (slider max 3000). The plan: B after the click does nothing. */
    @Test fun `B3 B cannot cancel after the click whatever cancelUntilMs says`() {
        val k = theme("""{"on":{"cancelUntilMs":3000}}""")
        val click = LaunchMarks(k.on).click
        assertTrue("B accepted at ${click + 10} ms, after the click at $click", !LaunchTimeline.canCancel(k, LaunchMode.On, click + 10))
        val s = theme("""{"short":{"cancelUntilMs":3000}}""")
        val clickS = LaunchMarks(s.short).click
        assertTrue("short: B accepted at ${clickS + 10} ms, after the click at $clickS", !LaunchTimeline.canCancel(s, LaunchMode.Short, clickS + 10))
    }

    /** B5: eyeDp 0, and near at or beyond far, give non-finite matrices. */
    @Test fun `B5 camera tokens that break the projection are not accepted`() {
        val bad = ArrayList<String>()
        for (json in listOf("""{"eyeDp":0}""", """{"near":0}""", """{"near":4000,"far":4000}""", """{"near":5000}""", """{"eyeDp":-5}""")) {
            val k = theme(json)
            val m = FloatArray(16)
            LaunchLayout(k, false).viewProjection(LaunchWindow.Top, m)
            if (!m.all { it.isFinite() }) bad += json
        }
        assertEquals("these themes give a non-finite view-projection", emptyList<String>(), bad)
    }

    /** B6: NaN time (a clock fed a NaN real time) must not paint NaN. */
    @Test fun `B6 a NaN time leaves the scene finite and the clock finite`() {
        val s = SceneState()
        LaunchScene.evaluate(Double.NaN, params(defaults), s)
        assertEquals("non-finite fields at NaN", emptyList<String>(), finite(s))
        val t = LaunchClock(0.0, 2000.0).timeAt(Double.NaN)
        assertTrue("timeAt(NaN) = $t", t.isFinite())
    }

    /** B7: the plan (3.7) says dim, glow and fade are each a ramp of 250 ms or more. Short's glow and fade are shorter. */
    @Test fun `B7 every ramp lasts at least 250 ms in both modes`() {
        for (mode in LaunchMode.entries) {
            val t = LaunchTimeline.times(defaults, mode)
            assertTrue("$mode dim ${t.dimMs}", t.dimMs >= 250)
            assertTrue("$mode glow ${t.glowMs}", t.glowMs >= 250)
            assertTrue("$mode fade ${t.fadeMs}", t.fadeMs >= 250)
        }
    }

    /** The test's own brightness rule, over the interface [ui] (0 = black, 1 = white) instead of the fixed mid-grey. */
    private fun worstStep(k: LaunchTokens, mode: LaunchMode, dark: Boolean, ui: Double): Double {
        val p = params(k, mode, LaunchFamily.Cart, dark)
        val s = SceneState()
        val n = (p.marks.total / 5).toInt() + 20
        val b = DoubleArray(n) {
            LaunchScene.evaluate(it * 5.0, p, s)
            val base = ui * (1 - s.dim * p.dim)
            val cover = min(1.0, Math.PI * s.glowR * s.glowR / (2 * 833.0 * 468.0))
            min(1.0, base + 0.8 * s.glowA * cover) * (1 - s.fade)
        }
        var worst = 0.0
        for (i in 10 until n) worst = maxOf(worst, abs(b[i] - b[i - 10]))
        return worst
    }

    /** B8: ramps at the workbench sliders' minimums (glow 50, fade 100, dim 50 ms) flash; nothing enforces the 15 percent rule on a theme. */
    @Test fun `B8 a theme cannot make a ramp fast enough to flash`() {
        val fast = """{"on":{"dimMs":50,"glowMs":50,"fadeMs":100},"short":{"dimMs":50,"glowMs":50,"fadeMs":100}}"""
        val k = theme(fast)
        for (mode in LaunchMode.entries) for (dark in listOf(false, true)) {
            val w = worstStep(k, mode, dark, 0.5)
            assertTrue("$mode dark=$dark: a $w step in 50 ms (limit 0.15)", w <= 0.15 + 1e-9)
        }
    }

    /** B9: the 15 percent rule is only checked over a mid-grey interface. Over the light theme's near-white it is broken by the default Short timeline. */
    @Test fun `B9 the flashing rule holds over a near-white interface too`() {
        for (mode in LaunchMode.entries) {
            val w = worstStep(defaults, mode, false, 0.92)
            assertTrue("$mode over white: a $w step in 50 ms (limit 0.15)", w <= 0.15 + 1e-9)
        }
    }

    /** B10: a theme can ask for a glow brighter than the 55 percent the plan caps it at (check 8); nothing clamps it. */
    @Test fun `B10 the glow never exceeds 55 percent whatever the theme says`() {
        val k = theme("""{"glowPeak":5}""")
        val s = SceneState()
        val p = params(k)
        var worst = 0.0
        for (i in 0..400) { LaunchScene.evaluate(i * p.marks.total / 400, p, s); worst = maxOf(worst, s.glowA) }
        assertTrue("glow opacity reached $worst", worst <= 0.55 + 1e-9)
    }

    /** B23: a reverseSpeed of 0 (or below) never gets home, so a cancelled or failed launch never ends. */
    @Test fun `B23 a reversing clock always gets back to the start`() {
        for (json in listOf("""{"reverseSpeed":0}""", """{"reverseSpeed":-1}""")) {
            val k = theme(json)
            val c = LaunchClock(0.0, 2000.0).reversed(1000.0, k.reverseSpeed.toDouble())
            assertTrue("$json: still at ${c.timeAt(1_000_000.0)} after 1000 s", c.finishedReverse(1_000_000.0))
        }
    }

    /** B24: with one screen the cartridge comes out of the card already below the slot's mouth, so the "drop" runs upward and starts half hidden by the slot's lip. */
    @Test fun `B24 the single-screen drop falls toward the slot, never rises to it`() {
        val bad = ArrayList<String>()
        for (family in LaunchFamily.entries) for (mode in LaunchMode.entries) {
            val p = params(defaults, mode, family, single = true)
            val s = SceneState()
            var previous = Double.NEGATIVE_INFINITY
            var t = p.marks.unboxEnd
            while (t <= p.marks.dropEnd) {
                LaunchScene.evaluate(t, p, s)
                if (s.cartY < previous - 1e-9) { bad += "$family $mode: y falls from $previous to ${s.cartY} at ${t.toInt()} ms (starts at ${p.dropFromY}, slot at ${p.arriveY})"; break }
                previous = s.cartY; t += 10.0
            }
        }
        assertEquals("single-screen drops that move upward", emptyList<String>(), bad)
    }

    // ---------------------------------------------------------------- GlbMesh on hostile input

    private fun glb(json: String, bin: ByteArray, jsonLength: Int? = null, binLength: Int? = null, totalLength: Int? = null): ByteArray {
        var j = json.toByteArray(); while (j.size % 4 != 0) j += ' '.code.toByte()
        var b = bin; while (b.size % 4 != 0) b += 0
        val out = ByteBuffer.allocate(12 + 8 + j.size + 8 + b.size).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(totalLength ?: out.capacity())
        out.putInt(jsonLength ?: j.size).putInt(0x4E4F534A).put(j)
        out.putInt(binLength ?: b.size).putInt(0x004E4942).put(b)
        return out.array()
    }

    private fun floats(vararg v: Float): ByteArray = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putFloat(it) } }.array()

    /** One triangle: positions at 0, normals at 36, uvs at 72, 16-bit indices at 96. */
    private fun triangleBin(indices: IntArray = intArrayOf(0, 1, 2)): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(floats(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
        o.write(floats(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f))
        o.write(floats(0f, 0f, 1f, 0f, 0f, 1f))
        o.write(ByteBuffer.allocate(indices.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> indices.forEach { b.putShort(it.toShort()) } }.array())
        return o.toByteArray()
    }

    private fun triangleJson(
        posCount: Int = 3, normalCount: Int = 3, uvCount: Int = 3, indexCount: Int = 3, posOffset: Int = 0,
        stride: String = "", indexType: Int = 5123,
    ) = """{"asset":{"version":"2.0"},"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"TEXCOORD_0":2},"indices":3,"material":0}]}],
        "materials":[{"name":"plastic"}],
        "accessors":[{"bufferView":0,"componentType":5126,"count":$posCount,"type":"VEC3","byteOffset":$posOffset},
          {"bufferView":1,"componentType":5126,"count":$normalCount,"type":"VEC3"},
          {"bufferView":2,"componentType":5126,"count":$uvCount,"type":"VEC2"},
          {"bufferView":3,"componentType":$indexType,"count":$indexCount,"type":"SCALAR"}],
        "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36$stride},{"buffer":0,"byteOffset":36,"byteLength":36},{"buffer":0,"byteOffset":72,"byteLength":24},{"buffer":0,"byteOffset":96,"byteLength":6}],
        "buffers":[{"byteLength":104}]}"""

    /** The one outcome that is fine: parse refuses with an IllegalArgumentException (or a subclass) and has not run out of memory. */
    private fun rejected(what: String, bytes: ByteArray) {
        try {
            val mesh = GlbMesh.parse(bytes)
            mesh.interleaved() // what the renderer does next
            fail("$what: parsed and interleaved without complaint")
        } catch (e: IllegalArgumentException) {
            // refused cleanly
        } catch (e: Throwable) {
            fail("$what: expected IllegalArgumentException, got ${e::class.java.simpleName}: ${e.message?.take(120)}")
        }
    }

    @Test fun `B11 the good triangle parses (the control)`() {
        val m = GlbMesh.parse(glb(triangleJson(), triangleBin()))
        assertEquals(1, m.triangleCount)
        m.interleaved()
    }

    @Test fun `B12 an index past the last vertex is refused`() {
        rejected("index 7 of 3 vertices", glb(triangleJson(), triangleBin(intArrayOf(0, 1, 7))))
    }

    @Test fun `B13 a normals accessor shorter than the positions is refused`() {
        rejected("normals count 1 of 3", glb(triangleJson(normalCount = 1), triangleBin()))
    }

    @Test fun `B14 a huge accessor count is refused before anything is allocated`() {
        rejected("count 300 million", glb(triangleJson(posCount = 300_000_000), triangleBin()))
    }

    @Test fun `B15 a count that overflows Int is refused`() {
        rejected("count 1 billion x 3", glb(triangleJson(posCount = 1_000_000_000), triangleBin()))
    }

    @Test fun `B16 a negative accessor count is refused`() {
        rejected("count -1", glb(triangleJson(posCount = -1), triangleBin()))
    }

    @Test fun `B17 an accessor that reads past the end of the BIN chunk is refused`() {
        rejected("byteOffset past the end", glb(triangleJson(posOffset = 4000), triangleBin()))
    }

    @Test fun `B18 a chunk length that overflows Int is refused`() {
        rejected("JSON chunk length 0x7FFFFFFC", glb(triangleJson(), triangleBin(), jsonLength = 0x7FFFFFFC))
    }

    @Test fun `B19 a bufferView with a byteStride the reader ignores is refused`() {
        rejected("byteStride 24 read as tight", glb(triangleJson(stride = ""","byteStride":24"""), triangleBin()))
    }

    @Test fun `B20 a truncated file is refused with the right exception`() {
        val good = glb(triangleJson(), triangleBin())
        for (cut in listOf(0, 11, 19, 25, 100, good.size - 1)) rejected("truncated at $cut", good.copyOf(cut))
    }

    @Test fun `B21 a 32-bit index type in a 16-bit file is refused or read within range`() {
        // componentType 5125 over 6 bytes of data: three ints need 12 bytes, only 8 remain in the chunk.
        rejected("u32 indices over u16 data", glb(triangleJson(indexType = 5125), triangleBin()))
    }

    // ---------------------------------------------------------------- the allocation-free claim reaches the camera

    /** B22: the plan wants no allocation per frame in the render loop; viewProjection allocates every call. */
    @Test fun `B22 viewProjection allocates nothing per call`() {
        val layout = LaunchLayout(defaults, false)
        val out = FloatArray(16)
        val factory = Class.forName("java.lang.management.ManagementFactory")
        val bean = factory.getMethod("getThreadMXBean").invoke(null)
        val counter = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val id = Thread.currentThread().id
        fun allocated(): Long = counter.invoke(bean, id) as Long
        repeat(2000) { layout.viewProjection(LaunchWindow.Top, out) }
        val before = allocated()
        repeat(10000) { layout.viewProjection(LaunchWindow.Top, out); layout.viewProjection(LaunchWindow.Bottom, out) }
        val used = allocated() - before
        assertTrue("allocated $used bytes in 20000 calls", used < 4096)
    }
}
