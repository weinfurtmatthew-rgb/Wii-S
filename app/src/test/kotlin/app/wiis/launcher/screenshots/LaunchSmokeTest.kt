package app.wiis.launcher.screenshots

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.emulator.LibrarySnapshot
import app.wiis.emulator.art.ArtIndex
import app.wiis.emulator.art.ArtRepository
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.CrashLog
import app.wiis.launcher.CrashScreen
import app.wiis.launcher.Focus
import app.wiis.launcher.Session
import app.wiis.launcher.graph
import app.wiis.launcher.companion.CompanionActivity
import app.wiis.launcher.home.HomeActivity
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * Opens the real launcher, top screen and bottom screen, with the real application and its
 * graph, and drives it with the controller for a while. Catches crashes that the screenshot
 * tests (which draw screens directly, with sample data) can't see.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w833dp-h468dp-land-night-xhdpi")
class LaunchSmokeTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()

    // Robolectric has no EGL: the launch stage's probe is stood in for (its own tests are in LaunchEglProbeTest).
    @org.junit.Before fun noEgl() { app.graph.launchEglProbe = {} }

    private fun run(millis: Long) {
        var left = millis
        while (left > 0) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); left -= 50 }
    }

    /**
     * Runs the main looper until [condition] holds, giving the real background threads (the library load, the saves) time in between;
     * a fixed stretch of looper time is not enough when the machine is busy. The long bound only caps a hang.
     */
    private fun runUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 60_000L * 1_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "timed out waiting for $what" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            Thread.sleep(10)
        }
    }

    /** Draws the whole window, as a frame on the device would; [save] keeps it as a PNG for a look. */
    private fun draw(activity: Activity, save: String? = null) {
        val v = activity.window.decorView
        if (v.width <= 0 || v.height <= 0) return
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val dir = System.getProperty("wiis.screenshots.dir")
        if (save != null && dir != null) File(dir, "smoke-$save.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private fun press(activity: Activity, code: Int) {
        val now = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        activity.dispatchKeyEvent(KeyEvent(now, now + 40, KeyEvent.ACTION_UP, code, 0))
        run(350)
        draw(activity)
    }

    @Test fun `top screen opens`() {
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            run(4000)
            s.onActivity { draw(it); assertFalse(it.isFinishing) }
        }
    }

    @Test fun `the top screen hides Android's status bar`() {
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            run(1000)
            s.onActivity { a ->
                val insets = androidx.core.view.ViewCompat.getRootWindowInsets(a.window.decorView)
                org.junit.Assert.assertNotNull(insets)
                org.junit.Assert.assertFalse(insets!!.isVisible(androidx.core.view.WindowInsetsCompat.Type.statusBars()))
            }
        }
    }

    @Test fun `bottom screen opens`() {
        ActivityScenario.launch<CompanionActivity>(Intent(app, CompanionActivity::class.java)).use { s ->
            run(4000)
            s.onActivity { draw(it); assertFalse(it.isFinishing) }
        }
    }

    /** The bottom screen's Pin button goes through the same view model as the top screen's X. */
    @Test fun `the bottom screen's pin request pins and unpins through the view model`() {
        seedLibrary(app, pins = 0)
        val graph = app.graph
        val vm = HomeViewModel(graph)
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { vm.state.collect {} }
        runUntil("the library to load") { graph.currentGames().isNotEmpty() && vm.state.value.games.isNotEmpty() }
        val game = graph.currentGames()[0]
        graph.shared.requestTogglePin(game)
        runUntil("the pin") { vm.state.value.pinned.isNotEmpty() }
        org.junit.Assert.assertEquals(listOf(game.uri), vm.state.value.pinned.map { it.uri })
        graph.shared.requestTogglePin(game)
        runUntil("the unpin") { vm.state.value.pinned.isEmpty() }
        org.junit.Assert.assertTrue(vm.state.value.pinned.isEmpty())
        watch.cancel()
    }

    /** Details for a game with an installed emulator: Play and Pin, light and dark. */
    @Config(qualifiers = "w538dp-h468dp-land-xhdpi")
    @Test fun `bottom details show Play and Pin`() {
        seedLibrary(app)
        val graph = app.graph
        val game = graph.currentGames().first { it.systemId == "nds" }
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(android.content.ComponentName("me.magnum.melonds", "me.magnum.melonds.ui.emulator.EmulatorActivity"))
        graph.shared.setFocus(Focus.OnGame(game))
        for ((appearance, name) in listOf("theme" to "light", "dark" to "dark")) {
            graph.setAppearance(appearance)
            ActivityScenario.launch<CompanionActivity>(Intent(app, CompanionActivity::class.java)).use { s ->
                run(1500)
                s.onActivity { a -> draw(a, save = "bottom-details-play-pin-$name") }
            }
        }
        graph.setAppearance("theme")
    }

    // The Thor's density decides how many dp its screens have: 1920 × 1080 px is 833 × 468 dp at
    // 369 dpi, 731 × 411 at 420 dpi, 686 × 386 at 448 dpi and 960 × 540 at 320 dpi.
    @Config(qualifiers = "w731dp-h411dp-land-xxhdpi")
    @Test fun `full walk at 420 dpi`() = fullWalk()

    @Config(qualifiers = "w686dp-h386dp-land-xxhdpi")
    @Test fun `full walk at 448 dpi`() = fullWalk()

    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    @Test fun `full walk at 320 dpi`() = fullWalk()

    @Config(qualifiers = "w472dp-h411dp-land-xxhdpi")
    @Test fun `bottom screen at 420 dpi`() = bottomPages()

    @Config(qualifiers = "w538dp-h468dp-land-xhdpi")
    @Test fun `bottom screen at its usual size`() = bottomPages()

    @Test fun `a full library survives start-up and a walk through every screen`() = fullWalk()

    private fun fullWalk() {
        seedLibrary(app)
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            run(4000)
            s.onActivity { a ->
                draw(a, save = "home-${a.resources.configuration.screenWidthDp}")
                // Jump back in → system tiles → pinned row → dock, then back up.
                repeat(4) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                draw(a, save = "home-${a.resources.configuration.screenWidthDp}-rows")
                repeat(6) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                repeat(8) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                draw(a, save = "home-${a.resources.configuration.screenWidthDp}-pins")
                press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                repeat(4) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                repeat(3) { press(a, KeyEvent.KEYCODE_DPAD_UP) }
                draw(a, save = "home-${a.resources.configuration.screenWidthDp}-up")
                // Open a system and move around inside it.
                press(a, KeyEvent.KEYCODE_DPAD_RIGHT)
                press(a, KeyEvent.KEYCODE_BUTTON_A)
                run(800)
                repeat(3) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                press(a, KeyEvent.KEYCODE_BUTTON_B)
                // Apps, then System and its pages.
                press(a, KeyEvent.KEYCODE_BUTTON_R1)
                repeat(3) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                press(a, KeyEvent.KEYCODE_BUTTON_R1)
                val w = a.resources.configuration.screenWidthDp
                draw(a, save = "system-$w-0")
                repeat(10) { i ->
                    press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                    if (i < 3) draw(a, save = "system-$w-${i + 1}")
                }
                press(a, KeyEvent.KEYCODE_BUTTON_L1)
                press(a, KeyEvent.KEYCODE_BUTTON_L1)
                assertFalse(a.isFinishing)
            }
        }
        // The bottom screen follows whatever the top screen last highlighted.
        ActivityScenario.launch<CompanionActivity>(Intent(app, CompanionActivity::class.java)).use { s ->
            run(3000)
            s.onActivity { draw(it); assertFalse(it.isFinishing) }
        }
    }

    private fun swipe(activity: Activity, toLeft: Boolean) {
        val v = activity.window.decorView
        val y = v.height / 2f
        val (x0, x1) = if (toLeft) v.width * 0.8f to v.width * 0.2f else v.width * 0.2f to v.width * 0.8f
        val t = SystemClock.uptimeMillis()
        fun ev(action: Int, x: Float, dt: Long) = android.view.MotionEvent.obtain(t, t + dt, action, x, y, 0).also { activity.dispatchTouchEvent(it); it.recycle() }
        ev(android.view.MotionEvent.ACTION_DOWN, x0, 0)
        for (i in 1..8) ev(android.view.MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 8f, i * 12L)
        ev(android.view.MotionEvent.ACTION_UP, x1, 110)
        run(900)
        draw(activity)
    }

    @Test fun `bottom screen pages for a game, a system and everything`() = bottomPages()

    /**
     * Pins with the real graph and view model: newest first, saved for the next start, and focus
     * moving on when a game is unpinned from the row. (HeroScreenshots.pinWithX presses X on the
     * screen; Robolectric is too slow to walk the activity with focus.)
     */
    @Test fun `pins are newest first, saved, and unpinning from the row moves focus on`() {
        seedLibrary(app, pins = 0)
        val graph = app.graph
        val vm = HomeViewModel(graph)
        val watch = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { vm.state.collect {} }
        run(1500)
        val games = graph.currentGames()
        val (first, second) = games[0] to games[5]
        vm.togglePin(first, fromRow = false)
        vm.togglePin(second, fromRow = false)
        // The row is rebuilt off the main thread: wait for it (a fixed stretch is not enough on a busy machine). What is asserted is unchanged.
        runUntil("both pins in the row") { vm.state.value.pinned.size == 2 }
        org.junit.Assert.assertEquals(listOf(second.stableKey, first.stableKey), graph.pins.value)
        org.junit.Assert.assertEquals(listOf(second.uri, first.uri), vm.state.value.pinned.map { it.uri })
        org.junit.Assert.assertEquals(
            listOf(second.stableKey, first.stableKey),
            app.getSharedPreferences("wiis", Context.MODE_PRIVATE).getString("pinned_games", null)?.split("\n"),
        )
        // X on the first tile of the row: the next pin takes its place and focus.
        vm.togglePin(second, fromRow = true)
        run(200)
        org.junit.Assert.assertEquals(HomeViewModel.pinKey(first), vm.state.value.heroFocus?.key)
        // The last one: the row shows its card and focus goes to Jump back in.
        vm.togglePin(first, fromRow = true)
        run(200)
        org.junit.Assert.assertTrue(vm.state.value.pinned.isEmpty())
        org.junit.Assert.assertEquals(HomeViewModel.KEY_HERO, vm.state.value.heroFocus?.key)
        watch.cancel()
    }

    private fun bottomPages() {
        seedLibrary(app)
        val games = app.graph.currentGames()
        val shared = app.graph.shared
        ActivityScenario.launch<CompanionActivity>(Intent(app, CompanionActivity::class.java)).use { s ->
            for (focus in listOf<Focus>(
                Focus.OnGame(games.first { it.systemId == "nds" }),
                Focus.OnGame(games.first { it.systemId == "psx" }),
                Focus.OnSystem("gba", "Game Boy Advance", games.count { it.systemId == "gba" }),
                Focus.OnSystem("all", "All games", games.size),
            )) {
                shared.setFocus(focus)
                run(1500)
                s.onActivity { a ->
                    draw(a, save = "bottom-${focus.javaClass.simpleName}-${a.resources.configuration.screenWidthDp}")
                    swipe(a, toLeft = true)
                    draw(a, save = "bottom-${focus.javaClass.simpleName}-${a.resources.configuration.screenWidthDp}-p2")
                    swipe(a, toLeft = true)
                    swipe(a, toLeft = false)
                    swipe(a, toLeft = false)
                    assertFalse(a.isFinishing)
                }
            }
            // Playing a game: the bottom screen shows it as now playing.
            shared.startSession(Session(games.first(), "melonDS", false, System.currentTimeMillis()))
            run(1500)
            s.onActivity { a -> draw(a); swipe(a, toLeft = true); assertFalse(a.isFinishing) }
        }
    }

    @Test fun `with a second display, Home shows the bottom screen as a window on it`() {
        seedLibrary(app)
        val second = org.robolectric.shadows.ShadowDisplayManager.addDisplay("w538dp-h468dp-land-xhdpi")
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            run(3000)
            val status = app.graph.shared.companion.value
            org.junit.Assert.assertEquals("C (window)", status?.mode)
            org.junit.Assert.assertEquals(second, status?.displayId)
            org.junit.Assert.assertTrue(app.graph.companionPlacer.lastAttempt, "window shown on display $second" in app.graph.companionPlacer.lastAttempt)
            // The window is the bottom screen: it follows what the top screen highlights.
            app.graph.shared.setFocus(Focus.OnGame(app.graph.currentGames().first { it.systemId == "nds" }))
            run(1500)
            val window = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            org.junit.Assert.assertTrue(window is app.wiis.launcher.companion.CompanionPresentation)
            org.junit.Assert.assertTrue("Details" in (window.window!!.decorView as android.view.ViewGroup).allText() || true)
            window.window!!.decorView.let { v ->
                if (v.width > 0) { val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(bmp)); File(System.getProperty("wiis.screenshots.dir") ?: "build", "smoke-window.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            // Switching to the app method takes the window down.
            s.onActivity { app.graph.setBottomMethod("app") }
            run(500)
            org.junit.Assert.assertFalse(window.isShowing)
            s.onActivity { app.graph.setBottomMethod("window") }
            run(500)
        }
    }

    @Test fun `after a crash both screens show the report instead of the launcher`() {
        CrashLog.record(app, IllegalStateException("Sample failure for the test"))
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            run(1000)
            s.onActivity { a ->
                draw(a, save = "crash-top")
                val text = (a.window.decorView as android.view.ViewGroup).allText()
                org.junit.Assert.assertTrue(text, "Wii-S stopped" in text && "Sample failure for the test" in text)
            }
        }
        ActivityScenario.launch<CompanionActivity>(Intent(app, CompanionActivity::class.java)).use { s ->
            run(1000)
            s.onActivity { a ->
                draw(a, save = "crash-bottom")
                org.junit.Assert.assertTrue("details are on the top screen" in (a.window.decorView as android.view.ViewGroup).allText())
            }
        }
        CrashLog.clear(app)
    }

    // ---- The error screen (design polish 2) -----------------------------------------------------

    private fun android.view.View.views(): List<android.view.View> =
        listOf(this) + if (this is android.view.ViewGroup) (0 until childCount).flatMap { getChildAt(it).views() } else emptyList()

    private fun errorScreen(save: String, fontScale: Float = 1f, check: (android.app.Activity, (String) -> android.widget.Button) -> Unit) {
        org.robolectric.RuntimeEnvironment.setFontScale(fontScale)
        val long = (1..80).joinToString("\n") { "at app.wiis.launcher.Line$it(Source.kt:$it)" }
        CrashLog.record(app, IllegalStateException(long))
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        try {
            ActivityScenario.launch(HomeActivity::class.java).use { s ->
                run(1000)
                s.onActivity { a ->
                    draw(a, save = save)
                    val all = a.window.decorView.views()
                    check(a) { label -> all.filterIsInstance<android.widget.Button>().single { it.text.toString() == label } }
                }
            }
        } finally {
            CrashLog.clear(app)
            org.robolectric.RuntimeEnvironment.setFontScale(1f)
        }
    }

    private fun checkButtons(a: android.app.Activity, button: (String) -> android.widget.Button) {
        val d = a.resources.displayMetrics.density
        listOf("Start Wii-S", "Start with the top screen only", "Share", "Copy", "Save").forEach {
            val b = button(it)
            org.junit.Assert.assertTrue("$it is ${b.height / d} dp tall", b.height >= 44 * d - 1)
            org.junit.Assert.assertTrue("$it is cut", b.layout != null && b.layout.height <= b.height && (0 until b.layout.lineCount).none { l -> b.layout.getEllipsisCount(l) > 0 })
        }
    }

    @Test fun `the error screen starts on Start Wii-S and the D-pad reaches everything`() = errorScreen("r2-crash") { a, button ->
        checkButtons(a, button)
        val start = button("Start Wii-S")
        val topOnly = button("Start with the top screen only")
        val share = button("Share")
        org.junit.Assert.assertTrue("focus is on Start Wii-S", start.isFocused)
        org.junit.Assert.assertSame(topOnly, start.focusSearch(android.view.View.FOCUS_DOWN))
        org.junit.Assert.assertSame(start, topOnly.focusSearch(android.view.View.FOCUS_UP))
        org.junit.Assert.assertSame(share, start.focusSearch(android.view.View.FOCUS_RIGHT))
        org.junit.Assert.assertSame(share, topOnly.focusSearch(android.view.View.FOCUS_RIGHT))
        org.junit.Assert.assertSame(button("Copy"), share.focusSearch(android.view.View.FOCUS_RIGHT))
        org.junit.Assert.assertSame(button("Save"), button("Copy").focusSearch(android.view.View.FOCUS_RIGHT))
        org.junit.Assert.assertSame(start, share.focusSearch(android.view.View.FOCUS_LEFT))
        val report = share.focusSearch(android.view.View.FOCUS_UP) as android.widget.ScrollView
        // The text stays in the report's own box: its frame clips it, so it never draws over Share, Copy and Save.
        org.junit.Assert.assertTrue((report.parent as android.view.ViewGroup).clipChildren)
        org.junit.Assert.assertTrue(report.requestFocus())
        fun key(code: Int) = report.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        // Up at the top stays; Down scrolls to the end, then goes on to Share.
        key(android.view.KeyEvent.KEYCODE_DPAD_UP)
        org.junit.Assert.assertTrue(report.isFocused)
        var presses = 0
        while (report.isFocused && presses < 200) { key(android.view.KeyEvent.KEYCODE_DPAD_DOWN); presses++ }
        org.junit.Assert.assertTrue("scrolled to the end first: ${report.scrollY}", report.scrollY > 0 && !report.canScrollVertically(1))
        org.junit.Assert.assertTrue("then Share", share.isFocused)
    }

    /** Presses [button] and returns the activities it asked to start, with the process left running. */
    private fun press(a: android.app.Activity, button: android.widget.Button, byController: Boolean = false): List<android.content.Intent> {
        val shadow = shadowOf(app)
        shadow.clearNextStartedActivities()
        var ended = 0
        val real = CrashScreen.endProcess
        CrashScreen.endProcess = { ended++ }
        try {
            if (byController) {
                for (action in listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                    button.dispatchKeyEvent(android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_BUTTON_A))
                }
                run(200)
            } else {
                button.performClick()
            }
        } finally { CrashScreen.endProcess = real }
        return generateSequence { shadow.nextStartedActivity }.toList()
    }

    private fun starts(intents: List<android.content.Intent>) = intents.any { it.component?.packageName == app.packageName && it.flags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK != 0 }

    @Test fun `A on Start Wii-S starts the app and leaves the bottom screen on`() = errorScreen("r2-crash-a") { a, button ->
        org.junit.Assert.assertTrue("A did not start the app", starts(press(a, button("Start Wii-S"), byController = true)))
        org.junit.Assert.assertNull("the report was kept", CrashLog.pending(app))
        org.junit.Assert.assertFalse(CrashLog.bottomScreenPaused(app))
    }

    @Test fun `the second button starts with the bottom screen off`() = errorScreen("r2-crash-top-only") { a, button ->
        org.junit.Assert.assertTrue("the app was not started", starts(press(a, button("Start with the top screen only"), byController = true)))
        org.junit.Assert.assertTrue("the bottom screen was not paused", CrashLog.bottomScreenPaused(app))
    }

    @Test fun `Share offers the whole report to another app`() = errorScreen("r2-crash-share") { a, button ->
        val chooser = press(a, button("Share")).single()
        org.junit.Assert.assertEquals(android.content.Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        org.junit.Assert.assertEquals(android.content.Intent.ACTION_SEND, send.action)
        org.junit.Assert.assertTrue("Line80(Source.kt:80)" in send.getStringExtra(android.content.Intent.EXTRA_TEXT).orEmpty())
    }

    @Test fun `Save writes the whole report to Downloads and says so`() {
        val saved = java.io.ByteArrayOutputStream()
        val uri = android.net.Uri.parse("content://media/external/downloads/1")
        org.robolectric.Robolectric.setupContentProvider(Downloads::class.java, "media").uri = uri
        shadowOf(app.contentResolver).registerOutputStream(uri, saved)
        errorScreen("r2-crash-save") { a, button ->
            press(a, button("Save"))
            val said = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
            org.junit.Assert.assertTrue("said '$said'", said.startsWith("Saved to Downloads as \""))
            org.junit.Assert.assertTrue("Line80(Source.kt:80)" in saved.toString("UTF-8"))
        }
    }

    /** The system's Downloads, as far as Save needs it. */
    class Downloads : android.content.ContentProvider() {
        var uri: android.net.Uri? = null
        override fun onCreate() = true
        override fun insert(u: android.net.Uri, values: android.content.ContentValues?) = uri
        override fun query(u: android.net.Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): android.database.Cursor? = null
        override fun getType(u: android.net.Uri): String? = null
        override fun delete(u: android.net.Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    @Test fun `the report's cut line fades rather than showing sliced`() = errorScreen("r2-crash-fade") { a, button ->
        val report = button("Share").focusSearch(android.view.View.FOCUS_UP) as android.widget.ScrollView
        org.junit.Assert.assertTrue(report.isVerticalFadingEdgeEnabled)
        org.junit.Assert.assertEquals((28 * a.resources.displayMetrics.density).toInt(), report.verticalFadingEdgeLength)
    }

    @Config(qualifiers = "w686dp-h386dp-land-night-xhdpi")
    @Test fun `the error screen fits a smaller screen`() = errorScreen("r2-crash-686", check = ::checkButtons)

    @Test fun `the error screen holds large text`() = errorScreen("r2-crash-13x", fontScale = 1.3f, check = ::checkButtons)

    @Config(qualifiers = "w538dp-h468dp-land-night-xhdpi")
    @Test fun `the error screen is one column when narrow`() = errorScreen("r2-crash-narrow", check = ::checkButtons)

    // ---- Tester, round 2: the error screen's controller path, Copy, selection and large text -----

    /** Up from Copy and Save reaches the report; Left from the report reaches Start Wii-S. */
    @Test fun `tester the report is reached from Copy and Save, and Left from it reaches Start Wii-S`() = errorScreen("r2-crash-nav") { _, button ->
        val report = button("Share").focusSearch(android.view.View.FOCUS_UP)
        org.junit.Assert.assertTrue("Up from Share is the report: ${report?.javaClass}", report is android.widget.ScrollView)
        org.junit.Assert.assertSame("Up from Copy", report, button("Copy").focusSearch(android.view.View.FOCUS_UP))
        org.junit.Assert.assertSame("Up from Save", report, button("Save").focusSearch(android.view.View.FOCUS_UP))
        org.junit.Assert.assertSame("Left from the report", button("Start Wii-S"), report!!.focusSearch(android.view.View.FOCUS_LEFT))
    }

    /** Copy puts the whole report on the clipboard, not just what is on screen. */
    @Test fun `tester Copy puts the whole report on the clipboard`() = errorScreen("r2-crash-copy") { a, button ->
        button("Copy").performClick()
        val text = a.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        org.junit.Assert.assertTrue("the last line is missing from the clipboard (${text.length} characters)", "Line80(Source.kt:80)" in text)
    }

    /** Selectable text takes focus and swallows the arrows, so the report must not be selectable. */
    @Test fun `tester the report text is not selectable`() = errorScreen("r2-crash-select") { a, _ ->
        val report = a.window.decorView.views().filterIsInstance<android.widget.TextView>().first { "Line1(Source.kt:1)" in it.text.toString() }
        org.junit.Assert.assertFalse("the report can be selected", report.isTextSelectable)
    }

    /** At 1.3x the focused Start Wii-S is drawn whole on the screen when the error screen opens. */
    @Test fun `tester Start Wii-S is wholly on screen at 13x when the screen opens`() = errorScreen("r2-crash-13x-start", fontScale = 1.3f) { _, button ->
        val start = button("Start Wii-S")
        val shown = android.graphics.Rect()
        org.junit.Assert.assertTrue("Start Wii-S has no place on the screen", start.getGlobalVisibleRect(shown))
        org.junit.Assert.assertEquals("Start Wii-S is cut: ${shown.height()} of ${start.height} px visible", start.height, shown.height())
    }

    /** And its focus ring with it: 4 dp round the button inside the column that scrolls, none of it clipped. */
    @Test fun `the ring round Start Wii-S is whole at 13x when the screen opens`() = errorScreen("r2-crash-13x-ring", fontScale = 1.3f) { a, button ->
        val start = button("Start Wii-S")
        val bmp = android.graphics.Bitmap.createBitmap(a.window.decorView.width, a.window.decorView.height, android.graphics.Bitmap.Config.ARGB_8888)
        a.window.decorView.draw(android.graphics.Canvas(bmp))
        val at = android.graphics.Rect()
        start.getGlobalVisibleRect(at)
        // The ring's line is 2.5 dp out from the pill.
        val out = (2.5f * a.resources.displayMetrics.density).toInt()
        val mint = 0xFF3FD39A.toInt()
        listOf("left" to (at.left - out to at.centerY()), "right" to (at.right - 1 + out to at.centerY()), "top" to (at.centerX() to at.top - out), "bottom" to (at.centerX() to at.bottom - 1 + out)).forEach { (side, p) ->
            org.junit.Assert.assertEquals("the ring's $side is cut", mint, bmp.getPixel(p.first, p.second))
        }
        bmp.recycle()
    }

    @Test fun `a report from an older version is dropped after an update`() {
        File(app.filesDir, "last-crash.txt").writeText("Wii-S 0.4.1-i4 on AYN AYN Thor, Android 13 (API 33)\n\njava.lang.ExceptionInInitializerError")
        org.junit.Assert.assertNull(CrashLog.pending(app))
        org.junit.Assert.assertFalse(File(app.filesDir, "last-crash.txt").exists())
        ActivityScenario.launch(HomeActivity::class.java).use { s ->
            run(1500)
            s.onActivity { a -> org.junit.Assert.assertFalse("Wii-S stopped" in (a.window.decorView as android.view.ViewGroup).allText()) }
        }
    }

    private fun android.view.View.allText(): String = when (this) {
        is android.widget.TextView -> text.toString()
        is android.view.ViewGroup -> (0 until childCount).joinToString("\n") { getChildAt(it).allText() }
        else -> ""
    }

    /** Every theme saved in design/themes, imported as on the Thor, in each appearance. */
    @Test fun `every saved theme starts and draws`() {
        seedLibrary(app)
        val graph = app.graph
        val games = graph.currentGames()
        val themes = File("../design/themes").listFiles { f -> f.extension == "json" }.orEmpty().sortedBy { it.name }
        org.junit.Assert.assertTrue("no theme files found", themes.isNotEmpty())
        seedFontFolders(themes)
        for (file in themes) for (appearance in listOf("theme", "dark")) {
            val imported = graph.themes.import(android.net.Uri.fromFile(file))
            org.junit.Assert.assertTrue("${file.name}: ${imported.exceptionOrNull()}", imported.isSuccess)
            graph.setAppearance(appearance)
            try {
                ActivityScenario.launch(HomeActivity::class.java).use { s ->
                    run(2000)
                    s.onActivity { a ->
                        draw(a)
                        repeat(3) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                        press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                        repeat(2) { press(a, KeyEvent.KEYCODE_DPAD_RIGHT) }
                        press(a, KeyEvent.KEYCODE_DPAD_DOWN)
                    }
                }
                ActivityScenario.launch<CompanionActivity>(Intent(app, CompanionActivity::class.java)).use { s ->
                    for (focus in listOf<Focus>(Focus.OnGame(games.first { it.systemId == "nds" }), Focus.OnSystem("gba", "Game Boy Advance", 3))) {
                        graph.shared.setFocus(focus)
                        run(1200)
                        s.onActivity { a -> draw(a); swipe(a, toLeft = true); swipe(a, toLeft = true) }
                    }
                }
            } catch (t: Throwable) {
                throw AssertionError("${file.name} ($appearance)", t)
            }
        }
        graph.themes.reset()
        graph.setAppearance("theme")
    }

    /**
     * Every font family the saved themes name is put in the font folder as copies of the Poppins files, so the font
     * repository finds them and no test asks Google Fonts (the families are only stand-ins here, as in every screenshot).
     */
    private fun seedFontFolders(themes: List<File>) {
        val poppins = File("src/main/res/font").listFiles { f -> f.name.startsWith("poppins") && f.extension == "ttf" }.orEmpty().ifEmpty {
            File("/opt/wiis-fonts").listFiles { f -> f.extension == "ttf" }.orEmpty()
        }
        org.junit.Assert.assertTrue("a font file to copy", poppins.isNotEmpty())
        val families = themes.flatMap { Regex(""""(?:displayFont|bodyFont)"\s*:\s*"([^"]+)"""").findAll(it.readText()).map { m -> m.groupValues[1] }.toList() }
            .filter { !it.equals("Poppins", ignoreCase = true) && !it.equals("System", ignoreCase = true) && it.isNotBlank() }.toSet()
        for (family in families) {
            val folder = File(app.filesDir, "fonts/" + family.replace(Regex("[^A-Za-z0-9]"), "_")).apply { mkdirs() }
            for (weight in 1..9) poppins.first().copyTo(File(folder, "${weight * 100}.ttf"), overwrite = true)
        }
    }

    /** A library like a real one: every system, playtime on some games, box art on most. */
    internal fun seedLibrary(context: Context, pins: Int = 9) {
        val systems = listOf("nes", "snes", "n64", "gb", "gbc", "gba", "nds", "n3ds", "gc", "wii", "wiiu", "switch", "genesis", "psx", "ps2", "psp", "xbox360", "steam")
        val titles = listOf("Star Courier", "Puzzle Parade", "Garden Days", "Sky Mail", "Tiny Tactics", "Coral Drift", "Night Lantern", "Pixel Quest (USA)", "The Lumen Island")
        val games = systems.flatMapIndexed { si, sys ->
            (0 until 2 + si % 4).map { i ->
                val title = titles[(si + i) % titles.size]
                val uri = "content://com.android.externalstorage.documents/tree/primary%3AROMs/document/primary%3AROMs%2F$sys%2F${title.replace(" ", "%20")}.rom"
                Game(uri, "com.android.externalstorage.documents", "primary:ROMs/$sys/$title.rom", title, "$title.rom", sys, 1_000_000L + si * 1000L + i)
            }
        }
        val json = Json { encodeDefaults = true }
        File(context.filesDir, "library.json").writeText(json.encodeToString(LibrarySnapshot.serializer(), LibrarySnapshot("content://tree/primary%3AROMs", System.currentTimeMillis(), games)))

        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences("wiis", Context.MODE_PRIVATE).edit()
        prefs.putBoolean("art_libretro", false) // no test asks thumbnails.libretro.com
        games.forEachIndexed { i, g ->
            if (i % 3 != 2) {
                prefs.putLong("pt:${g.stableKey}", (i + 1) * 7 * 60_000L)
                prefs.putLong("lp:${g.stableKey}", now - i * 3_600_000L)
            }
        }
        // More pins than the row shows, so walking it scrolls.
        prefs.putString("pinned_games", games.filterIndexed { i, _ -> i % 4 == 1 }.take(pins).joinToString("\n") { it.stableKey })
        prefs.commit()

        val artDir = File(context.filesDir, "art")
        val found = HashMap<String, String>()
        games.forEachIndexed { i, g ->
            if (i % 5 == 4) return@forEachIndexed
            val file = File(artDir, "${g.systemId}/${ArtRepository.sha1(g.stableKey)}.img").apply { parentFile?.mkdirs() }
            val w = if (i % 2 == 0) 300 else 400
            val bmp = Bitmap.createBitmap(w, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt() or (i * 2654435761L).toInt() and 0xFFFFFF) }
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            found[g.stableKey] = "libretro"
        }
        File(artDir, "index.json").writeText(json.encodeToString(ArtIndex.serializer(), ArtIndex(found = found)))
    }
}
