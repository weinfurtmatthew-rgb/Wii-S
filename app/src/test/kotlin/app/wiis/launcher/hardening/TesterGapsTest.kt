package app.wiis.launcher.hardening

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
import app.wiis.launcher.BackgroundErrors
import app.wiis.launcher.WiisApplication
import app.wiis.launcher.graph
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/**
 * Tester additions for the audit fixes: acceptance checks 9 and 10 driven end to end
 * (the sound pool when a rebuild fails, the real graph's theme collector).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class TesterGapsTest {
    private val app get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val context: Context get() = app
    private val scopes = ArrayList<CoroutineScope>()
    private val previousLog = BackgroundErrors.log

    @After fun tearDown() {
        scopes.forEach { it.cancel() }
        BackgroundErrors.log = previousLog
        File(context.cacheDir, "synth").deleteRecursively()
        File(context.filesDir, "theme.json").delete()
        tempRoots.forEach { it.deleteRecursively() }
    }

    private fun waitUntil(ms: Long = 60_000, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(20) }
        return c()
    }

    // ---- check 9: the pool that was playing stays when the next one can't be built ----

    /**
     * The engine under test gets its own files and cache folders. The application's own engine renders the same default
     * sounds into the shared cache/synth folder with the same .tmp names; two writers racing there made one render
     * fail for good, which is what an occasional "first load never finished" was.
     */
    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("tester-sounds").toFile().also { tempRoots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }
    private val tempRoots = ArrayList<File>()

    @Test fun `check 9 - sounds that were playing keep playing when a rebuild renders nothing`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val poisoned = 0.2468f
        val poisonedRenders = java.util.concurrent.atomic.AtomicInteger()
        val engine = SoundEngine(isolated(), scope) { spec ->
            if (spec.volume == poisoned) { poisonedRenders.incrementAndGet(); throw IOException("disk full") } else Synth.wav(Synth.render(spec))
        }
        val good = SoundTokens()
        engine.apply(good)
        // The wait only bounds a hang; the load itself is not timed.
        assertTrue("the first load finished: ${engine.loadedEvents}", waitUntil(60_000) { engine.loadedEvents.size == SOUND_EVENTS.size })
        // Every sound is new (so nothing is cached) and every render fails.
        val bad = good.copy(events = good.events.mapValues { (_, s) -> s.copy(volume = poisoned) })
        engine.apply(bad)
        assertTrue("every event was tried and failed: ${poisonedRenders.get()}", waitUntil(60_000) { poisonedRenders.get() >= SOUND_EVENTS.size })
        Thread.sleep(500) // the rebuild finishes right after its last failure; this is where it would swap the pool
        assertEquals("the old sounds are still loaded", SOUND_EVENTS.toSet(), engine.loadedEvents)
    }

    // ---- check 10: a throw inside the real graph's theme collector must not end it ----

    @Test fun `check 10 - a sound service that throws does not stop later theme changes reaching the fonts`() {
        val graph = app.graph
        BackgroundErrors.log = { }
        val field = graph.javaClass.getDeclaredField("sounds\$delegate").apply { isAccessible = true }
        val original = field.get(graph)
        var calls = 0
        field.set(graph, object : Lazy<SoundEngine> {
            override val value: SoundEngine get() { calls++; throw IllegalStateException("sound service is down") }
            override fun isInitialized() = false
        })
        try {
            fun theme(name: String, font: String): Uri {
                val uri = Uri.parse("content://tester.gaps/$name")
                shadowOf(context.contentResolver).registerInputStream(
                    uri, ByteArrayInputStream("""{"schema":4,"name":"$name","type":{"displayFont":"$font","bodyFont":"$font"}}""".toByteArray()),
                )
                return uri
            }
            assertTrue(graph.themes.import(theme("one", "System")).isSuccess)
            assertTrue("fonts followed the first theme: ${graph.fonts.status.value}", waitUntil { graph.fonts.status.value == "System: device font" })
            assertTrue("the throwing service was reached", waitUntil { calls >= 1 })
            val before = calls
            assertTrue(graph.themes.import(theme("two", "Poppins")).isSuccess)
            assertTrue("fonts followed the second theme: ${graph.fonts.status.value}", waitUntil { graph.fonts.status.value == "Poppins: 4 weights (built in)" })
            assertTrue("the collector went on to call sounds again", waitUntil { calls > before })
        } finally {
            field.set(graph, original)
        }
    }
}
