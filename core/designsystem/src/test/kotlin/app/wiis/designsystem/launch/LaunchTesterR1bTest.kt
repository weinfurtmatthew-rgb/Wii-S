package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Gaps the mutation run found in round 1's fixes: each test fails when the named guard is removed.
 */
class LaunchTesterR1bTest {
    private val tile = TileRect(100.0, 120.0, 196.0, 196.0)

    /** The shipped brightness rule (not a copy of it) over a mid-grey interface and over the light theme's near-white. */
    @Test fun `the shipped brightness rule holds over 0_5 and 0_92 for every mode, shape and theme`() {
        val scratch = SceneState()
        for (ui in listOf(0.5, 0.92)) for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (dark in listOf(false, true)) {
            if (ui > 0.9 && dark) continue // a near-white interface is the light theme
            val p = SceneParams(LaunchTokens(), mode, family, dark, false, tile)
            val n = (p.marks.total / 5).toInt() + 20
            val b = DoubleArray(n) { LaunchScene.brightness(it * 5.0, p, scratch, ui) }
            for (i in 10 until n) assertTrue("ui=$ui $mode $family dark=$dark step at ${i * 5}: ${abs(b[i] - b[i - 10])}", abs(b[i] - b[i - 10]) <= 0.15 + 1e-9)
        }
        // The parameter is used: a brighter interface is brighter.
        val p = SceneParams(LaunchTokens(), LaunchMode.On, LaunchFamily.Cart, false, false, tile)
        assertTrue(LaunchScene.brightness(0.0, p, scratch, 0.92) > LaunchScene.brightness(0.0, p, scratch, 0.5) + 0.3)
    }

    /** Tokens handed straight to the scene (not through a theme file) are made safe there too. */
    @Test fun `a scene given a broken camera and a loud glow still draws finite numbers within the limits`() {
        val bad = LaunchTokens(eyeDp = -1f, near = -2f, far = 1f, reverseSpeed = 0f, glowPeak = 9f)
        val p = SceneParams(bad, LaunchMode.On, LaunchFamily.Cart, false, false, tile)
        assertTrue(p.tokens.eyeDp > 0 && p.tokens.near > 0 && p.tokens.far > p.tokens.near && p.tokens.glowPeak <= 0.55f)
        val s = SceneState()
        var t = 0.0
        while (t <= p.marks.total) {
            LaunchScene.evaluate(t, p, s)
            val v = DoubleArray(SceneState.FIELDS.size).also { s.toArray(it) }
            assertTrue("t=$t", v.all { it.isFinite() })
            assertTrue(s.glowA <= 0.55 + 1e-9)
            t += 20.0
        }
    }

    // ------------------------------------------------------------------ GlbMesh: guards no other test reaches

    private fun glb(json: String, bin: ByteArray): ByteArray {
        var j = json.toByteArray(); while (j.size % 4 != 0) j += ' '.code.toByte()
        var b = bin; while (b.size % 4 != 0) b += 0
        val out = ByteBuffer.allocate(12 + 8 + j.size + 8 + b.size).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(out.capacity())
        out.putInt(j.size).putInt(0x4E4F534A).put(j)
        out.putInt(b.size).putInt(0x004E4942).put(b)
        return out.array()
    }

    private fun floats(vararg v: Float): ByteArray = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putFloat(it) } }.array()

    private fun bin(): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(floats(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
        o.write(floats(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f))
        o.write(floats(0f, 0f, 1f, 0f, 0f, 1f))
        o.write(ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN).also { b -> intArrayOf(0, 1, 2).forEach { b.putShort(it.toShort()) } }.array())
        return o.toByteArray()
    }

    private fun json(
        posType: String = "VEC3", indexCount: Int = 3, posViewLength: Int = 36, prims: String? = null, attrs: String = """"POSITION":0,"NORMAL":1,"TEXCOORD_0":2""",
    ) = """{"asset":{"version":"2.0"},"meshes":[{"primitives":${prims ?: """[{"attributes":{$attrs},"indices":3,"material":0}]"""}}],
        "materials":[{"name":"plastic"}],
        "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"$posType"},
          {"bufferView":1,"componentType":5126,"count":3,"type":"VEC3"},
          {"bufferView":2,"componentType":5126,"count":3,"type":"VEC2"},
          {"bufferView":3,"componentType":5123,"count":$indexCount,"type":"SCALAR"}],
        "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":$posViewLength},{"buffer":0,"byteOffset":36,"byteLength":36},{"buffer":0,"byteOffset":72,"byteLength":24},{"buffer":0,"byteOffset":96,"byteLength":6}],
        "buffers":[{"byteLength":104}]}"""

    private fun rejected(what: String, bytes: ByteArray) {
        try {
            GlbMesh.parse(bytes).interleaved()
            fail("$what: parsed without complaint")
        } catch (e: IllegalArgumentException) {
            // refused cleanly
        } catch (e: Throwable) {
            fail("$what: expected IllegalArgumentException, got ${e::class.java.simpleName}: ${e.message?.take(120)}")
        }
    }

    @Test fun `the control file parses`() = assertEquals(1, GlbMesh.parse(glb(json(), bin())).triangleCount)

    @Test fun `an accessor longer than its view is refused even when the data is inside the chunk`() =
        rejected("36 bytes of positions in a 24 byte view", glb(json(posViewLength = 24), bin()))

    @Test fun `an index list that is not whole triangles is refused`() = rejected("2 indices", glb(json(indexCount = 2), bin()))

    @Test fun `a mesh with no primitives is refused`() = rejected("no primitives", glb(json(prims = "[]"), bin()))

    @Test fun `an accessor of the wrong type is refused`() = rejected("VEC2 positions", glb(json(posType = "VEC2"), bin()))

    @Test fun `a missing attribute is refused with the right exception`() =
        rejected("no NORMAL", glb(json(attrs = """"POSITION":0,"TEXCOORD_0":2"""), bin()))
}
