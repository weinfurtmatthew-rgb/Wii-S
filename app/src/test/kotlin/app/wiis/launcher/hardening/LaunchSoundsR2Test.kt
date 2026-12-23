package app.wiis.launcher.hardening

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.SOUND_EVENTS
import app.wiis.designsystem.SoundTokens
import app.wiis.designsystem.Synth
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * Launch sequence round 2, check 27: the whoosh, the seat click and the hum obey Menu sounds (off silences them, on plays them, a theme with
 * sounds off silences them unless Menu sounds were turned on here) and a file imported for one of them plays instead of the theme's sound.
 * A fake sound pool (Robolectric's) records what was played.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LaunchSoundsR2Test {
    private val context: Context get() = ApplicationProvider.getApplicationContext<WiisApplication>()
    private val scopes = ArrayList<CoroutineScope>()
    private val tempRoots = ArrayList<File>()
    private val launch = listOf("whoosh", "seat", "hum")

    @After fun tearDown() {
        tempRoots.forEach { it.deleteRecursively() }
        scopes.forEach { it.cancel() }
    }

    private fun isolated(): Context {
        val root = java.nio.file.Files.createTempDirectory("sounds-r2").toFile().also { tempRoots += it }
        return object : android.content.ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
    }

    private fun waitUntil(ms: Long = 30_000, c: () -> Boolean): Boolean {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) { if (c()) return true; Thread.sleep(20) }
        return c()
    }

    private fun loaded(ctx: Context, theme: SoundTokens = SoundTokens()): SoundEngine {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default).also { scopes += it }
        val engine = SoundEngine(ctx, scope)
        engine.apply(theme)
        assertTrue("loaded ${engine.loadedEvents}", waitUntil { engine.loadedEvents == SOUND_EVENTS.toSet() })
        return engine
    }

    private fun pool(engine: SoundEngine): android.media.SoundPool {
        val f = SoundEngine::class.java.getDeclaredField("pool").apply { isAccessible = true }
        return f.get(engine) as android.media.SoundPool
    }

    private fun playsOf(engine: SoundEngine, file: File): Int = shadowOf(pool(engine)).getPathPlaybacks(file.path).size

    private fun playedFor(engine: SoundEngine, ctx: Context, event: String): Int {
        val shadow = shadowOf(pool(engine))
        val all: List<File> = File(ctx.cacheDir, "synth").listFiles().orEmpty().toList() + File(ctx.filesDir, "sounds").listFiles().orEmpty().toList()
        val files = all.filter { it.name.startsWith("$event-") || it.nameWithoutExtension == event }
        return files.sumOf { f -> shadow.getPathPlaybacks(f.path).size }
    }

    @Test fun `Menu sounds off silences the whoosh, the seat click and the hum`() {
        val ctx = isolated(); val engine = loaded(ctx)
        engine.setMenuSounds(false)
        for (e in launch) engine.play(e)
        for (e in launch) assertEquals("$e played with Menu sounds off", 0, playedFor(engine, ctx, e))
        engine.setMenuSounds(true)
        for (e in launch) engine.play(e)
        for (e in launch) assertEquals("$e is silent with Menu sounds on", 1, playedFor(engine, ctx, e))
    }

    @Test fun `a theme with sounds off silences them, and Menu sounds turned on here plays them anyway`() {
        val ctx = isolated(); val engine = loaded(ctx, SoundTokens(enabled = false))
        for (e in launch) engine.play(e)
        for (e in launch) assertEquals("$e played under a theme with sounds off", 0, playedFor(engine, ctx, e))
        engine.setMenuSounds(true)
        for (e in launch) engine.play(e)
        for (e in launch) assertEquals(e, 1, playedFor(engine, ctx, e))
    }

    @Test fun `a file imported for the whoosh, the seat click or the hum plays instead of the theme's sound`() {
        val ctx = isolated(); val engine = loaded(ctx)
        val pick = File(ctx.cacheDir, "pick.wav").also { it.writeBytes(Synth.wav(Synth.render(SoundTokens().events.getValue("select")))) }
        for (e in launch) assertTrue(engine.importCustom(e, Uri.fromFile(pick)).isSuccess)
        assertTrue("your files are in use: ${engine.custom.value}", waitUntil { engine.custom.value.keys.containsAll(launch) })
        // The rebuild that follows swaps the pool; wait for it to hold the three imported files.
        assertTrue(waitUntil { launch.all { e -> File(ctx.filesDir, "sounds").listFiles().orEmpty().any { it.nameWithoutExtension == e } } })
        Thread.sleep(1500)
        engine.setMenuSounds(true)
        for (e in launch) engine.play(e)
        for (e in launch) {
            assertEquals("$e plays your file", 1, playsOf(engine, File(ctx.filesDir, "sounds").listFiles().orEmpty().first { it.nameWithoutExtension == e }))
            assertEquals("$e does not play the theme's sound", 0, File(ctx.cacheDir, "synth").listFiles().orEmpty().filter { it.name.startsWith("$e-") }.sumOf { f -> playsOf(engine, f) })
        }
        // Your file still obeys Menu sounds.
        engine.setMenuSounds(false)
        for (e in launch) engine.play(e)
        for (e in launch) assertEquals("$e played your file with Menu sounds off", 1, playsOf(engine, File(ctx.filesDir, "sounds").listFiles().orEmpty().first { it.nameWithoutExtension == e }))
    }
}
