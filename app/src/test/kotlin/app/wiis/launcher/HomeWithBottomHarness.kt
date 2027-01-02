package app.wiis.launcher

import android.content.ComponentName
import android.os.Process
import app.wiis.system.AppEntry
import app.wiis.system.AppRepository
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wiis.launcher.companion.CompanionPresentation
import app.wiis.launcher.home.HomeActivity
import org.junit.Assert.assertTrue
import org.junit.Before
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowDisplayManager
import java.time.Duration
import app.wiis.launcher.home.HomeViewModel
import app.wiis.launcher.screenshots.LaunchSmokeTest
import androidx.lifecycle.ViewModelProvider
import org.robolectric.shadows.ShadowChoreographer
import java.io.File

/** The real [HomeActivity] with its bottom-screen window, one frame at a time, as a device runs it. */
abstract class HomeWithBottomHarness {
    protected val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    protected lateinit var scenario: ActivityScenario<HomeActivity>
    protected lateinit var top: View
    protected var bitmap: Bitmap? = null

    @Before fun noEgl() {
        app.graph.launchEglProbe = {}
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    protected fun bottom(): View? = (ShadowDialog.getLatestDialog() as? CompanionPresentation)?.window?.decorView

    protected var paint = true

    /** As a device does each frame: the looper runs, then each window is laid out and drawn. */
    protected fun frame() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        for (v in listOfNotNull(if (::top.isInitialized) top else null, bottom())) {
            if (v.width <= 0 || v.height <= 0) continue
            val b = bitmap?.takeIf { it.width >= v.width && it.height >= v.height } ?: Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
            // Without paint a 1 px clip: the frame is laid out and walked as drawn, without paying for the pixels.
            v.draw(Canvas(b).apply { if (!paint) clipRect(0, 0, 1, 1) })
        }
    }

    protected fun run(millis: Long) { var left = millis; while (left > 0) { frame(); left -= 16 } }

    protected fun roots(v: View): List<RootForTest> =
        (if (v is RootForTest) listOf(v) else emptyList()) + (if (v is ViewGroup) (0 until v.childCount).flatMap { roots(v.getChildAt(it)) } else emptyList())

    protected fun nodes(v: View, merged: Boolean = true) = roots(v).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = merged) }

    protected fun label(n: SemanticsNode) = ((n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(",") ?: "") + " " +
        (n.config.getOrNull(SemanticsProperties.Text)?.joinToString(",") { it.text } ?: "")).trim()

    protected fun texts(v: View) = nodes(v, merged = false).map { label(it) }.filter { it.isNotEmpty() }.joinToString(" | ")

    /** The focused node's words; NOTHING when no node has focus. */
    protected fun focused() = nodes(top).filter { it.config.getOrNull(SemanticsProperties.Focused) == true }
        .let { on -> if (on.isEmpty()) "NOTHING" else on.joinToString(";") { label(it) }.ifEmpty { "(no words)" } }

    protected fun press(code: Int, settle: Long = 700) {
        val t = SystemClock.uptimeMillis()
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)) }
        frame()
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0)) }
        run(settle)
    }

    protected fun start(seed: () -> Unit = {}, block: () -> Unit) {
        LaunchSmokeTest().seedLibrary(app)
        seed()
        val pm = shadowOf(app.packageManager)
        listOf("alpha", "beta", "gamma").forEach { name ->
            val cn = ComponentName("com.example.$name", "com.example.$name.Main")
            pm.addActivityIfNotPresent(cn)
            pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        app.graph.apps.refresh()
        ShadowDisplayManager.addDisplay("w538dp-h468dp-land-mdpi")
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            scenario = s
            run(2000)
            s.onActivity { top = it.window.decorView }
            // Frames only as the clock is stepped (the focused tile's bob never ends).
            ShadowChoreographer.setPaused(true)
            // The controller is in use: out of touch mode, with focus where Home puts it.
            s.onActivity { (roots(top).first() as View).requestFocusFromTouch() }
            run(600)
            block()
        }
    }

    protected fun openThorCard() {
        press(KeyEvent.KEYCODE_BUTTON_START, 900)
        press(KeyEvent.KEYCODE_BUTTON_A, 900)
        assertTrue("setup: in the Thor card, focus=${focused()}", focused().startsWith("Wi-Fi"))
    }

    protected fun key(code: Int, action: Int, repeat: Int = 0, since: Long = SystemClock.uptimeMillis()) =
        scenario.onActivity { it.dispatchKeyEvent(KeyEvent(since, SystemClock.uptimeMillis(), action, code, repeat)) }

    protected fun homeViewModel(): HomeViewModel {
        lateinit var vm: HomeViewModel
        scenario.onActivity { vm = ViewModelProvider(it)[HomeViewModel::class.java] }
        return vm
    }

    /** Saves the top screen as drawn now. */
    protected fun shot(name: String) {
        val dir = System.getProperty("wiis.screenshots.dir") ?: return
        val b = Bitmap.createBitmap(top.width, top.height, Bitmap.Config.ARGB_8888)
        top.draw(Canvas(b))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Robolectric's LauncherApps lists nothing: the repository's list is set directly. */
    protected fun setApps(names: List<String>) {
        @Suppress("UNCHECKED_CAST")
        val list = AppRepository::class.java.getDeclaredField("_apps").apply { isAccessible = true }.get(app.graph.apps) as MutableStateFlow<List<AppEntry>>
        list.value = names.mapIndexed { i, n -> AppEntry(n, ComponentName("com.example.a$i", "com.example.a$i.Main"), Process.myUserHandle()) }
        run(900)
    }
}
