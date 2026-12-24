package app.wiis.launcher.screenshots

import android.app.Application
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.wiis.launcher.ui.textCapped
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Breaker, round 2, ninth pass, on e4c9dbf (the 1.3x text cap).
 *
 * textCapped() builds ContextThemeWrapper(this, theme) with the SAME Resources.Theme as the base
 * context. A theme keeps the Resources it was made from, so a TextView (or any view) made from the
 * capped context reads its sp sizes through the uncapped theme metrics, not the 1.3x override.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class BreakerR2Break9TextCapTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    @Test fun aTextViewMadeFromTheCappedContextIsAsLargeAsAt13x() {
        RuntimeEnvironment.setFontScale(1.3f)
        val at13 = TextView(app).textSize
        RuntimeEnvironment.setFontScale(2f)
        val capped = TextView(app.textCapped()).textSize
        assertEquals("a view made from textCapped() at system 2x draws at the 1.3x size", at13, capped, 0.01f)
    }

    @Test fun at1xTheCapChangesNothing() {
        RuntimeEnvironment.setFontScale(1f)
        assertSame(app, app.textCapped())
    }
}
