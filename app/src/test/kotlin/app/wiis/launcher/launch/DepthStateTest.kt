package app.wiis.launcher.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The device bug: the depth test was left on by one frame's cartridge, so the next frame's dim and shadows (drawn at depth 0, in front of every mesh)
 * wrote depth and the card and cartridge after them were rejected: only the dim and the shadows showed. Every frame must start with the test off.
 */
class DepthStateTest {
    private val kinds = listOf(DrawKind.Dim, DrawKind.Shadow, DrawKind.Card, DrawKind.Cart)

    /** Runs a frame like the renderer's draw loop; returns the state of the test at each draw. */
    private fun frame(d: DepthState): List<Pair<DrawKind, Boolean>> {
        d.reset()
        val seen = ArrayList<Pair<DrawKind, Boolean>>()
        for (k in kinds) { d.want(k == DrawKind.Slot || k == DrawKind.Card || k == DrawKind.Cart); seen += k to d.on }
        d.reset()
        return seen
    }

    @Test fun `the dim and the shadows are never drawn with the depth test on, in any frame`() {
        val set = ArrayList<Boolean>()
        val d = DepthState { set += it }
        repeat(5) { f -> frame(d).filter { it.first == DrawKind.Dim || it.first == DrawKind.Shadow }.forEach { assertFalse("frame $f ${it.first}", it.second) } }
        assertEquals("the card and cartridge are drawn with it on", listOf(true, true), frame(d).filter { it.first == DrawKind.Card || it.first == DrawKind.Cart }.map { it.second })
    }

    @Test fun `a frame that was cut short leaves it on, and the next frame still turns it off`() {
        val set = ArrayList<Boolean>()
        val d = DepthState { set += it }
        d.want(true)
        assertTrue(d.on)
        set.clear()
        d.reset()
        assertEquals("GL is told, whatever was believed", listOf(false), set)
        assertFalse(d.on)
    }
}
