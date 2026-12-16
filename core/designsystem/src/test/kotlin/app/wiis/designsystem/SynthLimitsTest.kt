package app.wiis.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The limits on a theme's sounds (Proposed L1): a bad theme.json heals on the next start, and the workbench agrees. */
class SynthLimitsTest {
    private fun sound(json: String) = ThemeSpec.parse("""{"sounds":{"events":{"move":$json}}}""").sounds.events.getValue("move")

    @Test fun `ten minutes of note is cut to the limits`() {
        val samples = Synth.render(sound("""{"notes":[440],"noteMs":600000,"decayMs":0}"""))
        assertTrue(samples.size <= Synth.SAMPLE_RATE * 5)
        assertEquals(88_200, samples.size)
    }

    @Test fun `a million notes render fast and within five seconds`() {
        val notes = List(1_000_000) { 1e30f }
        val started = System.nanoTime()
        val samples = Synth.render(SynthSpec(notes = notes, noteMs = 600_000, decayMs = 0))
        assertTrue("took ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 1_000_000_000L)
        assertTrue(samples.size <= Synth.SAMPLE_RATE * 5)
    }

    @Test fun `absurd numbers never give NaN and the wav never throws`() {
        val specs = listOf(
            SynthSpec(sweep = 1e30f), SynthSpec(sweep = Float.NaN), SynthSpec(notes = listOf(1e30f, Float.NaN, Float.POSITIVE_INFINITY, -5f)),
            SynthSpec(noise = Float.NaN, volume = Float.NaN, lowpass = Float.NaN), SynthSpec(noteMs = Int.MAX_VALUE, decayMs = Int.MAX_VALUE, attackMs = Int.MAX_VALUE),
            SynthSpec(noteMs = Int.MIN_VALUE, decayMs = Int.MIN_VALUE, attackMs = Int.MIN_VALUE, notes = emptyList()),
        )
        for (spec in specs) {
            val out = Synth.render(spec)
            assertTrue(out.isNotEmpty() && out.size <= Synth.SAMPLE_RATE * 5)
            assertFalse(out.any { it.isNaN() || it.isInfinite() })
            Synth.wav(out)
        }
        Synth.wav(floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, 0.5f))
    }

    @Test fun `an over-limit sound matches the workbench`() {
        // Checksums printed by the workbench's synth() (length, sum, sum of |x|); see design/workbench.html.
        val over = Synth.render(SynthSpec("saw", listOf(440f, 660f, 880f), 3000, 5000, 4000, 1e30f, 8000f, 0.2f, 0.5f))
        assertEquals(220_500, over.size)
        assertEquals(-3.289229, over.sumOf { it.toDouble() }, 5e-2)
        assertEquals(7820.305198, over.sumOf { kotlin.math.abs(it).toDouble() }, 5e-2)
        val long = Synth.render(SynthSpec("triangle", listOf(440f), 600_000, 2, 0, 0f, 8000f, 0f, 0.5f))
        assertEquals(88_200, long.size)
        assertEquals(0.264498, long.sumOf { it.toDouble() }, 5e-2)
        assertEquals(22014.348249, long.sumOf { kotlin.math.abs(it).toDouble() }, 5e-2)
    }
}
