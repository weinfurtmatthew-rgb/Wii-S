package app.wiis.designsystem.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class GlbMeshTest {
    private val dir = File("src/main/assets/launch")
    private fun load(name: String) = GlbMesh.parse(File(dir, "$name.glb").readBytes())

    private val meshes = LaunchFamily.entries.map { it.key }
    private val slots = LaunchFamily.slots.map { "slot_$it" }

    @Test fun `every shape and slot file loads`() {
        for (n in meshes + slots) assertTrue(n, load(n).primitives.isNotEmpty())
        assertEquals(setOf("card", "handheld_tall", "handheld_wide", "cart", "disc", "umd", "generic"), meshes.toSet())
        assertEquals(6, slots.size)
    }

    @Test fun `shapes carry their named primitives`() {
        for (n in listOf("card", "handheld_tall", "handheld_wide", "cart", "generic")) {
            val m = load(n)
            assertNotNull("$n plastic", m.primitive("plastic")); assertNotNull("$n label", m.primitive("label")); assertNotNull("$n metal", m.primitive("metal"))
        }
        val disc = load("disc")
        for (name in listOf("label", "hub", "rim", "metal", "dark")) assertNotNull("disc $name", disc.primitive(name))
        val umd = load("umd")
        for (name in listOf("plastic", "label", "glass", "rim")) assertNotNull("umd $name", umd.primitive(name))
        for (s in slots) { val m = load(s); for (name in listOf("plastic", "rim", "dark", "led")) assertNotNull("$s $name", m.primitive(name)) }
    }

    @Test fun `every material is one the shader knows`() {
        for (n in meshes + slots) for (p in load(n).primitives) assertTrue("$n ${p.material}", p.material in GlbMesh.MATERIALS)
    }

    @Test fun `normals are unit length, UVs are in 0 to 1 and indices are valid`() {
        for (n in meshes + slots) {
            val m = load(n)
            for (p in m.primitives) {
                for (i in 0 until p.vertexCount) {
                    val l = sqrt((p.normals[i * 3] * p.normals[i * 3] + p.normals[i * 3 + 1] * p.normals[i * 3 + 1] + p.normals[i * 3 + 2] * p.normals[i * 3 + 2]).toDouble())
                    assertEquals("$n ${p.material} normal $i", 1.0, l, 2e-3)
                }
                if (p.material == "label") for (u in p.uvs) assertTrue("$n label uv $u", u in -1e-4f..1.0001f)
                assertTrue(p.indices.isNotEmpty() && p.indices.size % 3 == 0)
                assertTrue(p.indices.all { it in 0 until p.vertexCount })
                assertTrue("no NaN", p.positions.all { it.isFinite() } && p.uvs.all { it.isFinite() })
            }
        }
    }

    @Test fun `a label's UVs cover exactly 0 to 1`() {
        for (n in meshes) {
            val label = load(n).primitive("label")!!
            val us = label.uvs.filterIndexed { i, _ -> i % 2 == 0 }; val vs = label.uvs.filterIndexed { i, _ -> i % 2 == 1 }
            assertEquals("$n u min", 0.0, us.min().toDouble(), 1e-3); assertEquals("$n u max", 1.0, us.max().toDouble(), 1e-3)
            assertEquals("$n v min", 0.0, vs.min().toDouble(), 1e-3); assertEquals("$n v max", 1.0, vs.max().toDouble(), 1e-3)
        }
    }

    @Test fun `meshes fit the triangle and size budgets`() {
        var bytes = 0L
        for (n in meshes + slots) {
            val f = File(dir, "$n.glb"); bytes += f.length()
            val m = load(n)
            val budget = if (n == "disc") 4000 else 6000
            assertTrue("$n has ${m.triangleCount} triangles", m.triangleCount <= budget)
            assertTrue("$n is ${f.length()} bytes", f.length() <= 60_000)
        }
        assertTrue("all files total $bytes bytes", bytes <= 250_000)
    }

    @Test fun `the shapes are the size the tokens say`() {
        val tokens = app.wiis.designsystem.LaunchTokens()
        for (f in LaunchFamily.entries) {
            val size = f.size(tokens)
            val xs = load(f.key).primitives.flatMap { p -> p.positions.filterIndexed { i, _ -> i % 3 == 0 } }
            val ys = load(f.key).primitives.flatMap { p -> p.positions.filterIndexed { i, _ -> i % 3 == 1 } }
            assertEquals("${f.key} width", size[0].toDouble(), (xs.max() - xs.min()).toDouble(), 1.0)
            assertEquals("${f.key} height", size[1].toDouble(), (ys.max() - ys.min()).toDouble(), 1.0)
        }
    }

    @Test fun `interleaved buffers line up`() {
        val m = load("cart")
        val (data, index) = m.interleaved()
        assertEquals(m.primitives.sumOf { it.vertexCount } * GlbMesh.FLOATS_PER_VERTEX, data.size)
        assertEquals(m.triangleCount * 3, index.size)
        assertTrue(index.all { it in 0 until data.size / GlbMesh.FLOATS_PER_VERTEX })
        val materials = (0 until data.size / GlbMesh.FLOATS_PER_VERTEX).map { data[it * GlbMesh.FLOATS_PER_VERTEX + 8].toInt() }.toSet()
        assertTrue(materials.all { it in GlbMesh.MATERIALS.indices })
        assertTrue(abs(m.labelAspect - 96.0 / 58.0) < 1e-3)
    }

    @Test fun `bad files are refused`() {
        for (bytes in listOf(ByteArray(0), ByteArray(40), File(dir, "cart.glb").readBytes().copyOf(100))) {
            val failed = runCatching { GlbMesh.parse(bytes) }.isFailure
            assertTrue(failed)
        }
    }

    /** The generator is deterministic and the committed files are what it makes. */
    @Test fun `the committed meshes equal the generator's output`() {
        org.junit.Assume.assumeTrue("node needed", runCatching { ProcessBuilder("node", "--version").start().waitFor() == 0 }.getOrDefault(false))
        val node = ProcessBuilder("node", "../../design/tools/launch-meshes.mjs", "--check", dir.path).redirectErrorStream(true).start()
        val out = node.inputStream.bufferedReader().readText()
        val code = node.waitFor()
        assertEquals(out, 0, code)
    }
}
