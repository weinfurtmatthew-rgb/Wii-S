package app.wiis.launcher.hardening

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.launcher.failureText
import app.wiis.system.AppEntry
import app.wiis.system.AppLaunch
import app.wiis.system.AppRepository
import app.wiis.system.attemptLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Audit fix F9: an app that won't start gives an answer, not a crash; reads of the app list never land out of order. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class AppLaunchTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun tearDown() { scope.cancel() }

    private fun entry(name: String) = AppEntry(name, ComponentName("p.$name", "p.$name.Main"), Process.myUserHandle())

    private fun waitUntil(ms: Long = 10_000, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(10) }
        return c()
    }

    @Test fun `a missing component is NotFound and asks for a refresh, a refusal is Refused, neither throws`() {
        var refreshed = 0
        assertEquals(AppLaunch.NotFound, attemptLaunch(onNotFound = { refreshed++ }) { throw ActivityNotFoundException("gone") })
        assertEquals(1, refreshed)
        assertEquals(AppLaunch.Refused, attemptLaunch { throw SecurityException("no") })
        assertEquals(AppLaunch.Refused, attemptLaunch { throw IllegalArgumentException("user gone") })
        assertEquals(AppLaunch.Refused, attemptLaunch { throw IllegalStateException("x") })
        assertEquals(AppLaunch.Refused, attemptLaunch { throw UnsupportedOperationException("x") })
        assertEquals(AppLaunch.Started, attemptLaunch { })
    }

    @Test fun `launch on the real repository never throws`() {
        val repo = AppRepository(context, scope, loadApps = { emptyList() })
        assertTrue(runCatching { repo.launch(entry("gone"), 0) }.isSuccess)
    }

    @Test fun `the texts for a failed launch`() {
        assertNull(AppLaunch.Started.failureText(entry("Maps")))
        assertEquals("Maps isn't installed any more.", AppLaunch.NotFound.failureText(entry("Maps")))
        assertEquals("Android wouldn't open Maps.", AppLaunch.Refused.failureText(entry("Maps")))
    }

    @Test fun `fifty rapid refreshes end with the last load, never an older one`() {
        val loads = AtomicInteger()
        val slowFirst = CountDownLatch(1)
        val repo = AppRepository(context, scope, loadApps = {
            val n = loads.incrementAndGet()
            if (n == 1) slowFirst.await(5, TimeUnit.SECONDS)
            listOf(entry("load$n"))
        })
        repo.start()
        assertTrue(waitUntil { loads.get() == 1 })
        repeat(50) { repo.refresh(null) }
        slowFirst.countDown()
        assertTrue(waitUntil { repo.apps.value.firstOrNull()?.label == "load${loads.get()}" && loads.get() >= 2 })
        Thread.sleep(150)
        val last = loads.get()
        assertEquals("load$last", repo.apps.value.single().label)
        assertTrue("the 50 requests were folded together (loads=$last)", last < 10)
    }

    @Test fun `a loader that throws keeps the old list and the next refresh works`() {
        val calls = AtomicInteger()
        val repo = AppRepository(context, scope, loadApps = {
            when (calls.incrementAndGet()) {
                1 -> listOf(entry("first"))
                2 -> throw SecurityException("no")
                else -> listOf(entry("third"))
            }
        })
        repo.start()
        assertTrue(waitUntil { repo.apps.value.isNotEmpty() })
        repo.refresh(null)
        assertTrue(waitUntil { calls.get() >= 2 })
        Thread.sleep(100)
        assertEquals("first", repo.apps.value.single().label)
        repo.refresh(null)
        assertTrue(waitUntil { repo.apps.value.firstOrNull()?.label == "third" })
    }
}
