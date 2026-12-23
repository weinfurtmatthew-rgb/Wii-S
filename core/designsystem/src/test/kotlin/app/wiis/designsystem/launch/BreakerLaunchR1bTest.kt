package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTimes
import app.wiis.designsystem.LaunchTokens
import app.wiis.designsystem.ThemeSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Breaker proofs for launch round 1, second round (branch breaker-launch-r1b). Written to FAIL on the code as built:
 * a failure is a break. Names start with the break's id (see the report). No app code is changed.
 */
class BreakerLaunchR1bTest {
    private val defaults = LaunchTokens()
    private fun theme(launch: String): LaunchTokens = ThemeSpec.parse("""{"launch":$launch}""").launch
    private fun params(
        k: LaunchTokens, mode: LaunchMode = LaunchMode.On, family: LaunchFamily = LaunchFamily.Cart,
        dark: Boolean = false, single: Boolean = false, tile: TileRect? = TileRect(100.0, 130.0, 196.0, 196.0),
    ) = SceneParams(k, mode, family, dark, single, tile)

    private fun nonFinite(s: SceneState): List<String> {
        val a = DoubleArray(SceneState.FIELDS.size); s.toArray(a)
        return SceneState.FIELDS.filterIndexed { i, _ -> !a[i].isFinite() }
    }

    // ------------------------------------------------------------------ L1: sanitized() leaves most numeric tokens unchecked

    /** L1: keyZ 0 (a light pointing along the glass) makes every shadow number NaN or infinite; nothing sanitizes it. */
    @Test fun `L1 a theme cannot make the scene non-finite through the light or the scale tokens`() {
        val bad = ArrayList<String>()
        val cases = listOf(
            """{"keyZ":0}""", """{"cardScale":0}""", """{"cardMinDp":1e30}""", """{"glowRadiusDp":-5}""", """{"dropSplit":2}""",
            """{"cardLiftZ":1400}""", """{"cartShowZ":1400}""", """{"shortLiftDp":1400}""", """{"cardCenterX":0}""",
        )
        for (json in cases) {
            val k = theme(json)
            for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) {
                val p = params(k, mode, family)
                val s = SceneState()
                var t = 0.0
                var first: String? = null
                while (t <= p.marks.total && first == null) {
                    LaunchScene.evaluate(t, p, s)
                    val nf = nonFinite(s)
                    if (nf.isNotEmpty()) first = "$json $mode $family at ${t.toInt()} ms: $nf"
                    t += 20.0
                }
                if (first != null) { bad += first; break }
            }
        }
        assertEquals("themes that leave a non-finite scene (a NaN is a black or garbage frame on the GPU)", emptyList<String>(), bad)
    }

    /** L2: a card lifted to the camera's own distance passes through the eye; it fills the screen (a full-screen flash) and then flips. */
    @Test fun `L2 no theme can put the card or the cartridge past the camera`() {
        val k = theme("""{"cardLiftZ":1390,"cartShowZ":1500}""")
        for (mode in LaunchMode.entries) {
            val p = params(k, mode)
            val s = SceneState()
            var worstZ = Double.NEGATIVE_INFINITY
            var t = 0.0
            while (t <= p.marks.total) {
                LaunchScene.evaluate(t, p, s); worstZ = max(worstZ, max(s.cardZ, s.cartZ)); t += 5.0
            }
            assertTrue("$mode: an object reached z=$worstZ of the eye at ${p.tokens.eyeDp}", worstZ < p.tokens.eyeDp * 0.9)
        }
    }

    /** L3: a shape size of 100000 dp is accepted (only finite and positive are checked), so the cartridge covers both screens for the whole sequence. */
    @Test fun `L3 sizes with huge numbers are limited`() {
        val k = theme("""{"sizes":{"cart":[100000,100000,100000]}}""")
        val size = LaunchFamily.Cart.size(k)
        assertTrue("a cart of ${size} dp is accepted; it would cover both screens for the whole sequence", size.all { it <= 1000f })
    }

    // ------------------------------------------------------------------ L4: the brightness rule for every shape, both modes, over every interface level

    /** The rule as the plan states it, applied per 1 s window: the screen-wide brightness reverses direction at most twice. */
    @Test fun `L4 the flashing rule holds for every mode, shape, light and interface level`() {
        val bad = ArrayList<String>()
        for (mode in LaunchMode.entries) for (family in LaunchFamily.entries) for (dark in listOf(false, true)) for (ui in listOf(0.0, 0.08, 0.5, 0.92, 1.0)) {
            if (dark && ui > 0.5) continue // a dark appearance over a near-white interface is L4b
            val p = params(defaults, mode, family, dark)
            val s = SceneState()
            val n = (p.marks.total / 5).toInt() + 1
            val b = DoubleArray(n) { LaunchScene.brightness(it * 5.0, p, s, ui) }
            var worstStep = 0.0
            for (i in 10 until n) worstStep = max(worstStep, abs(b[i] - b[i - 10]))
            if (worstStep > 0.15 + 1e-9) bad += "$mode $family dark=$dark ui=$ui: $worstStep in 50 ms"
            // direction reversals of at least 2 percent, in every 1 s window
            val dir = ArrayList<Pair<Int, Int>>()
            var last = 0
            for (i in 1 until n) { val d = b[i] - b[i - 1]; val sgn = if (d > 0.0005) 1 else if (d < -0.0005) -1 else 0; if (sgn != 0 && sgn != last) { dir += i to sgn; last = sgn } }
            for (w in 0 until n step 20) {
                val inWindow = dir.count { it.first in w until w + 200 }
                if (inWindow > 3) { bad += "$mode $family dark=$dark ui=$ui: ${inWindow - 1} reversals in 1 s at ${w * 5} ms"; break }
            }
        }
        assertEquals("flashing rule breaks", emptyList<String>(), bad)
    }

    /** L4b: the dark dim (0.70) over a bright interface in a dark appearance (a theme whose dark palette is light) steps over 15 percent in 50 ms. */
    @Test fun `L4b the dark dim over a bright interface stays under 15 percent in 50 ms`() {
        val bad = ArrayList<String>()
        for (mode in LaunchMode.entries) for (ui in listOf(0.92, 1.0)) {
            val p = params(defaults, mode, LaunchFamily.Cart, dark = true)
            val s = SceneState()
            val n = (p.marks.total / 5).toInt() + 1
            val b = DoubleArray(n) { LaunchScene.brightness(it * 5.0, p, s, ui) }
            var worst = 0.0
            for (i in 10 until n) worst = max(worst, abs(b[i] - b[i - 10]))
            if (worst > 0.15 + 1e-9) bad += "$mode ui=$ui: $worst"
        }
        assertEquals("dark dim steps", emptyList<String>(), bad)
    }

    // ------------------------------------------------------------------ L5: GlbMesh mutation fuzz of the committed files

    private fun launchAssets(): List<File> {
        val dir = listOf("src/main/assets/launch", "core/designsystem/src/main/assets/launch").map { File(it) }.first { it.isDirectory }
        return dir.listFiles { f -> f.name.endsWith(".glb") }!!.sortedBy { it.name }
    }

    /**
     * L5: a mutated .glb must parse, or throw IllegalArgumentException; never another Throwable, never take over a second, never
     * hand back a mesh whose data would crash the renderer (indices out of range, non-finite positions).
     */
    @Test fun `L5 random mutations of the committed meshes give a parse or an IllegalArgumentException`() = mutationFuzz(finiteToo = false)

    /** L5b: the same mutations; a mesh that parses must also hold finite numbers (a NaN or infinity in a vertex is a missing or smeared shape on the GPU). */
    @Test fun `L5b a mutated mesh that parses holds only finite numbers`() = mutationFuzz(finiteToo = true)

    private fun mutationFuzz(finiteToo: Boolean) {
        val rnd = Random(20261219)
        val problems = ArrayList<String>()
        var parsed = 0; var refused = 0
        for (f in launchAssets()) {
            val good = f.readBytes()
            repeat(1500) { round ->
                val b = good.copyOf()
                val kind = rnd.nextInt(6)
                when (kind) {
                    0 -> repeat(1 + rnd.nextInt(8)) { b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte() }
                    1 -> { val i = rnd.nextInt(b.size - 4); val v = intArrayOf(0, -1, Int.MAX_VALUE, Int.MIN_VALUE, 0x10000, 7, -8)[rnd.nextInt(7)]; ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).putInt(i, v) }
                    2 -> mutateJson(good, rnd)?.let { m -> System.arraycopy(m, 0, b, 0, min(m.size, b.size)) }
                    3 -> { /* truncate */ }
                    4 -> { val i = rnd.nextInt(b.size); b[i] = (b[i].toInt() xor (1 shl rnd.nextInt(8))).toByte() }
                    else -> { val i = rnd.nextInt(b.size - 4); ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).putFloat(i, floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, 1e30f, -1e30f)[rnd.nextInt(4)]) }
                }
                val input = if (kind == 3) b.copyOf(rnd.nextInt(b.size)) else b
                val t0 = System.nanoTime()
                try {
                    val m = GlbMesh.parse(input)
                    parsed++
                    val (v, ix) = m.interleaved()
                    val verts = v.size / GlbMesh.FLOATS_PER_VERTEX
                    if (ix.any { it < 0 || it >= verts }) problems += "${f.name} #$round kind $kind: parsed, an index is outside the vertex buffer"
                    else if (finiteToo && v.any { !it.isFinite() }) problems += "${f.name} #$round kind $kind: parsed with non-finite vertex data (NaN or infinity reaches the GPU)"
                } catch (e: IllegalArgumentException) {
                    refused++
                } catch (e: Throwable) {
                    problems += "${f.name} #$round kind $kind: ${e::class.java.simpleName}: ${e.message?.take(80)}"
                }
                if (System.nanoTime() - t0 > 1_000_000_000L) problems += "${f.name} #$round kind $kind: took over a second"
            }
        }
        assertEquals("parsed=$parsed refused=$refused; mutations that did something else", emptyList<String>(), problems.distinct().take(12))
    }

    /** Replaces a number in the JSON chunk by a hostile one and rewrites the length, so the mutation reaches the checks past the container. */
    private fun mutateJson(good: ByteArray, rnd: Random): ByteArray? {
        val bb = ByteBuffer.wrap(good).order(ByteOrder.LITTLE_ENDIAN)
        val jl = bb.getInt(12)
        val json = String(good, 20, jl, Charsets.UTF_8)
        val numbers = Regex("-?\\d+").findAll(json).toList()
        if (numbers.isEmpty()) return null
        val m = numbers[rnd.nextInt(numbers.size)]
        val repl = listOf("0", "-1", "1", "2147483647", "4294967296", "9223372036854775807", "-9223372036854775808", "99999999999999999999", "1e400", "0.5", "1000001")[rnd.nextInt(11)]
        var nj = json.replaceRange(m.range, repl)
        while (nj.toByteArray().size % 4 != 0) nj += " "
        val jb = nj.toByteArray()
        val rest = good.copyOfRange(20 + jl, good.size)
        val out = ByteBuffer.allocate(20 + jb.size + rest.size).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(out.capacity()).putInt(jb.size).putInt(0x4E4F534A).put(jb).put(rest)
        return out.array()
    }

    /** L6: JSON nested a few thousand deep inside a valid container must not raise a StackOverflowError (an Error, not an Exception). */
    @Test fun `L6 deeply nested JSON in the mesh file is refused with IllegalArgumentException`() {
        for (depth in listOf(2_000, 20_000, 200_000)) {
            val json = "[".repeat(depth) + "]".repeat(depth)
            var j = json.toByteArray(); while (j.size % 4 != 0) j += ' '.code.toByte()
            val bin = ByteArray(4)
            val out = ByteBuffer.allocate(12 + 8 + j.size + 8 + bin.size).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(0x46546C67).putInt(2).putInt(out.capacity()).putInt(j.size).putInt(0x4E4F534A).put(j).putInt(bin.size).putInt(0x004E4942).put(bin)
            try { GlbMesh.parse(out.array()); fail("depth $depth parsed") } catch (e: IllegalArgumentException) { /* fine */ } catch (e: Throwable) {
                fail("depth $depth: ${e::class.java.simpleName} (not an IllegalArgumentException)")
            }
        }
    }

    /** L7: an accessor offset near Long.MAX wraps the bounds arithmetic (within + count * size); the reader then parses garbage from another place or throws something else. */
    @Test fun `L7 an accessor byteOffset that overflows the bounds check is refused`() {
        fun glb(posOffset: String): ByteArray {
            val json = """{"asset":{"version":"2.0"},"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"TEXCOORD_0":2},"indices":3,"material":0}]}],
              "materials":[{"name":"plastic"}],
              "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","byteOffset":$posOffset},
                {"bufferView":1,"componentType":5126,"count":3,"type":"VEC3"},{"bufferView":2,"componentType":5126,"count":3,"type":"VEC2"},
                {"bufferView":3,"componentType":5123,"count":3,"type":"SCALAR"}],
              "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":36},{"buffer":0,"byteOffset":72,"byteLength":24},{"buffer":0,"byteOffset":96,"byteLength":6}],
              "buffers":[{"byteLength":104}]}"""
            var j = json.toByteArray(); while (j.size % 4 != 0) j += ' '.code.toByte()
            val o = ByteArrayOutputStream()
            fun f(vararg v: Float) = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { b -> v.forEach { b.putFloat(it) } }.array()
            o.write(f(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)); o.write(f(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)); o.write(f(0f, 0f, 1f, 0f, 0f, 1f))
            o.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putShort(0).putShort(1).putShort(2).array())
            val bin = o.toByteArray()
            val out = ByteBuffer.allocate(12 + 8 + j.size + 8 + bin.size).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(0x46546C67).putInt(2).putInt(out.capacity()).putInt(j.size).putInt(0x4E4F534A).put(j).putInt(bin.size).putInt(0x004E4942).put(bin)
            return out.array()
        }
        val bad = ArrayList<String>()
        for (off in listOf("9223372036854775800", "9223372036854775807", "4294967296", "4294967300")) {
            try { GlbMesh.parse(glb(off)).let { m -> bad += "byteOffset $off parsed: first position ${m.primitives[0].positions.take(3)}" } } catch (e: IllegalArgumentException) { /* fine */ } catch (e: Throwable) { bad += "byteOffset $off: ${e::class.java.simpleName}" }
        }
        assertEquals("overflowing offsets that were not refused", emptyList<String>(), bad)
    }

    /** L8: a label aspect of zero, NaN or negative in the file (extras) reaches labelCrop and the shader as a divide by zero. */
    @Test fun `L8 a mesh whose labelAspect is not a positive number is refused or repaired`() {
        // Build from a real file: swap the number in extras.
        val f = launchAssets().first { it.name == "cart.glb" }.readBytes()
        val bb = ByteBuffer.wrap(f).order(ByteOrder.LITTLE_ENDIAN)
        val jl = bb.getInt(12)
        val json = String(f, 20, jl, Charsets.UTF_8)
        val m = Regex("\"labelAspect\"\\s*:\\s*[-0-9.eE]+").find(json) ?: run { fail("no labelAspect in cart.glb"); return }
        val bad = ArrayList<String>()
        for (v in listOf("0", "-2", "1e-300", "1e300")) {
            var nj = json.replaceRange(m.range, "\"labelAspect\":$v"); while (nj.toByteArray().size % 4 != 0) nj += " "
            val jb = nj.toByteArray(); val rest = f.copyOfRange(20 + jl, f.size)
            val out = ByteBuffer.allocate(20 + jb.size + rest.size).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(0x46546C67).putInt(2).putInt(out.capacity()).putInt(jb.size).putInt(0x4E4F534A).put(jb).put(rest)
            try {
                val mesh = GlbMesh.parse(out.array())
                if (!(mesh.labelAspect > 1e-3 && mesh.labelAspect < 1e3)) bad += "labelAspect $v accepted as ${mesh.labelAspect}"
            } catch (e: IllegalArgumentException) { /* refused: fine */ }
        }
        assertEquals("labelAspect values accepted", emptyList<String>(), bad)
    }

    // ------------------------------------------------------------------ L9: Kotlin and JavaScript limits agree (differential fuzz)

    private val timesKeys = listOf("flyMs", "unboxMs", "slideOutMs", "cardFadeAtMs", "cardFadeMs", "dropMs", "dropInMs", "seatMs", "clickMs", "glowMs", "fadeAtMs", "fadeMs", "dimMs", "slotInAtMs", "slotInMs", "cancelUntilMs")
    private val tokenKeys = listOf("eyeDp", "near", "far", "reverseSpeed", "glowPeak")
    // Ordinary numbers, including every edge of every limit (floors, ceilings, negatives, the extremes of Int and of Float).
    private val intPool = listOf("0", "-1", "1", "7", "249", "250", "299", "300", "301", "420", "1299", "1300", "1999", "2000", "59999", "60000", "60001", "100000", "-5000", "2147483647", "-2147483648")
    private val floatPool = listOf("0", "-1", "1", "0.5", "0.55", "0.5500001", "1400", "4000", "99", "100", "101", "3999", "-0.0", "1e-30", "1e30", "3.4e38")
    // Odd tokens a hand-edited or generated theme file can hold.
    private val intOdd = listOf("null", "\"12\"", "420.7", "1e3", "true", "[]", "{}", "99999999999")
    private val floatOdd = listOf("null", "\"1400\"", "\"abc\"", "1e39", "-1e39", "1e-50", "true", "[]", "{}")

    private fun times(t: LaunchTimes, prefix: String, out: MutableMap<String, Double>) {
        out["$prefix.flyMs"] = t.flyMs.toDouble(); out["$prefix.unboxMs"] = t.unboxMs.toDouble(); out["$prefix.slideOutMs"] = t.slideOutMs.toDouble()
        out["$prefix.cardFadeAtMs"] = t.cardFadeAtMs.toDouble(); out["$prefix.cardFadeMs"] = t.cardFadeMs.toDouble(); out["$prefix.dropMs"] = t.dropMs.toDouble()
        out["$prefix.dropInMs"] = t.dropInMs.toDouble(); out["$prefix.seatMs"] = t.seatMs.toDouble(); out["$prefix.clickMs"] = t.clickMs.toDouble()
        out["$prefix.glowMs"] = t.glowMs.toDouble(); out["$prefix.fadeAtMs"] = t.fadeAtMs.toDouble(); out["$prefix.fadeMs"] = t.fadeMs.toDouble()
        out["$prefix.dimMs"] = t.dimMs.toDouble(); out["$prefix.slotInAtMs"] = t.slotInAtMs.toDouble(); out["$prefix.slotInMs"] = t.slotInMs.toDouble()
        out["$prefix.cancelUntilMs"] = t.cancelUntilMs.toDouble()
    }

    private fun kotlinNumbers(k: LaunchTokens): Map<String, Double> {
        val o = LinkedHashMap<String, Double>()
        o["eyeDp"] = k.eyeDp.toDouble(); o["near"] = k.near.toDouble(); o["far"] = k.far.toDouble(); o["reverseSpeed"] = k.reverseSpeed.toDouble(); o["glowPeak"] = k.glowPeak.toDouble()
        for ((mode, t) in listOf("on" to k.on, "short" to k.short)) {
            times(t, mode, o)
            val m = LaunchMarks(t)
            o["$mode.click"] = m.click; o["$mode.total"] = m.total
        }
        return o
    }

    private fun full(t: LaunchTimes): LinkedHashMap<String, String> = linkedMapOf(
        "flyMs" to "${t.flyMs}", "unboxMs" to "${t.unboxMs}", "slideOutMs" to "${t.slideOutMs}", "cardFadeAtMs" to "${t.cardFadeAtMs}", "cardFadeMs" to "${t.cardFadeMs}",
        "dropMs" to "${t.dropMs}", "dropInMs" to "${t.dropInMs}", "seatMs" to "${t.seatMs}", "clickMs" to "${t.clickMs}", "glowMs" to "${t.glowMs}",
        "fadeAtMs" to "${t.fadeAtMs}", "fadeMs" to "${t.fadeMs}", "dimMs" to "${t.dimMs}", "slotInAtMs" to "${t.slotInAtMs}", "slotInMs" to "${t.slotInMs}", "cancelUntilMs" to "${t.cancelUntilMs}",
    )

    /** Fuzz cases: both timeline groups written whole (so both sides start from the same numbers), some values replaced. [hostile] uses the odd tokens. */
    private fun cases(hostile: Boolean, n: Int, seed: Long): List<String> {
        val rnd = Random(seed)
        val ints = if (hostile) intOdd else intPool
        val floats = if (hostile) floatOdd else floatPool
        val out = ArrayList<String>()
        repeat(n) {
            val tokens = LinkedHashMap<String, String>()
            val on = full(defaults.on); val sh = full(defaults.short)
            repeat(1 + rnd.nextInt(5)) {
                if (rnd.nextInt(4) == 0) tokens[tokenKeys[rnd.nextInt(tokenKeys.size)]] = floats[rnd.nextInt(floats.size)]
                else (if (rnd.nextBoolean()) on else sh)[timesKeys[rnd.nextInt(timesKeys.size)]] = ints[rnd.nextInt(ints.size)]
            }
            fun obj(m: Map<String, String>) = "{" + m.entries.joinToString(",") { "\"${it.key}\":${it.value}" } + "}"
            tokens["on"] = obj(on); tokens["short"] = obj(sh)
            out += obj(tokens)
        }
        return out
    }

    /** Runs [cases] through ThemeSpec.parse (the app) and through the workbench's merge and LaunchJS.sanitize (node). Returns (disagreements, texts the app refuses). */
    private fun differential(cases: List<String>, name: String): Pair<List<String>, List<String>> {
        val script = listOf("../../design/tools/diff-sanitize.js", "design/tools/diff-sanitize.js").map { File(it) }.first { it.exists() }
        val dir = File("build/breaker-diff").also { it.mkdirs() }
        val inFile = File(dir, "$name-cases.json"); val outFile = File(dir, "$name-js.json")
        val reasons = HashMap<Int, String>()
        val kotlinResults = cases.mapIndexed { i, text ->
            try { kotlinNumbers(theme(text)) } catch (e: Exception) { reasons[i] = e.message?.take(90) ?: e::class.java.simpleName; null }
        }
        inFile.writeText(buildJsonArray { cases.forEach { add(buildJsonObject { put("launch", Json.parseToJsonElement(it)) }) } }.toString())
        val proc = ProcessBuilder("node", script.absolutePath, inFile.absolutePath, outFile.absolutePath).redirectErrorStream(true).start()
        val log = proc.inputStream.bufferedReader().readText()
        assertTrue("node failed: $log", proc.waitFor(60, TimeUnit.SECONDS) && proc.exitValue() == 0)
        val out = Json.parseToJsonElement(outFile.readText()).jsonObject["out"]!!.jsonArray
        val mismatches = ArrayList<String>(); val refused = ArrayList<String>()
        for (i in cases.indices) {
            val o = out[i].jsonObject
            if (o["ok"]!!.jsonPrimitive.booleanOrNull != true) { mismatches += "JS threw (${o["error"]}) on ${cases[i].take(60)}"; continue }
            val kn = kotlinResults[i]
            if (kn == null) { refused += "${reasons[i]}"; continue }
            val r = o["r"]!!.jsonObject
            val diff = kn.entries.firstOrNull { (key, kv) -> r[key]?.jsonPrimitive?.doubleOrNull?.let { abs(kv - it) > max(1e-4, abs(kv) * 1e-6) } == true }
            if (diff != null) {
                val odd = Regex("\"(\\w+)\":(null|\"[^\"]*\"|-?[0-9.]+e[-0-9]+|420\\.7|true|\\[\\]|\\{\\}(?=[,}])|99999999999)").findAll(cases[i]).joinToString(" ") { it.value }
                mismatches += "${diff.key}: kotlin=${diff.value} js=${r[diff.key]} (tokens: $odd)"; continue
            }
            for (mode in listOf(LaunchMode.On, LaunchMode.Short)) {
                val kk = theme(cases[i]); val m = LaunchTimeline.marks(kk, mode); val key = mode.name.lowercase()
                val kA = LaunchTimeline.canCancel(kk, mode, m.click - 1); val kB = LaunchTimeline.canCancel(kk, mode, m.click)
                val jA = r["$key.cancelAtClickMinus1"]?.jsonPrimitive?.booleanOrNull; val jB = r["$key.cancelAtClick"]?.jsonPrimitive?.booleanOrNull
                if (kA != jA || kB != jB) mismatches += "$key cancel at click-1/click kotlin=($kA,$kB) js=($jA,$jB)"
            }
        }
        File(dir, "$name-report.txt").writeText("DISAGREE\n" + mismatches.joinToString("\n") + "\nREFUSED\n" + refused.joinToString("\n"))
        return mismatches to refused
    }

    private fun nodeAvailable(): Boolean = runCatching { ProcessBuilder("node", "--version").start().waitFor() == 0 }.getOrDefault(false)

    /** L9: for ordinary numbers (every edge of every limit) the app's and the workbench's limits give the same times, camera, glow and cancel flags. A control: it holds. */
    @Test fun `L9 the Kotlin and JavaScript limits agree for ordinary numbers`() {
        assumeTrue("node needed", nodeAvailable())
        val (mismatches, refused) = differential(cases(false, 1500, 77), "ordinary")
        assertEquals("disagreements of ${mismatches.size}", emptyList<String>(), mismatches.take(6))
        assertEquals("refused by the app", emptyList<String>(), refused.take(6))
    }

    /** L9b: the same theme text gives the same limits when it holds a null, a quoted number, a float for an Int, or a Float that under- or overflows. */
    @Test fun `L9b the Kotlin and JavaScript limits agree for null, quoted and out-of-range tokens`() {
        assumeTrue("node needed", nodeAvailable())
        val (mismatches, _) = differential(cases(true, 1500, 78), "hostile")
        assertEquals("the two sides disagree on ${mismatches.size} of 1500 themes (first 6)", emptyList<String>(), mismatches.take(6))
    }

    /** L9c: a theme that sets one value in "short" gets the On timeline's numbers for every other short value (LaunchTimes' defaults are On's). */
    @Test fun `L9c a partial short group keeps the Short defaults for what it leaves out`() {
        val k = theme("""{"short":{"fadeMs":500}}""")
        assertEquals("short.unboxMs (Short has no unboxing)", 0, k.short.unboxMs)
        assertEquals("short.flyMs", defaults.short.flyMs, k.short.flyMs)
        assertEquals("short.dropMs", defaults.short.dropMs, k.short.dropMs)
        assertEquals("short.cancelUntilMs", defaults.short.cancelUntilMs, k.short.cancelUntilMs)
        assertEquals("short.glowMs", defaults.short.glowMs, k.short.glowMs)
    }

    /** L10: the workbench's proposal and the app's defaults must be the same numbers (the launch group). */
    @Test fun `L10 the workbench proposal equals the app defaults`() {
        val html = listOf("../../design/workbench.html", "design/workbench.html").map { File(it) }.firstOrNull { it.exists() }
        assumeTrue("workbench.html needed", html != null)
        val text = html!!.readText()
        val proposal = Json.parseToJsonElement(Regex("<script type=\"application/json\" id=\"proposal\">([\\s\\S]*?)</script>").find(text)!!.groupValues[1]).jsonObject["launch"]!!.jsonObject
        val app = Json.parseToJsonElement(ThemeSpec.json.encodeToString(LaunchTokens.serializer(), LaunchTokens())).jsonObject
        val diffs = ArrayList<String>()
        for ((k, v) in app) {
            val p = proposal[k]
            if (p == null) { diffs += "$k missing in the workbench"; continue }
            if (v is JsonPrimitive && p is JsonPrimitive && v.doubleOrNull != null && p.doubleOrNull != null) { if (abs(v.doubleOrNull!! - p.doubleOrNull!!) > 1e-6) diffs += "$k app=$v workbench=$p" }
            else if (v.toString() != p.toString() && v !is JsonObject && v !is JsonArray) diffs += "$k app=$v workbench=$p"
        }
        for (k in proposal.keys) if (k !in app) diffs += "$k only in the workbench"
        assertEquals(emptyList<String>(), diffs)
    }
}
