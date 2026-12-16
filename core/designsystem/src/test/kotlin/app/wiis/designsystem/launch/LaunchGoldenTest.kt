package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Check 32: the Kotlin scene and the workbench's JavaScript scene give the same numbers. This test
 * writes the Kotlin side's numbers to design/tools/launch-golden.json; design/tools/check-launch.js
 * reads that file and compares the JavaScript scene to it within 1e-4. The file is committed, so a
 * change to the scene fails here until the golden is rewritten:
 *   UPDATE_LAUNCH_GOLDEN=true ./gradlew :core:designsystem:testDebugUnitTest --tests '*LaunchGoldenTest'
 */
class LaunchGoldenTest {
    private val file = File("../../design/tools/launch-golden.json")
    private val tokens = LaunchTokens()

    private class Case(val mode: LaunchMode, val family: LaunchFamily, val dark: Boolean, val single: Boolean, val tile: TileRect?)

    private val cases = listOf(
        Case(LaunchMode.On, LaunchFamily.Cart, false, false, TileRect(100.0, 130.0, 196.0, 196.0)),
        Case(LaunchMode.On, LaunchFamily.Disc, true, false, TileRect(560.0, 40.0, 132.0, 132.0)),
        Case(LaunchMode.On, LaunchFamily.Card, false, false, null),
        Case(LaunchMode.On, LaunchFamily.Umd, false, true, TileRect(40.0, 90.0, 360.0, 190.0)),
        Case(LaunchMode.Short, LaunchFamily.Cart, false, false, TileRect(100.0, 130.0, 196.0, 196.0)),
        Case(LaunchMode.Short, LaunchFamily.Disc, false, true, TileRect(300.0, 300.0, 96.0, 96.0)),
        Case(LaunchMode.Short, LaunchFamily.HandheldWide, true, false, TileRect(100.0, 130.0, 196.0, 196.0)),
    )

    private fun num(v: Double): String = String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    private fun render(): String {
        val sb = StringBuilder()
        sb.append("{\"fields\":[").append(SceneState.FIELDS.joinToString(",") { "\"$it\"" }).append("],\"cases\":[")
        val state = SceneState(); val arr = DoubleArray(SceneState.FIELDS.size)
        cases.forEachIndexed { ci, c ->
            val p = SceneParams(tokens, c.mode, c.family, c.dark, c.single, c.tile)
            val times = (0..40).map { it * p.marks.total / 40 }
            if (ci > 0) sb.append(",")
            sb.append("{\"mode\":\"${c.mode.name.lowercase()}\",\"shape\":\"${c.family.key}\",\"dark\":${c.dark},\"single\":${c.single},")
            sb.append("\"tile\":").append(c.tile?.let { "[${num(it.x)},${num(it.y)},${num(it.w)},${num(it.h)}]" } ?: "null").append(",")
            sb.append("\"times\":[").append(times.joinToString(",") { num(it) }).append("],\"values\":[")
            times.forEachIndexed { i, t ->
                LaunchScene.evaluate(t, p, state); state.toArray(arr)
                if (i > 0) sb.append(",")
                sb.append("[").append(arr.joinToString(",") { num(it) }).append("]")
            }
            sb.append("]}")
        }
        sb.append("]}\n")
        return sb.toString()
    }

    @Test fun `the golden file holds the Kotlin scene's numbers`() {
        val now = render()
        if (System.getenv("UPDATE_LAUNCH_GOLDEN") == "true" || !file.exists()) file.writeText(now)
        assertEquals("design/tools/launch-golden.json is stale: rewrite it by running the tests with UPDATE_LAUNCH_GOLDEN=true in the environment and run design/tools/check-launch.js", file.readText(), now)
        assertTrue(cases.size >= 6 && (0..40).count() >= 40)
    }
}
