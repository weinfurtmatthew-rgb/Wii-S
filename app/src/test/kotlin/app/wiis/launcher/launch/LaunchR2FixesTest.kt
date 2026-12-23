package app.wiis.launcher.launch

import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Launch round 2, fix round 2: the screen reader hears "Starting {title}", politely. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchR2FixesTest {
    @Test fun `the screen reader is told Starting and the game's title`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        announceStarting(context, "Super Game")
        val sent = shadowOf(manager).sentAccessibilityEvents.filter { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }
        assertEquals(1, sent.size)
        assertEquals("Starting Super Game", sent[0].text.joinToString(""))
        // Nothing is said when no screen reader is on.
        shadowOf(manager).setEnabled(false)
        announceStarting(context, "Other")
        assertEquals(1, shadowOf(manager).sentAccessibilityEvents.count { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT })
    }
}
