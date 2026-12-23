package app.wiis.launcher.hardening

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.ThemeSpec
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.sound.SoundEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Launch sequence round 1: a theme file from before the launch sounds still gets the three new sounds, from the defaults. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchSoundsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val scopes = ArrayList<CoroutineScope>()


    /** Its own files and cache, so the application's own sound engine (and other tests) cannot clear or fill the same folders. */
    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("sounds-test").toFile().also { tempRoots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }
    private val tempRoots = ArrayList<File>()

    @After fun tearDown() {
        tempRoots.forEach { it.deleteRecursively() }
        scopes.forEach { it.cancel() }
        File(context.cacheDir, "synth").deleteRecursively()
    }

    private fun waitUntil(ms: Long, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(20) }
        return c()
    }

    @Test fun `check 28 - an old theme with no launch sounds loads whoosh, seat and hum from the defaults`() {
        val old = ThemeSpec.parse(File("../design/themes/draft-3-2026-11-14.json").readText())
        for (e in listOf("whoosh", "seat", "hum")) assertTrue("the old file has no $e", e !in old.sounds.events)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val engine = SoundEngine(isolated(), scope)
        engine.apply(old.sounds)
        assertTrue("loaded ${engine.loadedEvents}", waitUntil(30_000) { engine.loadedEvents == SOUND_EVENTS.toSet() })
        assertEquals(SOUND_EVENTS.toSet(), engine.loadedEvents)
    }
}
