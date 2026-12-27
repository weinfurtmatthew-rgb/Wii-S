package app.wiis.launcher.screenshots

import android.app.Activity
import android.app.Application
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.window.Popup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wiis.launcher.companion.CompanionActivity
import app.wiis.launcher.CrashLog
import app.wiis.launcher.home.DockPicker
import app.wiis.launcher.home.DockPickerDialog
import app.wiis.launcher.home.HomeActivity
import app.wiis.launcher.ui.MAX_FONT_SCALE
import app.wiis.launcher.ui.WiisActivity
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
import java.util.concurrent.TimeUnit

/**
 * Wii-S stops growing its text at 1.3x (the user's decision of 2026-12-24): whatever the system is set
 * to above that, every window draws its words at the same size as at 1.3x.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-xhdpi")
class TextCapTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @After fun reset() = RuntimeEnvironment.setFontScale(1f)

    private fun run(ms: Long) = repeat((ms / 100).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        Thread.sleep(5)
    }

    /** Every Compose text in every window: the words, the size in px they are laid out at, and the scale used. */
    private fun texts(): List<Triple<String, Float, Float>> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { node ->
                val out = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
                val input = out.firstOrNull()?.layoutInput ?: return@mapNotNull null
                val px = if (input.style.fontSize.isSp) with(input.density) { input.style.fontSize.toPx() } else 0f
                Triple(input.text.text, px, input.density.fontScale)
            }

    private fun check(window: String, drawn: Map<Float, List<Triple<String, Float, Float>>>) {
        // Two places can say the same words (the clock), so each word's sizes are a set.
        val at13 = drawn.getValue(1.3f).groupBy({ it.first }, { Math.round(it.second * 100) }).mapValues { it.value.toSet() }
        for ((scale, list) in drawn) {
            assertTrue("$window draws no words at $scale", list.isNotEmpty())
            for ((words, px, used) in list) {
                assertEquals("$window at system $scale: '$words' is laid out at this scale", minOf(scale, MAX_FONT_SCALE), used, 0.001f)
                if (scale > MAX_FONT_SCALE && words in at13) assertTrue("$window at system $scale: '$words' is $px px, ${at13[words]} (x100) at 1.3x", Math.round(px * 100) in at13.getValue(words))
            }
            assertTrue("$window: too little in common with 1.3x", scale < MAX_FONT_SCALE || list.count { it.first in at13 } > list.size / 2)
        }
    }

    private val scales = listOf(1f, 1.3f, 1.5f, 2f)

    @Test fun theTopScreenItsDialogsItsPopupsAndTheBottomWindowStopAt13x() {
        LaunchSmokeTest().seedLibrary(app)
        org.robolectric.shadows.ShadowDisplayManager.addDisplay("w538dp-h468dp-land-xhdpi")
        val home = HashMap<Float, List<Triple<String, Float, Float>>>()
        val dialog = HashMap<Float, List<Triple<String, Float, Float>>>()
        for (scale in scales) {
            RuntimeEnvironment.setFontScale(scale)
            ActivityScenario.launch(HomeActivity::class.java).use { s ->
                run(3000)
                // The bottom screen is a window of its own on the second display.
                assertTrue(org.robolectric.shadows.ShadowDialog.getLatestDialog() is app.wiis.launcher.companion.CompanionPresentation)
                home[scale] = texts()
                s.onActivity { a ->
                    a.setContent {
                        WiisRoot {
                            DockPickerDialog(DockPicker(0, emptyList()), current = null, onPick = {}, onDismiss = {})
                            // A window of its own, as a dialog is (Wii-S's pickers are drawn on the screen).
                            androidx.compose.material3.AlertDialog(onDismissRequest = {}, confirmButton = { Text("In a dialog") })
                            Popup { Text("In a popup") }
                        }
                    }
                }
                run(1000)
                assertTrue("a dialog is open", compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty())
                dialog[scale] = texts()
                assertTrue("the popup is drawn", dialog.getValue(scale).any { it.first == "In a popup" })
            }
        }
        check("the top and bottom screens", home)
        check("a dialog and a popup", dialog)
    }

    @Test fun theBottomScreensOwnActivityStopsAt13x() {
        LaunchSmokeTest().seedLibrary(app)
        val drawn = scales.associateWith { scale ->
            RuntimeEnvironment.setFontScale(scale)
            ActivityScenario.launch(CompanionActivity::class.java).use { run(3000); texts() }
        }
        check("the bottom screen's activity", drawn)
    }

    @Test fun theErrorScreensViewsStopAt13x() {
        CrashLog.record(app, IllegalStateException("Sample failure for the test"))
        fun words(v: View): List<Pair<String, Float>> = when (v) {
            is TextView -> listOf(v.text.toString() to v.textSize)
            is ViewGroup -> (0 until v.childCount).flatMap { words(v.getChildAt(it)) }
            else -> emptyList()
        }
        val drawn = scales.associateWith { scale ->
            RuntimeEnvironment.setFontScale(scale)
            var found = emptyList<Pair<String, Float>>()
            ActivityScenario.launch(HomeActivity::class.java).use { s -> run(1000); s.onActivity { a: Activity -> found = words(a.window.decorView) } }
            found
        }
        assertTrue(drawn.getValue(1.3f).any { it.first == "Start Wii-S" })
        assertTrue("1.3x is still larger than 1x", drawn.getValue(1.3f) != drawn.getValue(1f))
        assertEquals(drawn.getValue(1.3f), drawn.getValue(1.5f))
        assertEquals(drawn.getValue(1.3f), drawn.getValue(2f))
    }

    /** A new activity must take the cap with it. */
    @Test fun everyActivityOfWiiSKeepsTheCap() {
        val own = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty()
            .map { it.name }.filter { it.startsWith("app.wiis.") }
        assertTrue(own.isNotEmpty())
        for (name in own) assertTrue("$name is not a WiisActivity", WiisActivity::class.java.isAssignableFrom(Class.forName(name)))
    }
}
