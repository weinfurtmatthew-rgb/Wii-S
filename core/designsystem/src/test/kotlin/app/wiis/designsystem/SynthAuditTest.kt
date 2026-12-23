package app.wiis.designsystem

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Backend audit (0.8.2-i10): a theme file is user input (Settings > Theme > Import). Its sound
 * numbers reach Synth.render unchecked, from SoundEngine.reload on the app's coroutine scope, and
 * the theme is saved to theme.json before that runs, so a bad one repeats on every start.
 */
class SynthAuditTest {
    @Test fun `a theme sound that lasts ten minutes is not rendered into memory`() {
        val spec = ThemeSpec.parse("""{"sounds":{"events":{"move":{"notes":[440],"noteMs":600000,"decayMs":0}}}}""")
        val samples = Synth.render(spec.sounds.events.getValue("move"))
        assertTrue(
            "rendered ${samples.size} samples (${samples.size / Synth.SAMPLE_RATE} s, ${samples.size * 4 / (1024 * 1024)} MB of floats plus a WAV copy); an interface sound needs well under 10 s",
            samples.size <= Synth.SAMPLE_RATE * 10,
        )
    }
}
