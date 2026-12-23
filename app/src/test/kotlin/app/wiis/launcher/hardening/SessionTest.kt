package app.wiis.launcher.hardening

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.emulator.Game
import app.wiis.emulator.LaunchResult
import app.wiis.launcher.Session
import app.wiis.launcher.SessionStore
import app.wiis.launcher.SharedState
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import androidx.lifecycle.viewModelScope
import app.wiis.launcher.home.HomeViewModel
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Audit fix F7: play time survives the launcher being killed, and a second launch closes the first. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class SessionTest {

    private val viewModels = ArrayList<HomeViewModel>()
    /** A view model the test made; its scope is stopped when the test ends, so nothing of it runs on into the next test. */
    private fun started(vm: HomeViewModel): HomeViewModel = vm.also { viewModels += it }
    @org.junit.After fun stopViewModels() { viewModels.forEach { it.viewModelScope.cancel() } }

    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val hour = 60 * 60_000L

    private fun game(n: Int) = Game("content://x/tree/r/document/nes%2F$n", "x", "nes/$n", "Game $n", "Game $n.nes", "nes", 1)
    private fun prefs(name: String = "test_session") = app.getSharedPreferences(name, Context.MODE_PRIVATE).also { it.edit().clear().commit() }
    private fun vm() = started(HomeViewModel(app.graph)).also { app.graph.artLibretro = false }
    private fun launched() = LaunchResult.Launched(app.graph.registry.emulators.first(), "p")

    @Test fun `a started session is stored, comes back after a restart and is cleared when it ends`() {
        val prefs = prefs()
        val first = SharedState(SessionStore(prefs))
        assertNull(first.session.value)
        first.startSession(Session(game(1), "Emu", true, 1_000L))
        val again = SharedState(SessionStore(prefs))
        val back = again.session.value!!
        assertEquals(game(1), back.game)
        assertEquals("Emu", back.emulatorName)
        assertTrue(back.usesBothScreens)
        assertEquals(1_000L, back.startedAtMillis)
        assertTrue("found in storage, so its end is unknown", back.recovered)
        assertFalse("a session started now isn't", first.session.value!!.recovered)
        again.endSession()
        assertNull(SharedState(SessionStore(prefs)).session.value)
    }

    @Test fun `a corrupt stored session gives no session and no crash`() {
        val prefs = prefs()
        prefs.edit().putString("game", "{not json").putLong("start", 5).commit()
        assertNull(SharedState(SessionStore(prefs)).session.value)
        prefs.edit().putString("game", "{}").commit()
        assertNull(SharedState(SessionStore(prefs)).session.value)
        prefs.edit().clear().putLong("start", 5).commit()
        assertNull(SharedState(SessionStore(prefs)).session.value)
    }

    @Test fun `a recovered session counts at most four hours`() {
        val vm = vm()
        val now = System.currentTimeMillis()
        val start = now - 30 * hour
        app.graph.shared.startSession(Session(game(1), "Emu", false, start, recovered = true))
        vm.onReturnedHome()
        assertEquals(4 * hour, app.graph.playtime.totalMillis(game(1).stableKey))
        assertEquals(start + 4 * hour, app.graph.playtime.lastPlayed(game(1).stableKey))
        val lines = app.graph.sessions.all()
        assertEquals(1, lines.size)
        assertEquals(start + 4 * hour, lines.single().end)
        assertNull(app.graph.shared.session.value)
        assertNull(SharedState(SessionStore(app.getSharedPreferences("wiis_session", Context.MODE_PRIVATE))).session.value)
    }

    @Test fun `a recovered session shorter than four hours ends now`() {
        val vm = vm()
        val now = System.currentTimeMillis()
        app.graph.shared.startSession(Session(game(1), "Emu", false, now - hour, recovered = true))
        vm.onReturnedHome()
        val played = app.graph.playtime.totalMillis(game(1).stableKey)
        assertTrue("$played", played in hour..hour + 5_000)
    }

    @Test fun `a session that was never lost is not capped`() {
        val vm = vm()
        val now = System.currentTimeMillis()
        app.graph.shared.startSession(Session(game(1), "Emu", false, now - 30 * hour))
        vm.onReturnedHome()
        assertTrue(app.graph.playtime.totalMillis(game(1).stableKey) >= 30 * hour)
    }

    @Test fun `a second launch closes the first and starts the second, a failed launch changes nothing`() {
        val vm = vm()
        val now = System.currentTimeMillis()
        app.graph.shared.startSession(Session(game(1), "Emu", false, now - 10 * 60_000L))
        vm.onLaunchResult(game(2), LaunchResult.NotInstalled(app.graph.registry.emulators.first()))
        assertEquals(game(1), app.graph.shared.session.value!!.game)
        assertEquals(0, app.graph.sessions.all().size)
        vm.onLaunchResult(game(2), launched())
        assertEquals(game(2), app.graph.shared.session.value!!.game)
        assertEquals(1, app.graph.sessions.all().size)
        assertEquals(game(1).stableKey, app.graph.sessions.all().single().key)
        assertTrue(app.graph.playtime.totalMillis(game(1).stableKey) >= 10 * 60_000L)
        // The same game launched again closes itself too.
        vm.onLaunchResult(game(2), launched())
        assertEquals(2, app.graph.sessions.all().size)
        // Both are recorded once the second ends.
        vm.onReturnedHome()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(3, app.graph.sessions.all().size)
        assertNotNull(app.graph.playtime.lastPlayed(game(2).stableKey))
    }

    @Test fun `wiis_session is left out of backups and device transfers`() {
        val xml = File("src/main/res/xml/data_extraction_rules.xml").readText()
        val cloud = xml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transfer = xml.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        assertTrue("wiis_session.xml" in cloud)
        assertTrue("wiis_session.xml" in transfer)
        assertTrue("wiis_secrets.xml" in cloud && "wiis_secrets.xml" in transfer)
    }
}
