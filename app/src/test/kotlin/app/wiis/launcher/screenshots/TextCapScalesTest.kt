package app.wiis.launcher.screenshots

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wiis.launcher.CrashLog
import app.wiis.launcher.companion.CompanionActivity
import app.wiis.launcher.home.HomeActivity
import app.wiis.launcher.home.WidgetNote
import app.wiis.launcher.ui.MAX_FONT_SCALE
import app.wiis.launcher.ui.WiisRoot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit

/**
 * Ninth pass of round 2 on the 1.3x text cap (e4c9dbf): below 1.3x the system size is used unchanged
 * (0.85x, 1x, 1.15x), above it every window draws at 1.3x. Covers the windows the cap test does not:
 * the crash screen's toast, the widget note, and the sizes below the cap.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TextCapScalesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun run(ms: Long) = repeat((ms / 100).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        Thread.sleep(5)
    }

    private val scales = listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 2f)

    private fun texts(): List<Triple<String, Float, Float>> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { node ->
                val out = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
                val input = out.firstOrNull()?.layoutInput ?: return@mapNotNull null
                val px = if (input.style.fontSize.isSp) with(input.density) { input.style.fontSize.toPx() } else 0f
                Triple(input.text.text, px, input.density.fontScale)
            }

    /** Below the cap the system size is used as it is; above it, every word is laid out at the cap. */
    private fun checkScale(window: String, drawn: Map<Float, List<Triple<String, Float, Float>>>) {
        val at13 = drawn.getValue(1.3f).groupBy({ it.first }, { Math.round(it.second * 100) }).mapValues { it.value.toSet() }
        for ((scale, list) in drawn) {
            assertTrue("$window draws no words at $scale", list.isNotEmpty())
            for ((words, px, used) in list) {
                assertEquals("$window at system $scale: '$words' is laid out at ${minOf(scale, MAX_FONT_SCALE)}", minOf(scale, MAX_FONT_SCALE), used, 0.001f)
                if (scale > MAX_FONT_SCALE && words in at13) assertTrue("$window at system $scale: '$words' is $px px, not as at 1.3x", Math.round(px * 100) in at13.getValue(words))
            }
        }
        // Below the cap the size grows with the system: the same word is no smaller at 1.15x than at 1x, nor at 1x than at 0.85x.
        for ((lo, hi) in listOf(0.85f to 1f, 1f to 1.15f, 1.15f to 1.3f)) {
            val small = drawn.getValue(lo).groupBy { it.first }.mapValues { it.value.maxOf { t -> t.second } }
            val big = drawn.getValue(hi).groupBy { it.first }.mapValues { it.value.maxOf { t -> t.second } }
            val common = small.keys.intersect(big.keys)
            assertTrue("$window: words in common between $lo and $hi", common.isNotEmpty())
            for (w in common) assertTrue("$window: '$w' at $hi (${big[w]} px) is smaller than at $lo (${small[w]} px)", big.getValue(w) >= small.getValue(w) - 0.01f)
        }
    }

    @Test fun topScreenAndBottomPresentationKeepTheCapBelowAndAbove() {
        LaunchSmokeTest().seedLibrary(app)
        org.robolectric.shadows.ShadowDisplayManager.addDisplay("w538dp-h468dp-land-xhdpi")
        val home = scales.associateWith { scale ->
            RuntimeEnvironment.setFontScale(scale)
            ActivityScenario.launch(HomeActivity::class.java).use { s ->
                run(3000)
                assertTrue("the bottom presentation is open at $scale", org.robolectric.shadows.ShadowDialog.getLatestDialog() is app.wiis.launcher.companion.CompanionPresentation)
                texts().also { assertTrue("home draws at $scale", it.isNotEmpty()) }
            }
        }
        checkScale("the top and bottom screens", home)
    }

    @Test fun bottomActivityKeepsTheCapBelowAndAbove() {
        LaunchSmokeTest().seedLibrary(app)
        val drawn = scales.associateWith { scale ->
            RuntimeEnvironment.setFontScale(scale)
            ActivityScenario.launch(CompanionActivity::class.java).use { run(3000); texts() }
        }
        checkScale("the bottom activity", drawn)
    }

    /**
     * The crash screen's Copy toast is a window of its own. Robolectric keeps no view for a toast, so its
     * context is read from the toast and the text size it would draw at is the context's scaled density.
     */
    @Test fun crashScreensToastKeepsTheCapBelowAndAbove() {
        CrashLog.record(app, IllegalStateException("Sample failure for the toast"))
        val sizes = scales.associateWith { scale ->
            RuntimeEnvironment.setFontScale(scale)
            var toastContext: android.content.Context? = null
            ActivityScenario.launch(HomeActivity::class.java).use { s ->
                run(1000)
                s.onActivity { a: Activity ->
                    fun find(v: View): Button? = when (v) {
                        is Button -> if (v.text.toString() == "Copy") v else null
                        is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
                        else -> null
                    }
                    find(a.window.decorView)!!.performClick()
                }
                run(500)
                assertEquals("Copied", ShadowToast.getTextOfLatestToast())
                val field = android.widget.Toast::class.java.getDeclaredField("mContext").apply { isAccessible = true }
                toastContext = field.get(ShadowToast.getLatestToast()) as android.content.Context
            }
            val ctx = toastContext!!
            Triple("Copied", ctx.resources.displayMetrics.scaledDensity, ctx.resources.configuration.fontScale)
        }
        for ((scale, t) in sizes) assertEquals("toast at $scale uses fontScale", minOf(scale, MAX_FONT_SCALE), t.third, 0.001f)
        assertEquals("toast at 1.5 equals 1.3", sizes.getValue(1.3f).second, sizes.getValue(1.5f).second, 0.0001f)
        assertEquals("toast at 2 equals 1.3", sizes.getValue(1.3f).second, sizes.getValue(2f).second, 0.0001f)
        assertTrue("toast at 1.15 is larger than at 1", sizes.getValue(1.15f).second > sizes.getValue(1f).second)
        assertTrue("toast at 0.85 is smaller than at 1", sizes.getValue(0.85f).second < sizes.getValue(1f).second)
    }

    /** A widget's note is a window's text too: it takes the cap like every other, and grows below it. */
    @Test fun widgetNoteKeepsTheCapBelowAndAbove() {
        val drawn = scales.associateWith { scale ->
            RuntimeEnvironment.setFontScale(scale)
            ActivityScenario.launch(HomeActivity::class.java).use { s ->
                run(1000)
                s.onActivity { a -> a.setContent { WiisRoot { WidgetNote("Choose your widgets folder in Wii-S settings", Modifier.size(220.dp, 120.dp)) } } }
                run(1000)
                texts().filter { it.first.startsWith("Choose") }
            }
        }
        assertTrue("the note is drawn at 1x", drawn.getValue(1f).isNotEmpty())
        checkScale("a widget note", drawn)
    }
}
