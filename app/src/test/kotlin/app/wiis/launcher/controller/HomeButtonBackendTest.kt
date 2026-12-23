package app.wiis.launcher.controller

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeActivity
import app.wiis.launcher.settings.rows.buildReport
import app.wiis.system.controls.AndroidScreen
import app.wiis.system.controls.AndroidSystemControls
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.TimeUnit

/** Tester round 1: the service switched off mid-hold, the crash-report state, playtime, what is stored. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HomeButtonBackendTest {
    private val app: WiisApplication get() = ApplicationProvider.getApplicationContext()
    private val graph get() = app.graph

    /** The controller the events come from (id 5), so that the hold timer's "still there" check finds it. */
    @Before fun setUp() {
        val device = org.robolectric.shadows.ShadowInputDevice.makeInputDeviceNamed("pad")
        ReflectionHelpers.setField(device, "mId", 5)
        shadowOf(app.getSystemService(android.hardware.input.InputManager::class.java)).addInputDevice(device)
        while (shadowOf(app).nextStartedActivity != null) Unit
    }

    @After fun reset() {
        HomeButtonService.connected.value = false
        graph.shared.homeInFront = false
        graph.setHomeButtonMode(HOME_MODE_HOLD)
        graph.shared.endSession()
    }

    private fun service() = Robolectric.buildService(HomeButtonService::class.java).create().get()

    private fun HomeButtonService.send(action: Int, code: Int = KeyEvent.KEYCODE_BUTTON_MODE): Boolean {
        val event = KeyEvent(0, 0, action, code, 0, 0, 5, 0)
        return HomeButtonService::class.java.getDeclaredMethod("onKeyEvent", KeyEvent::class.java)
            .apply { isAccessible = true }.invoke(this, event) as Boolean
    }

    private fun HomeButtonService.tap(): Pair<Boolean, Boolean> = send(KeyEvent.ACTION_DOWN) to send(KeyEvent.ACTION_UP)

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    @Test fun switchedOffMidHoldNothingHappens() {
        val controller = Robolectric.buildService(HomeButtonService::class.java).create()
        controller.get().send(KeyEvent.ACTION_DOWN)
        idle(300)
        controller.destroy()
        idle(2_000)
        assertNull(started())
        assertFalse(HomeButtonService.connected.value)
    }

    @Test fun aLockedDeviceDoesNothing() {
        val service = service()
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        assertEquals(false to false, service.tap())
        assertNull(started())
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
    }

    @Test fun withTheGraphNotRunningEveryPressPassesAndNothingThrows() {
        val service = service()
        // The crash-report state: the application exists but never built its graph.
        ReflectionHelpers.setField(service, "mApplication", WiisApplication())
        assertEquals(false to false, service.tap())
        service.send(KeyEvent.ACTION_DOWN)
        idle(2_000)
        service.send(KeyEvent.ACTION_UP)
        assertNull(started())
    }

    @Test fun homeGoesToTheTopScreenEvenWhenThatIsNotTheDefaultDisplay() {
        val before = graph.shared.topDisplayId
        graph.shared.topDisplayId = 4
        val service = service()
        service.goHome()
        val next = shadowOf(app).nextStartedActivityForResult
        assertEquals(4, next.options!!.getInt("android.activity.launchDisplayId", -1))
        graph.shared.topDisplayId = before
    }

    private fun recordsOnce(bothScreens: Boolean) {
        val service = service()
        val game = Game("content://x/tree/r/document/nes%2F9$bothScreens", "x", "nes/9$bothScreens", "Game", "Game.nes", "nes", 1)
        graph.shared.startSession(Session(game, "Emu", bothScreens, System.currentTimeMillis() - 90_000))
        val before = graph.playtime.totalMillis(game.stableKey)
        // Hold mode: the hold goes Home while the button is still down.
        service.send(KeyEvent.ACTION_DOWN)
        idle(500)
        assertNotNull(started())
        val activity = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        service.send(KeyEvent.ACTION_UP)
        idle(2_000)
        assertNull(graph.shared.session.value)
        val played = graph.playtime.totalMillis(game.stableKey) - before
        assertTrue("$played", played in 90_000L..180_000L)
        while (started() != null) Unit
        service.send(KeyEvent.ACTION_DOWN); idle(1_000); service.send(KeyEvent.ACTION_UP)
        assertNull("Home is in front", started())
        activity.pause().resume()
        idle(2_000)
        assertEquals(played, graph.playtime.totalMillis(game.stableKey) - before)
        activity.pause().stop().destroy()
    }

    @Test fun aOneScreenGameIsRecordedOnce() = recordsOnce(false)
    @Test fun aTwoScreenGameIsRecordedOnce() = recordsOnce(true)

    private fun storedState(): Map<String, Any?> {
        val data = File(app.applicationInfo.dataDir)
        val prefs = File(data, "shared_prefs").listFiles().orEmpty().map { it.name.removeSuffix(".xml") } + listOf("wiis", "wiis_secrets")
        return prefs.distinct().associate { "prefs:$it" to app.getSharedPreferences(it, Context.MODE_PRIVATE).all.toString() } +
            app.filesDir.walkTopDown().filter { it.isFile }.associate { it.path to it.readText() }
    }

    @Test fun pressesStoreNothingAboutKeysDevicesOrTiming() {
        val service = service()
        idle(3_000)
        Thread.sleep(300)
        val before = storedState()
        for (mode in listOf(HOME_MODE_HOLD, HOME_MODE_PRESS)) {
            graph.setHomeButtonMode(mode)
            service.tap()
            service.send(KeyEvent.ACTION_DOWN); idle(600); service.send(KeyEvent.ACTION_UP)
            service.send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        }
        graph.setHomeButtonMode(HOME_MODE_HOLD)
        idle(3_000)
        Thread.sleep(300)
        val after = storedState()
        val changed = (before.keys + after.keys).filter { before[it] != after[it] }
        // Only the mode itself was written (by setting it above).
        assertTrue("changed: $changed", changed.all { it == "prefs:wiis" })
        val prefs = app.getSharedPreferences("wiis", Context.MODE_PRIVATE).all
        assertEquals(listOf("home_button_mode"), prefs.keys.filter { it.contains("button") || it.contains("home_") })
    }

    @Test fun theReportLineHasNoModeKeyDeviceOrTime() {
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        val service = service()
        service.tap()
        val report = buildReport(app, graph)
        assertEquals(1, report.lines().count { it.contains("home button", ignoreCase = true) })
        for (word in listOf("BUTTON_MODE", "press to", "hold to", "home_button_mode")) assertFalse(word, report.contains(word, ignoreCase = true))
    }

    @Test fun onlyOurOwnServiceCountsAsOn() {
        val controls = AndroidSystemControls(app, graph.scope)
        fun on(value: String?): Boolean {
            Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value)
            controls.refresh()
            return controls.access.value.homeButton
        }
        assertFalse(on(null))
        assertFalse(on(""))
        assertFalse(on("::garbage:"))
        assertFalse(on("${app.packageName}.other/${app.packageName}.controller.HomeButtonService"))
        assertTrue(on("${app.packageName}/.controller.HomeButtonService"))
        assertTrue(on("a.b/.C:" + ComponentName(app, HomeButtonService::class.java).flattenToString()))
        on(null)
    }

    @Test fun theAndroidScreensOpened() {
        // Only screens that something answers are offered.
        val pm = shadowOf(app.packageManager)
        val name = ComponentName("com.android.settings", "com.android.settings.Accessibility")
        pm.addActivityIfNotPresent(name)
        pm.addIntentFilterForActivity(name, android.content.IntentFilter(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        val controls = AndroidSystemControls(app, graph.scope)
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, controls.androidScreen(AndroidScreen.Accessibility)?.action)
        val info = controls.androidScreen(AndroidScreen.AppDetails)
        if (info != null) assertEquals("package:${app.packageName}", info.data.toString())
    }
}
