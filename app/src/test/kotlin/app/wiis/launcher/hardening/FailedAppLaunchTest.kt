package app.wiis.launcher.hardening

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.UiEvent
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
import app.wiis.launcher.home.HomeViewModel
import app.wiis.system.AppEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLauncherApps
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList

/** What Android's launcher service does when it is asked to start an app; the tests choose. */
@Implements(LauncherApps::class)
class RefusingLauncherApps : ShadowLauncherApps() {
    @Implementation
    protected fun startMainActivity(component: ComponentName, user: UserHandle, bounds: Rect?, options: Bundle?) {
        throw (failure ?: return)
    }

    companion object { @Volatile var failure: RuntimeException? = null }
}

/**
 * Check 58, end to end: an app that is gone or refused, started through the home view model and the
 * real AppRepository of the graph, shows its message on the top screen and asks for the error sound;
 * an app that starts shows nothing.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], shadows = [RefusingLauncherApps::class])
class FailedAppLaunchTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val models = ArrayList<HomeViewModel>()

    @After fun tearDown() {
        models.forEach { it.viewModelScope.cancel() }
        RefusingLauncherApps.failure = null
    }

    private fun pump(ms: Long, until: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(30))
            if (until()) return true
            Thread.sleep(15)
        }
        return until()
    }

    private fun launch(failure: RuntimeException?): Pair<String?, List<UiEvent>> {
        RefusingLauncherApps.failure = failure
        val vm = HomeViewModel(app.graph).also { models += it }
        val events = CopyOnWriteArrayList<UiEvent>()
        val watch = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { events += it } }
        val state = CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        pump(300) { false }
        vm.launchApp(AppEntry("Ghost", ComponentName("p.ghost", "p.ghost.Main"), Process.myUserHandle()))
        pump(failure?.let { 3_000 } ?: 400) { vm.state.value.message != null }
        val message = vm.state.value.message
        watch.cancel(); state.cancel()
        return message to events.toList()
    }

    @Test fun `an app that is gone shows its message and plays the error sound`() {
        val (message, events) = launch(ActivityNotFoundException("gone"))
        assertEquals("Ghost isn't installed any more.", message)
        assertTrue("the error sound: $events", UiEvent.Error in events)
    }

    @Test fun `an app Android refuses shows its message and plays the error sound`() {
        val (message, events) = launch(SecurityException("not allowed"))
        assertEquals("Android wouldn't open Ghost.", message)
        assertTrue("the error sound: $events", UiEvent.Error in events)
    }

    @Test fun `an app that starts shows no message and no error sound`() {
        val (message, events) = launch(null)
        assertNull(message)
        assertTrue("no error sound: $events", UiEvent.Error !in events)
    }
}
