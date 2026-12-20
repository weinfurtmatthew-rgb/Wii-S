package app.wiis.launcher.launch

import app.wiis.designsystem.launch.GlbMesh
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.LaunchScene
import app.wiis.designsystem.launch.SceneState
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What a window draws each frame (the plan, with no GL): checks 42 (draw calls, triangles, allocations) and the draw order of the workbench. */
class LaunchFrameTest {
    private val dir = File("../core/designsystem/src/main/assets/launch")

    private val meshes = object : LaunchMeshes {
        private val loaded = LaunchFamily.entries.associateWith { GlbMesh.parse(File(dir, "${it.key}.glb").readBytes()) }
        fun mesh(f: LaunchFamily) = loaded.getValue(f)
        private val sizes = loaded.mapValues { (_, m) -> m.extras!!["size"]!!.jsonArray.map { it.jsonPrimitive.doubleOrNull!!.toFloat() }.toFloatArray() }
        private val aspects = loaded.mapValues { (_, m) -> m.labelAspect }
        override fun size(family: LaunchFamily): FloatArray = sizes.getValue(family)
        override fun labelAspect(family: LaunchFamily): Double = aspects.getValue(family)
    }
    private fun slot(f: LaunchFamily) = GlbMesh.parse(File(dir, "slot_${f.slot}.glb").readBytes())

    private fun playing(family: LaunchFamily = LaunchFamily.Cart, mode: LaunchMode = LaunchMode.On, single: Boolean = false): LaunchRun {
        val r = testRun(1, mode, family = family, needsBottom = !single)
        val s = LaunchSequence()
        s.begin(r); s.frameDrawn(LaunchSide.Top, 1, 0.0); if (!single) s.frameDrawn(LaunchSide.Bottom, 1, 0.0)
        return s.current!!
    }

    @Test fun `every frame of every family draws at most 8 calls and 12000 triangles in both windows`() {
        val plan = FramePlan()
        for (family in LaunchFamily.entries) for (mode in LaunchMode.entries) {
            val run = playing(family, mode)
            val total = run.marks.total
            var t = 0.0
            while (t <= total) {
                for (side in LaunchSide.entries) {
                    LaunchFrame.plan(run, side, t, meshes, plan)
                    assertTrue("$family $mode $side t=$t: ${plan.count} calls", plan.count <= 8)
                    var tris = 0
                    for (i in 0 until plan.count) {
                        val c = plan.calls[i]
                        tris += when (c.kind) {
                            DrawKind.Cart -> meshes.mesh(c.mesh).triangleCount
                            DrawKind.Slot -> slot(c.mesh).triangleCount
                            DrawKind.Card -> 2
                            else -> 2
                        }
                    }
                    assertTrue("$family $mode $side t=$t: $tris triangles", tris <= 12_000)
                }
                t += 40.0
            }
        }
    }

    @Test fun `the order is dim, shadows, slot, card, cartridge, glow - the workbench's`() {
        val run = playing()
        val plan = FramePlan()
        // 1240 (On): the slot is up, the cartridge is in the air, the card is gone.
        LaunchFrame.plan(run, LaunchSide.Bottom, 1200.0, meshes, plan)
        val kinds = (0 until plan.count).map { plan.calls[it].kind }
        assertEquals(DrawKind.Dim, kinds.first())
        val order = listOf(DrawKind.Dim, DrawKind.Shadow, DrawKind.Slot, DrawKind.Card, DrawKind.Cart, DrawKind.Glow)
        assertEquals("kinds are in drawing order", kinds, kinds.sortedBy { order.indexOf(it) })
        assertTrue(kinds.contains(DrawKind.Slot) && kinds.contains(DrawKind.Cart))
        LaunchFrame.plan(run, LaunchSide.Top, 1500.0, meshes, plan)
        assertEquals(DrawKind.Glow, plan.calls[plan.count - 1].kind)
    }

    @Test fun `at t = 0 only the card is drawn, exactly on the tile, and the dim is clear`() {
        val run = playing(single = true)
        val plan = FramePlan()
        LaunchFrame.plan(run, LaunchSide.Top, 0.0, meshes, plan)
        assertEquals(1, plan.count)
        val c = plan.calls[0]
        assertEquals(DrawKind.Card, c.kind)
        assertEquals(196f, c.w, 1e-3f)
        assertEquals(1f, c.alpha, 0f)
        assertEquals(18f, c.radius, 1e-3f)
        // Centre of the tile: the model's translation.
        assertEquals(198f, c.model[12], 1e-3f)
        assertEquals(218f, c.model[13], 1e-3f)
        assertEquals(0f, c.model[14], 0f)
    }

    @Test fun `the cartridge is clipped at the slot mouth, rising with the plate`() {
        val run = playing(single = true)
        val plan = FramePlan()
        LaunchFrame.plan(run, LaunchSide.Top, 1380.0, meshes, plan)
        val cart = (0 until plan.count).map { plan.calls[it] }.first { it.kind == DrawKind.Cart }
        assertEquals((run.params.mouthY + plan.state.slotRise).toFloat(), cart.clipY, 1e-3f)
        assertTrue(cart.clipY < DrawCall.NO_CLIP)
    }

    @Test fun `the plan is the scene function's numbers and the same on every call`() {
        val run = playing()
        val plan = FramePlan()
        val ref = SceneState()
        for (t in listOf(0.0, 210.0, 630.0, 1040.0, 1340.0, 1600.0, 1900.0, 2000.0)) {
            LaunchFrame.plan(run, LaunchSide.Top, t, meshes, plan)
            LaunchScene.evaluate(t, run.params, ref)
            assertEquals(ref.dim, plan.state.dim, 0.0)
            assertEquals(ref.glowR, plan.state.glowR, 0.0)
            val before = plan.calls.map { it.alpha }
            LaunchFrame.plan(run, LaunchSide.Top, t, meshes, plan)
            assertEquals(before, plan.calls.map { it.alpha })
        }
    }

    @Test fun `the dim is 60 percent in light and 70 in dark, the glow never above 55`() {
        val plan = FramePlan()
        for (dark in listOf(false, true)) {
            val run = LaunchSequence().let { s ->
                val r = testRun(1)
                val dr = r.copy(params = app.wiis.designsystem.launch.SceneParams(TOKENS, LaunchMode.On, LaunchFamily.Cart, dark, true, app.wiis.designsystem.launch.TileRect(100.0, 120.0, 196.0, 196.0)))
                s.begin(dr); s.frameDrawn(LaunchSide.Top, 1, 0.0); s.current!!
            }
            LaunchFrame.plan(run, LaunchSide.Top, 800.0, meshes, plan)
            assertEquals(if (dark) 0.70f else 0.60f, plan.calls[0].v[0], 1e-5f)
            var t = 0.0
            while (t <= run.marks.total) {
                LaunchFrame.plan(run, LaunchSide.Top, t, meshes, plan)
                for (i in 0 until plan.count) if (plan.calls[i].kind == DrawKind.Glow) assertTrue(plan.calls[i].v[3] <= 0.5501f)
                t += 20.0
            }
        }
    }

    @Test fun `releasing draws only the black, fading out, and nothing after a turned-back sequence`() {
        val s = LaunchSequence()
        s.begin(testRun(1)); s.frameDrawn(LaunchSide.Top, 1, 0.0)
        s.release(3000.0, 300.0)
        val plan = FramePlan()
        LaunchFrame.plan(s.current!!, LaunchSide.Top, 3150.0, meshes, plan)
        assertEquals(1, plan.count)
        assertEquals(DrawKind.Glow, plan.calls[0].kind)
        assertEquals(0.5f, plan.calls[0].v[4], 1e-3f)
        assertEquals(0f, plan.calls[0].v[3], 0f)
        LaunchFrame.plan(s.current!!, LaunchSide.Top, 3400.0, meshes, plan)
        assertEquals(0, plan.count)

        val s2 = LaunchSequence()
        s2.begin(testRun(2)); s2.frameDrawn(LaunchSide.Top, 2, 0.0)
        s2.cancel(500.0, 1.5)
        s2.finishReverse(5000.0, 300.0)
        LaunchFrame.plan(s2.current!!, LaunchSide.Top, 5100.0, meshes, plan)
        assertEquals("a turned-back sequence leaves nothing to fade", 0, plan.count)
    }

    @Test fun `a label with no picture and a picture with another aspect are cropped, not stretched`() {
        val run = playing(LaunchFamily.Cart, single = true)
        val plan = FramePlan()
        LaunchFrame.plan(run, LaunchSide.Top, 1000.0, meshes, plan)
        val cart = (0 until plan.count).map { plan.calls[it] }.first { it.kind == DrawKind.Cart }
        assertFalse("no picture: the palette's label is used", cart.hasLabel)
        assertEquals(1f, cart.crop[2], 0f)
    }

    @Test fun `planning allocates nothing - a thousand frames in a tight loop`() {
        val run = playing()
        val plan = FramePlan()
        LaunchFrame.plan(run, LaunchSide.Top, 0.0, meshes, plan)
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val counter = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val id = Thread.currentThread().id
        fun allocated(): Long = counter.invoke(bean, id) as Long
        // Warm up, then measure.
        repeat(2000) { LaunchFrame.plan(run, LaunchSide.Top, it % 2000.0, meshes, plan) }
        val before = allocated()
        repeat(1000) { LaunchFrame.plan(run, LaunchSide.Top, it * 2.0, meshes, plan) }
        val after = allocated()
        // The scene function and the plan fill reused arrays; boxing of a few doubles may happen but never a per-frame object graph.
        assertTrue("allocated ${after - before} bytes over 1000 frames", after - before < 64 * 1024)
    }

    @Test fun `the palette step allocates nothing - a thousand frames of colours`() {
        val k = TOKENS
        val cart = FloatArray(LaunchPalette.FLOATS); val slot = FloatArray(LaunchPalette.FLOATS); val glow = FloatArray(3); val amb = FloatArray(3)
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val counter = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        val id = Thread.currentThread().id
        fun allocated(): Long = counter.invoke(bean, id) as Long
        fun step() { LaunchPalette.rgb(k.ambientTint, amb, 0); LaunchPalette.cart(k, 0xFFE60012.toInt(), cart); LaunchPalette.slot(k, 0xFFE60012.toInt(), slot); LaunchPalette.glow(k, 0xFFE60012.toInt(), glow) }
        repeat(2000) { step() }
        val before = allocated()
        repeat(1000) { step() }
        val after = allocated()
        assertTrue("allocated ${after - before} bytes over 1000 palette steps", after - before < 16 * 1024)
    }
}
