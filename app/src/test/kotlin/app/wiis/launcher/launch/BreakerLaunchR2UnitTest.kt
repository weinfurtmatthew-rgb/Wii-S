package app.wiis.launcher.launch

import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.ThemeSpec
import app.wiis.designsystem.launch.LaunchFamily
import app.wiis.designsystem.launch.LaunchMode
import app.wiis.designsystem.launch.SceneParams
import app.wiis.designsystem.launch.TileRect
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Breaker round 2 (launch sequence R2): pure-JVM attacks on the plan, the pictures and the theme's launch tokens. */
class BreakerLaunchR2UnitTest {
    private val meshes = object : LaunchMeshes {
        override fun size(family: LaunchFamily) = floatArrayOf(1f, 1f, 1f)
        override fun labelAspect(family: LaunchFamily) = 1.0
    }

    private fun playing(params: SceneParams, needsBottom: Boolean): LaunchRun {
        val run = LaunchRun(1, "g", "Game", params, 0xFFE60012.toInt(), 18f, null, null, true, 0.0, needsBottom = needsBottom)
        val s = LaunchSequence()
        check(s.begin(run)); check(s.frameDrawn(LaunchSide.Top, 1, 0.0))
        if (needsBottom) check(s.frameDrawn(LaunchSide.Bottom, 1, 0.0))
        return s.current!!
    }

    /**
     * BREAK 4 (Medium). In the single-screen world (`playSingleScreen` after the bottom window was late, or no bottom screen) the bottom window is not
     * part of the world, yet `LaunchLayout.rect(Bottom)` falls back to the top rectangle and `LaunchFrame.plan` draws the whole scene. A bottom view that
     * finally gets its surface mid-run (it is active whenever any run exists) paints the top screen's picture, stretched to 538 x 468, on the bottom screen.
     * Repeat: bottom view slow (> 350 ms) at A; watch the bottom screen when it appears.
     */
    @Test fun `in the single-screen world the bottom window draws nothing`() {
        val params = SceneParams(LaunchTokens(), LaunchMode.On, LaunchFamily.Cart, false, true, TileRect(100.0, 120.0, 196.0, 196.0))
        val run = playing(params, needsBottom = false)
        val plan = FramePlan()
        LaunchFrame.plan(run, LaunchSide.Top, 700.0, meshes, plan)
        assertTrue("control: the top window draws", plan.count > 0)
        LaunchFrame.plan(run, LaunchSide.Bottom, 700.0, meshes, plan)
        assertEquals("the bottom window is not in this world", 0, plan.count)
    }

    private fun LaunchPictures.hasFace(key: String): Boolean = start(key) != null

    private fun face(left: Float = 10f) = LaunchPictures.Face(
        bounds = { floatArrayOf(left, 10f, left + 100f, 110f) }, layoutWidth = { 100 }, container = { intArrayOf(833, 468) },
        radiusDp = 18f, density = 1f, dark = false,
    )

    /**
     * BREAK 5 (Medium). `faces` is keyed by the game's key, but one game can have several tiles at once (the Jump back in card and the first tile of the
     * Recent row, a pinned tile, a board tile). The last to register wins, and when that one leaves composition (a row scrolls, a tab changes) it removes
     * nothing of the other but the other was already overwritten: the focused hero card has no face, so A starts the card from the middle of the screen
     * ("launch from Play") instead of from the tile, and it was never the focused one that was measured to begin with.
     */
    @Test fun `two tiles of one game - leaving composition of one keeps the other`() {
        val pictures = LaunchPictures()
        val hero = face(10f)
        val row = face(300f)
        pictures.register("g", hero)
        pictures.register("g", row)
        pictures.unregister("g", row)
        assertTrue("the hero tile is still on screen", pictures.hasFace("g"))
    }

    /**
     * BREAK 8 (Low). The colour strings in the launch group are not checked by `sanitized()`; `LaunchPalette.rgb` indexes a 6-character string and throws
     * on "#fff", "" or "#12345". The throw is on the GL thread: the renderer marks itself Unavailable for the whole process (both windows), so one
     * short hex in a theme turns the animation off until the process dies, with no message but a line in the report.
     */
    @Test fun `a short colour string in a theme does not throw in the palette`() {
        val fields = listOf("ambientTint", "contactColor", "slotColor", "slotLip", "slotInterior")
        val bad = listOf("#fff", "", "#12345", "red")
        val threw = ArrayList<String>()
        val out = FloatArray(LaunchPalette.FLOATS)
        for (f in fields) for (b in bad) {
            val spec = ThemeSpec.parse("""{"launch":{"$f":"$b"}}""")
            try {
                LaunchPalette.rgb(spec.launch.ambientTint, out, 0)
                LaunchPalette.cart(spec.launch, 0xFFE60012.toInt(), out)
                LaunchPalette.slot(spec.launch, 0xFFE60012.toInt(), out)
            } catch (e: Exception) { threw += "$f=\"$b\" -> ${e.javaClass.simpleName}" }
        }
        assertTrue("these theme values break the renderer: $threw", threw.isEmpty())
    }

    // ---- fuzz: malformed and hostile launch tokens must keep every number finite (control; expected to hold) ----

    @Test fun `hostile launch numbers keep every drawn number finite`() {
        val lenient = Json { allowSpecialFloatingPointValues = true; encodeDefaults = true; ignoreUnknownKeys = true }
        val base = lenient.encodeToJsonElement(LaunchTokens.serializer(), LaunchTokens()).jsonObject
        val numericKeys = base.filter { (k, v) -> v is JsonPrimitive && !v.isString && v.content.toDoubleOrNull() != null && k != "msaa" }.keys
        val hostile = listOf("-1000000000", "-1", "0", "1e-30", "1000000000", "3.4e38", "1e300", "-1e300", "NaN", "Infinity", "-Infinity")
        val failures = ArrayList<String>()
        val plan = FramePlan()
        val tiles = listOf<TileRect?>(null, TileRect(0.0, 0.0, 833.0, 468.0), TileRect(-500.0, -500.0, 2.0, 2.0), TileRect(800.0, 440.0, 400.0, 400.0))
        for (key in numericKeys) for (h in hostile) {
            val text = buildString {
                append("{")
                base.entries.forEachIndexed { i, (k, v) -> if (i > 0) append(","); append("\"$k\":").append(if (k == key) h else v.toString()) }
                append("}")
            }
            val tokens = try { lenient.decodeFromString(LaunchTokens.serializer(), text) } catch (e: Exception) { continue }
            for (mode in LaunchMode.entries) for (single in listOf(false, true)) for (tile in tiles) {
                val family = LaunchFamily.entries[(key.length + h.length) % LaunchFamily.entries.size]
                val params = try { SceneParams(tokens, mode, family, dark = single, singleScreen = single, tile = tile) } catch (e: Exception) { failures += "$key=$h construct ${e.javaClass.simpleName}"; continue }
                val run = playing(params, needsBottom = !single)
                var t = 0.0
                while (t <= run.marks.total + 50) {
                    for (side in LaunchSide.entries) {
                        try { LaunchFrame.plan(run, side, t, meshes, plan) } catch (e: Exception) { failures += "$key=$h t=$t ${e.javaClass.simpleName}"; break }
                        val bad = bad(plan)
                        if (bad != null) { failures += "$key=$h mode=$mode single=$single tile=$tile t=$t side=$side: $bad"; break }
                    }
                    t += 97.0
                }
            }
        }
        assertTrue("non-finite numbers reach the GL uniforms (first 10 of ${failures.size}): ${failures.distinct().take(10)}", failures.isEmpty())
    }

    private fun bad(plan: FramePlan): String? {
        fun ok(a: FloatArray) = a.all { it.isFinite() }
        if (!ok(plan.viewProjection) || !ok(plan.rect)) return "view-projection or rect"
        for (i in 0 until plan.count) {
            val c = plan.calls[i]
            if (!ok(c.model) || !ok(c.normal) || !ok(c.v) || !ok(c.crop) || !c.alpha.isFinite() || !c.w.isFinite() || !c.h.isFinite() || !c.radius.isFinite() || !c.led.isFinite() || !c.clipY.isFinite()) return "${c.kind} call"
        }
        return null
    }

    @Suppress("unused") private val unusedForImports: JsonObject = buildJsonObject { }
}
