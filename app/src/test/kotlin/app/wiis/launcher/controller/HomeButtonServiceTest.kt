package app.wiis.launcher.controller

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.launcher.AppGraph
import app.wiis.launcher.R
import app.wiis.launcher.Session
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.home.HomeActivity
import app.wiis.launcher.settings.rows.buildReport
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
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowContextImpl
import org.robolectric.shadows.ShadowInputDevice
import org.robolectric.util.ReflectionHelpers
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class HomeButtonServiceTest {
    private val app: WiisApplication get() = ApplicationProvider.getApplicationContext()
    private val graph get() = app.graph

    @After fun reset() {
        HomeButtonService.connected.value = false
        graph.shared.homeInFront = false
        graph.setHomeButtonMode(HOME_MODE_HOLD)
    }

    /** Controller 1 is an Xbox pad, controller 2 a Switch pad. */
    @Before fun pads() {
        pad(1, 0x045E)
        pad(2, 0x057E)
    }

    private fun pad(id: Int, vendor: Int) {
        val device = ShadowInputDevice.makeInputDeviceNamed("pad $id")
        ReflectionHelpers.setField(device, "mId", id)
        Shadow.extract<ShadowInputDevice>(device).setVendorId(vendor)
        shadowOf(app.getSystemService(InputManager::class.java)).addInputDevice(device)
    }

    private fun service() = Robolectric.buildService(HomeButtonService::class.java).create().get()

    private fun HomeButtonService.send(action: Int, code: Int = KeyEvent.KEYCODE_BUTTON_MODE, scanCode: Int = 0, device: Int = 1): Boolean {
        val event = KeyEvent(0, 0, action, code, 0, 0, device, scanCode)
        return HomeButtonService::class.java.getDeclaredMethod("onKeyEvent", KeyEvent::class.java)
            .apply { isAccessible = true }.invoke(this, event) as Boolean
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    private fun drainStarted() { while (started() != null) Unit }

    private fun holdHomeRole() = shadowOf(app.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_HOME)

    /** Wii-S opened from another launcher's app drawer lives in an ordinary task: only a launcher intent finds it. */
    private fun assertBringsTheOpenCopyForward(intent: Intent) {
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals(setOf(Intent.CATEGORY_LAUNCHER), intent.categories)
        assertEquals(ComponentName(app, HomeActivity::class.java), intent.component)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, app.packageManager.getActivityInfo(intent.component!!, 0).launchMode)
    }

    @Test fun withoutTheHomeRoleTheAppItselfIsBroughtForwardOnTheTopScreen() {
        val service = service()
        val before = graph.shared.topDisplayId
        graph.shared.topDisplayId = 4
        service.goHome()
        val next = shadowOf(app).nextStartedActivityForResult
        assertBringsTheOpenCopyForward(next.intent)
        assertEquals(4, next.options!!.getInt("android.activity.launchDisplayId", -1))
        graph.shared.topDisplayId = before
    }

    @Test fun withNoRoleServiceTheAppItselfIsBroughtForward() {
        val service = service()
        Shadow.extract<ShadowContextImpl>(service.baseContext).removeSystemService(Context.ROLE_SERVICE)
        assertNull(service.getSystemService(RoleManager::class.java))
        drainStarted()
        service.goHome()
        assertBringsTheOpenCopyForward(started()!!)
        assertTrue(shadowOf(service).globalActionsPerformed.isEmpty())
    }

    @Test fun aHoldStartsWiisHomeOnTheTopScreen() {
        holdHomeRole()
        val service = service()
        graph.shared.topDisplayId = 0
        drainStarted()
        assertFalse(service.send(KeyEvent.ACTION_DOWN))
        idle(499); assertNull(started())
        idle(1)
        val next = shadowOf(app).nextStartedActivityForResult
        assertNotNull(next)
        assertEquals(Intent.ACTION_MAIN, next!!.intent.action)
        assertTrue(next.intent.hasCategory(Intent.CATEGORY_HOME))
        assertEquals(app.packageName, next.intent.`package`)
        assertTrue(next.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(0, android.app.ActivityOptions::class.java.getDeclaredMethod("getLaunchDisplayId")
            .invoke(android.app.ActivityOptions::class.java.getDeclaredConstructor(android.os.Bundle::class.java)
                .apply { isAccessible = true }.newInstance(next.options)))
        assertFalse(service.send(KeyEvent.ACTION_UP))
    }

    @Test fun whenTheStartThrowsTheGlobalHomeActionIsUsed() {
        val controller = Robolectric.buildService(HomeButtonService::class.java).create()
        val service = controller.get()
        shadowOf(app).checkActivities(true)
        shadowOf(app.packageManager).removeActivity(ComponentName(app, HomeActivity::class.java))
        service.goHome()
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), shadowOf(service).globalActionsPerformed)
    }

    @Test fun pressIsConsumedAndTheHomeKeyNeverIs() {
        val service = service()
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        drainStarted()
        for (scan in listOf(102, 194)) {
            assertFalse(service.send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HOME, scan))
            assertFalse(service.send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HOME, scan))
        }
        assertNull(started())
        assertTrue(service.send(KeyEvent.ACTION_DOWN))
        assertNull(started())
        assertTrue(service.send(KeyEvent.ACTION_UP))
        assertNotNull(started())
    }

    @Test fun aSwitchPadsCaptureButtonDoesNothing() {
        val service = service()
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        drainStarted()
        assertFalse(service.send(KeyEvent.ACTION_DOWN, device = 2))
        assertFalse(service.send(KeyEvent.ACTION_UP, device = 2))
        assertNull(started())
    }

    @Test fun nothingWithHomeInFrontOrTheScreenOff() {
        val service = service()
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        drainStarted()
        graph.shared.homeInFront = true
        assertFalse(service.send(KeyEvent.ACTION_DOWN))
        assertFalse(service.send(KeyEvent.ACTION_UP))
        graph.shared.homeInFront = false
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(false)
        assertFalse(service.send(KeyEvent.ACTION_DOWN))
        assertFalse(service.send(KeyEvent.ACTION_UP))
        assertNull(started())
    }

    @Test fun bindingSetsTheFlagAndUnbindingCancelsAHold() {
        val service = service()
        HomeButtonService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        assertTrue(HomeButtonService.connected.value)
        drainStarted()
        service.send(KeyEvent.ACTION_DOWN)
        service.onUnbind(Intent())
        idle(2_000)
        assertFalse(HomeButtonService.connected.value)
        assertNull(started())
    }

    @Test fun theConfigurationAsksForKeyFilteringOnly() {
        val parser = app.resources.getXml(R.xml.home_button_service)
        while (parser.next() != XmlPullParser.START_TAG) Unit
        val attributes = (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) }
        assertEquals(
            setOf("accessibilityFlags", "canRequestFilterKeyEvents", "canRetrieveWindowContent", "description", "summary"),
            attributes.keys,
        )
        assertEquals("true", attributes["canRequestFilterKeyEvents"])
        assertEquals("false", attributes["canRetrieveWindowContent"])
        // flagRequestFilterKeyEvents
        assertEquals("0x20", "0x%x".format(parser.getAttributeIntValue("http://schemas.android.com/apk/res/android", "accessibilityFlags", 0)))
    }

    @Test fun theManifestEntryIsProtectedAndNotExported() {
        val info = app.packageManager.getServiceInfo(ComponentName(app, HomeButtonService::class.java), PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", info.permission)
        assertFalse(info.exported)
        assertEquals(R.xml.home_button_service, info.metaData.getInt("android.accessibilityservice"))
    }

    @Test fun theServiceWritesAndLogsNothing() {
        val dir = File("src/main/kotlin/app/wiis/launcher/controller")
        val source = dir.listFiles()!!.joinToString("\n") { it.readText() }
        for (word in listOf("Log.", "println", "print(", "CrashLog", "File(", "getSharedPreferences", "openFileOutput", ".edit")) {
            assertFalse("$word in the service sources", word in source)
        }
    }

    @Test fun theReportSaysOnlyOnOrOff() {
        fun line() = buildReport(app, graph).lines().single { it.startsWith("Home button") }
        assertEquals("Home button: off", line())
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "other.app/other.Service:" + ComponentName(app, HomeButtonService::class.java).flattenToString(),
        )
        graph.systemControls.refresh()
        assertEquals("Home button: on", line())
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "other.app/other.Service")
        graph.systemControls.refresh()
        assertEquals("Home button: off", line())
    }

    @Test fun homeInFrontFollowsResumeAndPause() {
        val activity = Robolectric.buildActivity(HomeActivity::class.java).create().start()
        assertFalse(graph.shared.homeInFront)
        activity.resume()
        assertTrue(graph.shared.homeInFront)
        activity.pause()
        assertFalse(graph.shared.homeInFront)
        activity.stop().destroy()
    }

    @Test fun goingHomeRecordsThePlayOnceAndASecondPressDoesNothing() {
        val service = service()
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        val game = Game("content://x/tree/r/document/nes%2F1", "x", "nes/1", "Game", "Game.nes", "nes", 1)
        graph.shared.startSession(Session(game, "Emu", false, System.currentTimeMillis() - 60_000))
        drainStarted()
        service.send(KeyEvent.ACTION_DOWN)
        service.send(KeyEvent.ACTION_UP)
        assertNotNull(started())
        val activity = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        idle(2_000)
        assertNull(graph.shared.session.value)
        val played = graph.playtime.totalMillis(game.stableKey)
        assertTrue("$played", played >= 60_000)
        drainStarted()
        assertFalse(service.send(KeyEvent.ACTION_DOWN))
        assertFalse(service.send(KeyEvent.ACTION_UP))
        idle(2_000)
        assertNull(started())
        assertEquals(played, graph.playtime.totalMillis(game.stableKey))
        activity.pause().stop().destroy()
    }

    @Test fun theModeIsHoldAndSurvivesARestart() {
        assertEquals(HOME_MODE_HOLD, graph.homeButtonMode.value)
        graph.setHomeButtonMode(HOME_MODE_PRESS)
        assertEquals(HOME_MODE_PRESS, app.getSharedPreferences("wiis", Context.MODE_PRIVATE).getString("home_button_mode", null))
        assertEquals(HOME_MODE_PRESS, AppGraph(app).homeButtonMode.value)
    }
}
